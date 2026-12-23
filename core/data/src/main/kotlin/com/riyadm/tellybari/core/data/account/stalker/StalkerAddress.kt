package com.riyadm.tellybari.core.data.account.stalker

import com.riyadm.tellybari.core.parsing.UrlRules
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLDecoder
import java.net.URLEncoder

/** Everything about how portals, devices and channels are written down. Pure text work, no network. */
internal object StalkerAddress {
    private const val STREAM_PREFIX = "stalker://"
    private const val CMD = "?cmd="
    private const val MAC_DIGITS = 12
    private const val MAC_SEPARATORS = ":-.;_\u2010\u2011\u2012\u2013\u2014"
    private const val HEX = "0123456789ABCDEF"
    private val HTTP_SCHEME = Regex("""^(https?):/*""", RegexOption.IGNORE_CASE)
    private val OTHER_SCHEME = Regex("""^[a-z][a-z0-9+.\-]*://""", RegexOption.IGNORE_CASE)
    private val PAGE = Regex(""".+\.(php|html?)""", RegexOption.IGNORE_CASE)

    /** `00-1a-79-12-34-56`, `001A79123456`, `00 1A …` -> `00:1A:79:12:34:56`; null when it is not a MAC address. */
    fun normalizeMac(typed: String): String? {
        val digits = StringBuilder(MAC_DIGITS)
        for (c in typed) {
            if (c.isWhitespace() || c in MAC_SEPARATORS) continue
            // Also understands the digits of other scripts, e.g. from a Bengali keyboard.
            val value = Character.digit(c, 16)
            if (value < 0 || digits.length == MAC_DIGITS) return null
            digits.append(HEX[value])
        }
        return if (digits.length == MAC_DIGITS) digits.chunked(2).joinToString(":") else null
    }

    /**
     * The folder the portal is installed in, from whatever the provider gave out: `portal.example/c/`,
     * `http://portal.example/stalker_portal/server/load.php`, … Null when it is not an http(s) address.
     */
    fun normalizeBase(typed: String): String? {
        val text = typed.trim()
        val http = HTTP_SCHEME.find(text)
        if (http == null && OTHER_SCHEME.containsMatchIn(text)) return null
        val scheme = http?.groupValues?.get(1)?.lowercase() ?: "http"
        val url = (scheme + "://" + text.substring(http?.value?.length ?: 0)).toHttpUrlOrNull() ?: return null
        val folders = url.pathSegments.filterTo(ArrayList()) { it.isNotEmpty() }
        if (folders.isNotEmpty() && PAGE.matches(folders.last())) {
            val page = folders.removeAt(folders.lastIndex)
            if (page.equals("load.php", ignoreCase = true) && folders.lastOrNull() == "server") folders.removeAt(folders.lastIndex)
        }
        // "/c/" is where the set-top box loads the portal's screens from.
        if (folders.lastOrNull().equals("c", ignoreCase = true)) folders.removeAt(folders.lastIndex)
        val base = HttpUrl.Builder().scheme(url.scheme).host(url.host).port(url.port)
        folders.forEach { base.addPathSegment(it) }
        return base.build().toString().trimEnd('/').takeIf { UrlRules.isHttpUrl(it) }
    }

    /** Where the API may be, most likely first. */
    fun endpoints(base: String): List<HttpUrl> {
        val isOriginal = base.endsWith("/stalker_portal")
        val paths = buildList {
            add(if (isOriginal) "server/load.php" else "portal.php")
            add(if (isOriginal) "portal.php" else "server/load.php")
            if (base.toHttpUrl().encodedPath == "/") add("stalker_portal/server/load.php")
            add("c/portal.php")
        }
        return paths.map { "$base/$it".toHttpUrl() }
    }

    fun streamUrl(sourceId: Long, channelId: String, cmd: String): String = "$STREAM_PREFIX$sourceId/${encode(channelId)}$CMD${encode(cmd)}"

    fun isStreamUrl(url: String): Boolean = url.startsWith(STREAM_PREFIX)

    fun cmdOf(streamUrl: String): String? = try {
        URLDecoder.decode(streamUrl.substringAfter(CMD, ""), "UTF-8").ifBlank { null }
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Commands name the box's player first: `ffmpeg http://…`, `ffrt3 http://…`. Null when there is no http(s) link. */
    fun linkIn(cmd: String): String? = cmd.split(' ', '\t', '\n', '\r').firstOrNull { UrlRules.isHttpUrl(it) }

    /** `http://localhost/ch/12` is a placeholder that only the portal can turn into a link. */
    fun isPlaceholder(link: String): Boolean {
        val host = link.toHttpUrlOrNull()?.host ?: return true
        return host == "localhost" || host == "0.0.0.0" || host == "::1" || host.startsWith("127.")
    }

    private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8")
}
