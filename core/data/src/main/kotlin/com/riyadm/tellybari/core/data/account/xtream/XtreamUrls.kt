package com.riyadm.tellybari.core.data.account.xtream

import com.riyadm.tellybari.core.data.account.AccountLogin
import com.riyadm.tellybari.core.data.account.LoginResult
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.parsing.UrlRules
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** What the viewer typed or pasted -> the server's address, and that address -> the server's links. */
internal object XtreamUrls {
    /** Ends of links that providers hand out; the server's address is what comes before them. */
    private val PAGES = setOf("player_api.php", "panel_api.php", "get.php", "xmltv.php", "c")
    private val OTHER_SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")

    /** Also as people type it: "Http://", "http:/", "http:" and "http//". */
    private val HTTP = Regex("^(https?)(:/*|//+)", RegexOption.IGNORE_CASE)

    fun normalize(account: SourceAccount.Xtream): LoginResult {
        val url = parseAddress(account.address) ?: return LoginResult.Invalid(AddSourceError.INVALID_ADDRESS)
        // Many providers send one complete link (…/get.php?username=…&password=…) and nothing else.
        val username = account.username.trim().ifEmpty { url.queryParameter("username").orEmpty().trim() }
        val password = account.password.trim().ifEmpty { url.queryParameter("password").orEmpty().trim() }
        if (username.isEmpty() || password.isEmpty()) return LoginResult.Invalid(AddSourceError.MISSING_LOGIN)
        if (maxOf(username.length, password.length) > AccountLogin.MAX_PART) return LoginResult.Invalid(AddSourceError.INVALID_ADDRESS)
        return LoginResult.Valid(AccountLogin(SourceType.XTREAM, serverAddress(url), username, password))
    }

    private fun parseAddress(typed: String): HttpUrl? {
        val text = typed.trim()
        val http = HTTP.find(text)
        val complete = when {
            http != null -> http.groupValues[1].lowercase() + "://" + text.substring(http.value.length)
            // "example.com:8080" has no scheme, although it looks like one ("example.com:").
            OTHER_SCHEME.containsMatchIn(text) -> return null
            else -> "http://" + text.trimStart('/')
        }
        return complete.takeIf(UrlRules::isHttpUrl)?.toHttpUrlOrNull()
    }

    /** Scheme, host, port and an optional sub-path: no user info, query, fragment or trailing slash. */
    private fun serverAddress(url: HttpUrl): String {
        val path = url.pathSegments.filter { it.isNotEmpty() }.toMutableList()
        if (path.lastOrNull()?.lowercase() in PAGES) path.removeAt(path.lastIndex)
        val clean = HttpUrl.Builder().scheme(url.scheme).host(url.host).port(url.port)
        path.forEach { clean.addPathSegment(it) }
        return clean.build().toString().trimEnd('/')
    }

    /** The account itself, or with [action] one of its lists. */
    fun api(login: AccountLogin, action: String? = null): String = page(login, "player_api.php")
        .apply { if (action != null) addQueryParameter("action", action) }
        .build().toString()

    fun guide(login: AccountLogin): String = page(login, "xmltv.php").build().toString()

    private fun page(login: AccountLogin, name: String): HttpUrl.Builder = login.address.toHttpUrl().newBuilder()
        .addPathSegment(name)
        .addQueryParameter("username", login.username)
        .addQueryParameter("password", login.password)

    /** Everything of a channel's link before the stream id. */
    fun livePrefix(login: AccountLogin): String {
        val url = login.address.toHttpUrl().newBuilder()
            .addPathSegment("live")
            .addPathSegment(login.username.orEmpty())
            .addPathSegment(login.password.orEmpty())
            .addPathSegment("")
        return url.build().toString()
    }
}
