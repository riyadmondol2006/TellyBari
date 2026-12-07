package com.riyadm.tellybari.core.parsing

/** One stream of an assembled channel. */
data class ParsedStream(
    val url: String,
    val userAgent: String?,
    val referrer: String?,
    val qualityLabel: String?,
    val isGeoBlocked: Boolean,
    val isNot24x7: Boolean,
    /** Position of the source entry in the playlist (0-based). */
    val order: Int,
)

/** A channel built from one or more playlist entries that share an identity (see [ChannelKeys]). */
data class ParsedChannel(
    val key: String,
    /** Raw tvg-id of the first entry, as written (used for EPG matching). */
    val tvgId: String?,
    val name: String,
    val logoUrl: String?,
    val countryCode: String?,
    val categories: List<String>,
    val languages: List<String>,
    /** Best declared quality among the streams. */
    val qualityLabel: String?,
    /** True only when every stream is marked geo-blocked. */
    val isGeoBlocked: Boolean,
    /** True only when every stream is marked "Not 24/7". */
    val isNot24x7: Boolean,
    /** Playlist position of the channel's first entry. */
    val order: Int,
    val streams: List<ParsedStream>,
)

data class AssembledPlaylist(
    val channels: List<ParsedChannel>,
    /** Entries dropped because their URL already appeared earlier in the playlist. */
    val duplicateUrls: Int,
    /** Entries dropped because no usable display name could be determined. */
    val unnamed: Int,
    /** Streams dropped because a channel already had [PlaylistAssembler.MAX_STREAMS_PER_CHANNEL]. */
    val excessStreams: Int,
)

/**
 * Groups parsed entries into channels in playlist order.
 * Entries with the same [ChannelKeys] key become alternative streams of one channel; exact duplicate URLs
 * are dropped. Feed only the entries of one playlist (or of several, in the order they should be numbered).
 */
class PlaylistAssembler {
    private val builders = LinkedHashMap<String, Builder>()
    private val seenUrls = HashSet<String>()
    private var duplicates = 0
    private var unnamed = 0
    private var excess = 0

    fun add(entry: M3uEntry) {
        if (!seenUrls.add(entry.url)) {
            duplicates++
            return
        }
        val clean = ChannelNames.clean(entry.rawName)
        val tvgId = ChannelKeys.cleanTvgId(entry.tvgId)
        val name = clean.name.ifEmpty {
            entry.tvgName?.let { ChannelNames.clean(it).name }?.ifEmpty { null } ?: ""
        }.take(MAX_NAME_LENGTH)
        if (name.isEmpty()) {
            unnamed++
            return
        }
        val country = Countries.fromTvgId(tvgId) ?: Countries.fromAttribute(entry.attributes["tvg-country"])
        val key = ChannelKeys.forChannel(tvgId, name, country)
        val stream = ParsedStream(
            url = entry.url,
            userAgent = entry.userAgent,
            referrer = entry.referrer,
            qualityLabel = clean.qualityLabel,
            isGeoBlocked = clean.isGeoBlocked,
            isNot24x7 = clean.isNot24x7,
            order = entry.index,
        )
        val builder = builders.getOrPut(key) { Builder(key, entry.index) }
        if (builder.streams.size >= MAX_STREAMS_PER_CHANNEL) {
            excess++
            return
        }
        builder.streams += stream
        if (builder.tvgId == null) builder.tvgId = tvgId
        if (builder.name == null || name.length < builder.name!!.length) builder.name = name
        if (builder.logo == null) builder.logo = entry.tvgLogo?.takeIf { UrlRules.isHttpUrl(it) }
        if (builder.country == null) builder.country = country
        for (c in Categories.fromGroupTitle(entry.groupTitle)) {
            if (c !in builder.categories && builder.categories.size < Categories.MAX_CATEGORIES) builder.categories += c
        }
        for (l in Languages.fromAttribute(entry.attributes["tvg-language"])) {
            if (l !in builder.languages && builder.languages.size < Languages.MAX_LANGUAGES) builder.languages += l
        }
    }

    fun build(): AssembledPlaylist {
        val channels = builders.values.map { b ->
            val best = b.streams.mapNotNull { s -> s.qualityLabel?.let { it to (ChannelNames.qualityHeight(it) ?: 0) } }
                .maxByOrNull { it.second }?.first
            ParsedChannel(
                key = b.key,
                tvgId = b.tvgId,
                name = b.name.orEmpty(),
                logoUrl = b.logo,
                countryCode = b.country,
                categories = b.categories.toList(),
                languages = b.languages.toList(),
                qualityLabel = best,
                isGeoBlocked = b.streams.all { it.isGeoBlocked },
                isNot24x7 = b.streams.all { it.isNot24x7 },
                order = b.firstOrder,
                streams = b.streams.toList(),
            )
        }
        return AssembledPlaylist(channels, duplicates, unnamed, excess)
    }

    private class Builder(val key: String, val firstOrder: Int) {
        val streams = ArrayList<ParsedStream>(1)
        var tvgId: String? = null
        var name: String? = null
        var logo: String? = null
        var country: String? = null
        val categories = ArrayList<String>(2)
        val languages = ArrayList<String>(1)
    }

    companion object {
        const val MAX_STREAMS_PER_CHANNEL = 32
        const val MAX_NAME_LENGTH = 200
    }
}
