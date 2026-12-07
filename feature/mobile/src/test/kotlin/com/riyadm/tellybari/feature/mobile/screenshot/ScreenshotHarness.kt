package com.riyadm.tellybari.feature.mobile.screenshot

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.MotionPreference
import com.riyadm.tellybari.feature.mobile.MobileApp
import com.riyadm.tellybari.feature.mobile.player.LocalVideoEnabled
import org.junit.Before
import org.junit.Rule
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLooper
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Shared set-up of the mobile screenshot tests: renders the real [MobileApp] against [FakeGraph] (Robolectric native
 * graphics + Roborazzi) and offers the taps the tests need. Subclasses carry the Robolectric `@Config`.
 */
abstract class ScreenshotHarness {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun fixTimeZone() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    /** [overlay] is drawn after the app inside the same theme (e.g. the shared update prompt, a dialog window). */
    protected fun launch(graph: FakeGraph, fontScale: Float = 1f, overlay: @Composable () -> Unit = {}) {
        RuntimeEnvironment.setFontScale(fontScale)
        TestApp.current = graph
        compose.setContent {
            val settings by graph.settings.settings.collectAsState()
            CompositionLocalProvider(LocalVideoEnabled provides false) {
                TellyBariTheme(settings = settings, isTv = false) {
                    MobileApp()
                    overlay()
                }
            }
        }
        settle()
    }

    protected fun settle() {
        repeat(6) {
            ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(300)
        }
        compose.waitForIdle()
    }

    protected fun openTab(label: String) {
        compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        settle()
    }

    protected fun capture(name: String) =
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png", roborazziOptions = Options)

    /** Whole screen, including sheet/dialog windows. */
    @OptIn(ExperimentalRoborazziApi::class)
    protected fun captureScreen(name: String) =
        captureScreenRoboImage("src/test/screenshots/$name.png", roborazziOptions = Options)

    protected fun click(text: String) {
        compose.onAllNodes(hasText(text)).onFirst().performClick()
        settle()
    }

    protected fun clickDescribed(description: String) {
        compose.onAllNodes(hasContentDescription(description)).onFirst().performClick()
        settle()
    }

    /**
     * A row of a settings page or sheet (a scrolling column): scroll it into view first. Navigation tabs with the
     * same label ("Channels") are skipped.
     */
    protected fun clickRow(text: String) {
        val notTab = !SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        compose.onAllNodes(hasText(text) and notTab).onFirst().performScrollTo().performClick()
        settle()
    }

    /** A channel in the Live TV lineup (a lazy list): bring it on screen, then tap it. */
    protected fun tapLineupChannel(name: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(name))
        settle()
        click(name)
    }

    /**
     * Numbers are written 0–9 in every language: no text on screen (all windows, sheets included) may contain a
     * Bengali digit (০–৯). Bengali UI strings themselves contain none, so any hit is a number formatted in Bengali.
     */
    protected fun assertNoBengaliDigits() {
        val bengaliDigit = SemanticsMatcher("text with a Bengali digit") { node ->
            val texts = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                listOfNotNull(node.config.getOrNull(SemanticsProperties.EditableText)?.text)
            texts.any { text -> text.any { it in '০'..'৯' } }
        }
        compose.onAllNodes(bengaliDigit, useUnmergedTree = true).assertCountEquals(0)
    }

    /** How many LIVE badges are on screen (their spoken label is [liveLabel]). */
    protected fun liveBadges(liveLabel: String = "Live") =
        compose.onAllNodes(hasContentDescription(liveLabel, substring = false), useUnmergedTree = true)

    protected fun graph(settings: AppSettings = Deterministic, history: List<Long> = listOf(1, 2), failing: Set<Long> = emptySet()) =
        FakeGraph(settings = settings, historyIds = history, failingChannelIds = failing)

    companion object {
        const val PHONE = "w411dp-h914dp-xxhdpi"
        const val PHONE_LANDSCAPE = "w914dp-h411dp-land-xxhdpi"
        const val TABLET_LANDSCAPE = "w1280dp-h800dp-land-xhdpi"

        /** A small phone (5" class, 360 × 640 dp). */
        const val SMALL_PHONE = "w360dp-h640dp-xhdpi"
        const val TABLET_PORTRAIT = "w800dp-h1280dp-port-xhdpi"

        val Deterministic = AppSettings(motion = MotionPreference.REDUCED)

        /** Up to 2 % of pixels may differ (clock labels in the guide, banner and cards). */
        val Options = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.02f))
    }
}
