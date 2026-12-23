package com.riyadm.tellybari.core.model

/**
 * A watchable channel as presented to the UI. Immutable snapshot assembled by the data layer.
 *
 * Metadata fields are only ever filled from real playlist/API data. Anything unknown stays null/empty —
 * never guessed or fabricated.
 */
data class Channel(
    /** Database row id. Stable across playlist refreshes because rows are upserted by [key]. */
    val id: Long,
    /** Stable identity key (see `ChannelKeys` in :core:parsing). Survives refreshes and backups. */
    val key: String,
    /** Effective channel number: the user's custom number if set, otherwise the stable auto-assigned number. */
    val number: Int,
    /** Display name with technical suffixes such as "(720p)" or "[Geo-blocked]" removed. */
    val name: String,
    val logoUrl: String? = null,
    /** Raw tvg-id from the playlist, e.g. "BBCNews.uk@SD". Used for EPG matching. */
    val tvgId: String? = null,
    /** ISO 3166-1 alpha-2, uppercase (e.g. "BD"). Null when the playlist does not say. */
    val countryCode: String? = null,
    /** Category ids, lowercase (e.g. "news", "kids"). Empty when the playlist says "Undefined". */
    val categories: List<String> = emptyList(),
    /** ISO 639-3 language codes, lowercase (e.g. "ben", "eng"). Empty when unknown. */
    val languages: List<String> = emptyList(),
    /** Declared quality such as "1080p" / "720p", null when not declared. */
    val qualityLabel: String? = null,
    /** Playlist marked this stream as geo-blocked ("[Geo-blocked]"). Informational only. */
    val isGeoBlocked: Boolean = false,
    /** Playlist marked this stream as not broadcasting around the clock ("[Not 24/7]"). */
    val isNot24x7: Boolean = false,
    /** Member of at least one favorite group. */
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    val isBlocked: Boolean = false,
    /** False when the channel vanished from the latest playlist download but is kept (e.g. it is a favorite). */
    val isInPlaylist: Boolean = true,
    /** Number of known stream URLs (alternatives) for this channel. */
    val streamCount: Int = 1,
    /** True when every stream recently failed (temporary; see [StreamSource.consecutiveFailures]). */
    val isTemporarilyUnavailable: Boolean = false,
    val sourceId: Long = PlaylistSource.DEFAULT_ID,
)

/** One concrete stream URL for a channel. A channel may have several (alternatives / mirrors). */
data class StreamSource(
    val id: Long,
    val channelId: Long,
    val url: String,
    /** Per-stream HTTP User-Agent declared by the playlist (http-user-agent / EXTVLCOPT). */
    val userAgent: String? = null,
    /** Per-stream HTTP Referer declared by the playlist (http-referrer / EXTVLCOPT). */
    val referrer: String? = null,
    val qualityLabel: String? = null,
    /** Last time this stream actually rendered media (not merely answered HTTP). Epoch millis. */
    val lastSuccessAt: Long? = null,
    val lastFailureAt: Long? = null,
    val lastFailureKind: FailureKind? = null,
    val consecutiveFailures: Int = 0,
    /** The [PlaylistSource] that lists this stream. */
    val sourceId: Long = PlaylistSource.DEFAULT_ID,
    /** Belongs to an account of the viewer: its address may contain the login. */
    val fromAccount: Boolean = false,
    /** The login of its account when that was typed for an https address: no unencrypted request may contain it. */
    val encryptedOnly: EncryptedOnly? = null,
)

/** Parts of a login: user name, password, MAC address. `toString` and with it every log shows none of them. */
class EncryptedOnly(val parts: Set<String>) {
    override fun equals(other: Any?): Boolean = other is EncryptedOnly && other.parts == parts

    override fun hashCode(): Int = parts.hashCode()

    override fun toString(): String = "***"
}

/** What the channel list / zapping lineup is currently restricted to. */
sealed interface ChannelFilter {
    data object All : ChannelFilter
    data class Favorites(val groupId: Long = FavoriteGroup.DEFAULT_ID) : ChannelFilter
    data object Recent : ChannelFilter
    data class Category(val id: String) : ChannelFilter
    data class Country(val code: String) : ChannelFilter
    data class Language(val code: String) : ChannelFilter
}

enum class SortMode {
    /** By effective channel number (default; matches a traditional TV). */
    NUMBER,
    /** Alphabetical by name (locale-aware). */
    NAME,
    /** Original playlist order. */
    PLAYLIST,
}

/** A filter value with the number of visible channels it contains, e.g. Country("BD") -> 42. */
data class Facet(val id: String, val count: Int)

data class FavoriteGroup(
    val id: Long,
    val name: String,
    val position: Int,
    val channelCount: Int = 0,
) {
    companion object {
        /** The built-in "Favorites" group. Always exists; cannot be deleted. */
        const val DEFAULT_ID = 1L
    }
}

/** Well-known category ids used by the IPTV-org playlist. Other ids may appear and are shown as-is. */
object KnownCategories {
    const val GENERAL = "general"
    const val NEWS = "news"
    const val SPORTS = "sports"
    const val MOVIES = "movies"
    const val ENTERTAINMENT = "entertainment"
    const val MUSIC = "music"
    const val KIDS = "kids"
    const val DOCUMENTARY = "documentary"
    const val EDUCATION = "education"
    const val RELIGIOUS = "religious"
    const val SERIES = "series"
    const val LIFESTYLE = "lifestyle"
    const val BUSINESS = "business"
    const val SHOP = "shop"
    const val LEGISLATIVE = "legislative"
    const val WEATHER = "weather"

    /** Display order for the browse screens. Superseded by [displayOrder] (no longer used by the app). */
    val featured = listOf(GENERAL, NEWS, SPORTS, MOVIES, ENTERTAINMENT, MUSIC, KIDS, DOCUMENTARY, EDUCATION, RELIGIOUS)

    /**
     * TellyBari's 16 curated categories (DECISIONS D42) in the order lists show them, "General" last. The built-in
     * IPTV-org channels carry only these ids; user-added playlists may carry any id after them.
     */
    val displayOrder = listOf(
        NEWS, SPORTS, MOVIES, SERIES, ENTERTAINMENT, KIDS, MUSIC, DOCUMENTARY, LIFESTYLE, EDUCATION, RELIGIOUS, BUSINESS,
        SHOP, LEGISLATIVE, WEATHER, GENERAL,
    )
}
