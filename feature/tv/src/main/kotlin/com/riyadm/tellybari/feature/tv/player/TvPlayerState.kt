package com.riyadm.tellybari.feature.tv.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.riyadm.tellybari.core.playback.PlaybackState

/** Panels that can be open over live video. At most one at a time. */
enum class PlayerOverlay { NONE, CONTROLS, SIDEBAR, QUICK_ACTIONS }

/** Modal dialogs on the player. */
sealed interface PlayerDialog {
    data class ChannelInfo(val channelId: Long) : PlayerDialog
    data object ExitConfirm : PlayerDialog
}

/**
 * UI-only state of the player screen. Lives above the screen switch in [com.riyadm.tellybari.feature.tv.TvApp], so
 * an overlay that opened Settings or the Guide is still there — with focus on the item that opened it — when the
 * viewer comes back.
 */
@Stable
class TvPlayerState {
    var overlay by mutableStateOf(PlayerOverlay.NONE)
    var dialog by mutableStateOf<PlayerDialog?>(null)

    /** The failure the viewer dismissed with Back (identity, so a new failure shows again). */
    var dismissedFailure by mutableStateOf<PlaybackState.Failed?>(null)

    /** The viewer chose "Browse channels" on a start-up problem screen: show the list instead of that screen. */
    var browsingFromStartup by mutableStateOf(false)

    /** Changes on every key press inside the controls, restarting their auto-hide timer. */
    var controlsActivity by mutableLongStateOf(0L)

    /** Open the sidebar straight into the filter column (e.g. from "Browse channels"). */
    var sidebarStartInFilters by mutableStateOf(false)

    // Focus memory (restored when an overlay is shown again).
    var sidebarFocusedChannelId: Long? = null
    var sidebarLastChannelSeen: Long? = null
    var quickFocusedItem: String? = null
    var controlsFocusedButton: String? = null

    var lastBackAt: Long? = null

    fun open(o: PlayerOverlay) {
        overlay = o
    }

    fun closeOverlays() {
        overlay = PlayerOverlay.NONE
    }
}
