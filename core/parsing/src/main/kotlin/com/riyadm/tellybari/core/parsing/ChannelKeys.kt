package com.riyadm.tellybari.core.parsing

import java.util.Locale

/**
 * Stable channel identity. The key is what favorites, history, custom numbers, the number map and backups are
 * keyed by, so it must not change between playlist refreshes.
 *
 * - With a tvg-id: the tvg-id lowercased, with a pure quality feed removed so quality variants share one key:
 *   `ArirangTV.kr@SD` and `ArirangTV.kr@HD` -> `arirangtv.kr`; `AlJazeera.qa@EnglishHD` -> `aljazeera.qa@english`.
 *   Regional/language feeds stay distinct: `BBCNews.uk@Africa` -> `bbcnews.uk@africa`.
 * - Without a tvg-id: `name:` + folded display name + `|` + lowercase country (empty when unknown).
 */
object ChannelKeys {
    const val NAME_PREFIX = "name:"
    const val MAX_TVG_ID_LENGTH = 200

    private val QUALITY_FEEDS = listOf("UHD", "FHD", "SD", "HD", "4K", "8K")

    fun forChannel(tvgId: String?, displayName: String, countryCode: String?): String {
        val canonical = canonicalTvgId(tvgId)
        if (canonical != null) return canonical
        return NAME_PREFIX + SearchText.fold(displayName) + "|" + (countryCode?.lowercase(Locale.ROOT) ?: "")
    }

    /** Valid tvg-id (trimmed) or null when blank / too long / contains control characters. */
    fun cleanTvgId(tvgId: String?): String? {
        val t = tvgId?.trim() ?: return null
        if (t.isEmpty() || t.length > MAX_TVG_ID_LENGTH || t.any { it.isISOControl() }) return null
        return t
    }

    /** Lowercased tvg-id with a quality-only feed suffix removed, or null when there is no usable tvg-id. */
    fun canonicalTvgId(tvgId: String?): String? {
        val t = cleanTvgId(tvgId) ?: return null
        val at = t.indexOf('@')
        if (at < 0) return t.lowercase(Locale.ROOT)
        val base = t.substring(0, at)
        if (base.isEmpty()) return t.lowercase(Locale.ROOT)
        val feed = stripQualitySuffix(t.substring(at + 1))
        return if (feed.isEmpty()) base.lowercase(Locale.ROOT) else (base + "@" + feed).lowercase(Locale.ROOT)
    }

    /** tvg-id without its `@feed` part, lowercased. */
    fun baseTvgId(tvgId: String): String = tvgId.trim().substringBefore('@').lowercase(Locale.ROOT)

    /** The `@feed` part of a tvg-id (as written), or null. */
    fun feedOf(tvgId: String): String? = tvgId.trim().substringAfter('@', "").ifEmpty { null }

    /** True when the feed only names a quality ("SD", "HD", "4K", …). */
    fun isQualityFeed(feed: String?): Boolean = feed != null && stripQualitySuffix(feed).isEmpty()

    /**
     * Removes one trailing uppercase quality marker: "HD" -> "", "EnglishHD" -> "English", "East" -> "East".
     * Only an uppercase marker after a non-uppercase character (or the whole feed) counts, so feeds such as
     * "KSAZTV" are left alone.
     */
    private fun stripQualitySuffix(feed: String): String {
        for (q in QUALITY_FEEDS) {
            if (feed.equals(q, ignoreCase = true)) return ""
            if (feed.length > q.length && feed.endsWith(q)) {
                val before = feed[feed.length - q.length - 1]
                if (!before.isUpperCase()) return feed.substring(0, feed.length - q.length)
            }
        }
        return feed
    }
}
