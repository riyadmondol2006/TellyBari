package com.riyadm.tellybari.core.data.channels

import com.riyadm.tellybari.core.data.db.ChannelEntity
import com.riyadm.tellybari.core.data.db.StreamEntity
import com.riyadm.tellybari.core.parsing.ChannelNames

/**
 * The very first automatic channel. See docs/data-layer.md for how the curated list was verified.
 *
 * Curated keys are IPTV-org tvg-ids (as channel keys, i.e. lowercased, quality feed removed) of widely available
 * international channels whose listed stream decoded 4 s of video from our test machine on 2026-12-07.
 * Order = preference. Keys that are absent from a future playlist are simply skipped.
 */
object FirstLaunch {
    val CURATED_KEYS: List<String> = listOf(
        "aljazeera.qa@english", // Al Jazeera English — official CDN
        "nbcnewsnow.us", // NBC News NOW
        "cbsnews247.us", // CBS News 24/7
        "abcnewslive.us", // ABC News Live
        "euronewsenglish.fr", // Euronews English
        "africanewsenglish.fr", // Africanews English — official CDN
        "trtworld.tr", // TRT World
        "nhkworldjapan.jp", // NHK World-Japan
        "cgtn.cn", // CGTN
        "arirangtv.kr", // Arirang TV
        "i24newsenglishworld.il", // i24NEWS English
        "livenowfromfox.us", // LiveNOW from FOX
        "redbulltv.at", // Red Bull TV — official CDN
    )

    /** Categories considered for device/preferred-country candidates. */
    val COUNTRY_CATEGORIES = listOf("news", "general")

    private const val CURATED_BASE = 100
    private const val CURATED_STEP = 2
    private const val COUNTRY_MATCH = 70
    private const val HTTPS = 15
    private const val GOOD_QUALITY = 15
    private const val LOW_QUALITY = -20
    private const val GEO_BLOCKED = -60
    private const val NOT_24_7 = -60
    private const val RECENT_SUCCESS = 200
    private const val RECENT_FAILURE = -30

    /**
     * Score for ranking (higher = better); null when the channel must not be auto-played
     * (hidden, blocked, not in the playlist, temporarily unavailable, or no streams).
     */
    fun score(channel: ChannelEntity, streams: List<StreamEntity>, preferredCountry: String?, now: Long): Int? {
        if (channel.hidden || channel.blocked || !channel.inPlaylist) return null
        if (channel.unavailableUntil != null && channel.unavailableUntil > now) return null
        val listed = streams.filter { it.inPlaylist }
        if (listed.isEmpty()) return null
        var score = 0
        val curated = CURATED_KEYS.indexOf(channel.key)
        if (curated >= 0) score += CURATED_BASE - curated * CURATED_STEP
        if (preferredCountry != null && channel.countryCode == preferredCountry) score += COUNTRY_MATCH
        if (listed.any { it.url.startsWith("https://", ignoreCase = true) }) score += HTTPS
        val height = ChannelNames.qualityHeight(channel.qualityLabel)
        if (height != null) score += if (height >= 720) GOOD_QUALITY else LOW_QUALITY
        if (channel.geoBlocked) score += GEO_BLOCKED
        if (channel.not24x7) score += NOT_24_7
        if (listed.any { it.lastSuccessAt != null && now - it.lastSuccessAt < StreamHealthPolicy.RECENT_SUCCESS_MILLIS }) {
            score += RECENT_SUCCESS
        }
        if (listed.any { StreamHealthPolicy.failingUntil(it, now) != null }) score += RECENT_FAILURE
        return score
    }
}
