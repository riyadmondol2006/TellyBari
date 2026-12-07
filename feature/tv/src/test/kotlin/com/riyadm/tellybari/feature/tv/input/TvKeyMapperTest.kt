package com.riyadm.tellybari.feature.tv.input

import android.view.KeyEvent
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.BackBehavior
import com.riyadm.tellybari.core.model.RemoteAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvKeyMapperTest {
    private val defaults = AppSettings()
    private val mapper = TvKeyMapper()

    private fun down(code: Int, repeat: Int = 0) = RemoteKey(code, KeyPhase.DOWN, repeat)
    private fun up(code: Int) = RemoteKey(code, KeyPhase.UP)

    private fun map(key: RemoteKey, layer: PlayerLayer = PlayerLayer.FULLSCREEN, s: AppSettings = defaults) =
        mapper.map(key, layer, s)

    // --- Zapping --------------------------------------------------------------------------------------------------

    @Test
    fun dpadUpIsNextAndDownIsPrevious_byDefault() {
        assertEquals(TvKeyAction.NextChannel, map(down(KeyEvent.KEYCODE_DPAD_UP)))
        assertEquals(TvKeyAction.PreviousChannel, map(down(KeyEvent.KEYCODE_DPAD_DOWN)))
    }

    @Test
    fun invertSwapsDpadButNotChannelKeys() {
        val inverted = defaults.copy(invertChannelKeys = true)
        assertEquals(TvKeyAction.PreviousChannel, map(down(KeyEvent.KEYCODE_DPAD_UP), s = inverted))
        assertEquals(TvKeyAction.NextChannel, map(down(KeyEvent.KEYCODE_DPAD_DOWN), s = inverted))
        assertEquals(TvKeyAction.NextChannel, map(down(KeyEvent.KEYCODE_CHANNEL_UP), s = inverted))
        assertEquals(TvKeyAction.PreviousChannel, map(down(KeyEvent.KEYCODE_CHANNEL_DOWN), s = inverted))
    }

    @Test
    fun channelAndPageKeysAlwaysZap() {
        assertEquals(TvKeyAction.NextChannel, map(down(KeyEvent.KEYCODE_CHANNEL_UP)))
        assertEquals(TvKeyAction.PreviousChannel, map(down(KeyEvent.KEYCODE_CHANNEL_DOWN)))
        assertEquals(TvKeyAction.NextChannel, map(down(KeyEvent.KEYCODE_PAGE_UP)))
        assertEquals(TvKeyAction.PreviousChannel, map(down(KeyEvent.KEYCODE_PAGE_DOWN)))
    }

    @Test
    fun holdingUpZapsOnEveryAutoRepeat_andKeyUpDoesNothing() {
        assertEquals(TvKeyAction.NextChannel, map(down(KeyEvent.KEYCODE_DPAD_UP, 0)))
        assertEquals(TvKeyAction.NextChannel, map(down(KeyEvent.KEYCODE_DPAD_UP, 1)))
        assertEquals(TvKeyAction.NextChannel, map(down(KeyEvent.KEYCODE_DPAD_UP, 7)))
        assertEquals(TvKeyAction.Consumed, map(up(KeyEvent.KEYCODE_DPAD_UP)))
    }

    // --- Configurable buttons ---------------------------------------------------------------------------------------

    @Test
    fun leftRightMenuUseSettings_andFireOncePerPress() {
        assertEquals(TvKeyAction.Remote(RemoteAction.OPEN_CHANNEL_LIST), map(down(KeyEvent.KEYCODE_DPAD_LEFT)))
        assertEquals(TvKeyAction.Consumed, map(down(KeyEvent.KEYCODE_DPAD_LEFT, 1)))
        assertEquals(TvKeyAction.Consumed, map(up(KeyEvent.KEYCODE_DPAD_LEFT)))
        assertEquals(TvKeyAction.Remote(RemoteAction.OPEN_QUICK_ACTIONS), map(down(KeyEvent.KEYCODE_DPAD_RIGHT)))
        assertEquals(TvKeyAction.Remote(RemoteAction.OPEN_QUICK_ACTIONS), map(down(KeyEvent.KEYCODE_MENU)))

        val custom = defaults.copy(
            dpadLeftAction = RemoteAction.OPEN_GUIDE,
            dpadRightAction = RemoteAction.PREVIOUS_CHANNEL,
            menuAction = RemoteAction.OPEN_SETTINGS,
        )
        assertEquals(TvKeyAction.Remote(RemoteAction.OPEN_GUIDE), map(down(KeyEvent.KEYCODE_DPAD_LEFT), s = custom))
        assertEquals(TvKeyAction.Remote(RemoteAction.PREVIOUS_CHANNEL), map(down(KeyEvent.KEYCODE_DPAD_RIGHT), s = custom))
        assertEquals(TvKeyAction.Remote(RemoteAction.OPEN_SETTINGS), map(down(KeyEvent.KEYCODE_MENU), s = custom))
    }

    @Test
    fun actionNoneSwallowsTheKey() {
        val s = defaults.copy(dpadLeftAction = RemoteAction.NONE)
        assertEquals(TvKeyAction.Consumed, map(down(KeyEvent.KEYCODE_DPAD_LEFT), s = s))
    }

    // --- OK click vs long press -----------------------------------------------------------------------------------

    @Test
    fun okClickFiresOnKeyUp_once() {
        assertEquals(TvKeyAction.Consumed, map(down(KeyEvent.KEYCODE_DPAD_CENTER)))
        assertTrue(mapper.okPending)
        assertEquals(TvKeyAction.Remote(RemoteAction.TOGGLE_CONTROLS), map(up(KeyEvent.KEYCODE_DPAD_CENTER)))
        assertFalse(mapper.okPending)
        // A second, stray KEY_UP does nothing.
        assertEquals(TvKeyAction.Consumed, map(up(KeyEvent.KEYCODE_DPAD_CENTER)))
    }

    @Test
    fun okLongPressFiresOnceOnFirstRepeat_andNeverClicks() {
        assertEquals(TvKeyAction.Consumed, map(down(KeyEvent.KEYCODE_DPAD_CENTER)))
        assertEquals(TvKeyAction.Remote(RemoteAction.TOGGLE_FAVORITE), map(down(KeyEvent.KEYCODE_DPAD_CENTER, 1)))
        assertEquals(TvKeyAction.Consumed, map(down(KeyEvent.KEYCODE_DPAD_CENTER, 2)))
        assertEquals(TvKeyAction.Consumed, map(down(KeyEvent.KEYCODE_DPAD_CENTER, 3)))
        assertEquals(TvKeyAction.Consumed, map(up(KeyEvent.KEYCODE_DPAD_CENTER)))
        // The next normal press clicks again.
        map(down(KeyEvent.KEYCODE_ENTER))
        assertEquals(TvKeyAction.Remote(RemoteAction.TOGGLE_CONTROLS), map(up(KeyEvent.KEYCODE_ENTER)))
    }

    @Test
    fun okLongPressUsesSetting() {
        val s = defaults.copy(longPressOkAction = RemoteAction.OPEN_CHANNEL_LIST)
        map(down(KeyEvent.KEYCODE_DPAD_CENTER), s = s)
        assertEquals(TvKeyAction.Remote(RemoteAction.OPEN_CHANNEL_LIST), map(down(KeyEvent.KEYCODE_DPAD_CENTER, 1), s = s))
    }

    @Test
    fun strayOkKeyUpWithoutDownIsIgnored() {
        assertEquals(TvKeyAction.Consumed, map(up(KeyEvent.KEYCODE_DPAD_CENTER)))
        assertEquals(TvKeyAction.Consumed, map(down(KeyEvent.KEYCODE_DPAD_CENTER, 4)))
    }

    @Test
    fun resetForgetsHalfFinishedPress() {
        map(down(KeyEvent.KEYCODE_DPAD_CENTER))
        mapper.reset()
        assertEquals(TvKeyAction.Consumed, map(up(KeyEvent.KEYCODE_DPAD_CENTER)))
    }

    @Test
    fun okCommitsNumberEntry() {
        map(down(KeyEvent.KEYCODE_DPAD_CENTER), PlayerLayer.NUMBER_ENTRY)
        assertEquals(TvKeyAction.CommitNumber, map(up(KeyEvent.KEYCODE_DPAD_CENTER), PlayerLayer.NUMBER_ENTRY))
    }

    // --- Digits, media and special keys ------------------------------------------------------------------------------

    @Test
    fun digitsFromNumberRowAndKeypad() {
        assertEquals(TvKeyAction.Digit(0), map(down(KeyEvent.KEYCODE_0)))
        assertEquals(TvKeyAction.Digit(7), map(down(KeyEvent.KEYCODE_7)))
        assertEquals(TvKeyAction.Digit(9), map(down(KeyEvent.KEYCODE_NUMPAD_9)))
        assertEquals(TvKeyAction.Consumed, map(down(KeyEvent.KEYCODE_7, 1)))
        assertEquals(TvKeyAction.Consumed, map(up(KeyEvent.KEYCODE_7)))
        assertEquals(TvKeyAction.Digit(3), map(down(KeyEvent.KEYCODE_3), PlayerLayer.NUMBER_ENTRY))
    }

    @Test
    fun digitsIgnoredWhenNumericEntryOff() {
        assertEquals(TvKeyAction.NotHandled, map(down(KeyEvent.KEYCODE_5), s = defaults.copy(numericEntryEnabled = false)))
    }

    @Test
    fun mediaAndSpecialKeys() {
        assertEquals(TvKeyAction.TogglePause, map(down(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)))
        assertEquals(TvKeyAction.Play, map(down(KeyEvent.KEYCODE_MEDIA_PLAY)))
        assertEquals(TvKeyAction.Pause, map(down(KeyEvent.KEYCODE_MEDIA_PAUSE)))
        assertEquals(TvKeyAction.ShowInfo, map(down(KeyEvent.KEYCODE_INFO)))
        assertEquals(TvKeyAction.OpenGuide, map(down(KeyEvent.KEYCODE_GUIDE)))
        assertEquals(TvKeyAction.LastChannel, map(down(KeyEvent.KEYCODE_LAST_CHANNEL)))
        assertEquals(TvKeyAction.Consumed, map(down(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 1)))
    }

    @Test
    fun systemKeysAreNeverHandled() {
        val keys = listOf(
            KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_MUTE, KeyEvent.KEYCODE_BACK,
        )
        for (layer in PlayerLayer.entries) {
            for (k in keys) {
                assertEquals("$k in $layer", TvKeyAction.NotHandled, map(down(k), layer))
                assertEquals("$k up in $layer", TvKeyAction.NotHandled, map(up(k), layer))
            }
        }
    }

    // --- Overlays never zap with the D-pad ------------------------------------------------------------------------

    @Test
    fun dpadNeverZapsWhileAnOverlayIsOpen() {
        val overlays = listOf(PlayerLayer.CONTROLS, PlayerLayer.SIDEBAR, PlayerLayer.QUICK_ACTIONS)
        for (layer in overlays) {
            for (code in TvKeys.DPAD + TvKeys.OK) {
                // Left to Compose focus navigation inside the overlay (consuming them would block it); never a zap.
                for (key in listOf(down(code), down(code, 3), up(code))) {
                    val a = map(key, layer)
                    assertEquals("$key in $layer", TvKeyAction.NotHandled, a)
                }
            }
        }
        for (layer in listOf(PlayerLayer.DIALOG, PlayerLayer.STARTUP)) {
            for (code in TvKeys.DPAD) assertEquals(TvKeyAction.NotHandled, map(down(code), layer))
        }
    }

    /** Regression: a failed channel must not trap the viewer (found in an emulator zapping stress run). */
    @Test
    fun upDownStillZapOnTheErrorPanel_leftRightOkStayWithItsButtons() {
        assertEquals(TvKeyAction.NextChannel, map(down(KeyEvent.KEYCODE_DPAD_UP), PlayerLayer.ERROR))
        assertEquals(TvKeyAction.PreviousChannel, map(down(KeyEvent.KEYCODE_DPAD_DOWN), PlayerLayer.ERROR))
        assertEquals(TvKeyAction.NextChannel, map(down(KeyEvent.KEYCODE_DPAD_UP, 2), PlayerLayer.ERROR))
        assertEquals(TvKeyAction.Consumed, map(up(KeyEvent.KEYCODE_DPAD_UP), PlayerLayer.ERROR))
        val inverted = defaults.copy(invertChannelKeys = true)
        assertEquals(TvKeyAction.PreviousChannel, map(down(KeyEvent.KEYCODE_DPAD_UP), PlayerLayer.ERROR, inverted))
        for (code in listOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT) + TvKeys.OK) {
            assertEquals(TvKeyAction.NotHandled, map(down(code), PlayerLayer.ERROR))
        }
    }

    @Test
    fun channelKeysInOverlays() {
        assertEquals(TvKeyAction.NextChannel, map(down(KeyEvent.KEYCODE_CHANNEL_UP), PlayerLayer.CONTROLS))
        assertEquals(TvKeyAction.PreviousChannel, map(down(KeyEvent.KEYCODE_CHANNEL_DOWN), PlayerLayer.ERROR))
        // The sidebar uses them to page its list.
        assertEquals(TvKeyAction.NotHandled, map(down(KeyEvent.KEYCODE_CHANNEL_UP), PlayerLayer.SIDEBAR))
        // Modal states ignore them.
        assertEquals(TvKeyAction.Consumed, map(down(KeyEvent.KEYCODE_CHANNEL_UP), PlayerLayer.DIALOG))
        assertEquals(TvKeyAction.Consumed, map(down(KeyEvent.KEYCODE_5), PlayerLayer.STARTUP))
    }

    @Test
    fun menuClosesOpenOverlay() {
        assertEquals(TvKeyAction.CloseOverlay, map(down(KeyEvent.KEYCODE_MENU), PlayerLayer.QUICK_ACTIONS))
        assertEquals(TvKeyAction.CloseOverlay, map(down(KeyEvent.KEYCODE_MENU), PlayerLayer.SIDEBAR))
        assertEquals(TvKeyAction.Remote(RemoteAction.OPEN_QUICK_ACTIONS), map(down(KeyEvent.KEYCODE_MENU), PlayerLayer.ERROR))
    }

    @Test
    fun digitsInControlsAndErrorStartNumberEntry_butNotInLists() {
        assertEquals(TvKeyAction.Digit(4), map(down(KeyEvent.KEYCODE_4), PlayerLayer.CONTROLS))
        assertEquals(TvKeyAction.Digit(4), map(down(KeyEvent.KEYCODE_4), PlayerLayer.ERROR))
        assertEquals(TvKeyAction.Consumed, map(down(KeyEvent.KEYCODE_4), PlayerLayer.SIDEBAR))
        assertEquals(TvKeyAction.Consumed, map(down(KeyEvent.KEYCODE_4), PlayerLayer.QUICK_ACTIONS))
    }

    // --- Key gate ---------------------------------------------------------------------------------------------------

    @Test
    fun gateSwallowsRestOfPressAfterOverlayOpened() {
        val gate = KeyGate()
        gate.arm(KeyEvent.KEYCODE_DPAD_LEFT)
        assertTrue(gate.shouldSwallow(down(KeyEvent.KEYCODE_DPAD_LEFT, 1)))
        assertTrue(gate.shouldSwallow(down(KeyEvent.KEYCODE_DPAD_LEFT, 2)))
        assertFalse("other keys pass", gate.shouldSwallow(down(KeyEvent.KEYCODE_DPAD_UP, 3)))
        assertTrue(gate.shouldSwallow(up(KeyEvent.KEYCODE_DPAD_LEFT)))
        assertFalse(gate.isArmed)
        assertFalse(gate.shouldSwallow(up(KeyEvent.KEYCODE_DPAD_LEFT)))
    }

    @Test
    fun gateTreatsAllOkKeysAlike_andReleasesOnFreshPress() {
        val gate = KeyGate()
        gate.arm(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(gate.shouldSwallow(up(KeyEvent.KEYCODE_ENTER)))
        gate.arm(KeyEvent.KEYCODE_DPAD_CENTER)
        // The KEY_UP never arrived (focus/window change): the next real press must work.
        assertFalse(gate.shouldSwallow(down(KeyEvent.KEYCODE_DPAD_CENTER, 0)))
        assertFalse(gate.isArmed)
    }

    // --- Back ---------------------------------------------------------------------------------------------------------

    @Test
    fun backClosesOverlaysFirst() {
        for (layer in listOf(PlayerLayer.CONTROLS, PlayerLayer.SIDEBAR, PlayerLayer.QUICK_ACTIONS, PlayerLayer.ERROR, PlayerLayer.DIALOG)) {
            assertEquals(BackDecision.CloseOverlay, TvBackPolicy.decide(layer, defaults, null, 0))
        }
        assertEquals(BackDecision.CancelNumberEntry, TvBackPolicy.decide(PlayerLayer.NUMBER_ENTRY, defaults, null, 0))
    }

    @Test
    fun backPressTwiceToExit() {
        assertEquals(BackDecision.ShowExitHint, TvBackPolicy.decide(PlayerLayer.FULLSCREEN, defaults, null, 10_000))
        assertEquals(BackDecision.Exit, TvBackPolicy.decide(PlayerLayer.FULLSCREEN, defaults, 10_000, 11_000))
        assertEquals(BackDecision.ShowExitHint, TvBackPolicy.decide(PlayerLayer.FULLSCREEN, defaults, 10_000, 13_000))
    }

    @Test
    fun backConfirmAndImmediate() {
        val confirm = defaults.copy(backBehavior = BackBehavior.CONFIRM_DIALOG)
        assertEquals(BackDecision.ShowExitDialog, TvBackPolicy.decide(PlayerLayer.FULLSCREEN, confirm, null, 0))
        val immediate = defaults.copy(backBehavior = BackBehavior.EXIT_IMMEDIATELY)
        assertEquals(BackDecision.Exit, TvBackPolicy.decide(PlayerLayer.FULLSCREEN, immediate, null, 0))
        // "Ask before exiting" (Simple Mode / accessibility) always wins.
        val forced = immediate.copy(confirmExit = true)
        assertEquals(BackDecision.ShowExitDialog, TvBackPolicy.decide(PlayerLayer.FULLSCREEN, forced, null, 0))
    }
}
