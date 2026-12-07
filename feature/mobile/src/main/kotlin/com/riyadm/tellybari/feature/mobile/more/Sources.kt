package com.riyadm.tellybari.feature.mobile.more

import com.riyadm.tellybari.core.model.PlaylistSource

/** Pure helpers for the channel-list / guide source pages (unit-tested). */
object Sources {
    /**
     * What the viewer typed, made into a web address: surrounding spaces removed and, when no scheme was typed
     * ("iptv.example.com/list.m3u"), `https://` added. Anything with a scheme is left as typed, so other schemes
     * are still refused by the http/https check afterwards.
     */
    fun normalizeUrl(input: String): String {
        val t = input.trim()
        if (t.isEmpty()) return t
        return if (SCHEME.containsMatchIn(t)) t else "https://$t"
    }

    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")

    /** Status shown under a channel list: being loaded, could not be loaded, or how many channels it has. */
    sealed interface Status {
        data object Loading : Status
        data object Failed : Status
        data class Channels(val count: Int) : Status
    }

    /**
     * - Never loaded yet (just added, or an update is running for it): Loading.
     * - The last attempt is newer than the last success: Failed (also when it worked before; its old channels stay).
     * - Otherwise: its channel count.
     */
    fun status(source: PlaylistSource, refreshing: Boolean): Status {
        val success = source.lastSuccessAt
        val attempt = source.lastAttemptAt
        return when {
            source.enabled && success == null && (refreshing || attempt == null) -> Status.Loading
            attempt != null && (success == null || success < attempt) -> Status.Failed
            else -> Status.Channels(source.channelCount)
        }
    }
}
