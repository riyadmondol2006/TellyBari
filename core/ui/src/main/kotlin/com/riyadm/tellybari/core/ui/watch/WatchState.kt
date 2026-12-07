package com.riyadm.tellybari.core.ui.watch

import androidx.annotation.StringRes
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter

/** Where the app should open, derived once from [com.riyadm.tellybari.core.model.StartupBehavior]. */
enum class StartDestination {
    /** Fullscreen live TV (default). */
    PLAYER,
    /** Live TV with the channel list open (TV: sidebar; mobile: Channels tab). */
    CHANNEL_LIST,
    /** Live TV with Favorites open. */
    FAVORITES,
    /** Home screen, no automatic playback. */
    HOME,
}

/** App start-up progress. Everything except [Ready] is shown as a full-screen state by the UI. */
sealed interface StartupState {
    /** Reading the cache. Very short; the system splash covers it. */
    data object Starting : StartupState

    /** First launch: downloading and importing the channel list. */
    data class LoadingChannels(val progress: Float?) : StartupState

    /** First launch: trying candidates until one plays. Cancellable. */
    data class FindingChannel(val attempt: Int, val total: Int) : StartupState

    data object Ready : StartupState

    /** No channels cached and no connection. Retries automatically when the network returns. */
    data object NoInternet : StartupState

    /** No channels cached and the download failed for another reason. */
    data object LoadFailed : StartupState

    /** Candidates exhausted. Offers Retry and Browse channels. */
    data object NoWorkingChannel : StartupState
}

/** The channel information banner shown after a channel change. */
data class ChannelBanner(
    val channel: Channel,
    /** First launch only: also show the "▲▼ change channel …" remote/touch hint. */
    val showHint: Boolean,
    /** Changes every time the banner is (re)shown, so the UI can restart its animation. */
    val token: Long,
)

data class WatchUiState(
    val startup: StartupState = StartupState.Starting,
    /** Null until settings are read. */
    val startDestination: StartDestination? = null,
    /** The tuned channel (updated instantly on zap, before the stream starts). */
    val channel: Channel? = null,
    val banner: ChannelBanner? = null,
    /** Digits typed on a numeric remote, shown large until committed. */
    val numberEntry: String? = null,
    val lineupFilter: ChannelFilter = ChannelFilter.All,
    /** Epoch millis when the sleep timer fires, or null. */
    val sleepTimerEndsAt: Long? = null,
    /** A channel waiting for the parental PIN. */
    val pinRequestFor: Channel? = null,
    /**
     * Simple Mode: epoch millis when a failed channel will automatically move on to the next one (UI shows a
     * countdown; any key cancels it). Null when no automatic skip is pending.
     */
    val autoSkipAt: Long? = null,
    /**
     * Up/Down and the automatic skip go through all channels, not [lineupFilter]: that list has fewer than two
     * channels or none that works right now. UIs should not label the zapping list as [lineupFilter] meanwhile.
     */
    val zapsThroughAllChannels: Boolean = false,
    /** False when Up/Down have no other channel to go to: hints and buttons must then not offer them. */
    val canChangeChannel: Boolean = true,
)

/** One-shot UI events. */
sealed interface WatchEvent {
    data class Message(@StringRes val text: Int, val args: List<Any> = emptyList()) : WatchEvent

    /** Sleep timer fired: playback stopped; the UI should say goodnight and leave. */
    data object SleepTimerEnded : WatchEvent

    /** Show the channel list (e.g. after cancelling the first-channel search). */
    data object OpenChannelList : WatchEvent
}
