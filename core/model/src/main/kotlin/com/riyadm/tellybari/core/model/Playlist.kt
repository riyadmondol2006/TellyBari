package com.riyadm.tellybari.core.model

/** How a channel source is read. */
enum class SourceType {
    /** A playlist link (.m3u / .m3u8). */
    M3U,

    /** An account on a server with the Xtream Codes API: server address, user name and password. */
    XTREAM,

    /** A Stalker (Ministra) portal: portal address and the device's MAC address as registered with the provider. */
    STALKER,
}

/** A configured channel source. The built-in IPTV-org playlist always exists with [DEFAULT_ID]. */
data class PlaylistSource(
    val id: Long,
    val name: String,
    /** M3U: the playlist link. Accounts: the server or portal address, never with the login in it. */
    val url: String,
    val enabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val lastSuccessAt: Long? = null,
    val lastAttemptAt: Long? = null,
    val channelCount: Int = 0,
    val type: SourceType = SourceType.M3U,
    /** What tells two accounts on one server apart: the user name (Xtream) or MAC address (Stalker). Never a password. */
    val accountLabel: String? = null,
    /** Why the last refresh of this source failed; null when it worked or never ran. */
    val lastError: RefreshFailure? = null,
) {
    companion object {
        const val DEFAULT_ID = 1L
        const val DEFAULT_URL = "https://iptv-org.github.io/iptv/index.m3u"
        const val DEFAULT_NAME = "IPTV-org"
    }
}

/** A configured XMLTV guide source. Sources declared by the playlist header (x-tvg-url) are added automatically. */
data class EpgSource(
    val id: Long,
    /** As typed for guides the user added; without login, query and fragment for those of playlists and accounts. */
    val url: String,
    val enabled: Boolean = true,
    /** True when it came from a playlist header rather than the user. */
    val fromPlaylist: Boolean = false,
    val lastSuccessAt: Long? = null,
)

enum class RefreshFailure {
    NO_NETWORK,
    /** Non-2xx/304 HTTP status. */
    HTTP_ERROR,
    /** Body exceeded the safety limit. */
    TOO_LARGE,
    /** Download parsed to zero (or implausibly few) entries; the previous data was kept. */
    INVALID_CONTENT,
    IO_ERROR,
    /** The account's server refused the login. */
    LOGIN_REJECTED,
    /** The login is right, but the provider says the account has expired or is switched off. */
    ACCOUNT_EXPIRED,
}

sealed interface RefreshResult {
    /** New data stored. */
    data class Updated(val itemCount: Int) : RefreshResult

    /** Server said 304 / content hash unchanged. Cached data is current. */
    data object NotModified : RefreshResult

    /** Nothing changed locally; the previous good data is still in use. */
    data class Failed(val reason: RefreshFailure, val detail: String? = null) : RefreshResult
}

/** Observable status of a background refresh, for unobtrusive UI indicators and the diagnostics screen. */
sealed interface RefreshState {
    data object Idle : RefreshState

    /** [progress] 0..1 when known, null when indeterminate. */
    data class Running(val progress: Float? = null) : RefreshState

    data class Done(val result: RefreshResult, val atMillis: Long) : RefreshState
}
