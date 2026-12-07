package com.riyadm.tellybari.feature.mobile.screenshot

import android.Manifest
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.StartupBehavior
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.feature.mobile.MobileApp
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
@Config(sdk = [36], application = TestApp::class, qualifiers = ScreenshotHarness.PHONE)
class MobileScreenshotTest : ScreenshotHarness() {
    @Test
    fun liveTv_phone() {
        launch(graph())
        // The card shows the channel, so the banner on the video does not repeat it; LIVE (playing) is on the card.
        liveBadges().assertCountEquals(1)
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
        // "Not working right now": no LIVE anywhere (it would contradict the message).
        liveBadges().assertCountEquals(0)
        capture("failed_channel_simple_mode_phone")
    }

    @Test
    fun failedChannel_simpleMode_phone_font20() {
        launch(graph(settings = Deterministic.copy(simpleMode = true), failing = setOf(4)), fontScale = 2.0f)
        tapLineupChannel("Demo Music Hits")
        capture("failed_channel_simple_mode_phone_font20")
    }

    /** Bengali: the countdown and "minutes left" use 0–9 like the times and channel numbers next to them. */
    @Config(qualifiers = "bn-" + PHONE)
    @Test
    fun failedChannel_simpleMode_bengali_phone() {
        launch(graph(settings = Deterministic.copy(simpleMode = true), failing = setOf(4)))
        tapLineupChannel("Demo Music Hits")
        assertNoBengaliDigits()
        capture("failed_channel_simple_mode_bengali_phone")
    }

    /**
     * Bengali: every number the phone interface writes into a sentence is in 0–9 — Live TV (minutes left), the sleep
     * timer sheet, the category picker's channel counts, Settings › Channels and › Playback.
     */
    @Config(qualifiers = "bn-" + PHONE)
    @Test
    fun bengali_numbersUseLatinDigits() {
        // Not vacuous: Android itself writes %d in Bengali digits here (the cause of the problem).
        val resources = RuntimeEnvironment.getApplication().resources
        assertTrue(resources.getString(UiR.string.program_minutes_left, 36).contains('৩'))
        launch(graph(settings = Deterministic.copy(showCategories = true))) // the category picker's counts
        assertNoBengaliDigits()
        clickRow("স্লিপ টাইমার")
        assertNoBengaliDigits()
        Espresso.pressBack()
        settle()
        openTab("চ্যানেল")
        click("বিভাগ")
        assertNoBengaliDigits()
        Espresso.pressBack()
        settle()
        openTab("আরও")
        clickRow("চ্যানেল")
        assertNoBengaliDigits()
        Espresso.pressBack()
        settle()
        clickRow("ভিডিও চালানো")
        assertNoBengaliDigits()
    }

    @Test
    fun accessibility_simpleMode_phone() {
        launch(graph(settings = Deterministic.copy(simpleMode = true)))
        openTab("More")
        clickRow("Easier to see and use")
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
}
