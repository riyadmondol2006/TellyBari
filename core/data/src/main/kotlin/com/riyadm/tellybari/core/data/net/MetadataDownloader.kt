package com.riyadm.tellybari.core.data.net

import com.riyadm.tellybari.core.data.DataLog
import com.riyadm.tellybari.core.data.withBackgroundPriority
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.parsing.UrlRules
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** The one shared HTTP client: sane timeouts, no cookies, no cache, system TLS only. */
object HttpClients {
    /** Generic, privacy-neutral User-Agent for playlist/guide downloads. */
    const val USER_AGENT = "TellyBari/1.0 (Android)"

    fun create(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        // Never follow redirects between http and https automatically; metadata downloads handle redirects themselves.
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .build()
}

/** Limits for one download. */
data class DownloadLimits(
    /** Maximum bytes on the wire. */
    val maxBytes: Long,
    /** Maximum bytes after gzip decompression (only relevant for gzip bodies). */
    val maxDecodedBytes: Long = maxBytes,
    val maxRedirects: Int = 5,
    val callTimeoutSeconds: Long = 180,
)

sealed interface DownloadOutcome<out T> {
    data object NotModified : DownloadOutcome<Nothing>

    data class Success<T>(
        val value: T,
        val etag: String?,
        val lastModified: String?,
        /** SHA-256 (hex) of the bytes on the wire. */
        val sha256: String,
        val bytes: Long,
        val decodedBytes: Long,
    ) : DownloadOutcome<T>

    data class Failed(
        val reason: RefreshFailure,
        val detail: String?,
        /** The status the server refused with, for callers that tell a wrong login (401, 403) from other errors. */
        val httpStatus: Int? = null,
    ) : DownloadOutcome<Nothing>
}

/**
 * Downloads playlists and guides (untrusted metadata):
 * - http/https only; redirects followed manually (bounded) and https -> http downgrades refused;
 * - conditional GET with ETag / Last-Modified;
 * - hard size caps on the wire and after decompression (gzip detected by magic bytes, whatever the content type);
 * - the body is streamed into [consume] — never buffered whole in memory;
 * - URLs are logged by host only (they may contain credentials).
 */
class MetadataDownloader(
    sharedClient: OkHttpClient,
    private val io: CoroutineDispatcher,
    private val isOnline: () -> Boolean = { true },
) {
    private val client: OkHttpClient = sharedClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun <T> download(
        url: String,
        etag: String?,
        lastModified: String?,
        limits: DownloadLimits,
        onProgress: (bytesRead: Long, contentLength: Long) -> Unit = { _, _ -> },
        consume: (InputStream) -> T,
    ): DownloadOutcome<T> = withContext(io) {
        if (!UrlRules.isHttpUrl(url)) return@withContext DownloadOutcome.Failed(RefreshFailure.HTTP_ERROR, "unsupported URL")
        var current = url.toHttpUrlOrNull() ?: return@withContext DownloadOutcome.Failed(RefreshFailure.HTTP_ERROR, "invalid URL")
        val startedHttps = current.isHttps
        var redirects = 0
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val request = Request.Builder()
                    .url(current)
                    .header("User-Agent", HttpClients.USER_AGENT)
                    .header("Accept-Encoding", "gzip")
                    .apply {
                        if (etag != null) header("If-None-Match", etag)
                        if (lastModified != null) header("If-Modified-Since", lastModified)
                    }
                    .build()
                val call = client.newCall(request)
                call.timeout().timeout(limits.callTimeoutSeconds, TimeUnit.SECONDS)
                // execute() blocks its thread and does not notice a cancelled coroutine: whoever pressed Cancel must not have
                // the request of a slow server go on behind the next one.
                val done = AtomicBoolean()
                val canceller = launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        if (!done.get()) call.cancel()
                    }
                }
                try {
                    call.execute().use { response ->
                        val code = response.code
                        if (code in REDIRECT_CODES) {
                            val location = response.header("Location")
                                ?: return@withContext DownloadOutcome.Failed(RefreshFailure.HTTP_ERROR, "redirect without Location")
                            val next = current.resolve(location)
                                ?: return@withContext DownloadOutcome.Failed(RefreshFailure.HTTP_ERROR, "unsupported redirect")
                            if (startedHttps && !next.isHttps) {
                                return@withContext DownloadOutcome.Failed(RefreshFailure.HTTP_ERROR, "refused https to http redirect")
                            }
                            if (++redirects > limits.maxRedirects) {
                                return@withContext DownloadOutcome.Failed(RefreshFailure.HTTP_ERROR, "too many redirects")
                            }
                            current = next
                            return@use null
                        }
                        if (code == 304) return@withContext DownloadOutcome.NotModified
                        if (code !in 200..299) {
                            return@withContext DownloadOutcome.Failed(RefreshFailure.HTTP_ERROR, "HTTP $code", code)
                        }
                        val body = response.body
                        val declared = body.contentLength()
                        if (declared > limits.maxBytes) {
                            return@withContext DownloadOutcome.Failed(RefreshFailure.TOO_LARGE, "Content-Length $declared")
                        }
                        val digest = MessageDigest.getInstance("SHA-256")
                        val wire = LimitedInputStream(body.byteStream(), limits.maxBytes, digest) { read ->
                            onProgress(read, declared)
                        }
                        val buffered = BufferedInputStream(wire, 64 * 1024)
                        val decoded = if (isGzip(buffered)) {
                            LimitedInputStream(GZIPInputStream(buffered, 64 * 1024), limits.maxDecodedBytes, null) {}
                        } else {
                            null
                        }
                        // Parsing is CPU-heavy (a 40 MB guide takes seconds on a TV stick): background priority.
                        val value = withBackgroundPriority {
                            consume(decoded ?: buffered).also {
                                // Drain so the hash covers the whole body even if the consumer stopped early.
                                val sink = ByteArray(8 * 1024)
                                while (buffered.read(sink) >= 0) { /* drain */ }
                            }
                        }
                        return@withContext DownloadOutcome.Success(
                            value = value,
                            etag = response.header("ETag"),
                            lastModified = response.header("Last-Modified"),
                            sha256 = digest.digest().toHex(),
                            bytes = wire.count,
                            decodedBytes = decoded?.count ?: wire.count,
                        )
                    }
                } finally {
                    done.set(true)
                    canceller.cancel()
                }
            }
            @Suppress("UNREACHABLE_CODE")
            DownloadOutcome.Failed(RefreshFailure.IO_ERROR, null)
        } catch (e: TooLargeException) {
            DownloadOutcome.Failed(RefreshFailure.TOO_LARGE, e.message)
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            DataLog.w("Download", "download from ${UrlRules.hostForLog(url)} failed: ${e.javaClass.simpleName}")
            val reason = if (!isOnline()) RefreshFailure.NO_NETWORK else RefreshFailure.IO_ERROR
            DownloadOutcome.Failed(reason, e.javaClass.simpleName)
        }
    }

    private fun isGzip(stream: BufferedInputStream): Boolean {
        stream.mark(2)
        val b1 = stream.read()
        val b2 = stream.read()
        stream.reset()
        return b1 == 0x1f && b2 == 0x8b
    }

    private companion object {
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}

class TooLargeException(message: String) : IOException(message)

/** Counts bytes, optionally feeds a digest, and fails once more than [limit] bytes were read. */
internal class LimitedInputStream(
    input: InputStream,
    private val limit: Long,
    private val digest: MessageDigest?,
    private val onRead: (Long) -> Unit,
) : FilterInputStream(input) {
    var count: Long = 0
        private set
    private var lastReported = 0L

    override fun read(): Int {
        val b = super.read()
        if (b >= 0) {
            digest?.update(b.toByte())
            advance(1)
        }
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val n = super.read(b, off, len)
        if (n > 0) {
            digest?.update(b, off, n)
            advance(n.toLong())
        }
        return n
    }

    override fun skip(n: Long): Long {
        // Route skips through read() so counting and hashing stay exact.
        val buffer = ByteArray(minOf(n, 8192L).toInt().coerceAtLeast(1))
        var remaining = n
        while (remaining > 0) {
            val r = read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
            if (r < 0) break
            remaining -= r
        }
        return n - remaining
    }

    override fun markSupported(): Boolean = false

    private fun advance(n: Long) {
        count += n
        if (count > limit) throw TooLargeException("more than $limit bytes")
        if (count - lastReported >= 256 * 1024) {
            lastReported = count
            onRead(count)
        }
    }
}

internal fun ByteArray.toHex(): String {
    val sb = StringBuilder(size * 2)
    for (b in this) {
        val v = b.toInt() and 0xff
        sb.append(HEX[v shr 4]).append(HEX[v and 0x0f])
    }
    return sb.toString()
}

private val HEX = "0123456789abcdef".toCharArray()
