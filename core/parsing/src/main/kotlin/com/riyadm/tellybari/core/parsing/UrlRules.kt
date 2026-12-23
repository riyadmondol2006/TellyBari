package com.riyadm.tellybari.core.parsing

/** Scheme allowlist shared by playlist, stream and guide handling. Only http/https are ever fetched or played. */
object UrlRules {
    private val allowedSchemes = setOf("http", "https")

    /** Lowercase scheme of [url] ("https"), or null when the string has no `scheme:` prefix. */
    fun schemeOf(url: String): String? {
        val colon = url.indexOf(':')
        if (colon <= 0) return null
        for (i in 0 until colon) {
            val c = url[i]
            val ok = c in 'a'..'z' || c in 'A'..'Z' || (i > 0 && (c in '0'..'9' || c == '+' || c == '-' || c == '.'))
            if (!ok) return null
        }
        return url.substring(0, colon).lowercase()
    }

    /** True for a syntactically plausible http(s) URL with a host and no whitespace/control characters. */
    fun isHttpUrl(url: String): Boolean {
        if (url.length > MAX_URL_LENGTH) return false
        val scheme = schemeOf(url) ?: return false
        if (scheme !in allowedSchemes) return false
        if (!url.regionMatches(scheme.length, "://", 0, 3)) return false
        val hostStart = scheme.length + 3
        if (hostStart >= url.length) return false
        val first = url[hostStart]
        if (first == '/' || first == '?' || first == '#') return false
        return url.none { it.isWhitespace() || it.isISOControl() }
    }

    /**
     * Host of an http(s) URL for logging. Never returns credentials, path or query, so it is safe to log at any level.
     */
    fun hostForLog(url: String): String {
        val scheme = schemeOf(url) ?: return "?"
        val start = scheme.length + 3
        if (start > url.length) return "?"
        var end = url.length
        for (i in start until url.length) {
            val c = url[i]
            if (c == '/' || c == '?' || c == '#') {
                end = i
                break
            }
        }
        val authority = url.substring(start, end)
        return authority.substringAfterLast('@').ifEmpty { "?" }
    }

    /**
     * The address without the parts that may hold a login (user info, query, fragment), for models that screens show:
     * `http://host:8080/xmltv.php?username=…` -> `http://host:8080/xmltv.php`.
     */
    fun withoutLogin(url: String): String {
        val scheme = schemeOf(url) ?: return "?"
        val rest = url.drop(scheme.length + 3).substringBefore('?').substringBefore('#')
        val path = rest.indexOf('/').let { if (it < 0) "" else rest.substring(it) }
        return "$scheme://${hostForLog(url)}$path"
    }

    /**
     * True for a page of a video site ("https://www.youtube.com/watch?v=…"), which is not something a player can open.
     * A link to a media file or HLS playlist is none, whichever host it is on.
     */
    fun isVideoSitePage(url: String): Boolean {
        val host = hostForLog(url).substringBefore(':').trimEnd('.').lowercase()
        if (VIDEO_SITES.none { host == it || host.endsWith(".$it") }) return false
        val file = withoutLogin(url).substringAfter("://").substringAfter('/', "").substringAfterLast('/')
        return file.substringAfterLast('.', "").lowercase() !in MEDIA_FILES
    }

    private val VIDEO_SITES = listOf("youtube.com", "youtu.be", "twitch.tv", "dailymotion.com")
    private val MEDIA_FILES = setOf(
        "m3u8", "m3u", "mpd", "ts", "mts", "m2ts", "mp4", "m4v", "m4a", "m4s", "mkv", "webm", "mov", "flv", "mp3", "aac", "ogg", "opus",
    )

    const val MAX_URL_LENGTH = 4096
}
