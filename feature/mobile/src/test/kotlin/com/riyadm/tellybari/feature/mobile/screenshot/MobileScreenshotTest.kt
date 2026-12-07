package com.riyadm.tellybari.feature.mobile.screenshot

import android.Manifest
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.MotionPreference
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.StartupBehavior
import com.riyadm.tellybari.feature.mobile.MobileApp
import com.riyadm.tellybari.feature.mobile.player.LocalVideoEnabled
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Renders the real [MobileApp] (all ViewModels, real layout) against [FakeGraph] with synthetic data, at Pixel-6
 * size, to PNG (Robolectric native graphics + Roborazzi). The video area is black (no Media3 player in tests).
 *
 *   ./gradlew :feature:mobile:testDebugUnitTest -Proborazzi.record=true   # write src/test/screenshots/
 *   ./gradlew :feature:mobile:testDebugUnitTest -Proborazzi.verify=true   # compare against them
 *
 * Reduced motion keeps renders deterministic. Guide data is generated around the real current time (the ViewModels
 * use the wall clock), so clock labels differ between runs: comparisons allow a small changed-pixel share for them.
 *
 * Large text: the main screens are also rendered at system font scale 1.3, 1.5 and 2.0 (`*_font13/15/20`), where
 * nothing essential may clip, overlap or disappear. Sheets are separate windows, so those tests capture the screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = TestApp::class, qualifiers = MobileScreenshotTest.PHONE)
class MobileScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun fixTimeZone() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    private fun launch(graph: FakeGraph, fontScale: Float = 1f) {
        RuntimeEnvironment.setFontScale(fontScale)
        TestApp.current = graph
        compose.setContent {
            val settings by graph.settings.settings.collectAsState()
            CompositionLocalProvider(LocalVideoEnabled provides false) {
                TellyBariTheme(settings = settings, isTv = false) { MobileApp() }
            }
        }
        settle()
    }

    private fun settle() {
        repeat(6) {
            ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(300)
        }
        compose.waitForIdle()
    }

    private fun openTab(label: String) {
        compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        settle()
    }

    private fun capture(name: String) =
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png", roborazziOptions = Options)

    /** Whole screen, including sheet/dialog windows. */
    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureScreen(name: String) = captureScreenRoboImage("src/test/screenshots/$name.png", roborazziOptions = Options)

    private fun click(text: String) {
        compose.onAllNodes(hasText(text)).onFirst().performClick()
        settle()
    }

    /** A row of a settings page (a scrolling column): scroll it into view first. */
    private fun clickRow(text: String) {
        compose.onAllNodes(hasText(text)).onFirst().performScrollTo().performClick()
        settle()
    }

    /** A channel in the Live TV lineup (a lazy list): bring it on screen, then tap it. */
    private fun tapLineupChannel(name: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(name))
        settle()
        click(name)
    }

    private fun graph(settings: AppSettings = Deterministic, history: List<Long> = listOf(1, 2), failing: Set<Long> = emptySet()) =
        FakeGraph(settings = settings, historyIds = history, failingChannelIds = failing)

    @Test
    fun liveTv_phone() {
        launch(graph())
        capture("live_tv_phone")
    }

    @Test
    fun channels_phone() {
        launch(graph())
        openTab("Channels")
        capture("channels_phone")
    }

    @Test
    fun favorites_phone() {
        launch(graph())
        openTab("Favorites")
        capture("favorites_phone")
    }

    @Test
    fun guide_phone() {
        launch(graph())
        openTab("Guide")
        capture("guide_phone")
    }

    @Test
    fun more_phone() {
        launch(graph())
        openTab("More")
        capture("more_phone")
    }

    @Test
    fun home_phone() {
        launch(graph(settings = Deterministic.copy(startupBehavior = StartupBehavior.HOME)))
        capture("home_phone")
    }

    @Test
    fun startupLoading_phone() {
        launch(FakeGraph(channelList = emptyList(), hangOnRefresh = true, settings = Deterministic))
        capture("startup_loading_phone")
    }

    @Test
    fun startupNoWorkingChannel_phone() {
        launch(graph(history = emptyList()))
        capture("startup_no_working_channel_phone")
    }

    @Test
    fun liveTv_simpleMode_phone() {
        launch(graph(settings = Deterministic.copy(simpleMode = true)))
        capture("live_tv_simple_mode_phone")
    }

    @Config(qualifiers = "bn-" + PHONE)
    @Test
    fun liveTv_bengali_phone() {
        launch(graph())
        capture("live_tv_bengali_phone")
    }

    @Config(qualifiers = TABLET_LANDSCAPE)
    @Test
    fun liveTv_tabletLandscape() {
        launch(graph())
        capture("live_tv_tablet_landscape")
    }

    // --- Large text (system font scale 1.3 and 2.0) ----------------------------------------------------------------

    @Test
    fun liveTv_phone_font13() {
        launch(graph(), fontScale = 1.3f)
        capture("live_tv_phone_font13")
    }

    @Test
    fun liveTv_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        capture("live_tv_phone_font20")
    }

    @Test
    fun liveTv_phone_font15() {
        launch(graph(), fontScale = 1.5f)
        capture("live_tv_phone_font15")
    }

    @Test
    fun channels_phone_font15() {
        launch(graph(), fontScale = 1.5f)
        openTab("Channels")
        capture("channels_phone_font15")
    }

    @Test
    fun guide_phone_font15() {
        launch(graph(), fontScale = 1.5f)
        openTab("Guide")
        capture("guide_phone_font15")
    }

    @Test
    fun liveTv_simpleMode_phone_font20() {
        launch(graph(settings = Deterministic.copy(simpleMode = true)), fontScale = 2.0f)
        capture("live_tv_simple_mode_phone_font20")
    }

    @Test
    fun channels_phone_font13() {
        launch(graph(), fontScale = 1.3f)
        openTab("Channels")
        capture("channels_phone_font13")
    }

    @Test
    fun channels_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("Channels")
        capture("channels_phone_font20")
    }

    @Test
    fun favorites_phone_font13() {
        launch(graph(), fontScale = 1.3f)
        openTab("Favorites")
        capture("favorites_phone_font13")
    }

    @Test
    fun favorites_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("Favorites")
        capture("favorites_phone_font20")
    }

    /** Large text: the guide opens as the Agenda (one channel, one day). */
    @Test
    fun guide_phone_font13() {
        launch(graph(), fontScale = 1.3f)
        openTab("Guide")
        capture("guide_phone_font13")
    }

    @Test
    fun guide_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("Guide")
        capture("guide_phone_font20")
    }

    /** The grid at 2.0 (chosen with the toggle): taller rows, wider channel column, two-line names. */
    @Test
    fun guideGrid_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("Guide")
        click("Grid")
        capture("guide_grid_phone_font20")
    }

    @Test
    fun guideAgenda_phone() {
        launch(graph())
        openTab("Guide")
        click("Agenda")
        capture("guide_agenda_phone")
    }

    @Test
    fun more_phone_font13() {
        launch(graph(), fontScale = 1.3f)
        openTab("More")
        capture("more_phone_font13")
    }

    @Test
    fun more_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("More")
        capture("more_phone_font20")
    }

    @Test
    fun startupNoWorkingChannel_phone_font20() {
        launch(graph(history = emptyList()), fontScale = 2.0f)
        capture("startup_no_working_channel_phone_font20")
    }

    @Config(qualifiers = "bn-" + PHONE)
    @Test
    fun liveTv_bengali_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        capture("live_tv_bengali_phone_font20")
    }

    @Config(qualifiers = TABLET_LANDSCAPE)
    @Test
    fun liveTv_tabletLandscape_font20() {
        launch(graph(), fontScale = 2.0f)
        capture("live_tv_tablet_landscape_font20")
    }

    @Config(qualifiers = PHONE_LANDSCAPE)
    @Test
    fun channels_phoneLandscape_font20() {
        // Live TV held sideways is fullscreen video (no navigation), so start on the channel list.
        launch(graph(settings = Deterministic.copy(startupBehavior = StartupBehavior.CHANNEL_LIST)), fontScale = 2.0f)
        capture("channels_phone_landscape_font20")
    }

    @Config(qualifiers = PHONE_LANDSCAPE)
    @Test
    fun guide_phoneLandscape_font20() {
        launch(graph(settings = Deterministic.copy(startupBehavior = StartupBehavior.CHANNEL_LIST)), fontScale = 2.0f)
        openTab("Guide")
        capture("guide_phone_landscape_font20")
    }

    // --- Elderly-friendliness states ---------------------------------------------------------------------------------

    /** Simple Mode: a channel fails → plain message, "Going to the next channel in N…", "Tap to stay", three actions. */
    @Test
    fun failedChannel_simpleMode_phone() {
        launch(graph(settings = Deterministic.copy(simpleMode = true), failing = setOf(4)))
        tapLineupChannel("Demo Music Hits")
        capture("failed_channel_simple_mode_phone")
    }

    @Test
    fun failedChannel_simpleMode_phone_font20() {
        launch(graph(settings = Deterministic.copy(simpleMode = true), failing = setOf(4)), fontScale = 2.0f)
        tapLineupChannel("Demo Music Hits")
        capture("failed_channel_simple_mode_phone_font20")
    }

    @Test
    fun accessibility_simpleMode_phone() {
        launch(graph(settings = Deterministic.copy(simpleMode = true)))
        openTab("More")
        clickRow("Accessibility")
        capture("accessibility_simple_mode_phone")
    }

    @Test
    fun channelLists_phone_font13() {
        val sources = listOf(
            PlaylistSource(
                PlaylistSource.DEFAULT_ID,
                PlaylistSource.DEFAULT_NAME,
                PlaylistSource.DEFAULT_URL,
                isBuiltIn = true,
                lastSuccessAt = 2_000,
                lastAttemptAt = 1_000,
                channelCount = 11_423,
            ),
            PlaylistSource(2, "Demo family list", "https://lists.example.invalid/family.m3u", lastSuccessAt = null, lastAttemptAt = 1_000),
            PlaylistSource(3, "Demo new list", "https://lists.example.invalid/new.m3u"),
        )
        launch(FakeGraph(settings = Deterministic, historyIds = listOf(1, 2), playlistSources = sources), fontScale = 1.3f)
        openTab("More")
        clickRow("Advanced")
        clickRow("Extra channel lists")
        capture("channel_lists_phone_font13")
    }

    /** Remind me on Android 13+ without the notification permission: one plain sentence first, Continue / Not now. */
    @Test
    fun reminderLeadIn_phone() {
        launch(graph())
        openTab("Guide")
        click("Agenda")
        compose.onAllNodes(hasText("Top 20")).onFirst().performClick()
        settle()
        click("Remind me")
        captureScreen("reminder_lead_in_phone")
    }

    /** With permission: the confirmation appears inside the sheet, not in a snackbar under its scrim. */
    @Test
    fun reminderSet_phone() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        launch(graph())
        openTab("Guide")
        click("Agenda")
        compose.onAllNodes(hasText("Top 20")).onFirst().performClick()
        settle()
        click("Remind me")
        captureScreen("reminder_set_phone")
    }

    companion object {
        const val PHONE = "w411dp-h914dp-xxhdpi"
        const val PHONE_LANDSCAPE = "w914dp-h411dp-land-xxhdpi"
        const val TABLET_LANDSCAPE = "w1280dp-h800dp-land-xhdpi"
        private val Deterministic = AppSettings(motion = MotionPreference.REDUCED)

        /** Up to 2 % of pixels may differ (clock labels in the guide, banner and cards). */
        private val Options = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.02f))
    }
}
