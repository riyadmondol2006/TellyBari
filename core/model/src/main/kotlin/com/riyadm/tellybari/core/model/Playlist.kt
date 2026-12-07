package com.riyadm.tellybari.core.model

/** A configured M3U playlist. The built-in IPTV-org playlist always exists with [DEFAULT_ID]. */
data class PlaylistSource(
    val id: Long,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val lastSuccessAt: Long? = null,
    val lastAttemptAt: Long? = null,
    val channelCount: Int = 0,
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
