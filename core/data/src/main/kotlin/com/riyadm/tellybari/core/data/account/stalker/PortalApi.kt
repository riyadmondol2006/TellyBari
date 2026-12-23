package com.riyadm.tellybari.core.data.account.stalker

import android.util.JsonReader
import android.util.JsonToken
import android.util.MalformedJsonException
import com.riyadm.tellybari.core.data.account.AccountLogin
import com.riyadm.tellybari.core.data.net.LimitedInputStream
import com.riyadm.tellybari.core.data.net.TooLargeException
import com.riyadm.tellybari.core.data.withBackgroundPriority
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal enum class PortalProblem {
    /** The MAC address, the login or the token was not accepted. */
    REFUSED,

    /** The portal knows the device, but it is blocked, switched off or expired. */
    EXPIRED,

    /** The portal wants a user name and password and none were given. */
    LOGIN_NEEDED,

    /** Not the answer of a portal. */
    BAD_ANSWER,
    HTTP,
    TOO_LARGE,
    TIMEOUT,
    UNREACHABLE,
    NO_NETWORK,
}

/** [detail] never contains a login, a token or an address: it ends up in logs and diagnostics. */
internal class PortalException(
    val problem: PortalProblem,
    val detail: String,
    /** The portal may only have forgotten the token: worth one new sign-in. */
    val signedOut: Boolean = problem == PortalProblem.REFUSED,
    val httpStatus: Int? = null,
) : Exception(detail)

/** Where the API answered, and the token it gave out. No `toString`: the token is secret. */
internal class PortalSession(val login: AccountLogin, val endpoint: HttpUrl, val token: String, val tokenNotValid: Boolean)

internal class PortalGenre(val title: String, val censored: Boolean)

/** Counts as told by the portal; 0 when it does not say. */
internal class PortalPage(val totalItems: Int, val pageItems: Int)

internal class PortalLink(val cmd: String, val error: String?)

/**
 * The requests a Stalker (Ministra) portal answers. One HTTP GET each, `?type=…&action=…`, with the MAC address as a cookie
 * and, once signed in, the token as a bearer. Stateless; who signs in when is decided in [StalkerClient].
 */
internal class PortalApi(sharedClient: OkHttpClient, private val io: CoroutineDispatcher, private val isOnline: () -> Boolean) {
    private val client = sharedClient.newBuilder()
        // Redirects are followed by hand: the MAC address and the token must not travel to another host.
        .followRedirects(false)
        .followSslRedirects(false)
        // A portal builds the list of all its channels before it sends the first byte.
        .readTimeout(LIST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    suspend fun handshake(login: AccountLogin, endpoint: HttpUrl): PortalSession {
        var answeredAt = endpoint
        val js = get(login, endpoint, null, "stb", "handshake", listOf("token" to ""), onFinalUrl = { answeredAt = it }) {
            it.fields(setOf("token", "not_valid"))
        }
        val token = js?.get("token")?.takeIf { t -> t.length in 1..MAX_TOKEN_LENGTH && t.all { it in '!'..'~' } }
            ?: throw PortalException(PortalProblem.REFUSED, "no token")
        return PortalSession(login, answeredAt.newBuilder().query(null).fragment(null).build(), token, isTrue(js["not_valid"]))
    }

    /** Null when the portal has no profile for this device. */
    suspend fun profile(session: PortalSession, afterLogin: Boolean): Map<String, String>? {
        val params = listOf(
            "hd" to "1",
            // The model that goes with the user agent below; portals only serve models they know.
            "stb_type" to STB_MODEL,
            "auth_second_step" to if (afterLogin) "1" else "0",
            "not_valid_token" to if (session.tokenNotValid) "1" else "0",
        )
        return get(session, "stb", "get_profile", params) { it.fields(setOf("id", "status", "blocked", "msg")) }
    }

    suspend fun doAuth(session: PortalSession): Boolean {
        val params = listOf("login" to session.login.username.orEmpty(), "password" to session.login.password.orEmpty())
        return get(session, "stb", "do_auth", params) { isTrue(it.text()) }
    }

    /** Genres by id. */
    suspend fun genres(session: PortalSession): Map<String, PortalGenre> = get(session, "itv", "get_genres") { reader ->
        val out = HashMap<String, PortalGenre>()
        val isList = reader.peek() == JsonToken.BEGIN_ARRAY
        var genres = 0
        reader.rows(setOf("id", "title", "censored")) { row ->
            val id = row["id"]
            val title = row["title"]?.trim()?.take(MAX_TITLE_LENGTH)
            if (!id.isNullOrEmpty()) genres++
            // "*" is the portal's "All".
            // A genre without a name still says that its channels are censored.
            val censored = isTrue(row["censored"])
            if (!id.isNullOrEmpty() && id != "*" && (!title.isNullOrEmpty() || censored) && out.size < MAX_GENRES) {
                out[id] = PortalGenre(title.orEmpty(), censored)
            }
        }
        // An error object instead of the genres is not "no genres": the censored ones would lose their mark.
        if (genres == 0 && !isList) throw PortalException(PortalProblem.BAD_ANSWER, "no genre list", signedOut = true)
        out
    }

    suspend fun allChannels(session: PortalSession, onProgress: (Float) -> Unit, onRow: (Map<String, String>) -> Unit) {
        get(session, "itv", "get_all_channels", timeoutSeconds = LIST_TIMEOUT_SECONDS, maxBytes = MAX_LIST_BYTES, onProgress = onProgress) {
            readChannels(it, onRow)
        }
    }

    /** One page of the channel list, counted from 1. */
    suspend fun channelPage(session: PortalSession, page: Int, onRow: (Map<String, String>) -> Unit): PortalPage {
        val params = listOf("genre" to "*", "fav" to "0", "sortby" to "number", "p" to page.toString())
        return get(session, "itv", "get_ordered_list", params) { readChannels(it, onRow) }
    }

    private fun readChannels(reader: JsonReader, onRow: (Map<String, String>) -> Unit): PortalPage {
        var total = 0
        var perPage = 0
        when (reader.peek()) {
            JsonToken.BEGIN_ARRAY -> reader.rows(CHANNEL_FIELDS, onRow)
            JsonToken.BEGIN_OBJECT -> {
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "data" -> reader.rows(CHANNEL_FIELDS, onRow)
                        "total_items" -> total = reader.text()?.toIntOrNull() ?: 0
                        "max_page_items" -> perPage = reader.text()?.toIntOrNull() ?: 0
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            }
            else -> throw PortalException(PortalProblem.BAD_ANSWER, "no channel list", signedOut = true)
        }
        return PortalPage(total, perPage)
    }

    suspend fun createLink(session: PortalSession, cmd: String): PortalLink = get(session, "itv", "create_link", listOf("cmd" to cmd)) {
        val js = it.fields(setOf("cmd", "error")) ?: throw PortalException(PortalProblem.BAD_ANSWER, "no link", signedOut = true)
        PortalLink(js["cmd"].orEmpty(), js["error"]?.lowercase()?.takeUnless { e -> e.isBlank() || e == "0" || e == "false" })
    }

    private suspend fun <T> get(
        session: PortalSession,
        type: String,
        action: String,
        params: List<Pair<String, String>> = emptyList(),
        timeoutSeconds: Long = SHORT_TIMEOUT_SECONDS,
        maxBytes: Long = MAX_SHORT_BYTES,
        onProgress: ((Float) -> Unit)? = null,
        onJs: (JsonReader) -> T,
    ): T = get(session.login, session.endpoint, session.token, type, action, params, timeoutSeconds, maxBytes, onProgress, onJs = onJs)

    private suspend fun <T> get(
        login: AccountLogin,
        endpoint: HttpUrl,
        token: String?,
        type: String,
        action: String,
        params: List<Pair<String, String>>,
        timeoutSeconds: Long = SHORT_TIMEOUT_SECONDS,
        maxBytes: Long = MAX_SHORT_BYTES,
        onProgress: ((Float) -> Unit)? = null,
        onFinalUrl: (HttpUrl) -> Unit = {},
        onJs: (JsonReader) -> T,
    ): T {
        var url = endpoint.newBuilder().addQueryParameter("type", type).addQueryParameter("action", action)
            .apply { params.forEach { (name, value) -> addQueryParameter(name, value) } }
            .addQueryParameter("JsHttpRequest", "1-xml")
            .build()
        repeat(MAX_REDIRECTS + 1) {
            val request = Request.Builder().url(url)
                // Portals talk to set-top boxes and many answer nothing else, so these requests carry the usual box
                // browser. That names a model, not a device: no serial number, device id or signature is made up. A
                // portal that insists on one refuses the login, and the app then says so.
                .header("User-Agent", STB_USER_AGENT)
                .header("X-User-Agent", "Model: $STB_MODEL; Link: WiFi")
                .header("Referer", login.address + "/c/")
                .header("Cookie", "mac=${login.macAddress}; stb_lang=en; timezone=GMT")
                .apply { if (token != null) header("Authorization", "Bearer $token") }
                .build()
            var next: HttpUrl? = null
            val value = execute(request, timeoutSeconds) { response ->
                next = redirect(url, response)
                if (next == null) read(response, maxBytes, onProgress, onJs) else null
            }
            val target = next
            if (target == null) {
                onFinalUrl(url)
                @Suppress("UNCHECKED_CAST")
                return value as T
            }
            url = target
        }
        throw PortalException(PortalProblem.BAD_ANSWER, "too many redirects")
    }

    private fun redirect(from: HttpUrl, response: Response): HttpUrl? {
        if (response.code !in REDIRECT_CODES) return null
        val to = response.header("Location")?.let(from::resolve)
        if (to == null || to.host != from.host || (from.isHttps && !to.isHttps)) {
            throw PortalException(PortalProblem.BAD_ANSWER, "redirected elsewhere")
        }
        return to
    }

    private fun <T> read(response: Response, maxBytes: Long, onProgress: ((Float) -> Unit)?, onJs: (JsonReader) -> T): T {
        when (val code = response.code) {
            in 200..299 -> Unit
            401, 403 -> throw PortalException(PortalProblem.REFUSED, "HTTP $code", httpStatus = code)
            else -> throw PortalException(PortalProblem.HTTP, "HTTP $code", httpStatus = code)
        }
        val length = response.body.contentLength()
        if (length > maxBytes) throw PortalException(PortalProblem.TOO_LARGE, "Content-Length $length")
        val input = LimitedInputStream(response.body.byteStream(), maxBytes, null) { read ->
            if (length > 0) onProgress?.invoke((read.toFloat() / length).coerceAtMost(1f))
        }
        // Like playlists: a long list must not take the CPU from the player on a small TV box.
        return if (onProgress != null) withBackgroundPriority { PortalJson.readAnswer(input, onJs) } else PortalJson.readAnswer(input, onJs)
    }

    /** Failures as [PortalException]. The messages of the original exceptions are dropped: they may contain addresses. */
    private suspend fun <T> execute(request: Request, timeoutSeconds: Long, block: (Response) -> T): T = try {
        withContext(io) {
            val call = client.newCall(request)
            call.timeout().timeout(timeoutSeconds, TimeUnit.SECONDS)
            // execute() blocks its thread and does not notice a cancelled coroutine; whoever changes the channel must
            // not have to wait for the old channel's request.
            val done = AtomicBoolean()
            val canceller = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    if (!done.get()) call.cancel()
                }
            }
            try {
                call.execute().use(block)
            } finally {
                done.set(true)
                canceller.cancel()
            }
        }
    } catch (e: IOException) {
        // Cancelling the call looks like a failed connection.
        currentCoroutineContext().ensureActive()
        throw PortalException(problemOf(e), e.javaClass.simpleName)
    } catch (e: CancellationException) {
        throw e // is an IllegalStateException
    } catch (e: IllegalStateException) {
        // JsonReader: a value of another type than the one asked for.
        throw PortalException(PortalProblem.BAD_ANSWER, e.javaClass.simpleName)
    }

    private fun problemOf(e: IOException): PortalProblem = when {
        e is TooLargeException -> PortalProblem.TOO_LARGE
        e is MalformedJsonException || e is EOFException -> PortalProblem.BAD_ANSWER
        !isOnline() -> PortalProblem.NO_NETWORK
        e is InterruptedIOException -> PortalProblem.TIMEOUT
        else -> PortalProblem.UNREACHABLE
    }

    companion object {
        private const val STB_MODEL = "MAG250"
        private const val STB_USER_AGENT =
            "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3"
        private const val SHORT_TIMEOUT_SECONDS = 15L
        private const val LIST_TIMEOUT_SECONDS = 120L
        private const val MAX_SHORT_BYTES = 4L * 1024 * 1024
        private const val MAX_LIST_BYTES = 80L * 1024 * 1024
        private const val MAX_REDIRECTS = 3
        private const val MAX_TOKEN_LENGTH = 1024
        private const val MAX_GENRES = 2_000
        private const val MAX_TITLE_LENGTH = 200
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val CHANNEL_FIELDS = setOf(
            "id", "name", "cmd", "logo", "xmltv_id", "tv_genre_id", "censored", "use_http_tmp_link", "use_load_balancing",
        )

        fun isTrue(value: String?): Boolean = !value.isNullOrEmpty() && value != "0" && !value.equals("false", ignoreCase = true)
    }
}
