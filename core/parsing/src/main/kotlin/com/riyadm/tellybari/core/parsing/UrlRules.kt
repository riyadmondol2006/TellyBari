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

    const val MAX_URL_LENGTH = 4096
}
