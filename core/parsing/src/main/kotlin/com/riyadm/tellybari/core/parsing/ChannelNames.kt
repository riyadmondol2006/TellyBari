package com.riyadm.tellybari.core.parsing

/** Result of [ChannelNames.clean]. Only information actually present in the name is reported. */
data class CleanName(
    val name: String,
    /** e.g. "1080p", "576i", "4K"; null when the name does not declare a quality. */
    val qualityLabel: String?,
    val isGeoBlocked: Boolean,
    val isNot24x7: Boolean,
)

/**
 * Removes IPTV-org's technical suffixes from channel names:
 * `Arirang TV (1080p) [Not 24/7]` -> name "Arirang TV", quality "1080p", not24x7 = true.
 * Other parenthesised text such as "(United States)" is part of the name and is kept.
 */
object ChannelNames {
    private val QUALITY = Regex("""\(\s*(\d{3,4})\s*([pPiI])\s*\)|\(\s*([48])[kK]\s*\)""")
    private val BRACKET = Regex("""\[([^\[\]]{1,64})]""")
    private val SPACES = Regex("""\s+""")

    fun clean(raw: String): CleanName {
        var text = raw
        var quality: String? = null
        var geo = false
        var not24 = false

        text = QUALITY.replace(text) { m ->
            if (quality == null) {
                quality = if (m.groupValues[1].isNotEmpty()) {
                    m.groupValues[1] + m.groupValues[2].lowercase()
                } else {
                    m.groupValues[3] + "K"
                }
            }
            " "
        }
        text = BRACKET.replace(text) { m ->
            val parts = m.groupValues[1].split(';').map { it.trim().lowercase() }
            val flags = parts.map { flagOf(it) }
            if (flags.all { it != null }) {
                flags.forEach {
                    when (it) {
                        Flag.GEO -> geo = true
                        Flag.NOT_24_7 -> not24 = true
                        null -> Unit
                    }
                }
                " "
            } else {
                m.value
            }
        }
        val name = SPACES.replace(text, " ").trim()
        return CleanName(name = name, qualityLabel = quality, isGeoBlocked = geo, isNot24x7 = not24)
    }

    /** Vertical resolution of a quality label ("720p" -> 720, "4K" -> 2160), null when unknown. */
    fun qualityHeight(label: String?): Int? {
        if (label == null) return null
        return when (label.uppercase()) {
            "4K" -> 2160
            "8K" -> 4320
            else -> label.dropLast(1).toIntOrNull()
        }
    }

    private enum class Flag { GEO, NOT_24_7 }

    private fun flagOf(token: String): Flag? = when (token.replace(" ", "")) {
        "geo-blocked", "geoblocked" -> Flag.GEO
        "not24/7", "not24x7" -> Flag.NOT_24_7
        else -> null
    }
}
