package com.riyadm.tellybari.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistTracker
import androidx.media3.exoplayer.source.BehindLiveWindowException
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.StreamResolveException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Result of classifying one failure.
 *
 * @property retryable whether retrying the *same* URL has a realistic chance (timeouts, 5xx, decoder hiccups).
 *   Not retryable (404, 403, unsupported format …) means "move on to the next stream".
 * @property detail short technical text for diagnostics. Never contains URLs with query strings.
 * @property behindLiveWindow the player fell out of the live window; recovered by seeking to the live edge.
 * @property unrecognizedFormat no container extractor recognised the bytes (candidate for the HLS re-probe).
 * @property malformedContent the server answered, but the bytes are not a valid container/manifest.
 */
internal data class Classification(
    val kind: FailureKind,
    val retryable: Boolean,
    val detail: String,
    val behindLiveWindow: Boolean = false,
    val unrecognizedFormat: Boolean = false,
    val malformedContent: Boolean = false,
)

/** Maps player/network exceptions to [FailureKind]. Pure function of its inputs. */
@OptIn(UnstableApi::class)
internal object FailureClassifier {
    private const val MAX_CAUSE_DEPTH = 12
    private const val MAX_DETAIL = 180

    /**
     * @param isOnline connectivity as reported by the system *at failure time*. Network-level failures while
     *   offline become [FailureKind.NO_NETWORK], which is never counted against a stream.
     */
    fun classify(error: Throwable, isOnline: Boolean): Classification {
        val code = (error as? PlaybackException)?.errorCode ?: PlaybackException.ERROR_CODE_UNSPECIFIED
        val name = (error as? PlaybackException)?.errorCodeName ?: error.javaClass.simpleName
        val chain = causeChain(error)
        val root = chain.last()
        fun detail(extra: String? = null): String {
            val rootText = if (root === error) "" else " / ${root.javaClass.simpleName}"
            // A parser quotes the line it stumbled over, which may be a signed address without its host.
            val quotesContent = chain.any { it is ParserException }
            val message = root.message?.takeUnless { quotesContent }?.let { ": " + UrlRedactor.redactText(it).replace('\n', ' ') }.orEmpty()
            val base = extra?.let { "$name: $it" } ?: "$name$rootText$message"
            return base.take(MAX_DETAIL)
        }

        if (code == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW || chain.any { it is BehindLiveWindowException }) {
            return Classification(FailureKind.SERVER_ERROR, retryable = true, detail(), behindLiveWindow = true)
        }

        chain.firstNotNullOfOrNull { it as? HttpDataSource.InvalidResponseCodeException }?.let {
            return classifyHttpStatus(it.responseCode, name)
        }

        if (chain.any { it is LoginInClearException }) {
            return Classification(FailureKind.SERVER_ERROR, retryable = false, "$name: refused https to http redirect with the login")
        }
        if (code == PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ||
            chain.any { it is HttpDataSource.CleartextNotPermittedException }
        ) {
            return Classification(FailureKind.UNSUPPORTED, retryable = false, detail("cleartext HTTP not permitted"))
        }
        if (chain.any { it is UnrecognizedInputFormatException }) {
            return Classification(
                FailureKind.UNSUPPORTED,
                retryable = false,
                detail(),
                unrecognizedFormat = true,
                malformedContent = true,
            )
        }
        if (code == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ||
            chain.any { it is HttpDataSource.InvalidContentTypeException }
        ) {
            return Classification(FailureKind.UNSUPPORTED, retryable = false, detail(), malformedContent = true)
        }

        val unknownHost = chain.any { it is UnknownHostException }
        val timedOut = code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            chain.any { it is SocketTimeoutException }
        val connectFailed = code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            chain.any { it is ConnectException || it is NoRouteToHostException }
        val tls = chain.any { it is SSLException }
        val networkish = unknownHost || timedOut || connectFailed || tls ||
            code == PlaybackException.ERROR_CODE_IO_UNSPECIFIED
        if (networkish && !isOnline) {
            return Classification(FailureKind.NO_NETWORK, retryable = false, detail())
        }
        when {
            unknownHost -> return Classification(FailureKind.NOT_FOUND, retryable = false, detail())
            // TLS problems are never bypassed; retrying the same certificate does not help.
            tls -> return Classification(FailureKind.SERVER_ERROR, retryable = false, detail())
            timedOut -> return Classification(FailureKind.TIMEOUT, retryable = true, detail())
            connectFailed -> return Classification(FailureKind.SERVER_ERROR, retryable = true, detail())
        }

        if (chain.any { it is HlsPlaylistTracker.PlaylistStuckException || it is HlsPlaylistTracker.PlaylistResetException }) {
            return Classification(FailureKind.SERVER_ERROR, retryable = true, detail())
        }

        when (code) {
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            -> return Classification(FailureKind.SERVER_ERROR, retryable = true, detail(), malformedContent = true)

            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ->
                return Classification(FailureKind.SERVER_ERROR, retryable = true, detail())

            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            -> return Classification(FailureKind.UNSUPPORTED, retryable = false, detail(), malformedContent = true)

            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            -> return Classification(FailureKind.UNSUPPORTED, retryable = false, detail())

            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED,
            PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSOR_INIT_FAILED,
            PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED,
            -> return Classification(FailureKind.DECODER, retryable = true, detail())

            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                return Classification(FailureKind.NOT_FOUND, retryable = false, detail())

            PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                return Classification(FailureKind.FORBIDDEN, retryable = false, detail())

            PlaybackException.ERROR_CODE_TIMEOUT ->
                return Classification(FailureKind.TIMEOUT, retryable = true, detail())
        }
        // DRM-protected streams are not supported; we never try to bypass protection.
        if (code in PlaybackException.ERROR_CODE_DRM_UNSPECIFIED..PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED) {
            return Classification(FailureKind.UNSUPPORTED, retryable = false, detail())
        }

        chain.firstNotNullOfOrNull { it as? ParserException }?.let {
            return if (it.contentIsMalformed) {
                Classification(FailureKind.SERVER_ERROR, retryable = true, detail(), malformedContent = true)
            } else {
                Classification(FailureKind.UNSUPPORTED, retryable = false, detail(), malformedContent = true)
            }
        }

        val io = code in PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
            chain.any { it is IOException }
        if (io && !isOnline) return Classification(FailureKind.NO_NETWORK, retryable = false, detail())
        return Classification(FailureKind.UNKNOWN, retryable = true, detail())
    }

    fun classifyHttpStatus(status: Int, prefix: String = "HTTP"): Classification {
        val detail = "$prefix: HTTP $status"
        return when (status) {
            404, 410 -> Classification(FailureKind.NOT_FOUND, retryable = false, detail)
            401, 403, 451 -> Classification(FailureKind.FORBIDDEN, retryable = false, detail)
            408 -> Classification(FailureKind.TIMEOUT, retryable = true, detail)
            429 -> Classification(FailureKind.SERVER_ERROR, retryable = true, detail)
            in 500..599 -> Classification(FailureKind.SERVER_ERROR, retryable = true, detail)
            // Other 4xx (400 bad token, 405 …) do not fix themselves on retry.
            else -> Classification(FailureKind.SERVER_ERROR, retryable = false, detail)
        }
    }

    /** The account's server gave no link to play. */
    fun unresolved(error: StreamResolveException): Classification {
        val retryable = when (error.kind) {
            FailureKind.TIMEOUT, FailureKind.SERVER_ERROR, FailureKind.DECODER, FailureKind.UNKNOWN -> true
            FailureKind.NO_NETWORK, FailureKind.NOT_FOUND, FailureKind.FORBIDDEN, FailureKind.UNSUPPORTED -> false
        }
        return Classification(error.kind, retryable, UrlRedactor.redactText(error.detail).take(MAX_DETAIL))
    }

    /** No first frame / audio within the connect timeout. */
    fun startTimeout(timeoutMs: Long, isOnline: Boolean): Classification =
        if (!isOnline) {
            Classification(FailureKind.NO_NETWORK, retryable = false, "watchdog: offline after ${timeoutMs}ms")
        } else {
            Classification(FailureKind.TIMEOUT, retryable = true, "watchdog: no first frame within ${timeoutMs}ms")
        }

    /** Rebuffering with no new data arriving. */
    fun stall(stallMs: Long, isOnline: Boolean): Classification =
        if (!isOnline) {
            Classification(FailureKind.NO_NETWORK, retryable = false, "stall: offline")
        } else {
            Classification(FailureKind.TIMEOUT, retryable = true, "stall: no data for ${stallMs}ms")
        }

    /** The stream reported its end. For live TV that means the feed dropped. */
    fun ended(): Classification = Classification(FailureKind.SERVER_ERROR, retryable = true, "stream ended")

    private fun causeChain(error: Throwable): List<Throwable> {
        val chain = ArrayList<Throwable>(4)
        var current: Throwable? = error
        while (current != null && chain.size < MAX_CAUSE_DEPTH && chain.none { it === current }) {
            chain += current
            current = current.cause
        }
        return chain
    }
}
