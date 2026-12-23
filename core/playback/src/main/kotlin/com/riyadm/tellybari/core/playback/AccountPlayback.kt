package com.riyadm.tellybari.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import com.riyadm.tellybari.core.model.EncryptedOnly
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/** An account's server answered an encrypted request with a redirect that would send the login unencrypted. */
internal class LoginInClearException : IOException("refused https to http redirect with the login in it")

/**
 * For streams of an account whose address was typed with https ([login] is null otherwise). Servers spread their load with
 * links and redirects to others. One to http is fine as long as it carries a ticket of the server; with the login in it,
 * everybody on the way could read what the viewer typed for https only.
 *
 * A *network* interceptor: it sees every request really sent for the stream: the first one, those after a redirect, and
 * those that a playlist of the server leads to.
 */
internal class LoginStaysEncrypted(login: EncryptedOnly?) : Interceptor {
    private val macs: List<String>
    private val names: Set<String>

    init {
        val (mac, other) = login?.parts.orEmpty().partition(MAC::matches)
        macs = mac.map(::digits)
        names = other.toSet()
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        if (sendsLoginInClear(chain.request().url)) throw LoginInClearException()
        return chain.proceed(chain.request())
    }

    internal fun sendsLoginInClear(url: HttpUrl): Boolean {
        if (url.isHttps || (macs.isEmpty() && names.isEmpty())) return false
        val sent = (url.pathSegments + url.queryParameterNames.flatMap { url.queryParameterValues(it) } + listOf(url.username, url.password)).filterNotNull()
        // A name must be a whole part of the address, or its file name: "anna" is no reason to refuse "/channels/annapurna.ts".
        // A MAC address is recognised anywhere and however it is written: 00:1A:79…, 00-1a-79…, 001a79….
        return sent.any { part -> part in names || part.substringBeforeLast('.') in names || macs.any { it in digits(part) } }
    }

    private fun digits(text: String): String = text.filter { it.isLetterOrDigit() }.lowercase()

    private companion object {
        val MAC = Regex("(?:[0-9A-Fa-f]{2}[:-]?){5}[0-9A-Fa-f]{2}")
    }
}

/**
 * Media3 logs exceptions itself, and theirs may quote what a server sent: a malformed playlist line with a signed address
 * in it, for example. So only the kinds of the exceptions are logged, and addresses in messages are redacted.
 */
@OptIn(UnstableApi::class)
internal object RedactingMedia3Log : Log.Logger {
    override fun d(tag: String, message: String, throwable: Throwable?) = Unit.also { android.util.Log.d(tag, text(message, throwable)) }

    override fun i(tag: String, message: String, throwable: Throwable?) = Unit.also { android.util.Log.i(tag, text(message, throwable)) }

    override fun w(tag: String, message: String, throwable: Throwable?) = Unit.also { android.util.Log.w(tag, text(message, throwable)) }

    override fun e(tag: String, message: String, throwable: Throwable?) = Unit.also { android.util.Log.e(tag, text(message, throwable)) }

    internal fun text(message: String, throwable: Throwable?): String {
        val kinds = generateSequence(throwable) { it.cause }.take(8).joinToString(" < ") { it.javaClass.simpleName }
        return UrlRedactor.hostsOnly(message) + if (kinds.isEmpty()) "" else " [$kinds]"
    }
}
