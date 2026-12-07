package com.riyadm.tellybari.core.playback

import androidx.media3.common.MimeTypes

/** How a stream URL is opened. */
internal enum class ContentKind(val mimeType: String?) {
    HLS(MimeTypes.APPLICATION_M3U8),
    DASH(MimeTypes.APPLICATION_MPD),

    /** Single-file / continuous container (MPEG-TS, MP4, MKV, FLV, MP3, AAC …); the extractor is sniffed. */
    PROGRESSIVE(null),

    /**
     * Nothing in the URL tells us. Opened as [PROGRESSIVE] (container sniffing); if no extractor recognises the
     * bytes (UnrecognizedInputFormatException) the same URL is retried once as [HLS].
     */
    UNKNOWN(null),
}

/** Pure URL inspection. No network access. */
internal object StreamTypes {
    private val PROGRESSIVE_EXTENSIONS = setOf(
        "ts", "mts", "m2ts", "mp4", "m4v", "m4a", "mkv", "webm", "mp3", "aac", "flv", "ogg", "oga", "opus", "mov",
    )
    private val HLS_HINTS = setOf("m3u8", "hls", "m3u8-aapl", "m3u8-aapl-v3")
    private val DASH_HINTS = setOf("mpd", "dash", "mpd-time-csf")
    private val PROGRESSIVE_HINTS = setOf("ts", "mpegts")

    /** Only these schemes are ever handed to the player (playlists are untrusted input). */
    fun isAllowedScheme(url: String): Boolean {
        val scheme = url.trim().substringBefore("://", missingDelimiterValue = "").lowercase()
        return scheme == "http" || scheme == "https"
    }

    fun infer(url: String): ContentKind {
        val trimmed = url.trim()
        val withoutFragment = trimmed.substringBefore('#')
        val path = withoutFragment.substringBefore('?').substringAfter("://").substringAfter('/', "").lowercase()
        val query = withoutFragment.substringAfter('?', "").lowercase()

        // Azure / Smooth-style "…/Manifest(format=m3u8-aapl)" puts the hint in the path.
        Regex("""format=([a-z0-9\-]+)""").find(path)?.groupValues?.get(1)?.let { hint ->
            kindForHint(hint)?.let { return it }
        }

        val lastSegment = path.substringAfterLast('/')
        val extension = lastSegment.substringAfterLast('.', "")
        when {
            extension == "m3u8" || extension == "m3u" -> return ContentKind.HLS
            extension == "mpd" -> return ContentKind.DASH
            extension in PROGRESSIVE_EXTENSIONS -> return ContentKind.PROGRESSIVE
        }

        // Query hints used by common IPTV panels: ?output=m3u8, ?type=m3u8, ?format=ts, ?ext=mpd
        if (query.isNotEmpty()) {
            for (param in query.split('&')) {
                val key = param.substringBefore('=')
                val value = param.substringAfter('=', "")
                if (key in setOf("output", "type", "format", "ext", "extension")) {
                    kindForHint(value)?.let { return it }
                }
            }
        }
        return ContentKind.UNKNOWN
    }

    private fun kindForHint(hint: String): ContentKind? = when (hint) {
        in HLS_HINTS -> ContentKind.HLS
        in DASH_HINTS -> ContentKind.DASH
        in PROGRESSIVE_HINTS -> ContentKind.PROGRESSIVE
        else -> null
    }
}
