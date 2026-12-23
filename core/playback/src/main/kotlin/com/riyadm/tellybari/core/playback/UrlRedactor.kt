package com.riyadm.tellybari.core.playback

/**
 * Makes stream URLs safe for logs and the diagnostics screen.
 *
 * IPTV URLs often carry credentials: `user:pass@host`, `?token=…&password=…`, or Xtream-style path segments
 * (`/live/<user>/<pass>/123.ts`). We therefore keep only scheme, host, port and the last path segment:
 *
 * `http://u:p@example.com:8080/live/u/p/123.ts?token=abc` -> `http://example.com:8080/…/123.ts`
 */
internal object UrlRedactor {
    private const val MAX_LAST_SEGMENT = 40
    private val URL = Regex("""^([A-Za-z][A-Za-z0-9+.\-]*)://(?:[^@/?#\s]*@)?([^/?#\s]*)([^?#\s]*)""")
    private val URL_IN_TEXT = Regex("""[A-Za-z][A-Za-z0-9+.\-]*://[^\s"'<>]+""")

    fun redact(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val match = URL.find(url.trim()) ?: return "<unparsed url>"
        val scheme = match.groupValues[1].lowercase()
        val host = match.groupValues[2]
        val segments = match.groupValues[3].split('/').filter { it.isNotEmpty() }
        val path = when (segments.size) {
            0 -> "/"
            1 -> "/" + shorten(segments[0])
            else -> "/…/" + shorten(segments.last())
        }
        return "$scheme://$host$path"
    }

    /** Scheme and host only, for links made for one viewer: there even the last path segment can be the secret. */
    fun redactToHost(url: String): String {
        val match = URL.find(url.trim()) ?: return "<unparsed url>"
        return "${match.groupValues[1].lowercase()}://${match.groupValues[2]}/…"
    }

    /** Free text of other people's code, which may quote what a server sent: of every URL in it only the host is kept. */
    fun hostsOnly(text: String): String = URL_IN_TEXT.replace(text) { redactToHost(it.value) }

    /** Redacts every URL embedded in free text (exception messages, log lines). */
    fun redactText(text: String): String = URL_IN_TEXT.replace(text) { redact(it.value) }

    private fun shorten(segment: String): String =
        if (segment.length <= MAX_LAST_SEGMENT) segment else segment.take(MAX_LAST_SEGMENT - 1) + "…"
}
