package com.riyadm.tellybari.feature.mobile.screenshot

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.SwipeAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings › Touch gestures: what the two swipe choices show, offer and store. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = TestApp::class, qualifiers = ScreenshotHarness.PHONE)
class GestureSettingsTest : ScreenshotHarness() {
    private lateinit var graph: FakeGraph

    private fun open(settings: AppSettings = Deterministic) {
        graph = graph(settings = settings)
        launch(graph)
        openTab("More")
        clickRow("Touch gestures")
    }

    private fun stored() = graph.settings.settings.value

    private fun assertRow(title: String, choice: String) =
        compose.onAllNodes(hasText(title) and hasText(choice)).assertCountEquals(1)

    @Test
    fun defaults_areChangeChannelAndNothing() {
        open()
        assertRow("Swipe up or down", "Change channel")
        assertRow("Swipe left or right", "Nothing")
        capture("settings_gestures_phone")
    }

    @Test
    fun upDown_offersThreeChoices_andStoresOnlyTheNewSetting() {
        open()
        clickRow("Swipe up or down")
        compose.onAllNodes(hasText("Swipe up for the next channel, down for the previous one.")).assertCountEquals(1)
        compose.onAllNodes(hasText("Swiping up or down does nothing.")).assertCountEquals(1)
        captureScreen("swipe_up_down_choice_phone")
        click("Swipe up for the channel list, down for the program guide.")
        assertEquals(SwipeAction.LIST_AND_GUIDE, stored().swipeUpDown)
        assertRow("Swipe up or down", "Channel list and guide")
        clickRow("Swipe up or down")
        click("Swiping up or down does nothing.")
        assertEquals(SwipeAction.OFF, stored().swipeUpDown)
        assertEquals("the older setting is never written", AppSettings().swipeToZap, stored().swipeToZap)
        assertEquals("left/right is a choice of its own", SwipeAction.OFF, stored().swipeLeftRight)
    }

    @Test
    fun leftRight_offersTwoChoices() {
        open()
        clickRow("Swipe left or right")
        compose.onAllNodes(hasText("Channel list and guide")).assertCountEquals(0)
        captureScreen("swipe_left_right_choice_phone")
        // By its explanation: "Change channel" is also the value of the up/down row behind the sheet.
        click(LEFT_RIGHT_CHANGE)
        assertEquals(SwipeAction.CHANGE_CHANNEL, stored().swipeLeftRight)
        assertNull(stored().swipeUpDown)
        assertRow("Swipe left or right", "Change channel")
    }

    @Test
    fun olderSettingOff_showsNothing_untilTheViewerChooses() {
        open(Deterministic.copy(swipeToZap = false))
        assertRow("Swipe up or down", "Nothing")
        clickRow("Swipe up or down")
        click("Swipe up for the next channel, down for the previous one.")
        assertEquals(SwipeAction.CHANGE_CHANNEL, stored().swipeUpDown)
        assertFalse(stored().swipeToZap)
        assertRow("Swipe up or down", "Change channel")
    }

    @Test
    fun gesturesOff_locksTheChoices() {
        open(Deterministic.copy(gesturesEnabled = false))
        compose.onNode(hasText("Swipe up or down")).assertIsNotEnabled()
        compose.onNode(hasText("Swipe left or right")).assertIsNotEnabled()
    }

    private companion object {
        const val LEFT_RIGHT_CHANGE = "Swipe to the left for the next channel, to the right for the previous one, like turning a page. " +
            "In full screen, a swipe from the left edge opens the channel list."
    }
}
