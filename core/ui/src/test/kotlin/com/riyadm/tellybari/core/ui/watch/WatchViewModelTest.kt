package com.riyadm.tellybari.core.ui.watch

import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.RefreshResult
import com.riyadm.tellybari.core.model.StartupBehavior
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.ParentalPin
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.fakes.FakeChannels
import com.riyadm.tellybari.core.ui.fakes.FakeEpg
import com.riyadm.tellybari.core.ui.fakes.FakeFavorites
import com.riyadm.tellybari.core.ui.fakes.FakeHistory
import com.riyadm.tellybari.core.ui.fakes.FakeNetwork
import com.riyadm.tellybari.core.ui.fakes.FakePlayback
import com.riyadm.tellybari.core.ui.fakes.FakePlaylists
import com.riyadm.tellybari.core.ui.fakes.FakeSettings
import com.riyadm.tellybari.core.ui.fakes.FakeStore
import com.riyadm.tellybari.core.ui.fakes.channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WatchViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private inner class Env(settings: AppSettings = AppSettings(), online: Boolean = true) {
        val store = FakeStore()
        val channels = FakeChannels(store)
        val playlists = FakePlaylists(store)
        val favorites = FakeFavorites(store)
        val history = FakeHistory(store)
        val settings = FakeSettings(settings)
        val network = FakeNetwork(online)
        val playback = FakePlayback()

        fun vm(scope: TestScope) = WatchViewModel(
            channels, playlists, FakeEpg(), favorites, history, settings, network, playback,
            now = { scope.testScheduler.currentTime },
        )

        fun seed(n: Int) {
            store.channels.value = (1L..n).map { channel(it) }
        }
    }

    private fun played(e: Env) = e.playback.requests.map { it.channel.id }

    @Test
    fun firstLaunch_downloadsPlaylist_thenPlaysFirstWorkingCandidate_withHint() = runTest(dispatcher) {
        val e = Env()
        e.playlists.onRefresh = { e.seed(5) }
        e.channels.candidates = listOf(channel(3), channel(1), channel(2))
        e.playback.outcomes[3] = FailureKind.FORBIDDEN
        val vm = e.vm(this)
        runCurrent()

        assertEquals(1, e.playlists.refreshCalls)
        assertEquals(StartupState.Ready, vm.state.value.startup)
        assertEquals(listOf(3L, 1L), played(e))
        assertEquals(1L, vm.state.value.channel?.id)
        assertTrue("first banner shows the remote hint", vm.state.value.banner!!.showHint)
    }

    @Test
    fun firstLaunch_allCandidatesFail_endsInNoWorkingChannel_withoutLooping() = runTest(dispatcher) {
        val e = Env()
        e.playlists.onRefresh = { e.seed(10) }
        e.channels.candidates = (1L..10L).map { channel(it) }
        (1L..10L).forEach { e.playback.outcomes[it] = FailureKind.TIMEOUT }
        val vm = e.vm(this)
        advanceUntilIdle()

        assertEquals(StartupState.NoWorkingChannel, vm.state.value.startup)
        assertEquals("bounded number of attempts", WatchViewModel.FIRST_LAUNCH_ATTEMPTS, e.playback.requests.size)
        assertEquals(PlaybackState.Idle, e.playback.state.value)
    }

    @Test
    fun firstLaunch_stuckCandidate_timesOut_andMovesOn() = runTest(dispatcher) {
        val e = Env()
        e.playlists.onRefresh = { e.seed(3) }
        e.channels.candidates = listOf(channel(1), channel(2))
        e.playback.manual = true // stays "Connecting" forever
        val vm = e.vm(this)
        runCurrent()
        assertEquals(StartupState.FindingChannel(1, 2), vm.state.value.startup)
        advanceTimeBy((AppSettings().connectTimeoutSeconds + 4) * 2_000L + 10)
        runCurrent()
        assertEquals(StartupState.FindingChannel(2, 2), vm.state.value.startup)
        assertEquals(listOf(1L, 2L), played(e))
    }

    @Test
    fun firstLaunch_offline_showsNoInternet_andRecoversWhenOnline() = runTest(dispatcher) {
        val e = Env(online = false)
        e.playlists.nextResult = RefreshResult.Failed(RefreshFailure.NO_NETWORK)
        val vm = e.vm(this)
        advanceUntilIdle()
        assertEquals(StartupState.NoInternet, vm.state.value.startup)

        e.playlists.nextResult = RefreshResult.Updated(4)
        e.playlists.onRefresh = { e.seed(4) }
        e.channels.candidates = listOf(channel(2))
        e.network.isOnline.value = true
        runCurrent()
        assertEquals(StartupState.Ready, vm.state.value.startup)
        assertEquals(2L, vm.state.value.channel?.id)
    }

    @Test
    fun laterLaunch_resumesLastWatched_withoutDownloadOrHint() = runTest(dispatcher) {
        val e = Env()
        e.seed(5)
        e.store.history.value = listOf(4L)
        val vm = e.vm(this)
        runCurrent()
        assertEquals(0, e.playlists.refreshCalls)
        assertEquals(StartupState.Ready, vm.state.value.startup)
        assertEquals(listOf(4L), played(e))
        assertFalse(vm.state.value.banner!!.showHint)
    }

    @Test
    fun startup_home_doesNotAutoPlay() = runTest(dispatcher) {
        val e = Env(AppSettings(startupBehavior = StartupBehavior.HOME))
        e.seed(3)
        e.store.history.value = listOf(2L)
        val vm = e.vm(this)
        runCurrent()
        assertEquals(StartupState.Ready, vm.state.value.startup)
        assertEquals(StartDestination.HOME, vm.state.value.startDestination)
        assertTrue(e.playback.requests.isEmpty())
    }

    @Test
    fun startup_specificChannel_winsOverHistory() = runTest(dispatcher) {
        val e = Env(AppSettings(startupBehavior = StartupBehavior.SPECIFIC_CHANNEL, startupChannelKey = "key5"))
        e.seed(5)
        e.store.history.value = listOf(2L)
        val vm = e.vm(this)
        runCurrent()
        assertEquals(5L, vm.state.value.channel?.id)
    }

    @Test
    fun zapping_wrapsAround_andRapidPressesOnlyStartTheLastChannel() = runTest(dispatcher) {
        val e = Env()
        e.seed(5)
        e.store.history.value = listOf(2L)
        val vm = e.vm(this)
        runCurrent()

        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        assertEquals(listOf(2L, 3L), played(e))

        // Three quick presses: banner follows instantly, only the final channel is started.
        vm.zapNext()
        runCurrent()
        assertEquals(4L, vm.state.value.channel?.id)
        vm.zapNext()
        runCurrent()
        assertEquals(5L, vm.state.value.channel?.id)
        vm.zapNext()
        runCurrent()
        assertEquals("wraps to the first channel", 1L, vm.state.value.channel?.id)
        advanceTimeBy(WatchViewModel.ZAP_SETTLE_MS + 50)
        runCurrent()
        assertEquals(listOf(2L, 3L, 1L), played(e))

        advanceTimeBy(1_000)
        vm.zapPrevious()
        runCurrent()
        assertEquals("previous wraps to the last channel", 5L, vm.state.value.channel?.id)
    }

    @Test
    fun zapping_followsSelectedCategory() = runTest(dispatcher) {
        val e = Env(AppSettings(showCategories = true)) // category lists are on
        e.store.channels.value = listOf(
            channel(1, categories = listOf("news")),
            channel(2),
            channel(3, categories = listOf("news")),
            channel(4),
        )
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        runCurrent()
        vm.setLineupFilter(ChannelFilter.Category("news"))
        runCurrent()
        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        assertEquals(3L, vm.state.value.channel?.id)
    }

    @Test
    fun zapping_isIgnoredUntilStartupIsReady() = runTest(dispatcher) {
        val e = Env()
        e.playlists.onRefresh = { e.seed(3) }
        e.channels.candidates = listOf(channel(1))
        e.playback.manual = true
        val vm = e.vm(this)
        runCurrent()
        vm.zapNext()
        runCurrent()
        assertEquals(listOf(1L), played(e))
    }

    @Test
    fun numberEntry_tunesAfterTimeout_andReportsUnknownNumbers() = runTest(dispatcher) {
        val e = Env()
        e.seed(12)
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        val events = mutableListOf<WatchEvent>()
        backgroundScope.launch { vm.events.toList(events) }
        runCurrent()

        vm.onDigit(1)
        vm.onDigit(2)
        assertEquals("12", vm.state.value.numberEntry)
        advanceTimeBy(WatchViewModel.NUMBER_TIMEOUT_MS + 10)
        runCurrent()
        assertNull(vm.state.value.numberEntry)
        assertEquals(12L, vm.state.value.channel?.id)

        vm.onDigit(9)
        vm.onDigit(9)
        vm.commitNumberEntry()
        runCurrent()
        assertEquals(WatchEvent.Message(R.string.number_entry_not_found, listOf(99)), events.last())
    }

    @Test
    fun numberEntry_disabledInSettings_ignoresDigits() = runTest(dispatcher) {
        val e = Env(AppSettings(numericEntryEnabled = false))
        e.seed(3)
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        runCurrent()
        vm.onDigit(2)
        assertNull(vm.state.value.numberEntry)
    }

    @Test
    fun background_stopsPlayback_andForegroundResumesSameChannel() = runTest(dispatcher) {
        val e = Env()
        e.seed(3)
        e.store.history.value = listOf(3L)
        val vm = e.vm(this)
        runCurrent()
        vm.onBackground()
        assertEquals(PlaybackState.Idle, e.playback.state.value)
        advanceTimeBy(60_000)
        vm.onForeground()
        runCurrent()
        assertEquals(listOf(3L, 3L), played(e))
        assertTrue(e.playback.state.value is PlaybackState.Playing)
    }

    @Test
    fun history_isRecordedOnlyAfterRealPlayback() = runTest(dispatcher) {
        val e = Env()
        e.seed(5)
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        advanceTimeBy(WatchViewModel.HISTORY_AFTER_MS - 500)
        assertEquals(listOf(1L), e.store.history.value)
        advanceTimeBy(1_000)
        assertEquals(2L, e.store.history.value.first())
    }

    @Test
    fun reconnect_retriesAChannelThatFailedForNetworkReasons() = runTest(dispatcher) {
        val e = Env()
        e.seed(3)
        e.store.history.value = listOf(1L)
        e.playback.outcomes[1] = FailureKind.NO_NETWORK
        val vm = e.vm(this)
        runCurrent()
        assertTrue(e.playback.state.value is PlaybackState.Failed)
        e.network.isOnline.value = false
        runCurrent()
        e.network.isOnline.value = true
        runCurrent()
        assertEquals(1, e.playback.retries)
        assertEquals(1L, vm.state.value.channel?.id)
    }

    @Test
    fun sleepTimer_stopsPlaybackAndNotifies() = runTest(dispatcher) {
        val e = Env()
        e.seed(2)
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        val events = mutableListOf<WatchEvent>()
        backgroundScope.launch { vm.events.toList(events) }
        runCurrent()
        vm.setSleepTimer(15)
        assertEquals(15 * 60_000L + testScheduler.currentTime, vm.state.value.sleepTimerEndsAt)
        advanceTimeBy(15 * 60_000L + 1)
        runCurrent()
        assertEquals(PlaybackState.Idle, e.playback.state.value)
        assertTrue(WatchEvent.SleepTimerEnded in events)
        assertNull(vm.state.value.sleepTimerEndsAt)
    }

    @Test
    fun favoriteToggle_updatesCurrentChannelAndAnnouncesIt() = runTest(dispatcher) {
        val e = Env()
        e.seed(2)
        e.store.history.value = listOf(2L)
        val vm = e.vm(this)
        val events = mutableListOf<WatchEvent>()
        backgroundScope.launch { vm.events.toList(events) }
        runCurrent()
        vm.toggleFavorite()
        runCurrent()
        assertTrue(vm.state.value.channel!!.isFavorite)
        assertEquals(WatchEvent.Message(R.string.favorite_added), events.last())
    }

    @Test
    fun previousChannel_togglesBetweenTheLastTwo() = runTest(dispatcher) {
        val e = Env()
        e.seed(9)
        e.store.history.value = listOf(2L)
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        vm.tuneById(7)
        runCurrent()
        advanceTimeBy(1_000)
        vm.previousChannel()
        runCurrent()
        assertEquals(2L, vm.state.value.channel?.id)
        advanceTimeBy(1_000)
        vm.previousChannel()
        runCurrent()
        assertEquals(7L, vm.state.value.channel?.id)
    }

    @Test
    fun parentalLock_requiresPinForRestrictedCategory() = runTest(dispatcher) {
        val e = Env(AppSettings(parentalPinHash = ParentalPin.hash("1234"), restrictedCategories = setOf("movies")))
        e.store.channels.value = listOf(channel(1), channel(2, categories = listOf("movies")))
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        assertEquals(2L, vm.state.value.pinRequestFor?.id)
        assertEquals(listOf(1L), played(e))
        assertFalse(vm.submitPin("0000"))
        assertTrue(vm.submitPin("1234"))
        runCurrent()
        assertEquals(listOf(1L, 2L), played(e))
    }

    @Test
    fun mediaSessionSkip_zapsChannels() = runTest(dispatcher) {
        val e = Env()
        e.seed(3)
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        e.playback.skipHandler!!.invoke(+1)
        runCurrent()
        assertEquals(2L, vm.state.value.channel?.id)
    }

    @Test
    fun noInternetWhileStillConnected_retriesOnBoundedBackoff() = runTest(dispatcher) {
        // DNS outage / captive portal: the download fails as NO_NETWORK but Android keeps reporting "online".
        val e = Env(online = true)
        e.playlists.nextResult = RefreshResult.Failed(RefreshFailure.NO_NETWORK)
        val vm = e.vm(this)
        runCurrent()
        assertEquals(StartupState.NoInternet, vm.state.value.startup)
        assertEquals(1, e.playlists.refreshCalls)

        advanceTimeBy(WatchViewModel.OFFLINE_RETRY_BASE_MS + 10)
        runCurrent()
        assertEquals(2, e.playlists.refreshCalls)

        // Network is back: next scheduled retry succeeds.
        e.playlists.nextResult = RefreshResult.Updated(2)
        e.playlists.onRefresh = { e.seed(2) }
        e.channels.candidates = listOf(channel(1))
        advanceTimeBy(2 * WatchViewModel.OFFLINE_RETRY_BASE_MS + 10)
        runCurrent()
        assertEquals(StartupState.Ready, vm.state.value.startup)
    }

    @Test
    fun noInternetRetries_stopAfterTheBudget() = runTest(dispatcher) {
        val e = Env(online = true)
        e.playlists.nextResult = RefreshResult.Failed(RefreshFailure.NO_NETWORK)
        val vm = e.vm(this)
        advanceUntilIdle()
        assertEquals(StartupState.NoInternet, vm.state.value.startup)
        assertEquals("initial attempt + bounded retries", 1 + WatchViewModel.MAX_OFFLINE_RETRIES, e.playlists.refreshCalls)
    }

    @Test
    fun playbackNetworkFailureWhileConnected_isRetriedAutomatically() = runTest(dispatcher) {
        val e = Env()
        e.seed(2)
        e.store.history.value = listOf(1L)
        e.playback.outcomes[1] = FailureKind.NO_NETWORK
        e.vm(this)
        runCurrent()
        advanceTimeBy(WatchViewModel.PLAYBACK_RECOVERY_DELAYS_MS[0] + 10)
        runCurrent()
        assertEquals(1, e.playback.retries)
        assertTrue(e.playback.state.value is PlaybackState.Playing)
    }

    // --- Regression tests for review finding H2: nothing may start a stream while the app is in the background ----

    @Test
    fun backgroundDuringFirstPlaylistDownload_firstChannelWaitsForForeground() = runTest(dispatcher) {
        val e = Env()
        e.playlists.onRefresh = { e.seed(3) }
        e.channels.candidates = listOf(channel(1))
        val vm = e.vm(this)
        vm.onBackground()
        runCurrent()
        assertTrue("no stream while in background", e.playback.requests.isEmpty())
        vm.onForeground()
        runCurrent()
        assertEquals(listOf(1L), played(e))
        assertEquals(StartupState.Ready, vm.state.value.startup)
    }

    @Test
    fun backgroundDuringStartupSearch_doesNotStartTheNextCandidate() = runTest(dispatcher) {
        val e = Env()
        e.playlists.onRefresh = { e.seed(3) }
        e.channels.candidates = listOf(channel(1), channel(2))
        e.playback.manual = true
        val vm = e.vm(this)
        runCurrent()
        assertEquals(listOf(1L), played(e))
        vm.onBackground()
        advanceTimeBy(5 * 60_000L)
        runCurrent()
        assertEquals("nothing started while away", listOf(1L), played(e))
        vm.onForeground()
        runCurrent()
        assertEquals("the interrupted candidate is retried", listOf(1L, 1L), played(e))
    }

    @Test
    fun backgroundInsideZapSettleWindow_streamStartsOnlyAfterReturn() = runTest(dispatcher) {
        val e = Env()
        e.seed(5)
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(5_000)
        vm.tune(channel(2))
        runCurrent()
        vm.tune(channel(3)) // rapid: delayed start
        vm.onBackground()
        advanceTimeBy(WatchViewModel.ZAP_SETTLE_MS + 50)
        runCurrent()
        assertEquals(listOf(1L, 2L), played(e))
        assertEquals(PlaybackState.Idle, e.playback.state.value)
        vm.onForeground()
        runCurrent()
        assertEquals(3L, e.playback.requests.last().channel.id)
    }

    @Test
    fun mediaSkipWhileInBackground_isIgnored() = runTest(dispatcher) {
        val e = Env()
        e.seed(3)
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        runCurrent()
        vm.onBackground()
        advanceTimeBy(1_000)
        e.playback.skipHandler!!.invoke(+1)
        runCurrent()
        assertEquals(listOf(1L), played(e))
        assertEquals(1L, vm.state.value.channel?.id)
    }

    @Test
    fun blockingThePlayingChannel_movesOnOrStops() = runTest(dispatcher) {
        val e = Env()
        e.seed(2)
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        e.store.channels.value = e.store.channels.value.map { if (it.id == 1L) it.copy(isBlocked = true) else it }
        runCurrent()
        assertEquals(2L, vm.state.value.channel?.id)
        advanceTimeBy(1_000)
        e.store.channels.value = e.store.channels.value.map { it.copy(isBlocked = true) }
        runCurrent()
        assertNull("nothing left to play", vm.state.value.channel)
        assertEquals(PlaybackState.Idle, e.playback.state.value)
    }

    // --- Elderly-friendliness review fixes ------------------------------------------------------------------------

    @Test
    fun simpleMode_failedChannelAutoSkipsAfterCountdown_boundedAndCancellable() = runTest(dispatcher) {
        val e = Env(AppSettings(simpleMode = true))
        e.seed(10)
        e.store.history.value = listOf(1L)
        (2L..10L).forEach { e.playback.outcomes[it] = FailureKind.FORBIDDEN }
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        vm.zapNext() // channel 2 fails
        runCurrent()
        assertTrue(vm.state.value.autoSkipAt != null)
        advanceTimeBy(WatchViewModel.AUTO_SKIP_DELAY_MS + 10)
        runCurrent()
        assertEquals("moved on by itself", 3L, vm.state.value.channel?.id)

        // Any key cancels the countdown.
        vm.cancelAutoSkip()
        advanceTimeBy(WatchViewModel.AUTO_SKIP_DELAY_MS + 10)
        runCurrent()
        assertEquals(3L, vm.state.value.channel?.id)

        // Budget: never more than MAX_AUTO_SKIPS in a row.
        advanceTimeBy(1_000)
        vm.zapNext() // manual: resets the budget, channel 4 fails
        runCurrent()
        repeat(WatchViewModel.MAX_AUTO_SKIPS + 3) {
            advanceTimeBy(WatchViewModel.AUTO_SKIP_DELAY_MS + 400)
            runCurrent()
        }
        assertEquals(4L + WatchViewModel.MAX_AUTO_SKIPS, vm.state.value.channel?.id)
        assertNull(vm.state.value.autoSkipAt)
    }

    // --- Automatic skip outside Simple Mode (TV review 2, H3) ---------------------------------------------------------

    /** Channels 1..[n]; 1 plays and is the resume channel; [dead] fail with FORBIDDEN. */
    private fun skipEnv(n: Int, dead: List<Long>, settings: AppSettings = AppSettings()): Env {
        val e = Env(settings)
        e.seed(n)
        e.store.history.value = listOf(1L)
        dead.forEach { e.playback.outcomes[it] = FailureKind.FORBIDDEN }
        return e
    }

    @Test
    fun normalMode_zappingOntoADeadChannel_skipsAfterTheCountdown_inTheZapDirection() = runTest(dispatcher) {
        val e = skipEnv(5, dead = listOf(4L))
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        vm.zapPrevious() // 1 -> 5 (wraps)
        runCurrent()
        advanceTimeBy(1_000)
        vm.zapPrevious() // 5 -> 4, which fails
        runCurrent()
        assertEquals(4L, vm.state.value.channel?.id)
        assertTrue("countdown shown", vm.state.value.autoSkipAt != null)
        advanceTimeBy(WatchViewModel.AUTO_SKIP_DELAY_MS + 10)
        runCurrent()
        assertEquals("continued downwards", 3L, vm.state.value.channel?.id)
        assertNull(vm.state.value.autoSkipAt)
    }

    @Test
    fun normalMode_settingOff_neverAutoSkips() = runTest(dispatcher) {
        val e = skipEnv(3, dead = listOf(2L), AppSettings(skipFailedWhenZapping = false))
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(2L, vm.state.value.channel?.id)
        assertNull(vm.state.value.autoSkipAt)
    }

    @Test
    fun normalMode_settingTurnedBackOn_skipsAgain() = runTest(dispatcher) {
        val e = skipEnv(4, dead = listOf(2L, 3L), AppSettings(skipFailedWhenZapping = false))
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        vm.zapNext() // 2 fails, no skip
        runCurrent()
        assertNull(vm.state.value.autoSkipAt)
        e.settings.settings.value = e.settings.settings.value.copy(skipFailedWhenZapping = true)
        advanceTimeBy(1_000)
        vm.zapNext() // 3 fails, skipped to 4
        runCurrent()
        assertTrue(vm.state.value.autoSkipAt != null)
        advanceTimeBy(WatchViewModel.AUTO_SKIP_DELAY_MS + 10)
        runCurrent()
        assertEquals(4L, vm.state.value.channel?.id)
    }

    @Test
    fun normalMode_channelsChosenDirectly_keepThePanel() = runTest(dispatcher) {
        val e = skipEnv(30, dead = listOf(7L, 12L, 20L))
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        // Number entry.
        vm.onDigit(7)
        vm.commitNumberEntry()
        runCurrent()
        assertEquals(7L, vm.state.value.channel?.id)
        assertTrue("it really failed", e.playback.state.value is PlaybackState.Failed)
        assertNull("number entry is a direct choice", vm.state.value.autoSkipAt)
        // Channel list / guide / search / favourites all tune a picked channel.
        advanceTimeBy(1_000)
        vm.tune(channel(12), fromFilter = ChannelFilter.All)
        runCurrent()
        assertTrue(e.playback.state.value is PlaybackState.Failed)
        assertNull("a picked channel is a direct choice", vm.state.value.autoSkipAt)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(12L, vm.state.value.channel?.id)
        // Last channel.
        vm.previousChannel()
        runCurrent()
        assertEquals(7L, vm.state.value.channel?.id)
        assertTrue(e.playback.state.value is PlaybackState.Failed)
        assertNull(vm.state.value.autoSkipAt)
    }

    @Test
    fun normalMode_resumingADeadChannel_keepsThePanel() = runTest(dispatcher) {
        val e = skipEnv(3, dead = listOf(1L))
        val vm = e.vm(this)
        runCurrent()
        assertEquals(1L, vm.state.value.channel?.id)
        assertTrue(e.playback.state.value is PlaybackState.Failed)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(1L, vm.state.value.channel?.id)
        assertNull(vm.state.value.autoSkipAt)
    }

    @Test
    fun normalMode_pressingAKeyToStay_makesItAChoice_soAFailedRetryShowsThePanel() = runTest(dispatcher) {
        val e = skipEnv(3, dead = listOf(2L))
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        assertTrue(vm.state.value.autoSkipAt != null)
        vm.cancelAutoSkip() // "Press any button to stay"
        assertNull(vm.state.value.autoSkipAt)
        // The viewer tries again (OK) and it fails again: no new countdown.
        e.playback.state.value = PlaybackState.Failed(channel(2), FailureKind.FORBIDDEN, "again")
        runCurrent()
        assertNull(vm.state.value.autoSkipAt)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(2L, vm.state.value.channel?.id)
    }

    @Test
    fun normalMode_consecutiveSkipsAreBounded() = runTest(dispatcher) {
        val e = skipEnv(20, dead = (2L..20L).toList())
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        vm.zapNext() // 2 fails
        runCurrent()
        repeat(WatchViewModel.MAX_AUTO_SKIPS + 3) {
            advanceTimeBy(WatchViewModel.AUTO_SKIP_DELAY_MS + 400)
            runCurrent()
        }
        assertEquals(2L + WatchViewModel.MAX_AUTO_SKIPS, vm.state.value.channel?.id)
        assertNull(vm.state.value.autoSkipAt)
    }

    @Test
    fun normalMode_mediaSessionSkip_countsAsZapping() = runTest(dispatcher) {
        val e = skipEnv(3, dead = listOf(2L))
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        e.playback.skipHandler!!.invoke(+1)
        runCurrent()
        assertTrue(vm.state.value.autoSkipAt != null)
    }

    @Test
    fun simpleMode_stillSkipsChannelsChosenDirectly_evenWithTheSettingOff() = runTest(dispatcher) {
        val e = skipEnv(5, dead = listOf(3L), AppSettings(simpleMode = true, skipFailedWhenZapping = false))
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        vm.onDigit(3)
        vm.commitNumberEntry()
        runCurrent()
        assertEquals(3L, vm.state.value.channel?.id)
        assertTrue(vm.state.value.autoSkipAt != null)
        advanceTimeBy(WatchViewModel.AUTO_SKIP_DELAY_MS + 10)
        runCurrent()
        assertEquals(4L, vm.state.value.channel?.id)
    }

    @Test
    fun numberEntry_waitsForSlowTyping() = runTest(dispatcher) {
        val e = Env()
        e.seed(9999)
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        runCurrent()
        for (d in listOf(6, 1, 5, 3)) {
            vm.onDigit(d)
            advanceTimeBy(1_200) // about one key per second
        }
        assertEquals("6153", vm.state.value.numberEntry)
        advanceTimeBy(WatchViewModel.NUMBER_TIMEOUT_MS)
        runCurrent()
        assertEquals(6153L, vm.state.value.channel?.id)
    }

    @Test
    fun returningAfterAFailedChannel_goesBackToTheLastChannelThatPlayed() = runTest(dispatcher) {
        val e = Env()
        e.seed(3)
        e.store.history.value = listOf(1L)
        e.playback.outcomes[2] = FailureKind.FORBIDDEN
        val vm = e.vm(this)
        runCurrent()
        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        assertTrue(e.playback.state.value is PlaybackState.Failed)
        vm.onBackground()
        vm.onForeground()
        runCurrent()
        assertEquals(1L, vm.state.value.channel?.id)
    }

    @Test
    fun turningSimpleModeOn_switchesToFavorites() = runTest(dispatcher) {
        val e = Env()
        e.seed(5)
        e.store.history.value = listOf(1L)
        e.store.favoriteIds.value = listOf(4L)
        val vm = e.vm(this)
        runCurrent()
        assertEquals(ChannelFilter.All, vm.state.value.lineupFilter)
        e.settings.settings.value = e.settings.settings.value.copy(simpleMode = true)
        runCurrent()
        assertTrue(vm.state.value.lineupFilter is ChannelFilter.Favorites)
    }

    // --- TV review 3, H1: a list Up/Down cannot use falls back to all channels ----------------------------------------

    private fun messages(events: List<WatchEvent>) = events.filterIsInstance<WatchEvent.Message>().map { it.text }

    @Test
    fun simpleMode_oneDeadFavorite_skipAndUpDownGoThroughAllChannels_sayingSoOnce() = runTest(dispatcher) {
        val e = Env(AppSettings(simpleMode = true))
        e.seed(6)
        e.store.favoriteIds.value = listOf(3L)
        e.store.history.value = listOf(3L)
        e.playback.outcomes[3] = FailureKind.FORBIDDEN
        val vm = e.vm(this)
        val events = mutableListOf<WatchEvent>()
        backgroundScope.launch { vm.events.toList(events) }
        runCurrent()
        assertTrue(vm.state.value.lineupFilter is ChannelFilter.Favorites)
        assertEquals(3L, vm.state.value.channel?.id)
        assertTrue("Up/Down use all channels", vm.state.value.zapsThroughAllChannels)
        assertTrue("so changing channel is offered", vm.state.value.canChangeChannel)
        assertTrue("the automatic skip has somewhere to go", vm.state.value.autoSkipAt != null)

        advanceTimeBy(WatchViewModel.AUTO_SKIP_DELAY_MS + 10)
        runCurrent()
        assertEquals("skipped to the next of all channels", 4L, vm.state.value.channel?.id)
        assertEquals(listOf(R.string.zap_all_too_few_favorites), messages(events))

        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        assertEquals(5L, vm.state.value.channel?.id)
        advanceTimeBy(1_000)
        vm.zapPrevious()
        runCurrent()
        assertEquals(4L, vm.state.value.channel?.id)
        assertEquals("said once", listOf(R.string.zap_all_too_few_favorites), messages(events))
        assertTrue("the list itself stays the viewer's favorites", vm.state.value.lineupFilter is ChannelFilter.Favorites)
    }

    @Test
    fun everyFavoriteKnownNotToWork_upDownGoThroughAllChannels() = runTest(dispatcher) {
        val e = Env(AppSettings(simpleMode = true))
        e.store.channels.value = (1L..6L).map { id -> channel(id).copy(isTemporarilyUnavailable = id == 5L) }
        e.store.favoriteIds.value = listOf(2L, 5L)
        e.store.history.value = listOf(2L)
        e.playback.outcomes[2] = FailureKind.FORBIDDEN
        val vm = e.vm(this)
        val events = mutableListOf<WatchEvent>()
        backgroundScope.launch { vm.events.toList(events) }
        runCurrent()
        assertEquals(2L, vm.state.value.channel?.id)
        assertTrue(vm.state.value.zapsThroughAllChannels)

        vm.cancelAutoSkip()
        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        assertEquals("next of all channels, not the dead favorite 5", 3L, vm.state.value.channel?.id)
        assertEquals(listOf(R.string.zap_all_favorites_not_playing), messages(events))
    }

    @Test
    fun twoWorkingFavorites_keepFavoritesOnlyZapping() = runTest(dispatcher) {
        val e = Env(AppSettings(simpleMode = true))
        e.seed(6)
        e.store.favoriteIds.value = listOf(2L, 5L)
        e.store.history.value = listOf(2L)
        val vm = e.vm(this)
        val events = mutableListOf<WatchEvent>()
        backgroundScope.launch { vm.events.toList(events) }
        runCurrent()
        assertFalse(vm.state.value.zapsThroughAllChannels)
        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        assertEquals(5L, vm.state.value.channel?.id)
        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        assertEquals("wraps inside favorites", 2L, vm.state.value.channel?.id)
        assertTrue(messages(events).isEmpty())
    }

    @Test
    fun oneFavoriteFailing_withAnotherWorking_staysInFavorites() = runTest(dispatcher) {
        val e = Env(AppSettings(simpleMode = true))
        e.seed(6)
        e.store.favoriteIds.value = listOf(2L, 5L)
        e.store.history.value = listOf(2L)
        e.playback.outcomes[2] = FailureKind.FORBIDDEN
        val vm = e.vm(this)
        runCurrent()
        assertFalse("5 still works", vm.state.value.zapsThroughAllChannels)
        advanceTimeBy(WatchViewModel.AUTO_SKIP_DELAY_MS + 10)
        runCurrent()
        assertEquals(5L, vm.state.value.channel?.id)
    }

    @Test
    fun onlyChannelAnywhere_noChangeOffered_andNoSkip() = runTest(dispatcher) {
        val e = Env(AppSettings(simpleMode = true))
        e.seed(1)
        e.store.history.value = listOf(1L)
        e.playback.outcomes[1] = FailureKind.FORBIDDEN
        val vm = e.vm(this)
        runCurrent()
        assertFalse(vm.state.value.canChangeChannel)
        assertNull(vm.state.value.autoSkipAt)
        vm.zapNext()
        runCurrent()
        assertEquals(1L, vm.state.value.channel?.id)
    }

    @Test
    fun turningSimpleModeOff_goesBackToTheListUsedBefore_unlessTheViewerChoseAnother() = runTest(dispatcher) {
        val e = Env(AppSettings(showCategories = true)) // category lists are on
        e.seed(5)
        e.store.history.value = listOf(1L)
        e.store.favoriteIds.value = listOf(4L)
        val vm = e.vm(this)
        runCurrent()
        e.settings.settings.value = e.settings.settings.value.copy(simpleMode = true)
        runCurrent()
        assertTrue(vm.state.value.lineupFilter is ChannelFilter.Favorites)
        e.settings.settings.value = e.settings.settings.value.copy(simpleMode = false)
        runCurrent()
        assertEquals(ChannelFilter.All, vm.state.value.lineupFilter)

        // A list chosen while in Simple Mode is kept.
        e.settings.settings.value = e.settings.settings.value.copy(simpleMode = true)
        runCurrent()
        vm.setLineupFilter(ChannelFilter.Category("news"))
        e.settings.settings.value = e.settings.settings.value.copy(simpleMode = false)
        runCurrent()
        assertEquals(ChannelFilter.Category("news"), vm.state.value.lineupFilter)
    }

    @Test
    fun simpleModeAtStartup_thenTurnedOff_goesBackToAllChannels() = runTest(dispatcher) {
        val e = Env(AppSettings(simpleMode = true))
        e.seed(5)
        e.store.history.value = listOf(1L)
        e.store.favoriteIds.value = listOf(4L)
        val vm = e.vm(this)
        runCurrent()
        assertTrue(vm.state.value.lineupFilter is ChannelFilter.Favorites)
        e.settings.settings.value = e.settings.settings.value.copy(simpleMode = false)
        runCurrent()
        assertEquals(ChannelFilter.All, vm.state.value.lineupFilter)
    }

    // --- TV review 5, B: Simple Mode puts favourites added later first, once two of them work --------------------------

    @Test
    fun simpleMode_favoritesAddedLater_upDownSwitchToThemAtTheSecondWorkingOne_sayingSoOnce() = runTest(dispatcher) {
        val e = Env(AppSettings(simpleMode = true))
        e.seed(6)
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        val events = mutableListOf<WatchEvent>()
        backgroundScope.launch { vm.events.toList(events) }
        runCurrent()
        assertEquals("no favourites yet", ChannelFilter.All, vm.state.value.lineupFilter)

        vm.toggleFavorite(channel(3))
        runCurrent()
        assertEquals("one favourite is not enough to change between", ChannelFilter.All, vm.state.value.lineupFilter)

        vm.toggleFavorite(channel(5))
        runCurrent()
        assertEquals(ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID), vm.state.value.lineupFilter)
        assertFalse(vm.state.value.zapsThroughAllChannels)
        vm.toggleFavorite(channel(6))
        runCurrent()
        assertEquals("said once", 1, messages(events).count { it == R.string.zap_favorites_now })

        // Simple Mode off goes back to the list used before.
        e.settings.settings.value = e.settings.settings.value.copy(simpleMode = false)
        runCurrent()
        assertEquals(ChannelFilter.All, vm.state.value.lineupFilter)
    }

    @Test
    fun simpleMode_favoritesThatDoNotWork_doNotCount() = runTest(dispatcher) {
        val e = Env(AppSettings(simpleMode = true))
        e.store.channels.value = (1L..6L).map { id -> channel(id).copy(isTemporarilyUnavailable = id == 4L) }
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        runCurrent()
        vm.toggleFavorite(channel(2))
        vm.toggleFavorite(channel(4))
        runCurrent()
        assertEquals("only one of the two works", ChannelFilter.All, vm.state.value.lineupFilter)
        vm.toggleFavorite(channel(5))
        runCurrent()
        assertEquals(ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID), vm.state.value.lineupFilter)
    }

    @Test
    fun simpleMode_aListTheViewerChose_isKeptWhenFavoritesAreAdded() = runTest(dispatcher) {
        val e = Env(AppSettings(simpleMode = true, showCategories = true))
        e.store.channels.value = (1L..6L).map { id -> channel(id, categories = listOf("news")) }
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        val events = mutableListOf<WatchEvent>()
        backgroundScope.launch { vm.events.toList(events) }
        runCurrent()
        vm.tuneFromChosenList(channel(2), ChannelFilter.Category("news"))
        runCurrent()
        vm.toggleFavorite(channel(3))
        vm.toggleFavorite(channel(4))
        runCurrent()
        assertEquals(ChannelFilter.Category("news"), vm.state.value.lineupFilter)
        assertFalse(R.string.zap_favorites_now in messages(events))

        // Switching Simple Mode off and on again starts over: favourites first (they already exist).
        e.settings.settings.value = e.settings.settings.value.copy(simpleMode = false)
        runCurrent()
        e.settings.settings.value = e.settings.settings.value.copy(simpleMode = true)
        runCurrent()
        assertEquals(ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID), vm.state.value.lineupFilter)
    }

    @Test
    fun outsideSimpleMode_addingFavorites_neverChangesUpDown() = runTest(dispatcher) {
        val e = Env()
        e.seed(6)
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        runCurrent()
        vm.toggleFavorite(channel(2))
        vm.toggleFavorite(channel(3))
        vm.toggleFavorite(channel(4))
        runCurrent()
        assertEquals(ChannelFilter.All, vm.state.value.lineupFilter)
    }

    // --- TV review 5, E: looking at a list never changes Up/Down; OK on a channel in it does ------------------------

    @Test
    fun channelsIn_showsAListWithoutChangingUpDown_tuneFromChosenListSwitches() = runTest(dispatcher) {
        val e = Env(AppSettings(showCategories = true))
        e.store.channels.value = (1L..6L).map { id -> channel(id, categories = if (id % 2 == 0L) listOf("news") else emptyList()) }
        e.store.history.value = listOf(1L)
        val vm = e.vm(this)
        runCurrent()
        val news = mutableListOf<List<Long>>()
        backgroundScope.launch { vm.channelsIn(ChannelFilter.Category("news")).collect { list -> news += list.map { it.id } } }
        runCurrent()
        assertEquals(listOf(2L, 4L, 6L), news.last())
        assertEquals("looking changes nothing", ChannelFilter.All, vm.state.value.lineupFilter)

        val switched = vm.tuneFromChosenList(channel(4, categories = listOf("news")), ChannelFilter.Category("news"))
        runCurrent()
        assertEquals(ChannelFilter.Category("news"), switched)
        assertEquals(ChannelFilter.Category("news"), vm.state.value.lineupFilter)
        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        assertEquals(6L, vm.state.value.channel?.id)

        // OK on a channel of the list Up/Down already use: nothing changes, nothing to say.
        assertNull(vm.tuneFromChosenList(channel(2, categories = listOf("news")), ChannelFilter.Category("news")))
    }

    // --- TV review 4, M2: tuning from the guide keeps the Up/Down list when it has the channel -----------------------

    @Test
    fun tuneFromList_channelInTheUpDownList_keepsTheList() = runTest(dispatcher) {
        val e = Env()
        e.seed(6)
        e.store.history.value = listOf(1L)
        e.store.favoriteIds.value = listOf(2L, 4L)
        val vm = e.vm(this)
        runCurrent()
        assertEquals(ChannelFilter.All, vm.state.value.lineupFilter)
        // The guide opened on Favorites (D18); OK on favourite 4.
        val switched = vm.tuneFromList(channel(4).copy(isFavorite = true), ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID))
        runCurrent()
        assertNull("All channels has it: nothing changes, nothing to say", switched)
        assertEquals(4L, vm.state.value.channel?.id)
        assertEquals(ChannelFilter.All, vm.state.value.lineupFilter)
        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        assertEquals("Up/Down still go through all channels", 5L, vm.state.value.channel?.id)
    }

    @Test
    fun tuneFromList_channelOutsideTheUpDownList_followsTheGuidesList_andSaysWhich() = runTest(dispatcher) {
        val e = Env(AppSettings(showCategories = true)) // category lists are on
        e.store.channels.value = listOf(
            channel(1, categories = listOf("news")),
            channel(2),
            channel(3, categories = listOf("news")),
            channel(4),
            channel(5),
        )
        e.store.history.value = listOf(1L)
        e.store.favoriteIds.value = listOf(2L, 4L)
        val vm = e.vm(this)
        runCurrent()
        vm.setLineupFilter(ChannelFilter.Category("news"))
        runCurrent()
        val favorites = ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID)
        val switched = vm.tuneFromList(channel(2).copy(isFavorite = true), favorites)
        runCurrent()
        assertEquals("News does not have 2: Up/Down follow the guide's Favorites", favorites, switched)
        assertEquals(favorites, vm.state.value.lineupFilter)
        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        assertEquals(4L, vm.state.value.channel?.id)
    }

    @Test
    fun tuneFromList_channelInAFilteredUpDownList_keepsIt() = runTest(dispatcher) {
        val e = Env(AppSettings(showCategories = true)) // category lists are on
        e.store.channels.value = listOf(
            channel(1, categories = listOf("news")),
            channel(2),
            channel(3, categories = listOf("news")),
        )
        e.store.history.value = listOf(1L)
        e.store.favoriteIds.value = listOf(3L)
        val vm = e.vm(this)
        runCurrent()
        vm.setLineupFilter(ChannelFilter.Category("news"))
        runCurrent()
        assertNull(vm.tuneFromList(channel(3, categories = listOf("news")), ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID)))
        runCurrent()
        assertEquals(ChannelFilter.Category("news"), vm.state.value.lineupFilter)
    }

    // --- D42: category lists only while "Channel categories" is on ------------------------------------------------

    private fun categoryEnv(settings: AppSettings) = Env(settings).apply {
        store.channels.value = listOf(
            channel(1, categories = listOf("general")),
            channel(2, categories = listOf("news")),
            channel(3, categories = listOf("mygroup")),
            channel(4, categories = listOf("news")),
            channel(5, categories = listOf("sports")),
        )
        store.history.value = listOf(2L)
    }

    @Test
    fun categoriesOff_noCategoryLists_on_curatedOrderGeneralLast() = runTest(dispatcher) {
        val e = categoryEnv(AppSettings())
        val vm = e.vm(this)
        backgroundScope.launch { vm.categories.collect {} }
        runCurrent()
        assertEquals(emptyList<String>(), vm.categories.value.map { it.id })
        e.settings.settings.value = e.settings.settings.value.copy(showCategories = true)
        runCurrent()
        assertEquals(listOf("news", "sports", "general", "mygroup"), vm.categories.value.map { it.id })
    }

    @Test
    fun turningCategoriesOff_whileUpDownUseOne_fallsBackToAllChannels_sayingSoOnce() = runTest(dispatcher) {
        val e = categoryEnv(AppSettings(showCategories = true))
        val vm = e.vm(this)
        val events = mutableListOf<WatchEvent>()
        backgroundScope.launch { vm.events.toList(events) }
        runCurrent()
        vm.tune(channel(2, categories = listOf("news")), fromFilter = ChannelFilter.Category("news"))
        runCurrent()
        assertEquals(ChannelFilter.Category("news"), vm.state.value.lineupFilter)

        e.settings.settings.value = e.settings.settings.value.copy(showCategories = false)
        runCurrent()
        assertEquals(ChannelFilter.All, vm.state.value.lineupFilter)
        assertEquals(listOf(R.string.categories_off_all_channels), messages(events))
        advanceTimeBy(1_000)
        vm.zapNext()
        runCurrent()
        assertEquals("Up/Down go through all channels", 3L, vm.state.value.channel?.id)

        // Turning it on again changes nothing by itself and says nothing more.
        e.settings.settings.value = e.settings.settings.value.copy(showCategories = true)
        runCurrent()
        assertEquals(ChannelFilter.All, vm.state.value.lineupFilter)
        assertEquals(1, messages(events).size)
    }

    @Test
    fun categoriesOff_aCategoryListIsNeverUsed_evenWhenAsked() = runTest(dispatcher) {
        val e = categoryEnv(AppSettings())
        val vm = e.vm(this)
        runCurrent()
        vm.setLineupFilter(ChannelFilter.Category("news")) // e.g. a screen restored from before the setting changed
        runCurrent()
        assertEquals(ChannelFilter.All, vm.state.value.lineupFilter)
        vm.tune(channel(4, categories = listOf("news")), fromFilter = ChannelFilter.Category("news"))
        runCurrent()
        assertEquals(ChannelFilter.All, vm.state.value.lineupFilter)
        assertNull(vm.tuneFromList(channel(4, categories = listOf("news")), ChannelFilter.Category("news")))
        assertEquals(ChannelFilter.All, vm.state.value.lineupFilter)
    }

    @Test
    fun categoriesTurnedOffDuringSimpleMode_turningSimpleModeOffDoesNotBringTheCategoryBack() = runTest(dispatcher) {
        val e = categoryEnv(AppSettings(showCategories = true))
        e.store.favoriteIds.value = listOf(1L, 5L)
        val vm = e.vm(this)
        runCurrent()
        vm.setLineupFilter(ChannelFilter.Category("news"))
        e.settings.settings.value = e.settings.settings.value.copy(simpleMode = true)
        runCurrent()
        assertTrue(vm.state.value.lineupFilter is ChannelFilter.Favorites)
        e.settings.settings.value = e.settings.settings.value.copy(showCategories = false)
        runCurrent()
        e.settings.settings.value = e.settings.settings.value.copy(simpleMode = false)
        runCurrent()
        assertEquals(ChannelFilter.All, vm.state.value.lineupFilter)
    }
}
