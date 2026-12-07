package com.riyadm.tellybari.feature.tv.player

import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.AspectMode
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.MotionPreference
import com.riyadm.tellybari.core.playback.TrackOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TV review 5: where Options, Channel info and the exit dialog open (F, M), and which presses the automatic skip's
 * countdown takes for itself (K). Robolectric + Compose at the 1080p TV canvas.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h540dp-television-xhdpi")
class OpeningFocusTest {
    @get:Rule
    val compose = createComposeRule()

    private val channel = Channel(
        id = 1, key = "k1", number = 101, name = "Test Channel", categories = emptyList(), countryCode = "BD",
        languages = emptyList(), isFavorite = false, streamCount = 1,
    )

    private fun options(simpleMode: Boolean) {
        compose.setContent {
            TellyBariTheme(AppSettings(motion = MotionPreference.REDUCED, simpleMode = simpleMode), isTv = true) {
                QuickActionsPanel(
                    data = QuickActionsData(
                        channel = channel, tracks = TrackOptions(), aspect = AspectMode.FIT, sleepEndsAt = null, nowMillis = 0L,
                        simpleMode = simpleMode,
                    ),
                    screenWidth = 960.dp,
                    initialItem = QuickActionsStart.row(),
                    onFocusedItem = {},
                    callbacks = QuickActionsCallbacks({}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
                )
            }
        }
        compose.waitForIdle()
    }

    /** Rows from top to bottom, by their position on screen. */
    private fun rowOrder(vararg labels: String): List<String> =
        labels.sortedBy { compose.onNodeWithText(it).getUnclippedBoundsInRoot().top.value }

    @Test
    fun options_opensOnProgramGuide_withSimpleModeSecond_andTheFavoriteLower() {
        options(simpleMode = false)
        compose.onNode(hasText("Program guide") and isFocused()).assertExists()
        assertEquals(
            listOf("Program guide", "Simple Mode", "Settings", "Last channel", "Add to Favorites"),
            rowOrder("Add to Favorites", "Last channel", "Settings", "Simple Mode", "Program guide"),
        )
    }

    @Test
    fun options_inSimpleMode_opensOnProgramGuide_too() {
        options(simpleMode = true)
        compose.onNode(hasText("Program guide") and isFocused()).assertExists()
        assertEquals(listOf("Program guide", "Simple Mode"), rowOrder("Simple Mode", "Program guide"))
    }

    @Test
    fun channelInfo_opensOnClose() {
        compose.setContent {
            TellyBariTheme(AppSettings(motion = MotionPreference.REDUCED), isTv = true) {
                ChannelInfoDialog(
                    channel = channel,
                    favoriteGroups = emptyList(),
                    memberOf = emptySet(),
                    onDismiss = {},
                    actions = ChannelInfoActions({}, { _, _ -> }, { _, _ -> }, {}, {}),
                )
            }
        }
        compose.waitForIdle()
        compose.onNode(hasText("Close") and isFocused()).assertExists()
    }

    @Test
    fun exitDialog_stacksKeepWatchingAboveExit_focusedOnKeepWatching() {
        var exited = false
        compose.setContent {
            TellyBariTheme(AppSettings(motion = MotionPreference.REDUCED, simpleMode = true), isTv = true) {
                ExitConfirmDialog(onExit = { exited = true }, onStay = {})
            }
        }
        compose.waitForIdle()
        compose.onNode(hasText("Keep watching") and isFocused()).assertExists()
        val stay = compose.onNodeWithText("Keep watching").getUnclippedBoundsInRoot()
        val exit = compose.onNodeWithText("Exit").getUnclippedBoundsInRoot()
        assertTrue("Exit is below Keep watching", exit.top >= stay.bottom)
        // Right has nowhere to go: Exit is not beside Keep watching.
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNode(hasText("Keep watching") and isFocused()).assertExists()
        assertFalse(exited)
    }

    @Test
    fun exitDialogKeyGuard_ignoresArrowsForHalfASecondOnly() {
        val opened = 10_000L
        assertTrue(ExitDialogKeyGuard.ignores(KeyEvent.KEYCODE_DPAD_DOWN, opened + 100, opened))
        assertTrue(ExitDialogKeyGuard.ignores(KeyEvent.KEYCODE_DPAD_RIGHT, opened + 499, opened))
        assertFalse(ExitDialogKeyGuard.ignores(KeyEvent.KEYCODE_DPAD_DOWN, opened + 500, opened))
        assertFalse("OK always works", ExitDialogKeyGuard.ignores(KeyEvent.KEYCODE_DPAD_CENTER, opened + 100, opened))
    }

    @Test
    fun autoSkipCountdown_takesEveryButtonButAndroidsOwn() {
        assertTrue(AutoSkipKeys.stays(KeyEvent.KEYCODE_DPAD_UP))
        assertTrue(AutoSkipKeys.stays(KeyEvent.KEYCODE_DPAD_CENTER))
        assertTrue(AutoSkipKeys.stays(KeyEvent.KEYCODE_5))
        assertTrue(AutoSkipKeys.stays(KeyEvent.KEYCODE_MENU))
        assertFalse(AutoSkipKeys.stays(KeyEvent.KEYCODE_VOLUME_UP))
        assertFalse(AutoSkipKeys.stays(KeyEvent.KEYCODE_HOME))
    }
}
