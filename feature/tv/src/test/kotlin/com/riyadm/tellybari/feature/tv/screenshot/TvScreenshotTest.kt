package com.riyadm.tellybari.feature.tv.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.github.takahirom.roborazzi.captureRoboImage
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.AspectMode
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.MotionPreference
import com.riyadm.tellybari.core.model.NowNext
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.model.TextSize
import com.riyadm.tellybari.core.model.AppUpdate
import com.riyadm.tellybari.core.model.UpdateState
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.playback.TrackOption
import com.riyadm.tellybari.core.playback.TrackOptions
import com.riyadm.tellybari.core.playback.VideoInfo
import com.riyadm.tellybari.core.ui.home.HomeUiState
import com.riyadm.tellybari.core.ui.update.UpdateCard
import com.riyadm.tellybari.core.ui.watch.StartupState
import com.riyadm.tellybari.feature.tv.ProvideLatinDigits
import com.riyadm.tellybari.feature.tv.components.DigitEntryDialog
import com.riyadm.tellybari.feature.tv.components.TvTimeFormat
import com.riyadm.tellybari.feature.tv.components.leftKeyHint
import com.riyadm.tellybari.feature.tv.components.retryHint
import com.riyadm.tellybari.feature.tv.components.rightKeyHint
import com.riyadm.tellybari.feature.tv.components.zapHint
import com.riyadm.tellybari.feature.tv.home.TvHomeContent
import com.riyadm.tellybari.feature.tv.player.ChannelBannerView
import com.riyadm.tellybari.feature.tv.player.ChannelInfoActions
import com.riyadm.tellybari.feature.tv.player.ChannelInfoDialog
import com.riyadm.tellybari.feature.tv.player.ExitConfirmDialog
import com.riyadm.tellybari.feature.tv.player.FailedChannelPanel
import com.riyadm.tellybari.feature.tv.player.FailedChannelStrip
import com.riyadm.tellybari.feature.tv.player.ITEM_AUDIO
import com.riyadm.tellybari.feature.tv.player.ITEM_SIMPLE
import com.riyadm.tellybari.feature.tv.player.NumberEntryView
import com.riyadm.tellybari.feature.tv.player.PlaybackControls
import com.riyadm.tellybari.feature.tv.player.QuickActionsCallbacks
import com.riyadm.tellybari.feature.tv.player.QuickActionsData
import com.riyadm.tellybari.feature.tv.player.QuickActionsPanel
import com.riyadm.tellybari.feature.tv.player.StartupScreen
import com.riyadm.tellybari.feature.tv.player.controlsLegend
import com.riyadm.tellybari.feature.tv.sidebar.ChannelSidebar
import com.riyadm.tellybari.feature.tv.sidebar.SidebarData
import com.riyadm.tellybari.feature.tv.sidebar.sidebarWidthFraction
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneOffset
import java.util.Locale
import com.riyadm.tellybari.core.ui.R as UiR

/**
 * Renders the main TV surfaces with fixed sample data (Robolectric native graphics + Roborazzi), at the 1080p TV
 * canvas (960 x 540 dp). These are layout/visual regression baselines, not real-app screenshots (those are taken on
 * the emulator and live in docs/screenshots/tv/).
 *
 *   ./gradlew :feature:tv:testDebugUnitTest -Proborazzi.record=true   # write src/test/screenshots/
 *   ./gradlew :feature:tv:testDebugUnitTest -Proborazzi.verify=true   # compare against them
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = TvScreenshotTest.TV_1080P)
class TvScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val settings = AppSettings(motion = MotionPreference.REDUCED)
    private val times = TvTimeFormat(Locale.UK, ZoneOffset.UTC)
    private val now = 1_800_000_000_000L - 1_800_000_000_000L % (30 * 60_000L) + 12 * 60_000L

    private val channels = listOf(
        sample(1, 101, "Sample News 24", listOf("news"), quality = "1080p", favorite = true),
        sample(2, 102, "Morning Music", listOf("music")),
        sample(3, 103, "Kids Planet", listOf("kids"), favorite = true),
        sample(4, 104, "Nature Documentary Channel", listOf("documentary"), geo = true),
        sample(5, 105, "City Sports", listOf("sports"), not247 = true),
        sample(6, 106, "Classic Movies", listOf("movies")),
        sample(7, 107, "Weather Now", listOf("weather")),
        sample(8, 108, "Parliament Live", listOf("legislative")),
        sample(9, 109, "Cooking Together", listOf("cooking")),
        sample(10, 110, "Travel Stories", listOf("travel")),
    )

    private fun sample(
        id: Long,
        number: Int,
        name: String,
        categories: List<String>,
        quality: String? = null,
        favorite: Boolean = false,
        geo: Boolean = false,
        not247: Boolean = false,
    ) = Channel(
        id = id, key = "k$id", number = number, name = name, categories = categories, countryCode = "BD",
        languages = listOf("ben"), qualityLabel = quality, isFavorite = favorite, isGeoBlocked = geo, isNot24x7 = not247,
        streamCount = 2,
    )

    private val nowNext = NowNext(
        now = Program(1, 1, "Evening Bulletin", startMillis = now - 12 * 60_000L, endMillis = now + 18 * 60_000L),
        next = Program(2, 1, "Weather and Sport", startMillis = now + 18 * 60_000L, endMillis = now + 48 * 60_000L),
    )

    private fun capture(name: String, s: AppSettings = settings, content: @Composable () -> Unit) {
        compose.setContent {
            TellyBariTheme(settings = s, isTv = true) {
                // As in the app (TvApp): numbers in Latin digits in every language.
                ProvideLatinDigits { Box(Modifier.fillMaxSize().testTag(TAG)) { content() } }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag(TAG).captureRoboImage("src/test/screenshots/$name.png")
    }

    /** Stand-in for video: a bright gradient, the worst case for overlay contrast. */
    @Composable
    private fun FakeVideo() {
        Box(
            Modifier.fillMaxSize().background(
                Brush.linearGradient(listOf(Color(0xFFE8F1F2), Color(0xFF7FB7C9), Color(0xFFF3E3B5))),
            ),
        )
    }

    @Test
    fun banner_withNowNext() = capture("banner_now_next") {
        FakeVideo()
        ChannelBannerView(
            channel = channels[0],
            nowNext = nowNext,
            playback = PlaybackState.Playing(channels[0], video = VideoInfo(1280, 720, 25f, "avc")),
            showHint = true,
            nowMillis = now,
            times = times,
            remoteHints = listOfNotNull(zapHint(), leftKeyHint(settings), rightKeyHint(settings)),
        )
    }

    @Test
    fun banner_noGuide_connecting() = capture("banner_no_guide_connecting") {
        FakeVideo()
        ChannelBannerView(
            channel = channels[3],
            nowNext = NowNext.EMPTY,
            playback = PlaybackState.Connecting(channels[3], 1, 2, 0),
            showHint = false,
            nowMillis = now,
            times = times,
        )
    }

    @Test
    fun startup_loading() = capture("startup_loading") {
        StartupScreen(StartupState.LoadingChannels(0.42f), {}, {}, {})
    }

    @Test
    fun startup_finding() = capture("startup_finding_channel") {
        StartupScreen(StartupState.FindingChannel(2, 6), {}, {}, {})
    }

    @Test
    fun startup_noWorkingChannel() = capture("startup_no_working_channel") {
        StartupScreen(StartupState.NoWorkingChannel, {}, {}, {})
    }

    @Test
    fun sidebar_list() = capture("sidebar_list") {
        FakeVideo()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            ChannelSidebar(
                data = sidebarData(),
                screenWidth = maxWidth,
                widthFraction = settings.sidebarWidth.fraction,
                compactRows = false,
                initialFocusChannelId = 1,
                startInFilters = false,
                onSelectFilter = {}, onTune = {}, onToggleFavorite = { _, _ -> }, onSearch = {}, onFocusedChannel = {}, onVisibleChannelsChanged = {},
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
    }

    @Test
    fun sidebar_filters() = capture("sidebar_filters") {
        FakeVideo()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            ChannelSidebar(
                data = sidebarData(),
                screenWidth = maxWidth,
                widthFraction = settings.sidebarWidth.fraction,
                compactRows = false,
                initialFocusChannelId = 1,
                startInFilters = true,
                onSelectFilter = {}, onTune = {}, onToggleFavorite = { _, _ -> }, onSearch = {}, onFocusedChannel = {}, onVisibleChannelsChanged = {},
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
    }

    private fun sidebarData() = SidebarData(
        lineup = channels,
        filter = ChannelFilter.All,
        favoriteGroups = listOf(FavoriteGroup(FavoriteGroup.DEFAULT_ID, "Favorites", 0, channelCount = 2)),
        categories = listOf(Facet("news", 412), Facet("music", 230)),
        countries = listOf(Facet("BD", 61)),
        languages = listOf(Facet("ben", 70)),
        nowPlaying = mapOf(1L to nowNext.now!!),
        playingChannelId = 1,
        showCategories = true,
    )

    /** D42 default: "Channel categories" off — the Lists column has no Categories entry. */
    @Test
    fun sidebar_filters_categoriesOff() = capture("sidebar_filters_categories_off") {
        FakeVideo()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            ChannelSidebar(
                data = sidebarData().copy(categories = emptyList(), showCategories = false),
                screenWidth = maxWidth,
                widthFraction = settings.sidebarWidth.fraction,
                compactRows = false,
                initialFocusChannelId = 1,
                startInFilters = true,
                onSelectFilter = {}, onTune = {}, onToggleFavorite = { _, _ -> }, onSearch = {}, onFocusedChannel = {}, onVisibleChannelsChanged = {},
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
    }

    /** D42 default: channel info without the categories line. */
    @Test
    fun channelInfo_categoriesOff() = capture("channel_info_categories_off") {
        FakeVideo()
        ChannelInfoDialog(
            channel = channels[3],
            favoriteGroups = listOf(FavoriteGroup(1, "Favorites", 0), FavoriteGroup(2, "Evening", 1)),
            memberOf = setOf(1L),
            onDismiss = {},
            actions = ChannelInfoActions({}, { _, _ -> }, { _, _ -> }, {}, {}),
        )
    }

    @Test
    fun quickActions() = capture("quick_actions") {
        FakeVideo()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            QuickActionsPanel(
                data = QuickActionsData(
                    channel = channels[0],
                    tracks = TrackOptions(
                        audio = listOf(TrackOption("a1", "Bengali", "ben", true), TrackOption("a2", "English", "eng", false)),
                        subtitles = emptyList(),
                    ),
                    aspect = AspectMode.FIT,
                    sleepEndsAt = now + 30 * 60_000L,
                    nowMillis = now,
                    simpleMode = false,
                ),
                screenWidth = maxWidth,
                initialItem = null,
                onFocusedItem = {},
                callbacks = QuickActionsCallbacks({}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }

    @Test
    fun controls() = capture("playback_controls") {
        FakeVideo()
        PlaybackControls(
            channel = channels[0], nowNext = nowNext, playback = PlaybackState.Playing(channels[0]), nowMillis = now, times = times,
            initialButton = null, activityToken = 0,
            onActivity = {}, onFocusedButton = {}, onAutoHide = {}, onPrevious = {}, onPlayPause = {}, onNext = {}, onFavorite = {},
            onInfo = {}, onGuide = {},
        )
    }

    @Test
    fun channelInfo() = capture("channel_info") {
        FakeVideo()
        ChannelInfoDialog(
            channel = channels[3],
            favoriteGroups = listOf(FavoriteGroup(1, "Favorites", 0), FavoriteGroup(2, "Evening", 1)),
            memberOf = setOf(1L),
            onDismiss = {},
            actions = ChannelInfoActions({}, { _, _ -> }, { _, _ -> }, {}, {}),
            showCategories = true,
        )
    }

    @Test
    fun home() = capture("home") {
        Box(Modifier.fillMaxSize().background(Color(0xFF0B0E10))) {
            TvHomeContent(
                state = HomeUiState(
                    continueWatching = channels[0],
                    favorites = channels.take(4),
                    recent = channels.drop(4),
                    categories = listOf(Facet("news", 412), Facet("sports", 120), Facet("kids", 80)),
                    countries = listOf(Facet("BD", 61), Facet("IN", 900)),
                    languages = listOf(Facet("ben", 70), Facet("eng", 2100)),
                    loaded = true,
                ),
                onTune = {}, onBrowse = {}, onLiveTv = {}, onGuide = {}, onSearch = {}, onSettings = {},
            )
        }
    }

    @Test
    fun banner_simpleMode() = capture("banner_simple_mode", settings.copy(simpleMode = true)) {
        FakeVideo()
        ChannelBannerView(channels[0], nowNext, PlaybackState.Playing(channels[0]), false, now, times)
    }

    // --- Elderly-friendliness review: recovery, remote help, discoverability ---------------------------------------

    @Composable
    private fun errorHints(s: AppSettings) = listOfNotNull(
        retryHint(),
        zapHint(),
        leftKeyHint(s),
        rightKeyHint(s),
    )

    @Test
    fun error_panel() = capture("error_panel") {
        FakeVideo()
        FailedChannelPanel(channels[3], FailureKind.FORBIDDEN, errorHints(settings), autoSkipSeconds = null)
    }

    @Test
    fun error_panel_simpleMode_autoSkip() = capture("error_panel_simple_auto_skip", settings.copy(simpleMode = true)) {
        FakeVideo()
        FailedChannelPanel(channels[3], FailureKind.FORBIDDEN, errorHints(settings), autoSkipSeconds = 4)
    }

    @Test
    @Config(qualifiers = TV_720P_XHDPI)
    fun error_panel_720p() = capture("error_panel_720p_xhdpi", settings.copy(simpleMode = true)) {
        FakeVideo()
        FailedChannelPanel(channels[3], FailureKind.FORBIDDEN, errorHints(settings), autoSkipSeconds = 5)
    }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun error_panel_bengali() = capture("error_panel_bn") {
        FakeVideo()
        FailedChannelPanel(channels[3], FailureKind.FORBIDDEN, errorHints(settings), autoSkipSeconds = 5)
    }

    @Test
    fun error_strip_and_number_entry() = capture("error_strip_number_entry") {
        FakeVideo()
        FailedChannelStrip(channels[3], listOfNotNull(retryHint(), zapHint(), leftKeyHint(settings)))
        NumberEntryView("10")
    }

    @Test
    fun error_panel_with_number_entry() = capture("error_panel_number_entry") {
        FakeVideo()
        FailedChannelPanel(channels[3], FailureKind.FORBIDDEN, errorHints(settings), autoSkipSeconds = null)
        NumberEntryView("104")
    }

    @Test
    fun controls_failedChannel_legend() = capture("playback_controls_failed") {
        FakeVideo()
        PlaybackControls(
            channel = channels[3], nowNext = NowNext.EMPTY,
            playback = PlaybackState.Failed(channels[3], FailureKind.FORBIDDEN, "403"), nowMillis = now, times = times,
            initialButton = null, activityToken = 0,
            onActivity = {}, onFocusedButton = {}, onAutoHide = {}, onPrevious = {}, onPlayPause = {}, onNext = {}, onFavorite = {},
            onInfo = {}, onGuide = {},
            legend = controlsLegend(),
        )
    }

    @Test
    @Config(qualifiers = TV_720P_XHDPI)
    fun controls_720p() = capture("playback_controls_720p_xhdpi") {
        FakeVideo()
        PlaybackControls(
            channel = channels[0], nowNext = nowNext, playback = PlaybackState.Playing(channels[0]), nowMillis = now, times = times,
            initialButton = null, activityToken = 0,
            onActivity = {}, onFocusedButton = {}, onAutoHide = {}, onPrevious = {}, onPlayPause = {}, onNext = {}, onFavorite = {},
            onInfo = {}, onGuide = {},
            legend = controlsLegend(),
        )
    }

    private fun quickData(simple: Boolean) = QuickActionsData(
        channel = channels[0],
        tracks = TrackOptions(audio = listOf(TrackOption("a1", "Bengali", "ben", true)), subtitles = emptyList()),
        aspect = AspectMode.FIT,
        sleepEndsAt = null,
        nowMillis = now,
        simpleMode = simple,
    )

    @Test
    fun quickActions_singleTracks() = capture("quick_actions_single_tracks") {
        FakeVideo()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            QuickActionsPanel(
                data = quickData(simple = false),
                screenWidth = maxWidth,
                initialItem = ITEM_AUDIO,
                onFocusedItem = {},
                callbacks = QuickActionsCallbacks({}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }

    @Test
    fun quickActions_simpleMode() = capture("quick_actions_simple_mode", settings.copy(simpleMode = true)) {
        FakeVideo()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            QuickActionsPanel(
                data = quickData(simple = true),
                screenWidth = maxWidth,
                initialItem = ITEM_SIMPLE,
                onFocusedItem = {},
                callbacks = QuickActionsCallbacks({}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }

    @Test
    fun sidebar_failedAndNotWorking() = capture("sidebar_not_working") {
        FakeVideo()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            ChannelSidebar(
                data = sidebarData().copy(
                    lineup = channels.mapIndexed { i, ch -> if (i == 2) ch.copy(isTemporarilyUnavailable = true) else ch },
                    filter = ChannelFilter.Category("news"),
                    playingFailed = true,
                ),
                screenWidth = maxWidth,
                widthFraction = settings.sidebarWidth.fraction,
                compactRows = false,
                initialFocusChannelId = 1,
                startInFilters = false,
                onSelectFilter = {}, onTune = {}, onToggleFavorite = { _, _ -> }, onSearch = {}, onFocusedChannel = {}, onVisibleChannelsChanged = {},
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
    }

    @Test
    fun banner_lineupChip() = capture("banner_lineup_chip") {
        FakeVideo()
        ChannelBannerView(
            channel = channels[0],
            nowNext = NowNext.EMPTY,
            playback = PlaybackState.Playing(channels[0]),
            showHint = false,
            nowMillis = now,
            times = times,
            lineupLabel = stringResource(UiR.string.lineup_chip_label, "News"),
        )
    }

    // --- Second review (TV review 2) ------------------------------------------------------------------------------------

    @Test
    fun banner_simpleModeTip() = capture("banner_simple_mode_tip") {
        FakeVideo()
        ChannelBannerView(
            channel = channels[0],
            nowNext = nowNext,
            playback = PlaybackState.Playing(channels[0]),
            showHint = false,
            nowMillis = now,
            times = times,
            simpleModeTipKey = "▶",
        )
    }

    /** M3: long names wrap to a second line instead of "NBC Sports N…" (Simple Mode's larger type). */
    @Test
    fun sidebar_simpleMode_longNames() = capture("sidebar_simple_mode_long_names", settings.copy(simpleMode = true)) {
        FakeVideo()
        val long = listOf(
            sample(21, 6153, "NBC Sports NOW", listOf("sports")),
            sample(22, 6154, "Nature Documentary Channel International", listOf("documentary"), favorite = true),
            sample(23, 6155, "Weather Now", listOf("weather")),
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
            ChannelSidebar(
                data = sidebarData().copy(lineup = long, nowPlaying = long.associate { it.id to nowNext.now!! }, playingChannelId = 21),
                screenWidth = maxWidth,
                widthFraction = 0.4f,
                compactRows = false,
                initialFocusChannelId = 21,
                startInFilters = false,
                onSelectFilter = {}, onTune = {}, onToggleFavorite = { _, _ -> }, onSearch = {}, onFocusedChannel = {}, onVisibleChannelsChanged = {},
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
    }

    /** H1 / M2: an empty Favorites list opens on the Lists column, with the TV wording (no "tap the star"). */
    @Test
    fun sidebar_favoritesEmpty() = capture("sidebar_favorites_empty") {
        FakeVideo()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            ChannelSidebar(
                data = sidebarData().copy(lineup = emptyList(), filter = ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID)),
                screenWidth = maxWidth,
                widthFraction = settings.sidebarWidth.fraction,
                compactRows = false,
                initialFocusChannelId = null,
                startInFilters = false,
                onSelectFilter = {}, onTune = {}, onToggleFavorite = { _, _ -> }, onSearch = {}, onFocusedChannel = {}, onVisibleChannelsChanged = {},
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
    }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun controls_bengali() = capture("playback_controls_bn") {
        FakeVideo()
        PlaybackControls(
            channel = channels[0], nowNext = nowNext, playback = PlaybackState.Playing(channels[0]), nowMillis = now, times = times,
            initialButton = null, activityToken = 0,
            onActivity = {}, onFocusedButton = {}, onAutoHide = {}, onPrevious = {}, onPlayPause = {}, onNext = {}, onFavorite = {},
            onInfo = {}, onGuide = {},
            legend = controlsLegend(),
        )
    }

    // --- TV review 4, M3: Extra large text (alone, and with Simple Mode, also in Bengali) -----------------------------

    private val xl = settings.copy(textSize = TextSize.EXTRA_LARGE)
    private val xlSimple = xl.copy(simpleMode = true)

    @Test
    fun xl_banner() = capture("xl_banner", xl) {
        FakeVideo()
        ChannelBannerView(
            channel = channels[3].copy(name = "Nature Documentary Channel International"),
            nowNext = nowNext,
            playback = PlaybackState.Playing(channels[3], video = VideoInfo(1920, 1080, 25f, "avc")),
            showHint = true,
            nowMillis = now,
            times = times,
            lineupLabel = stringResource(UiR.string.lineup_chip_label, "★ Favorites"),
            remoteHints = listOfNotNull(zapHint(), leftKeyHint(xl), rightKeyHint(xl)),
            simpleModeTipKey = "▶",
        )
    }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun xl_banner_simple_bengali() = capture("xl_banner_simple_bn", xlSimple) {
        FakeVideo()
        ChannelBannerView(
            channel = channels[3],
            nowNext = nowNext,
            playback = PlaybackState.Playing(channels[3]),
            showHint = false,
            nowMillis = now,
            times = times,
            lineupLabel = stringResource(UiR.string.lineup_chip_label, "★ " + stringResource(UiR.string.filter_favorites)),
        )
    }

    @Composable
    private fun XlSidebar(s: AppSettings, startInFilters: Boolean = false, lineup: List<Channel> = channels) {
        FakeVideo()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            ChannelSidebar(
                data = sidebarData().copy(lineup = lineup, nowPlaying = lineup.associate { it.id to nowNext.now!! }, playingChannelId = lineup[0].id),
                screenWidth = maxWidth,
                widthFraction = sidebarWidthFraction(s),
                compactRows = false,
                initialFocusChannelId = lineup[0].id,
                startInFilters = startInFilters,
                onSelectFilter = {}, onTune = {}, onToggleFavorite = { _, _ -> }, onSearch = {}, onFocusedChannel = {}, onVisibleChannelsChanged = {},
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
    }

    @Test
    fun xl_sidebar() = capture("xl_sidebar", xl) { XlSidebar(xl) }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun xl_sidebar_simple_bengali() = capture("xl_sidebar_simple_bn", xlSimple) {
        XlSidebar(xlSimple, lineup = listOf(sample(22, 6154, "Nature Documentary Channel International", listOf("documentary"), favorite = true)) + channels)
    }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun xl_sidebar_filters_bengali() = capture("xl_sidebar_filters_bn", xl) { XlSidebar(xl, startInFilters = true) }

    @Test
    fun xl_error_panel_countdown() = capture("xl_error_panel_countdown", xl) {
        FakeVideo()
        FailedChannelPanel(channels[3], FailureKind.FORBIDDEN, errorHints(xl), autoSkipSeconds = 4)
    }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun xl_error_panel_simple_bengali() = capture("xl_error_panel_simple_bn", xlSimple) {
        FakeVideo()
        FailedChannelPanel(channels[3], FailureKind.FORBIDDEN, errorHints(xlSimple), autoSkipSeconds = 5)
    }

    @Test
    fun xl_quick_actions() = capture("xl_quick_actions", xl) {
        FakeVideo()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            QuickActionsPanel(
                data = quickData(simple = false).copy(sleepEndsAt = now + 45 * 60_000L),
                screenWidth = maxWidth,
                initialItem = null,
                onFocusedItem = {},
                callbacks = QuickActionsCallbacks({}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun xl_quick_actions_simple_bengali() = capture("xl_quick_actions_simple_bn", xlSimple) {
        FakeVideo()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            QuickActionsPanel(
                data = quickData(simple = true),
                screenWidth = maxWidth,
                initialItem = null,
                onFocusedItem = {},
                callbacks = QuickActionsCallbacks({}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }

    @Test
    fun xl_controls() = capture("xl_controls", xl) {
        FakeVideo()
        PlaybackControls(
            channel = channels[3].copy(name = "Nature Documentary Channel International"), nowNext = nowNext,
            playback = PlaybackState.Playing(channels[3]), nowMillis = now, times = times,
            initialButton = null, activityToken = 0,
            onActivity = {}, onFocusedButton = {}, onAutoHide = {}, onPrevious = {}, onPlayPause = {}, onNext = {}, onFavorite = {},
            onInfo = {}, onGuide = {},
            legend = controlsLegend(),
        )
    }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun xl_controls_simple_bengali() = capture("xl_controls_simple_bn", xlSimple) {
        FakeVideo()
        PlaybackControls(
            channel = channels[0], nowNext = nowNext, playback = PlaybackState.Playing(channels[0]), nowMillis = now, times = times,
            initialButton = null, activityToken = 0,
            onActivity = {}, onFocusedButton = {}, onAutoHide = {}, onPrevious = {}, onPlayPause = {}, onNext = {}, onFavorite = {},
            onInfo = {}, onGuide = {},
            legend = controlsLegend(),
        )
    }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun xl_channel_info_bengali() = capture("xl_channel_info_bn", xlSimple) {
        FakeVideo()
        ChannelInfoDialog(
            channel = channels[3],
            favoriteGroups = listOf(FavoriteGroup(1, "Favorites", 0), FavoriteGroup(2, "Evening", 1)),
            memberOf = setOf(1L),
            onDismiss = {},
            actions = ChannelInfoActions({}, { _, _ -> }, { _, _ -> }, {}, {}),
            showCategories = true,
        )
    }

    @Test
    fun xl_home() = capture("xl_home", xl) {
        Box(Modifier.fillMaxSize().background(Color(0xFF0B0E10))) {
            TvHomeContent(
                state = HomeUiState(
                    continueWatching = channels[0],
                    favorites = channels.take(4),
                    recent = channels.drop(4),
                    categories = listOf(Facet("news", 412), Facet("sports", 120), Facet("kids", 80)),
                    countries = listOf(Facet("BD", 61), Facet("IN", 900)),
                    languages = listOf(Facet("ben", 70), Facet("eng", 2100)),
                    loaded = true,
                ),
                onTune = {}, onBrowse = {}, onLiveTv = {}, onGuide = {}, onSearch = {}, onSettings = {},
            )
        }
    }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun xl_number_entry_and_strip_bengali() = capture("xl_strip_number_entry_bn", xlSimple) {
        FakeVideo()
        FailedChannelStrip(channels[3], listOfNotNull(retryHint(), zapHint(), leftKeyHint(xlSimple)))
        NumberEntryView("1042")
    }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun xl_startup_bengali() = capture("xl_startup_finding_bn", xlSimple) {
        StartupScreen(StartupState.FindingChannel(2, 6), {}, {}, {})
    }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun xl_exit_confirm_bengali() = capture("xl_exit_confirm_bn", xlSimple) {
        FakeVideo()
        ExitConfirmDialog(onExit = {}, onStay = {})
    }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun xl_pin_entry_bengali() = capture("xl_pin_entry_bn", xlSimple) {
        FakeVideo()
        DigitEntryDialog(
            title = stringResource(UiR.string.pin_locked_channel),
            message = stringResource(UiR.string.pin_enter) + " · " + channels[3].name,
            maxDigits = 4,
            masked = true,
            error = stringResource(UiR.string.pin_wrong),
            onSubmit = {},
            onDismiss = {},
        )
    }

    @Test
    @Config(qualifiers = "bn-$TV_1080P")
    fun xl_update_popup_bengali() = capture("xl_update_popup_bn", xlSimple) {
        Box(Modifier.fillMaxSize().background(Color(0xFF0B0E10)), contentAlignment = Alignment.Center) {
            UpdateCard(
                state = UpdateState.Available(
                    AppUpdate(
                        versionName = "1.0.190", versionCode = 190,
                        notes = "• টিভির পর্দার নিচে আর কিছু কাটা পড়ে না।\n• গাইড থেকে চ্যানেল বাছলে উপর/নিচ বোতামের তালিকা আর বদলায় না।\n" +
                            "• লেখা এখন আরও বড় করা যায়: সেটিংস › সহজ ব্যবহার › লেখার আকার।",
                        apkUrl = "https://example.invalid/a.apk", apkSizeBytes = 3_300_000, sha256Url = "https://example.invalid/a.sha256",
                        releasePageUrl = "https://example.invalid/r",
                    ),
                ),
                onUpdate = {},
                onLater = {},
            )
        }
    }

    companion object {
        const val TV_1080P = "w960dp-h540dp-television-xhdpi"
        /** 1280 x 720 px at 320 dpi: the smallest TV canvas (640 x 360 dp). 720p at tvdpi is the 960 x 540 dp one. */
        const val TV_720P_XHDPI = "w640dp-h360dp-television-xhdpi"
        private const val TAG = "screen"
    }
}
