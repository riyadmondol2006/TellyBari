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
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.github.takahirom.roborazzi.captureRoboImage
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.AspectMode
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.MotionPreference
import com.riyadm.tellybari.core.model.NowNext
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.playback.PlaybackDiagnostics
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.playback.TrackOption
import com.riyadm.tellybari.core.playback.TrackOptions
import com.riyadm.tellybari.core.playback.VideoInfo
import com.riyadm.tellybari.core.ui.home.HomeUiState
import com.riyadm.tellybari.core.ui.watch.StartupState
import com.riyadm.tellybari.feature.tv.components.TvTimeFormat
import com.riyadm.tellybari.feature.tv.home.TvHomeContent
import com.riyadm.tellybari.feature.tv.player.ChannelBannerView
import com.riyadm.tellybari.feature.tv.player.ChannelInfoActions
import com.riyadm.tellybari.feature.tv.player.ChannelInfoDialog
import com.riyadm.tellybari.feature.tv.player.PlaybackControls
import com.riyadm.tellybari.feature.tv.player.QuickActionsCallbacks
import com.riyadm.tellybari.feature.tv.player.QuickActionsData
import com.riyadm.tellybari.feature.tv.player.QuickActionsPanel
import com.riyadm.tellybari.feature.tv.player.StartupScreen
import com.riyadm.tellybari.feature.tv.sidebar.ChannelSidebar
import com.riyadm.tellybari.feature.tv.sidebar.SidebarData
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneOffset
import java.util.Locale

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
                Box(Modifier.fillMaxSize().testTag(TAG)) { content() }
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
                onSelectFilter = {}, onTune = {}, onToggleFavorite = {}, onSearch = {}, onFocusedChannel = {}, onVisibleChannelsChanged = {},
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
                onSelectFilter = {}, onTune = {}, onToggleFavorite = {}, onSearch = {}, onFocusedChannel = {}, onVisibleChannelsChanged = {},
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
    )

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
                    showDiagnostics = true,
                    diagnostics = PlaybackDiagnostics(),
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
            initialButton = null, activityToken = 0, simpleMode = false,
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

    companion object {
        const val TV_1080P = "w960dp-h540dp-television-xhdpi"
        private const val TAG = "screen"
    }
}
