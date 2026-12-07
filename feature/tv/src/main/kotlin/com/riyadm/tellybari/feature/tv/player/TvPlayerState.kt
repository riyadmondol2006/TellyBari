package com.riyadm.tellybari.feature.tv.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.feature.tv.sidebar.SidebarSearchOrigin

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

    /** Search was opened from the channel list: when it closes with Back, the list focuses the control that opened it. */
    var sidebarReturnFromSearch: SidebarSearchOrigin? = null

    /**
     * The list the open channel list shows, when the viewer picked one in its Lists column (kept while Search opened from
     * the list is on top). Null on a new open: the list then shows the Up/Down list. Looking at a list never changes
     * Up/Down; OK on one of its channels does (TV review 5 E).
     */
    var sidebarBrowseFilter: ChannelFilter? = null

    // Focus memory (restored when an overlay is shown again).
    var sidebarFocusedChannelId: Long? = null
    var sidebarLastChannelSeen: Long? = null
    /** The Options row focused while Options is open (restored when a screen opened from it closes); null on a new open. */
    var quickFocusedItem: String? = null
    /** The controls' button focused while the bar is open (restored when a dialog or the Guide opened from it closes). */
    var controlsFocusedButton: String? = null
    /** The controls' button the viewer last activated with OK this session (merely moving focus is not remembered). */
    var controlsActivatedButton: String? = null

    var lastBackAt: Long? = null

    fun open(o: PlayerOverlay) {
        // A new open starts from the opening rule, not from wherever focus last wandered.
        if (o == PlayerOverlay.QUICK_ACTIONS && overlay != PlayerOverlay.QUICK_ACTIONS) quickFocusedItem = null
        if (o == PlayerOverlay.CONTROLS && overlay != PlayerOverlay.CONTROLS) controlsFocusedButton = null
        if (o == PlayerOverlay.SIDEBAR && overlay != PlayerOverlay.SIDEBAR) sidebarBrowseFilter = null
        overlay = o
    }

    /**
     * The Options row to focus: the row focused during this open (returning from Settings or the Guide), else the first
     * row ([QuickActionsStart]).
     */
    fun quickActionsInitialRow(): String? = quickFocusedItem ?: QuickActionsStart.row()

    /**
     * The controls' button to focus: the button focused during this open (returning from Channel info or the Guide),
     * else on a new open the rule of [ControlsStart].
     */
    fun controlsInitialButton(simpleMode: Boolean): String =
        controlsFocusedButton ?: ControlsStart.button(controlsActivatedButton, simpleMode)

    fun closeOverlays() {
        overlay = PlayerOverlay.NONE
        sidebarReturnFromSearch = null
        sidebarBrowseFilter = null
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
                    p.controlsActivatedButton,
                )
            },
            restore = { v ->
                TvPlayerState().apply {
                    overlay = runCatching { PlayerOverlay.valueOf(v[0] as String) }.getOrDefault(PlayerOverlay.NONE)
                    quickFocusedItem = v[1] as String?
                    controlsFocusedButton = v[2] as String?
                    sidebarFocusedChannelId = v[3] as Long?
                    sidebarLastChannelSeen = v[4] as Long?
                    controlsActivatedButton = v.getOrNull(5) as String?
                }
            },
        )
    }
}

/** Where Options opens (TV review 3, M3; TV review 4, L6). */
object QuickActionsStart {
    /**
     * The row to focus when Options opens: always the first row (null), in every mode. Remembering a row — even one
     * activated with OK — made Options open somewhere unexpected (TV review 4, L6). The first row is Program guide, which
     * changes nothing when pressed by accident (TV review 5 F: it was the favourite toggle); Simple Mode is second.
     */
    fun row(): String? = null
}

/** Where the playback controls open (TV review 4, M1). */
object ControlsStart {
    /**
     * The button to focus when the controls open. In Simple Mode always Play/Pause (Try again while the channel does not
     * play). Otherwise the button the viewer last activated with OK this session — never one merely moved over — except
     * Favorite: it toggles, so opening on it would let a second OK silently undo the viewer's last change.
     */
    fun button(lastActivated: String?, simpleMode: Boolean): String = when {
        simpleMode -> KEY_PLAY
        lastActivated == null || lastActivated == KEY_FAVORITE -> KEY_PLAY
        else -> lastActivated
    }
}
