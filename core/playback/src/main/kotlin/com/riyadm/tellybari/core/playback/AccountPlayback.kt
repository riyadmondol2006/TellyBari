package com.riyadm.tellybari.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/** An account's server answered an encrypted request with a redirect that would send the login unencrypted. */
internal class LoginInClearException : IOException("refused https to http redirect with the login in it")

/**
 * For the stream [account] of a provider account. Its address is `…/live/<user>/<password>/<stream>`, and servers spread their
 * load with redirects. One from https to http is fine as long as it carries a ticket of the server; with the login in it,
 * everybody on the way could read what the viewer typed for https only.
 *
 * A *network* interceptor: it sees every request really sent for the stream, after a redirect and also those that a
 * playlist of the server leads to.
 */
internal class LoginStaysEncrypted(private val account: HttpUrl?) : Interceptor {
    private val login: List<String> = account?.pathSegments.orEmpty().let { path ->
        // live, user, password, stream: counted from the end, because a user may be called "live", too.
        if (path.size >= 4 && path[path.size - 4] == "live") path.subList(path.size - 3, path.size - 1).filter { it.isNotEmpty() } else emptyList()
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        if (sendsLoginInClear(chain.request().url)) throw LoginInClearException()
        return chain.proceed(chain.request())
    }

    internal fun sendsLoginInClear(url: HttpUrl): Boolean {
        if (account?.isHttps != true || url.isHttps || login.isEmpty()) return false
        val sent = url.pathSegments + url.queryParameterNames.flatMap { url.queryParameterValues(it) } + listOf(url.username, url.password)
        return login.any { it in sent }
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
