package com.riyadm.tellybari.feature.mobile.screenshot

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.SwipeAction
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.ParentalPin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Real touches on the picture of the real phone app (no baselines): what each swipe does with the viewer's choices, that
 * one swipe does one thing, and that nothing happens while something else is open. Starts on channel 3 of 10. Robolectric
 * has no system gesture areas; those are covered by `GestureMathTest`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = TestApp::class, qualifiers = ScreenshotHarness.PHONE)
class PictureSwipesTest : ScreenshotHarness() {
    private lateinit var graph: FakeGraph

    private val sideways = Deterministic.copy(swipeLeftRight = SwipeAction.CHANGE_CHANNEL)
    private val listAndGuide = Deterministic.copy(swipeUpDown = SwipeAction.LIST_AND_GUIDE)

    private fun start(settings: AppSettings = Deterministic) {
        graph = graph(settings = settings, history = listOf(3, 2))
        launch(graph)
        assertEquals(3L, channel())
    }

    private fun channel(): Long? = (graph.playback.state.value as? PlaybackState.Playing)?.channel?.id

    private fun picture(): SemanticsNodeInteraction = compose.onNode(hasContentDescription("Live picture", substring = true))

    /** Touches the picture (or, with something open over it, the place where it is). */
    private fun touch(block: TouchInjectionScope.() -> Unit) {
        picture().performTouchInput(block)
        settle()
    }

    /** A swipe from ([x], [y]), fractions of the picture, by ([dx], [dy]) dp. */
    private fun swipe(x: Float, y: Float, dx: Int, dy: Int) = touch { swipeBy(x, y, dx, dy) }

    private fun TouchInjectionScope.swipeBy(x: Float, y: Float, dx: Int, dy: Int) {
        val from = Offset(width * x, height * y)
        swipe(from, from + Offset(dx.dp.toPx(), dy.dp.toPx()), durationMillis = 200)
    }

    private fun swipeUp() = swipe(0.5f, 0.8f, 0, -120)
    private fun swipeDown() = swipe(0.5f, 0.2f, 0, 120)
    private fun swipeLeft() = swipe(0.7f, 0.5f, -120, 0)
    private fun swipeRight() = swipe(0.3f, 0.5f, 120, 0)

    private fun assertControls(visible: Boolean) =
        compose.onAllNodes(hasContentDescription("More options")).assertCountEquals(if (visible) 1 else 0)

    private fun assertPanel(open: Boolean) =
        compose.onAllNodes(hasContentDescription("Close channel list")).assertCountEquals(if (open) 1 else 0)

    private fun assertGuideSheet(open: Boolean) =
        compose.onAllNodes(hasText("Open the full program guide")).assertCountEquals(if (open) 1 else 0)

    private fun assertTab(label: String) =
        compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).assertIsSelected()

    private fun back() {
        Espresso.pressBack()
        settle()
    }

    // --- changing channel -------------------------------------------------------------------------------------------

    @Test
    fun byDefault_upIsNext_downIsPrevious_sidewaysDoesNothing() {
        start()
        swipeUp()
        assertEquals(4L, channel())
        swipeDown()
        assertEquals(3L, channel())
        swipeLeft()
        swipeRight()
        assertEquals(3L, channel())
        assertControls(visible = false)
    }

    @Test
    fun leftRightOn_leftIsNext_rightIsPrevious_upDownStays() {
        start(sideways)
        swipeLeft()
        assertEquals(4L, channel())
        swipeRight()
        swipeRight()
        assertEquals(2L, channel())
        swipeUp()
        assertEquals(3L, channel())
        assertControls(visible = false)
    }

    @Test
    fun olderSettingOff_stillMeansNothing() {
        start(Deterministic.copy(swipeToZap = false))
        swipeUp()
        swipeDown()
        assertEquals(3L, channel())
        assertControls(visible = false)
    }

    @Test
    fun diagonalDrag_doesNothing_andIsNoTap() {
        start(sideways)
        swipe(0.3f, 0.8f, 110, -110)
        swipe(0.7f, 0.2f, -110, 110)
        assertEquals(3L, channel())
        assertControls(visible = false)
    }

    @Test
    fun tap_showsTheControls_alsoWhenTheFingerSlips() {
        start(Deterministic)
        touch { click(center) }
        assertControls(visible = true)
        // Tap clear of the transport buttons in the middle of the picture.
        touch { click(Offset(width * 0.15f, height * 0.5f)) }
        assertControls(visible = false)
        swipe(0.15f, 0.5f, 14, 2)
        assertControls(visible = true)
    }

    @Test
    fun twoQuickSwipes_areNoDoubleTap() {
        start(sideways.copy(doubleTapToFavorite = true))
        touch {
            swipeBy(0.7f, 0.5f, -120, 0)
            advanceEventTime(60)
            swipeBy(0.7f, 0.5f, -120, 0)
        }
        assertEquals(5L, channel())
        for (id in 3L..5L) {
            // Channel 4 is a favorite in the demo data, the others are not.
            val favorite = runBlocking { FavoriteGroup.DEFAULT_ID in graph.favorites.groupsOf(id) }
            assertEquals("channel $id", id == 4L, favorite)
        }
        assertControls(visible = false)
    }

    @Test
    fun secondFinger_orATouchTheSystemTakesOver_doesNothing() {
        start(sideways)
        touch {
            pinch(
                start0 = Offset(width * 0.45f, height * 0.5f),
                end0 = Offset(width * 0.1f, height * 0.5f),
                start1 = Offset(width * 0.55f, height * 0.5f),
                end1 = Offset(width * 0.9f, height * 0.5f),
                durationMillis = 200,
            )
        }
        assertEquals(3L, channel())
        // The Back gesture (or a call) takes the touch away in the middle of a long, fast swipe.
        touch {
            down(Offset(width * 0.8f, height * 0.5f))
            repeat(5) { moveBy(Offset(-width * 0.1f, 0f), delayMillis = 16) }
            cancel()
        }
        assertEquals(3L, channel())
        assertControls(visible = false)
    }

    // --- channel list and guide -------------------------------------------------------------------------------------

    @Test
    fun listAndGuide_portrait_usesTheTabs_andBackReturnsToThePicture() {
        start(listAndGuide)
        swipeUp()
        assertTab("Channels")
        back()
        assertTab("Live TV")
        picture().assertExists()
        swipeDown()
        assertTab("Guide")
        back()
        assertTab("Live TV")
        assertEquals("the channel never changed", 3L, channel())
    }

    @Config(qualifiers = ScreenshotHarness.PHONE_LANDSCAPE)
    @Test
    fun listAndGuide_fullscreen_openOverThePicture_andBackClosesThem() {
        start(listAndGuide.copy(swipeLeftRight = SwipeAction.CHANGE_CHANNEL))
        swipe(0.5f, 0.8f, 0, -160)
        assertPanel(open = true)
        // Nothing on the picture reacts while the panel is open (the free part of it is on the right).
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { swipeBy(0.95f, 0.5f, -120, 0) }
        settle()
        assertEquals(3L, channel())
        assertPanel(open = true)
        back()
        assertPanel(open = false)
        swipe(0.5f, 0.2f, 0, 160)
        assertGuideSheet(open = true)
        back()
        assertGuideSheet(open = false)
        swipeLeft()
        assertEquals("back on the picture", 4L, channel())
    }

    @Config(qualifiers = ScreenshotHarness.TABLET_LANDSCAPE)
    @Test
    fun listAndGuide_tablet_usesTheTabs() {
        start(listAndGuide)
        swipeUp()
        assertTab("Channels")
        back()
        swipeDown()
        assertTab("Guide")
        back()
        picture().assertExists()
        assertEquals(3L, channel())
    }

    // --- edges, page, locks -----------------------------------------------------------------------------------------

    @Config(qualifiers = ScreenshotHarness.PHONE_LANDSCAPE)
    @Test
    fun leftEdge_opensTheChannelPanel_alsoWithLeftRightOn() {
        start(sideways)
        touch {
            down(Offset(width * 0.01f, height * 0.5f))
            repeat(5) { moveBy(Offset(width * 0.05f, 0f), delayMillis = 16) }
            cancel()
        }
        assertPanel(open = false)
        swipe(0.01f, 0.5f, 200, 0)
        assertPanel(open = true)
        assertEquals(3L, channel())
        back()
        // A little further in, the same movement is the previous channel.
        swipe(0.1f, 0.5f, 200, 0)
        assertPanel(open = false)
        assertEquals(2L, channel())
    }

    @Config(qualifiers = ScreenshotHarness.PHONE_LANDSCAPE)
    @Test
    fun brightnessAndVolumeEdges_adjustUpAndDown_andChangeChannelSideways() {
        start(sideways.copy(brightnessVolumeGestures = true))
        for ((x, label) in listOf(0.15f to "Brightness", 0.85f to "Volume")) {
            picture().performTouchInput {
                down(Offset(width * x, height * 0.7f))
                repeat(5) { moveBy(Offset(0f, -height * 0.08f), delayMillis = 16) }
            }
            compose.waitForIdle()
            compose.onAllNodes(hasText(label, substring = true)).assertCountEquals(1)
            picture().performTouchInput { up() }
            settle()
            compose.onAllNodes(hasText(label, substring = true)).assertCountEquals(0)
            assertEquals(3L, channel())
        }
        swipe(0.15f, 0.5f, 160, 0)
        assertEquals(2L, channel())
        swipe(0.85f, 0.5f, -160, 0)
        assertEquals(3L, channel())
        swipe(0.5f, 0.8f, 0, -160)
        assertEquals("the middle still changes channel up and down", 4L, channel())
    }

    @Test
    fun portrait_thePictureAndThePageDoNotMoveEachOther() {
        start(Deterministic.copy(swipeUpDown = SwipeAction.OFF))
        val list = compose.onNode(hasScrollToIndexAction())
        fun scrolled() = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        val before = scrolled()
        swipeUp()
        swipeDown()
        assertEquals("swiping on the picture does not scroll the page", before, scrolled())
        runBlocking { graph.settings.update { it.copy(swipeUpDown = SwipeAction.CHANGE_CHANNEL) } }
        settle()
        list.performTouchInput { swipeBy(0.5f, 0.8f, 0, -200) }
        settle()
        assertTrue("the page scrolls", scrolled() > before)
        assertEquals("scrolling the page does not change the channel", 3L, channel())
    }

    @Test
    fun lockedChannel_asksForThePin_andNothingReactsBehindTheQuestion() {
        start(sideways.copy(parentalPinHash = ParentalPin.hash("1234"), restrictedCategories = setOf("music")))
        swipeLeft() // channel 4, Demo Music Hits
        assertEquals(3L, channel())
        compose.onAllNodes(hasText("This channel is locked")).assertCountEquals(1)
        compose.onAllNodes(isRoot()).onFirst().performTouchInput {
            val y = 100.dp.toPx()
            swipe(Offset(width * 0.3f, y), Offset(width * 0.8f, y), durationMillis = 200)
        }
        settle()
        assertEquals(3L, channel())
    }

    // --- without gestures -------------------------------------------------------------------------------------------

    @Test
    fun gesturesOff_onlyTheTapIsLeft() {
        start(sideways.copy(gesturesEnabled = false))
        swipeUp()
        swipeLeft()
        assertEquals(3L, channel())
        assertControls(visible = false)
        touch { click(center) }
        assertControls(visible = true)
    }

    @Test
    fun talkBack_hasAnActionForEverySwipe_whateverTheSettingsSay() {
        start(Deterministic.copy(gesturesEnabled = false))
        fun run(label: String) {
            val action = picture().fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
            compose.runOnUiThread { action.action() }
            settle()
        }
        run("Next channel")
        assertEquals(4L, channel())
        run("Previous channel")
        assertEquals(3L, channel())
        run("Channel list")
        assertTab("Channels")
        back()
        run("Program guide")
        assertTab("Guide")
        back()
        val click = picture().fetchSemanticsNode().config[SemanticsActions.OnClick]
        assertEquals("Show controls", click.label)
        compose.runOnUiThread { click.action?.invoke() }
        settle()
        assertControls(visible = true)
    }
}
