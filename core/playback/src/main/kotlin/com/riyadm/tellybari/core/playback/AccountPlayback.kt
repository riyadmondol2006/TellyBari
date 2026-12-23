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
 * For streams of provider accounts. Their addresses are `…/live/<user>/<password>/<stream>`, and servers spread their load with
 * redirects. One from https to http is fine as long as it carries a ticket of the server; with the login in it, everybody
 * on the way could read what the viewer typed for https only.
 *
 * A *network* interceptor: it also sees the requests that follow a redirect.
 */
internal object LoginStaysEncrypted : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val asked = chain.call().request().url
        val now = chain.request().url
        if (asked.isHttps && !now.isHttps && carriesLogin(asked, now)) throw LoginInClearException()
        return chain.proceed(chain.request())
    }

    internal fun carriesLogin(asked: HttpUrl, now: HttpUrl): Boolean {
        val path = asked.pathSegments
        val live = path.lastIndexOf("live")
        // live, user, password, stream
        if (live < 0 || path.size - live < 4) return false
        val login = path.subList(live + 1, live + 3).filter { it.isNotEmpty() }
        val sent = now.pathSegments + now.queryParameterNames.flatMap { now.queryParameterValues(it) } + listOf(now.username, now.password)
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
        return UrlRedactor.redactText(message) + if (kinds.isEmpty()) "" else " [$kinds]"
    }
}
