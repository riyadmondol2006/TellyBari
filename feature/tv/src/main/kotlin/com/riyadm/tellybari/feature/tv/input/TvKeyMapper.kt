package com.riyadm.tellybari.feature.tv.input

import android.view.KeyEvent
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.BackBehavior
import com.riyadm.tellybari.core.model.RemoteAction
import com.riyadm.tellybari.core.model.asksBeforeExit

/*
 * Remote-control mapping for the player screen, kept free of Compose so it can be unit-tested on the JVM.
 *
 * Rules (see docs/tv-ui.md):
 * - Zapping happens on KEY_DOWN, including auto-repeat, so holding Up scrolls channels (the ViewModel debounces
 *   stream starts). In Simple Mode a channel key zaps once per physical press (auto-repeat is ignored), so a key held
 *   down by a trembling hand cannot run through the channels.
 * - A failed channel ([PlayerLayer.ERROR]) uses the fullscreen model: one set of keys everywhere, with OK = Try again.
 * - OK is decided on KEY_UP (click) or on the first auto-repeat (long press). A long press never also clicks, and
 *   a KEY_UP whose KEY_DOWN this mapper did not see is ignored.
 * - Keys that open an overlay act once per physical press (repeat 0 only); see [KeyGate] for swallowing the rest
 *   of that press after the overlay has taken focus.
 * - HOME, POWER, VOLUME, MUTE, BACK and anything unknown are never handled here.
 * - Just after the playback controls hid by themselves, D-pad presses are ignored for a moment ([TvKeyMapper.map]'s
 *   `guardDirections`): a press meant for the bar must not change the channel or open a panel.
 */

/** Who owns the remote on the player screen right now. */
enum class PlayerLayer {
    /** Nothing open: the remote zaps. */
    FULLSCREEN,

    /** Digits typed on the remote are showing; OK commits. */
    NUMBER_ENTRY,

    /** Playback controls (OK). */
    CONTROLS,

    /** Channel sidebar. */
    SIDEBAR,

    /** Quick actions panel. */
    QUICK_ACTIONS,

    /**
     * "This channel is not working" panel. Not focusable: the remote works exactly as in fullscreen (Up/Down change
     * channel, Left/Right/Menu their configured actions, digits), except that an OK click means Try again.
     */
    ERROR,

    /**
     * The failed channel's panel was put away with Back: a small "Channel not available" strip remains. Keys work as on
     * [ERROR] (OK = Try again), but Back follows the fullscreen exit rules.
     */
    ERROR_STRIP,

    /** A full-screen panel with its own buttons ("Choose a channel to start watching"): the D-pad moves between them. */
    PANEL,

    /** A modal dialog (channel info, PIN, exit confirmation…). */
    DIALOG,

    /** A full-screen start-up state (loading, finding a channel, no internet…). */
    STARTUP,
}

enum class KeyPhase { DOWN, UP }

/** The parts of a key event the mapper needs. */
data class RemoteKey(val code: Int, val phase: KeyPhase, val repeatCount: Int = 0) {
    val isFirstDown: Boolean get() = phase == KeyPhase.DOWN && repeatCount == 0
}

sealed interface TvKeyAction {
    /** Not ours: let focus navigation / the system handle it (volume, home, …). */
    data object NotHandled : TvKeyAction

    /** Swallow the event and do nothing. */
    data object Consumed : TvKeyAction

    data object NextChannel : TvKeyAction
    data object PreviousChannel : TvKeyAction

    /** A user-configurable action (Left / Right / Menu / long-press OK / OK click). */
    data class Remote(val action: RemoteAction) : TvKeyAction

    data object CommitNumber : TvKeyAction

    /** OK on a failed channel. */
    data object Retry : TvKeyAction
    data class Digit(val value: Int) : TvKeyAction
    data object TogglePause : TvKeyAction
    data object Play : TvKeyAction
    data object Pause : TvKeyAction
    data object ShowInfo : TvKeyAction
    data object OpenGuide : TvKeyAction
    data object OpenSearch : TvKeyAction
    data object LastChannel : TvKeyAction

    /** Menu pressed again while an overlay is open: close it. */
    data object CloseOverlay : TvKeyAction
}

object TvKeys {
    val OK: Set<Int> = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
    val CHANNEL_UP: Set<Int> = setOf(KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP)
    val CHANNEL_DOWN: Set<Int> = setOf(KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN)
    val DPAD: Set<Int> = setOf(
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
    )

    /** Keys TellyBari must never intercept. */
    val SYSTEM: Set<Int> = setOf(
        KeyEvent.KEYCODE_HOME,
        KeyEvent.KEYCODE_POWER,
        KeyEvent.KEYCODE_TV_POWER,
        KeyEvent.KEYCODE_SLEEP,
        KeyEvent.KEYCODE_WAKEUP,
        KeyEvent.KEYCODE_VOLUME_UP,
        KeyEvent.KEYCODE_VOLUME_DOWN,
        KeyEvent.KEYCODE_VOLUME_MUTE,
        KeyEvent.KEYCODE_MUTE,
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_ESCAPE,
        KeyEvent.KEYCODE_SETTINGS,
        KeyEvent.KEYCODE_TV_INPUT,
        KeyEvent.KEYCODE_ASSIST,
        KeyEvent.KEYCODE_VOICE_ASSIST,
        KeyEvent.KEYCODE_APP_SWITCH,
    )

    /** 0..9 for the number row and the numeric keypad, null for anything else. */
    fun digitOf(code: Int): Int? = when (code) {
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> code - KeyEvent.KEYCODE_0
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> code - KeyEvent.KEYCODE_NUMPAD_0
        else -> null
    }
}

/**
 * Maps remote keys to player actions. Holds the little state needed to tell an OK click from an OK long press,
 * so keep one instance per player screen.
 */
class TvKeyMapper {
    private var okDownSeen = false
    private var okLongPressFired = false

    /** True between an OK KEY_DOWN this mapper saw and the matching KEY_UP. */
    val okPending: Boolean get() = okDownSeen

    /** Forget a half-finished OK press (e.g. the player lost focus between KEY_DOWN and KEY_UP). */
    fun reset() {
        okDownSeen = false
        okLongPressFired = false
    }

    /**
     * [guardDirections]: the controls have just hidden by themselves; D-pad arrows on the live picture do nothing until
     * the guard ends (see [com.riyadm.tellybari.core.designsystem.theme.TellyTimeouts.afterAutoHideKeyGuardMs]).
     */
    fun map(key: RemoteKey, layer: PlayerLayer, settings: AppSettings, guardDirections: Boolean = false): TvKeyAction {
        val code = key.code
        if (code in TvKeys.SYSTEM) return TvKeyAction.NotHandled
        return when (layer) {
            PlayerLayer.FULLSCREEN, PlayerLayer.NUMBER_ENTRY, PlayerLayer.ERROR, PlayerLayer.ERROR_STRIP ->
                if (guardDirections && code in TvKeys.DPAD) TvKeyAction.Consumed else mapFullscreen(key, layer, settings)
            PlayerLayer.STARTUP, PlayerLayer.DIALOG -> if (code in TvKeys.DPAD || code in TvKeys.OK) {
                TvKeyAction.NotHandled
            } else {
                // Channel, digit and media keys do nothing behind a modal state; never let them reach the player.
                if (isKnownPlayerKey(code)) TvKeyAction.Consumed else TvKeyAction.NotHandled
            }
            else -> mapOverlay(key, layer, settings)
        }
    }

    private fun mapFullscreen(key: RemoteKey, layer: PlayerLayer, s: AppSettings): TvKeyAction {
        val code = key.code
        val down = key.phase == KeyPhase.DOWN
        // OK: click on KEY_UP, long press on the first auto-repeat. One physical press = one action.
        if (code in TvKeys.OK) {
            return when {
                key.isFirstDown -> {
                    okDownSeen = true
                    okLongPressFired = false
                    TvKeyAction.Consumed
                }
                down -> if (okDownSeen && !okLongPressFired) {
                    okLongPressFired = true
                    if (layer == PlayerLayer.NUMBER_ENTRY) TvKeyAction.CommitNumber else remote(s.longPressOkAction)
                } else {
                    TvKeyAction.Consumed
                }
                else -> {
                    val click = okDownSeen && !okLongPressFired
                    reset()
                    when {
                        !click -> TvKeyAction.Consumed // stray KEY_UP, or the end of a long press
                        layer == PlayerLayer.NUMBER_ENTRY -> TvKeyAction.CommitNumber
                        layer == PlayerLayer.ERROR || layer == PlayerLayer.ERROR_STRIP -> TvKeyAction.Retry
                        else -> TvKeyAction.Remote(RemoteAction.TOGGLE_CONTROLS)
                    }
                }
            }
        }
        // Zapping: every KEY_DOWN including auto-repeat (first press only in Simple Mode).
        val zap = zapDirection(code, s)
        if (zap != 0) return zapAction(key, zap, s)
        val digit = TvKeys.digitOf(code)
        if (digit != null) {
            if (!s.numericEntryEnabled) return TvKeyAction.NotHandled
            return if (key.isFirstDown) TvKeyAction.Digit(digit) else TvKeyAction.Consumed
        }
        val once: TvKeyAction? = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> remote(s.dpadLeftAction)
            KeyEvent.KEYCODE_DPAD_RIGHT -> remote(s.dpadRightAction)
            KeyEvent.KEYCODE_MENU -> remote(s.menuAction)
            else -> commonOnce(code)
        }
        return when {
            once == null -> TvKeyAction.NotHandled
            key.isFirstDown -> once
            else -> TvKeyAction.Consumed
        }
    }

    private fun mapOverlay(key: RemoteKey, layer: PlayerLayer, s: AppSettings): TvKeyAction {
        val code = key.code
        // On the "nothing playing" panel Up/Down still change channel: it is the first thing a viewer tries and the
        // panel's buttons sit side by side (Left/Right move between them).
        if (layer == PlayerLayer.PANEL && (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN)) {
            return zapAction(key, zapDirection(code, s), s)
        }
        // D-pad and OK belong to the overlay: they reach the player only on their way to Compose's own focus
        // navigation (which runs after key handlers), so they must not be consumed here — and they never zap.
        // Overlays keep focus inside themselves (focus groups that refuse to exit), so nothing escapes.
        if (code in TvKeys.DPAD || code in TvKeys.OK) return TvKeyAction.NotHandled
        if (code in TvKeys.CHANNEL_UP || code in TvKeys.CHANNEL_DOWN) {
            if (layer == PlayerLayer.SIDEBAR) return TvKeyAction.NotHandled // the list pages with them
            return zapAction(key, zapDirection(code, s), s)
        }
        val digit = TvKeys.digitOf(code)
        if (digit != null) {
            val accepts = s.numericEntryEnabled && (layer == PlayerLayer.CONTROLS || layer == PlayerLayer.PANEL)
            if (!accepts) return TvKeyAction.Consumed
            return if (key.isFirstDown) TvKeyAction.Digit(digit) else TvKeyAction.Consumed
        }
        val once: TvKeyAction? = when (code) {
            KeyEvent.KEYCODE_MENU -> if (layer == PlayerLayer.PANEL) remote(s.menuAction) else TvKeyAction.CloseOverlay
            KeyEvent.KEYCODE_INFO -> if (layer == PlayerLayer.CONTROLS || layer == PlayerLayer.PANEL) TvKeyAction.ShowInfo else TvKeyAction.Consumed
            KeyEvent.KEYCODE_LAST_CHANNEL -> if (layer == PlayerLayer.SIDEBAR) TvKeyAction.Consumed else TvKeyAction.LastChannel
            else -> commonOnce(code)
        }
        return when {
            once == null -> TvKeyAction.NotHandled
            key.isFirstDown -> once
            else -> TvKeyAction.Consumed
        }
    }

    /** Single-shot keys that mean the same everywhere on the player. */
    private fun commonOnce(code: Int): TvKeyAction? = when (code) {
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> TvKeyAction.TogglePause
        KeyEvent.KEYCODE_MEDIA_PLAY -> TvKeyAction.Play
        KeyEvent.KEYCODE_MEDIA_PAUSE -> TvKeyAction.Pause
        KeyEvent.KEYCODE_MEDIA_NEXT -> TvKeyAction.NextChannel
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> TvKeyAction.PreviousChannel
        KeyEvent.KEYCODE_INFO -> TvKeyAction.ShowInfo
        KeyEvent.KEYCODE_GUIDE -> TvKeyAction.OpenGuide
        KeyEvent.KEYCODE_SEARCH -> TvKeyAction.OpenSearch
        KeyEvent.KEYCODE_LAST_CHANNEL -> TvKeyAction.LastChannel
        else -> null
    }

    private fun isKnownPlayerKey(code: Int): Boolean =
        code in TvKeys.CHANNEL_UP || code in TvKeys.CHANNEL_DOWN || TvKeys.digitOf(code) != null ||
            code == KeyEvent.KEYCODE_MENU || commonOnce(code) != null

    /** A channel key's KEY_DOWN zaps (in Simple Mode only the first one of a press); its KEY_UP does nothing. */
    private fun zapAction(key: RemoteKey, direction: Int, s: AppSettings): TvKeyAction = when {
        key.phase != KeyPhase.DOWN -> TvKeyAction.Consumed
        s.simpleMode && key.repeatCount > 0 -> TvKeyAction.Consumed
        direction > 0 -> TvKeyAction.NextChannel
        else -> TvKeyAction.PreviousChannel
    }

    private fun remote(action: RemoteAction): TvKeyAction =
        if (action == RemoteAction.NONE) TvKeyAction.Consumed else TvKeyAction.Remote(action)

    companion object {
        /** +1 next, -1 previous, 0 not a channel key. D-pad Up/Down follow the invert setting; CH+/CH- never do. */
        fun zapDirection(code: Int, s: AppSettings): Int = when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> if (s.invertChannelKeys) -1 else 1
            KeyEvent.KEYCODE_DPAD_DOWN -> if (s.invertChannelKeys) 1 else -1
            in TvKeys.CHANNEL_UP -> 1
            in TvKeys.CHANNEL_DOWN -> -1
            else -> 0
        }
    }
}

/**
 * Swallows the rest of a physical key press after an action moved focus somewhere else (an overlay opened on
 * KEY_DOWN or on a long press), so the newly focused element never receives that press's auto-repeats or its
 * KEY_UP. Without it, a long press that opens the channel list would also "click" the focused row on release.
 */
class KeyGate {
    private var armedCode: Int? = null

    val isArmed: Boolean get() = armedCode != null

    fun arm(code: Int) {
        armedCode = code
    }

    /** True when [key] belongs to the swallowed press. A fresh KEY_DOWN of any key releases the gate. */
    fun shouldSwallow(key: RemoteKey): Boolean {
        val armed = armedCode ?: return false
        if (key.isFirstDown) {
            armedCode = null
            return false
        }
        if (key.code != armed && !(armed in TvKeys.OK && key.code in TvKeys.OK)) return false
        if (key.phase == KeyPhase.UP) armedCode = null
        return true
    }
}

/** What Back does on the player screen. */
sealed interface BackDecision {
    data object CloseOverlay : BackDecision
    data object CancelNumberEntry : BackDecision
    data object ShowExitHint : BackDecision
    data object ShowExitDialog : BackDecision
    data object Exit : BackDecision
}

object TvBackPolicy {
    /** Second Back within this window exits when "press twice" is chosen. */
    const val EXIT_WINDOW_MS = 2_500L

    fun decide(layer: PlayerLayer, settings: AppSettings, lastBackAtMillis: Long?, nowMillis: Long): BackDecision = when (layer) {
        PlayerLayer.NUMBER_ENTRY -> BackDecision.CancelNumberEntry
        PlayerLayer.FULLSCREEN, PlayerLayer.STARTUP, PlayerLayer.ERROR_STRIP -> when {
            // "Ask before exiting" is on by default on TV (AppSettings.asksBeforeExit).
            settings.asksBeforeExit(isTv = true) || settings.backBehavior == BackBehavior.CONFIRM_DIALOG -> BackDecision.ShowExitDialog
            settings.backBehavior == BackBehavior.EXIT_IMMEDIATELY -> BackDecision.Exit
            lastBackAtMillis != null && nowMillis - lastBackAtMillis in 0..EXIT_WINDOW_MS -> BackDecision.Exit
            else -> BackDecision.ShowExitHint
        }
        else -> BackDecision.CloseOverlay
    }
}
