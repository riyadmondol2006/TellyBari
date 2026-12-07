package com.riyadm.tellybari.feature.mobile.screenshot

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.MotionPreference
import com.riyadm.tellybari.core.model.StartupBehavior
import com.riyadm.tellybari.feature.mobile.MobileApp
import com.riyadm.tellybari.feature.mobile.player.LocalVideoEnabled
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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

    private fun launch(graph: FakeGraph) {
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

    private fun graph(settings: AppSettings = Deterministic, history: List<Long> = listOf(1, 2)) =
        FakeGraph(settings = settings, historyIds = history)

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

    companion object {
        const val PHONE = "w411dp-h914dp-xxhdpi"
        const val TABLET_LANDSCAPE = "w1280dp-h800dp-land-xhdpi"
        private val Deterministic = AppSettings(motion = MotionPreference.REDUCED)

        /** Up to 2 % of pixels may differ (clock labels in the guide, banner and cards). */
        private val Options = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.02f))
    }
}
