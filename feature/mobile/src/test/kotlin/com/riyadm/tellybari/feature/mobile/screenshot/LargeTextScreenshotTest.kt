package com.riyadm.tellybari.feature.mobile.screenshot

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import com.riyadm.tellybari.core.model.AppUpdate
import com.riyadm.tellybari.core.model.StartupBehavior
import com.riyadm.tellybari.core.model.UpdateState
import com.riyadm.tellybari.core.ui.update.UpdatePrompt
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Large system font sizes (1.3, 1.5 and 2.0) beyond the main screens in [MobileScreenshotTest]: fullscreen controls,
 * the channel panel, sheets, dialogs (including the shared update prompt), every settings page, Home, start-up, a
 * small phone (360 × 640 dp), a portrait tablet, and Bengali. At every size nothing may overlap, nothing important
 * may be cut mid-line and every control must stay reachable. Sheets and dialogs are separate windows, so those
 * tests capture the whole screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = TestApp::class, qualifiers = ScreenshotHarness.PHONE)
class LargeTextScreenshotTest : ScreenshotHarness() {

    /** Taps the inline (portrait) video so its controls show. */
    private fun tapInlineVideo() {
        compose.onRoot().performTouchInput { this.click(Offset(centerX, 100.dp.toPx())) }
        settle()
    }

    /** Taps the fullscreen video so its controls show. */
    private fun tapFullscreenVideo() {
        compose.onRoot().performTouchInput { this.click(Offset(centerX, height * 0.3f)) }
        settle()
    }

    private fun openOptionsSheet(moreOptions: String = "More options") {
        tapInlineVideo()
        clickDescribed(moreOptions)
    }

    // --- Fullscreen (phone held sideways) ----------------------------------------------------------------------------

    @Config(qualifiers = PHONE_LANDSCAPE)
    @Test
    fun fullscreenControls_phoneLandscape_font20() {
        launch(graph(), fontScale = 2.0f)
        tapFullscreenVideo()
        capture("fullscreen_controls_phone_landscape_font20")
    }

    @Config(qualifiers = "bn-" + PHONE_LANDSCAPE)
    @Test
    fun fullscreenControls_bengali_phoneLandscape_font20() {
        launch(graph(), fontScale = 2.0f)
        tapFullscreenVideo()
        capture("fullscreen_controls_bengali_phone_landscape_font20")
    }

    @Config(qualifiers = PHONE_LANDSCAPE)
    @Test
    fun channelPanel_phoneLandscape_font20() {
        launch(graph(), fontScale = 2.0f)
        tapFullscreenVideo()
        click("Channels")
        capture("channel_panel_phone_landscape_font20")
    }

    /** For comparison: at the default text size the stacked panel fits a phone held sideways. */
    @Config(qualifiers = PHONE_LANDSCAPE)
    @Test
    fun failedChannel_fullscreen_phoneLandscape() {
        launch(graph(failing = setOf(1)))
        capture("failed_channel_fullscreen_phone_landscape")
    }

    @Config(qualifiers = PHONE_LANDSCAPE)
    @Test
    fun failedChannel_fullscreen_phoneLandscape_font20() {
        launch(graph(failing = setOf(1)), fontScale = 2.0f)
        capture("failed_channel_fullscreen_phone_landscape_font20")
    }

    // --- Sheets --------------------------------------------------------------------------------------------------------

    @Test
    fun optionsSheet_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openOptionsSheet()
        captureScreen("options_sheet_phone_font20")
    }

    @Test
    fun sleepSheet_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openOptionsSheet()
        clickRow("Sleep timer")
        captureScreen("sleep_sheet_phone_font20")
    }

    @Test
    fun nowNextSheet_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openOptionsSheet()
        clickRow("Program guide")
        captureScreen("now_next_sheet_phone_font20")
    }

    @Test
    fun channelInfoSheet_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openOptionsSheet()
        clickRow("Channel info")
        captureScreen("channel_info_sheet_phone_font20")
    }

    @Test
    fun channelActionsSheet_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("Channels")
        compose.onAllNodes(hasText("Demo Sports One")).onFirst().performTouchInput { longClick() }
        settle()
        captureScreen("channel_actions_sheet_phone_font20")
    }

    @Test
    fun programSheet_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("Guide")
        click("Details")
        captureScreen("program_sheet_phone_font20")
    }

    @Config(qualifiers = "bn-" + PHONE)
    @Test
    fun optionsSheet_bengali_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openOptionsSheet(moreOptions = "আরও অপশন")
        captureScreen("options_sheet_bengali_phone_font20")
    }

    // --- Dialogs -------------------------------------------------------------------------------------------------------

    @Test
    fun exitDialog_phone_font20() {
        launch(graph(settings = Deterministic.copy(confirmExit = true)), fontScale = 2.0f)
        Espresso.pressBack()
        settle()
        captureScreen("exit_dialog_phone_font20")
    }

    @Test
    fun pinDialog_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("More")
        clickRow("Parental controls")
        clickRow("Set a PIN")
        captureScreen("pin_dialog_phone_font20")
    }

    @Test
    fun newGroupDialog_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("Favorites")
        click("New group") // the chip opens Manage groups
        compose.onAllNodes(hasText("New group")).onLast().performClick() // the sheet's button opens the dialog
        settle()
        captureScreen("new_group_dialog_phone_font20")
    }

    @Test
    fun updateDialog_phone_font20() {
        val graph = FakeGraph(settings = Deterministic, historyIds = listOf(1, 2), updateState = UpdateState.Available(DemoUpdate))
        launch(graph, fontScale = 2.0f) { UpdatePrompt(graph.updates, allowed = true) }
        captureScreen("update_dialog_phone_font20")
    }

    @Config(qualifiers = "bn-" + PHONE)
    @Test
    fun updateDialog_bengali_phone_font20() {
        val graph = FakeGraph(settings = Deterministic, historyIds = listOf(1, 2), updateState = UpdateState.Available(DemoUpdate))
        launch(graph, fontScale = 2.0f) { UpdatePrompt(graph.updates, allowed = true) }
        captureScreen("update_dialog_bengali_phone_font20")
    }

    @Config(qualifiers = PHONE_LANDSCAPE)
    @Test
    fun updateDialog_phoneLandscape_font20() {
        val graph = FakeGraph(
            settings = Deterministic.copy(startupBehavior = StartupBehavior.CHANNEL_LIST),
            historyIds = listOf(1, 2),
            updateState = UpdateState.Available(DemoUpdate),
        )
        launch(graph, fontScale = 2.0f) { UpdatePrompt(graph.updates, allowed = true) }
        captureScreen("update_dialog_phone_landscape_font20")
    }

    // --- More / Settings pages ------------------------------------------------------------------------------------------

    private fun settingsPage(row: String, name: String) {
        launch(graph(), fontScale = 2.0f)
        openTab("More")
        clickRow(row)
        capture(name)
    }

    @Test
    fun settingsGeneral_phone_font20() = settingsPage("General", "settings_general_phone_font20")

    @Test
    fun settingsPlayback_phone_font20() = settingsPage("Playback", "settings_playback_phone_font20")

    @Test
    fun settingsChannels_phone_font20() = settingsPage("Channels", "settings_channels_phone_font20")

    @Test
    fun settingsAppearance_phone_font20() = settingsPage("Appearance", "settings_appearance_phone_font20")

    @Test
    fun settingsAccessibility_phone_font20() = settingsPage("Easier to see and use", "settings_accessibility_phone_font20")

    @Test
    fun settingsGestures_phone_font20() = settingsPage("Touch gestures", "settings_gestures_phone_font20")

    @Test
    fun settingsGuide_phone_font20() = settingsPage("Program guide", "settings_guide_phone_font20")

    @Test
    fun settingsParental_phone_font20() = settingsPage("Parental controls", "settings_parental_phone_font20")

    @Test
    fun settingsAdvanced_phone_font20() = settingsPage("Advanced", "settings_advanced_phone_font20")

    @Test
    fun settingsAbout_phone_font20() {
        val graph = FakeGraph(settings = Deterministic, historyIds = listOf(1, 2), updateState = UpdateState.UpToDate)
        launch(graph, fontScale = 2.0f)
        openTab("More")
        clickRow("About")
        capture("settings_about_phone_font20")
    }

    @Config(qualifiers = "bn-" + PHONE)
    @Test
    fun settingsGeneral_bengali_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("আরও")
        clickRow("সাধারণ")
        capture("settings_general_bengali_phone_font20")
    }

    // --- Other phone screens -------------------------------------------------------------------------------------------

    @Test
    fun home_phone_font20() {
        launch(graph(settings = Deterministic.copy(startupBehavior = StartupBehavior.HOME)), fontScale = 2.0f)
        capture("home_phone_font20")
    }

    @Test
    fun startupLoading_phone_font20() {
        launch(FakeGraph(channelList = emptyList(), hangOnRefresh = true, settings = Deterministic), fontScale = 2.0f)
        capture("startup_loading_phone_font20")
    }

    @Test
    fun favoritesEditOrder_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("Favorites")
        click("Edit order")
        capture("favorites_edit_order_phone_font20")
    }

    @Test
    fun liveTv_simpleMode_phone_font15() {
        launch(graph(settings = Deterministic.copy(simpleMode = true)), fontScale = 1.5f)
        capture("live_tv_simple_mode_phone_font15")
    }

    // --- Bengali -------------------------------------------------------------------------------------------------------

    @Config(qualifiers = "bn-" + PHONE)
    @Test
    fun liveTv_bengali_phone_font13() {
        launch(graph(), fontScale = 1.3f)
        capture("live_tv_bengali_phone_font13")
    }

    @Config(qualifiers = "bn-" + PHONE)
    @Test
    fun liveTv_bengali_phone_font15() {
        launch(graph(), fontScale = 1.5f)
        capture("live_tv_bengali_phone_font15")
    }

    @Config(qualifiers = "bn-" + PHONE)
    @Test
    fun channels_bengali_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("চ্যানেল")
        capture("channels_bengali_phone_font20")
    }

    @Config(qualifiers = "bn-" + PHONE)
    @Test
    fun favorites_bengali_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("প্রিয়")
        capture("favorites_bengali_phone_font20")
    }

    @Config(qualifiers = "bn-" + PHONE)
    @Test
    fun guide_bengali_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("সূচি")
        capture("guide_bengali_phone_font20")
    }

    @Config(qualifiers = "bn-" + PHONE)
    @Test
    fun more_bengali_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("আরও")
        capture("more_bengali_phone_font20")
    }

    // --- Small phone (360 × 640 dp) ------------------------------------------------------------------------------------

    @Config(qualifiers = SMALL_PHONE)
    @Test
    fun liveTv_smallPhone() {
        launch(graph())
        capture("live_tv_small_phone")
    }

    @Config(qualifiers = SMALL_PHONE)
    @Test
    fun liveTv_smallPhone_font13() {
        launch(graph(), fontScale = 1.3f)
        capture("live_tv_small_phone_font13")
    }

    @Config(qualifiers = SMALL_PHONE)
    @Test
    fun liveTv_smallPhone_font15() {
        launch(graph(), fontScale = 1.5f)
        capture("live_tv_small_phone_font15")
    }

    @Config(qualifiers = SMALL_PHONE)
    @Test
    fun liveTv_smallPhone_font20() {
        launch(graph(), fontScale = 2.0f)
        capture("live_tv_small_phone_font20")
    }

    /** The information fills the list: "Channel list ⌄" under it scrolls down to the playing channel. */
    @Config(qualifiers = SMALL_PHONE)
    @Test
    fun liveTv_smallPhone_font20_channelList() {
        launch(graph(), fontScale = 2.0f)
        clickDescribed("Scroll down to the channel list")
        capture("live_tv_small_phone_font20_channel_list")
    }

    /** The information is scrolled away: after Next the banner on the video names the channel (up to two lines). */
    @Config(qualifiers = SMALL_PHONE)
    @Test
    fun liveTv_smallPhone_font20_nextWithBanner() {
        launch(graph(), fontScale = 2.0f)
        clickDescribed("Scroll down to the channel list")
        clickDescribed("Next channel")
        capture("live_tv_small_phone_font20_next_banner")
    }

    @Config(qualifiers = SMALL_PHONE)
    @Test
    fun liveTv_simpleMode_smallPhone_font20() {
        launch(graph(settings = Deterministic.copy(simpleMode = true)), fontScale = 2.0f)
        capture("live_tv_simple_mode_small_phone_font20")
    }

    @Config(qualifiers = "bn-" + SMALL_PHONE)
    @Test
    fun liveTv_bengali_smallPhone_font20() {
        launch(graph(), fontScale = 2.0f)
        capture("live_tv_bengali_small_phone_font20")
    }

    @Config(qualifiers = SMALL_PHONE)
    @Test
    fun failedChannel_simpleMode_smallPhone_font20() {
        launch(graph(settings = Deterministic.copy(simpleMode = true), failing = setOf(4)), fontScale = 2.0f)
        tapLineupChannel("Demo Music Hits")
        capture("failed_channel_simple_mode_small_phone_font20")
    }

    @Config(qualifiers = SMALL_PHONE)
    @Test
    fun channels_smallPhone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("Channels")
        capture("channels_small_phone_font20")
    }

    @Config(qualifiers = SMALL_PHONE)
    @Test
    fun guide_smallPhone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("Guide")
        capture("guide_small_phone_font20")
    }

    @Config(qualifiers = SMALL_PHONE)
    @Test
    fun more_smallPhone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("More")
        capture("more_small_phone_font20")
    }

    @Config(qualifiers = SMALL_PHONE)
    @Test
    fun favorites_smallPhone_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("Favorites")
        capture("favorites_small_phone_font20")
    }

    // --- Tablets -------------------------------------------------------------------------------------------------------

    @Config(qualifiers = TABLET_PORTRAIT)
    @Test
    fun liveTv_tabletPortrait_font20() {
        launch(graph(), fontScale = 2.0f)
        capture("live_tv_tablet_portrait_font20")
    }

    @Config(qualifiers = TABLET_LANDSCAPE)
    @Test
    fun liveTv_tabletLandscape_font15() {
        launch(graph(), fontScale = 1.5f)
        capture("live_tv_tablet_landscape_font15")
    }

    @Config(qualifiers = "bn-" + TABLET_LANDSCAPE)
    @Test
    fun liveTv_bengali_tabletLandscape_font20() {
        launch(graph(settings = Deterministic.copy(simpleMode = true)), fontScale = 2.0f)
        capture("live_tv_bengali_simple_mode_tablet_landscape_font20")
    }

    @Config(qualifiers = TABLET_LANDSCAPE)
    @Test
    fun guide_tabletLandscape_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("Guide")
        capture("guide_tablet_landscape_font20")
    }

    /** The guide grid on a tablet (review 5: grid text in list sizes), at the default text size and at 2.0. */
    @Config(qualifiers = TABLET_LANDSCAPE)
    @Test
    fun guideGrid_tabletLandscape() {
        launch(graph())
        openTab("Guide")
        capture("guide_grid_tablet_landscape")
    }

    @Config(qualifiers = TABLET_LANDSCAPE)
    @Test
    fun guideGrid_tabletLandscape_font20() {
        launch(graph(), fontScale = 2.0f)
        openTab("Guide")
        click("Grid")
        capture("guide_grid_tablet_landscape_font20")
    }

    // --- Phone held sideways (not Live TV, which is fullscreen video there) --------------------------------------------

    @Config(qualifiers = PHONE_LANDSCAPE)
    @Test
    fun favorites_phoneLandscape_font20() {
        launch(graph(settings = Deterministic.copy(startupBehavior = StartupBehavior.CHANNEL_LIST)), fontScale = 2.0f)
        openTab("Favorites")
        capture("favorites_phone_landscape_font20")
    }

    @Config(qualifiers = PHONE_LANDSCAPE)
    @Test
    fun more_phoneLandscape_font20() {
        launch(graph(settings = Deterministic.copy(startupBehavior = StartupBehavior.CHANNEL_LIST)), fontScale = 2.0f)
        openTab("More")
        capture("more_phone_landscape_font20")
    }

    private companion object {
        val DemoUpdate = AppUpdate(
            versionName = "1.0.200",
            versionCode = 200,
            notes = "Bigger buttons on the Live TV screen.\nThe program guide opens faster.\nFixes for Bengali text.",
            apkUrl = "https://example.invalid/tellybari.apk",
            apkSizeBytes = 12_000_000,
            sha256Url = "https://example.invalid/tellybari.apk.sha256",
            releasePageUrl = "https://example.invalid/releases",
        )
    }
}
