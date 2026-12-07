package com.riyadm.tellybari.feature.mobile.screenshot

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Review 5: phone Simple Mode was hardly different from the normal Live TV. Now: four large quick actions in two rows
 * (Favorite, Program guide, Sleep timer, Simple Mode), Favorites / All channels as two buttons instead of a scrolling chip
 * row, no "1080p" badge, larger card text and rows — and what was left out is still one tap away in Options (⋮).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = TestApp::class, qualifiers = ScreenshotHarness.PHONE)
class SimpleModePhoneTest : ScreenshotHarness() {
    private val simple = Deterministic.copy(simpleMode = true)

    /** Nodes that scroll sideways (a horizontally scrolling row of tiles or chips). */
    private val scrollsSideways = SemanticsMatcher("scrolls sideways") { node ->
        val range = node.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)
        range != null && range.maxValue() > 0f
    }

    /** The quality badge (spoken "Quality: 1080p"; its text is not in the semantics tree). */
    private fun quality() = compose.onAllNodes(hasContentDescription("Quality: 1080p"), useUnmergedTree = true)

    @Test
    fun liveTv_noSidewaysRows_noQualityBadge_essentialActions() {
        launch(graph(settings = simple))
        compose.onAllNodes(scrollsSideways).assertCountEquals(0)
        quality().assertCountEquals(0)
        for (label in listOf("Remove from Favorites", "Program guide", "Sleep timer", "Simple Mode", "All channels")) {
            compose.onNode(hasText(label)).assertExists()
        }
        compose.onNode(hasText("Favorites") and isSelected()).assertExists()
        // Left out of the tiles: Audio, Subtitles, Picture size, Channel info, Last channel.
        for (label in listOf("Audio", "Subtitles", "Picture size", "Channel info", "Last channel")) {
            compose.onAllNodes(hasText(label)).assertCountEquals(0)
        }
    }

    @Test
    fun liveTv_normalModeStillHasTheFullRows() {
        launch(graph())
        quality().assertCountEquals(1)
        assertTrue("tiles and chips scroll", compose.onAllNodes(scrollsSideways).fetchSemanticsNodes().size >= 2)
    }

    @Test
    fun liveTv_subtitlesAndChannelInfoStayInOptions() {
        launch(graph(settings = simple))
        compose.onRoot().performTouchInput { this.click(Offset(centerX, 100.dp.toPx())) }
        settle()
        clickDescribed("More options")
        compose.onNode(hasText("Subtitles")).assertExists()
        compose.onNode(hasText("Channel info")).assertExists()
        compose.onNode(hasText("Last channel")).assertExists()
    }

    @Test
    fun liveTv_simpleMode_phone_font13() {
        launch(graph(settings = simple), fontScale = 1.3f)
        capture("live_tv_simple_mode_phone_font13")
    }

    @Test
    fun guide_simpleMode_phone() {
        launch(graph(settings = simple))
        openTab("Guide")
        capture("guide_simple_mode_phone")
    }

    @Test
    fun channels_simpleMode_phone() {
        launch(graph(settings = simple))
        openTab("Channels")
        capture("channels_simple_mode_phone")
    }

    @Config(qualifiers = ScreenshotHarness.TABLET_LANDSCAPE)
    @Test
    fun liveTv_simpleMode_tabletLandscape() {
        launch(graph(settings = simple))
        capture("live_tv_simple_mode_tablet_landscape")
    }

    @Config(qualifiers = ScreenshotHarness.SMALL_PHONE)
    @Test
    fun liveTv_simpleMode_smallPhone() {
        launch(graph(settings = simple))
        capture("live_tv_simple_mode_small_phone")
    }
}
