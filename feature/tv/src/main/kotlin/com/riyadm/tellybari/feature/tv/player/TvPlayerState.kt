package com.riyadm.tellybari.feature.tv.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import com.riyadm.tellybari.core.playback.PlaybackState

/** Panels that can be open over live video. At most one at a time. */
enum class PlayerOverlay { NONE, CONTROLS, SIDEBAR, QUICK_ACTIONS }

/**
 * How the viewer can undo a favourite they just removed, so the "Removed from Favorites" toast can say it. Set by the
 * control that toggled the favourite, just before the toggle.
 */
enum class FavoriteUndo {
    /** Holding OK again on the same channel (fullscreen, a list row that stays). */
    HOLD_OK,

    /** Pressing OK again on the same button / row (controls, Options, channel info, the star). */
    PRESS_OK,

    /** Another remote button mapped to "Favorite": press it again. */
    SAME_BUTTON,

    /** The row left the list (removed inside Favorites): find it in All channels. */
    FROM_LIST,
}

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

    /** Uptime millis when the controls last hid by themselves (arrows are ignored for a moment after that). */
    var controlsAutoHiddenAt: Long = Long.MIN_VALUE / 2

    /** What the next "Removed from Favorites" toast should say about undoing it. */
    var favoriteUndo: FavoriteUndo = FavoriteUndo.HOLD_OK

    /** Open the sidebar straight into the filter column (e.g. from "Browse channels"). */
    var sidebarStartInFilters by mutableStateOf(false)

    // Focus memory (restored when an overlay is shown again).
    var sidebarFocusedChannelId: Long? = null
    var sidebarLastChannelSeen: Long? = null
    /** The Options row focused while Options is open (restored when a screen opened from it closes); null on a new open. */
    var quickFocusedItem: String? = null
    /** The Options row the viewer last activated with OK this session (merely moving focus is not remembered). */
    var quickActivatedItem: String? = null
    var controlsFocusedButton: String? = null

    var lastBackAt: Long? = null

    fun open(o: PlayerOverlay) {
        // A new open of Options starts from the opening rule, not from wherever focus last wandered.
        if (o == PlayerOverlay.QUICK_ACTIONS && overlay != PlayerOverlay.QUICK_ACTIONS) quickFocusedItem = null
        overlay = o
    }

    /**
     * The Options row to focus: the row focused during this open (returning from Settings or the Guide), else on a new
     * open the first row — or, outside Simple Mode, the row last activated with OK this session ([QuickActionsStart]).
     */
    fun quickActionsInitialRow(simpleMode: Boolean): String? =
        quickFocusedItem ?: QuickActionsStart.row(quickActivatedItem, simpleMode)

    fun closeOverlays() {
        overlay = PlayerOverlay.NONE
    }

    companion object {
        /**
         * Keeps the open overlay and its focus memory across an activity re-creation (e.g. a language change made in
         * Settings opened from Options: Back then returns to Options, on the Settings row).
         */
        val Saver: Saver<TvPlayerState, Any> = listSaver(
            save = { p ->
                listOf(
                    p.overlay.name, p.quickFocusedItem, p.controlsFocusedButton, p.sidebarFocusedChannelId, p.sidebarLastChannelSeen,
                    p.quickActivatedItem,
                )
            },
            restore = { v ->
                TvPlayerState().apply {
                    overlay = runCatching { PlayerOverlay.valueOf(v[0] as String) }.getOrDefault(PlayerOverlay.NONE)
                    quickFocusedItem = v[1] as String?
                    controlsFocusedButton = v[2] as String?
                    sidebarFocusedChannelId = v[3] as Long?
                    sidebarLastChannelSeen = v[4] as Long?
                    quickActivatedItem = v.getOrNull(5) as String?
                }
            },
        )
    }
}

/** Where Options opens (TV review 3, M3). */
object QuickActionsStart {
    /**
     * The row to focus when Options opens: in Simple Mode always the first row (null); otherwise the row the viewer last
     * activated with OK this session, or the first row (null) when none was. Moving focus over a row is not enough, so a
     * glance at "Channel info" never makes the next Options open scrolled to the bottom.
     */
    fun row(lastActivated: String?, simpleMode: Boolean): String? = if (simpleMode) null else lastActivated
}
