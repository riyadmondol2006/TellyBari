package com.riyadm.tellybari.core.ui.watch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.AspectMode
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.ChannelRepository
import com.riyadm.tellybari.core.model.EpgRepository
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.FavoritesRepository
import com.riyadm.tellybari.core.model.HistoryRepository
import com.riyadm.tellybari.core.model.LineupSetting
import com.riyadm.tellybari.core.model.NetworkMonitor
import com.riyadm.tellybari.core.model.NowNext
import com.riyadm.tellybari.core.model.PlaylistRepository
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.RefreshResult
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.model.SortMode
import com.riyadm.tellybari.core.model.StartupBehavior
import com.riyadm.tellybari.core.playback.PlayRequest
import com.riyadm.tellybari.core.playback.PlaybackConfig
import com.riyadm.tellybari.core.playback.PlaybackController
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.AppGraph
import com.riyadm.tellybari.core.ui.ParentalPin
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.browse.CategoryLists
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel as EventChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The shared "television" brain used by both the TV and the mobile UI: start-up, the zapping lineup,
 * channel changes, numeric entry, the info banner, recovery, sleep timer and parental lock.
 *
 * Scope it to the Activity so the TV sidebar, quick actions, guide and mobile tabs all see the same state.
 * All PlaybackController calls happen on the main thread (viewModelScope = Main.immediate).
 */
class WatchViewModel(
    private val channels: ChannelRepository,
    private val playlists: PlaylistRepository,
    private val epg: EpgRepository,
    private val favorites: FavoritesRepository,
    private val history: HistoryRepository,
    private val settingsRepo: SettingsRepository,
    private val network: NetworkMonitor,
    private val playback: PlaybackController,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepo.settings

    private val _state = MutableStateFlow(WatchUiState())
    val state: StateFlow<WatchUiState> = _state.asStateFlow()

    private val _events = EventChannel<WatchEvent>(EventChannel.BUFFERED)
    val events: Flow<WatchEvent> = _events.receiveAsFlow()

    /** The Media3 player to render. Same instance for the app's lifetime. */
    val player get() = playback.player
    val playbackState: StateFlow<PlaybackState> = playback.state
    val tracks = playback.tracks
    val diagnostics = playback.diagnostics

    private val lineupFilter = MutableStateFlow<ChannelFilter>(ChannelFilter.All)
    private val sortMode = settings.map { it.sortMode }.distinctUntilChanged()

    /** Channels Up/Down moves through, in display order. Shared by the sidebar / channel list. */
    val lineup: StateFlow<List<Channel>> =
        combine(lineupFilter, sortMode) { f, s -> f to s }
            .flatMapLatest { (filter, sort) -> lineupFlow(filter, sort) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** A filtered lineup that Up/Down cannot use (see [Lineups.needsAllChannels]): they go through all channels. */
    private val allChannelsNeeded: StateFlow<Boolean> =
        combine(lineupFilter, lineup, playback.state) { f, list, ps -> zapsThroughAll(f, list, ps) }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** All channels, loaded only while [allChannelsNeeded] (null otherwise), so a filtered list costs nothing extra. */
    private val allChannels: StateFlow<List<Channel>?> =
        combine(allChannelsNeeded, sortMode) { needed, sort -> needed to sort }
            .flatMapLatest { (needed, sort) -> if (needed) channels.observeLineup(ChannelFilter.All, sort) else flowOf(null) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Category lists in display order; empty while categories are off (D42), so no UI offers one. */
    val categories: StateFlow<List<Facet>> = settings.map { it.showCategories }.distinctUntilChanged()
        .flatMapLatest { on -> if (on) channels.observeCategories().map(CategoryLists::order) else flowOf(emptyList()) }
        .stateInLazily(emptyList())
    val countries: StateFlow<List<Facet>> = channels.observeCountries().stateInLazily(emptyList())
    val languages: StateFlow<List<Facet>> = channels.observeLanguages().stateInLazily(emptyList())
    val favoriteGroups: StateFlow<List<FavoriteGroup>> = favorites.observeGroups().stateInLazily(emptyList())
    val recent: StateFlow<List<Channel>> = history.observeRecent(30).stateInLazily(emptyList())

    private val currentChannelId = MutableStateFlow<Long?>(null)

    /** Current and next program of the tuned channel. */
    val nowNext: StateFlow<NowNext> = currentChannelId
        .flatMapLatest { id -> if (id == null) flowOf(NowNext.EMPTY) else epg.observeNowNext(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NowNext.EMPTY)

    private var startJob: Job? = null
    private var bannerJob: Job? = null
    private var numberJob: Job? = null
    private var sleepJob: Job? = null
    private var historyJob: Job? = null
    private var startupJob: Job? = null
    private var lastTuneAt: Long? = null
    private var previousChannel: Channel? = null
    private var showHintOnFirstBanner = false
    /** False between ON_STOP and ON_START. Nothing may start a stream while false (PiP keeps it true). */
    private val foreground = MutableStateFlow(true)
    /** The tuned channel should restart when the app becomes visible again. */
    private var resumeOnForeground = false
    /** The current channel had failed when the app was left: on return, go back to the last channel that played. */
    private var failedWhenLeft = false
    private var lastZapDirection = +1
    private var autoSkipJob: Job? = null
    private var autoSkips = 0
    /**
     * The tuned channel was reached by changing channels (zapping or an automatic skip), not chosen directly. Only such
     * a channel is skipped automatically outside Simple Mode. Cleared when the viewer chooses to stay on it.
     */
    private var reachedByZap = false
    private var unlockedThisSession = false
    private var offlineRetryJob: Job? = null
    private var offlineRetries = 0
    private var playbackRecoveryJob: Job? = null
    private var playbackRecoveries = 0
    /** A zap waiting for [allChannels] to load (the first press after a list became unusable). */
    private var allChannelsZapJob: Job? = null
    /** The list for which "changing through all channels" was already said, so it is said once. */
    private var allChannelsNoticeFor: ChannelFilter? = null
    /** The list Up/Down followed before Simple Mode put favorites first; restored when Simple Mode is turned off. */
    private var filterBeforeSimpleMode: ChannelFilter? = null
    /**
     * The viewer chose another Up/Down list while Simple Mode is on (cleared when Simple Mode is switched): Simple Mode then
     * no longer puts favourites first by itself ([observeFavoritesInSimpleMode]).
     */
    private var listChosenInSimpleMode = false
    /** Start-up has decided which list Up/Down follow; until then favourites added meanwhile are left to start-up. */
    private var startupLineupDecided = false

    init {
        playback.setChannelSkipHandler { direction ->
            // Media buttons can arrive after the app was left; never start a stream in the background.
            if (foreground.value) {
                if (direction >= 0) zapNext() else zapPrevious()
            }
        }
        observePlaybackOutcomes()
        observeNetwork()
        observeCurrentChannel()
        observeSettingsForPlayback()
        observeNetworkFailures()
        observeAutoSkip()
        observeSimpleModeToggle()
        observeFavoritesInSimpleMode()
        observeCategoriesSetting()
        observeZapList()
        startupJob = viewModelScope.launch { runStartup() }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Start-up
    // ---------------------------------------------------------------------------------------------------------------

    private suspend fun runStartup() {
        _state.update { it.copy(startup = StartupState.Starting) }
        val s = settingsRepo.awaitLoaded()
        val destination = when (s.startupBehavior) {
            StartupBehavior.CHANNEL_LIST -> StartDestination.CHANNEL_LIST
            StartupBehavior.FAVORITES -> StartDestination.FAVORITES
            StartupBehavior.HOME -> StartDestination.HOME
            else -> StartDestination.PLAYER
        }
        _state.update { it.copy(startDestination = it.startDestination ?: destination) }

        if (channels.count() == 0 && !downloadFirstPlaylist()) return

        val wantsFavorites = Lineups.startsWithFavorites(s.defaultLineup, s.simpleMode, s.startupBehavior, hasFavorites = true)
        if (wantsFavorites && favorites.observeFavorites(FavoriteGroup.DEFAULT_ID).first().isNotEmpty()) {
            val onlyForSimpleMode = s.defaultLineup != LineupSetting.FAVORITES && destination != StartDestination.FAVORITES
            applyLineupFilter(ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID))
            if (onlyForSimpleMode) filterBeforeSimpleMode = ChannelFilter.All
        }
        startupLineupDecided = true

        if (destination == StartDestination.HOME) {
            _state.update { it.copy(startup = StartupState.Ready) }
            return
        }

        val chosen = when (s.startupBehavior) {
            StartupBehavior.SPECIFIC_CHANNEL, StartupBehavior.FAVORITE_CHANNEL ->
                s.startupChannelKey?.let { channels.getChannelByKey(it) }
            else -> null
        }?.takeUnless { it.isBlocked }
        val initial = chosen ?: history.lastWatched()?.takeUnless { it.isBlocked }

        if (initial != null) {
            _state.update { it.copy(startup = StartupState.Ready) }
            foreground.first { it }
            tune(initial)
        } else {
            showHintOnFirstBanner = true
            findFirstWorkingChannel()
        }
    }

    /** Returns true when channels are now available. */
    private suspend fun downloadFirstPlaylist(): Boolean {
        _state.update { it.copy(startup = StartupState.LoadingChannels(null)) }
        val progressJob = viewModelScope.launch {
            playlists.refreshState.collect { rs ->
                if (rs is RefreshState.Running && _state.value.startup is StartupState.LoadingChannels) {
                    _state.update { it.copy(startup = StartupState.LoadingChannels(rs.progress)) }
                }
            }
        }
        val result = try {
            playlists.refresh()
        } finally {
            progressJob.cancel()
        }
        if (channels.count() > 0) return true
        val offline = !network.isOnline.value ||
            (result is RefreshResult.Failed && result.reason == RefreshFailure.NO_NETWORK)
        _state.update { it.copy(startup = if (offline) StartupState.NoInternet else StartupState.LoadFailed) }
        if (offline) scheduleOfflineRetry()
        return false
    }

    /** First launch: try a few ranked candidates until one actually plays. Never loops forever. */
    private suspend fun findFirstWorkingChannel() {
        val candidates = channels.firstLaunchCandidates(limit = FIRST_LAUNCH_ATTEMPTS)
            .filterNot { it.isBlocked }
            .take(FIRST_LAUNCH_ATTEMPTS)
        if (candidates.isEmpty()) {
            _state.update { it.copy(startup = StartupState.NoWorkingChannel) }
            return
        }
        val perChannelTimeout = (settings.value.connectTimeoutSeconds + 4) * 2_000L
        var i = 0
        while (i < candidates.size) {
            val candidate = candidates[i]
            foreground.first { it } // never start a candidate while the app is not visible
            _state.update { it.copy(startup = StartupState.FindingChannel(i + 1, candidates.size)) }
            tune(candidate, showBanner = false, fromStartup = true)
            var leftApp = false
            val outcome = withTimeoutOrNull(perChannelTimeout) {
                combine(playback.state, foreground) { s, fg -> s to fg }
                    .first { (s, fg) ->
                        !fg || (s.channel?.id == candidate.id && (s is PlaybackState.Playing || s is PlaybackState.Failed))
                    }
                    .let { (s, fg) -> if (!fg) null.also { leftApp = true } else s }
            }
            if (leftApp) continue // try the same candidate again when the user is back
            i++
            if (outcome is PlaybackState.Playing) {
                offlineRetries = 0
                _state.update { it.copy(startup = StartupState.Ready) }
                showBanner(candidate)
                return
            }
            if (outcome is PlaybackState.Failed && outcome.kind == FailureKind.NO_NETWORK || !network.isOnline.value) {
                playback.stop()
                _state.update { it.copy(startup = StartupState.NoInternet, channel = null) }
                scheduleOfflineRetry()
                return
            }
        }
        playback.stop()
        _state.update { it.copy(startup = StartupState.NoWorkingChannel, channel = null, banner = null) }
    }

    /**
     * "No internet" while Android still reports a connection (captive portal, DNS outage, flaky router) produces no
     * connectivity change to react to, so retry on a bounded backoff: 10 s, 20 s, 40 s, 80 s, 160 s, then stop and
     * leave it to the Retry button or the next real connectivity change.
     */
    private fun scheduleOfflineRetry() {
        if (offlineRetries >= MAX_OFFLINE_RETRIES) return
        val wait = OFFLINE_RETRY_BASE_MS shl offlineRetries
        offlineRetries++
        offlineRetryJob?.cancel()
        offlineRetryJob = viewModelScope.launch {
            delay(wait)
            if (_state.value.startup == StartupState.NoInternet) retryStartup()
        }
    }

    /** Retry button on the start-up error screens. */
    fun retryStartup() {
        if (startupJob?.isActive == true) return
        startupJob = viewModelScope.launch { runStartup() }
    }

    /** Cancel on the "Finding a channel…" screen: stop trying and show the channel list. */
    fun cancelStartupSearch() {
        startupJob?.cancel()
        startJob?.cancel()
        playback.stop()
        _state.update { it.copy(startup = StartupState.Ready, banner = null) }
        _events.trySend(WatchEvent.OpenChannelList)
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Tuning and zapping
    // ---------------------------------------------------------------------------------------------------------------

    /**
     * Tune to [channel]. The banner and state update immediately; the stream starts immediately for a single
     * change, or after a short settle delay during rapid zapping (latest request wins).
     * [fromFilter] makes Up/Down follow the list the channel was picked from.
     */
    fun tune(channel: Channel, fromFilter: ChannelFilter? = null, showBanner: Boolean = true, fromStartup: Boolean = false) {
        tuneInternal(channel, fromFilter, showBanner, fromStartup, automatic = false, byZap = false)
    }

    /**
     * Tunes [channel] picked from [pickedFrom], a list that need not be the Up/Down list (the TV guide opens on
     * Favorites, D18). Up/Down keep their list when it has the channel (or is All channels); otherwise they follow
     * [pickedFrom] ([Lineups.listAfterPick], TV review 4 M2). Returns the list Up/Down follow from now on when this
     * changed it — the UI says so once — else null.
     */
    fun tuneFromList(channel: Channel, pickedFrom: ChannelFilter): ChannelFilter? {
        val before = lineupFilter.value
        val throughAll = zapsThroughAll(before, lineup.value, playback.state.value)
        val next = Lineups.listAfterPick(before, lineup.value, throughAll, channel.id, pickedFrom)
        tune(channel, fromFilter = next)
        return lineupFilter.value.takeIf { it != before }
    }

    private fun tuneInternal(
        channel: Channel,
        fromFilter: ChannelFilter?,
        showBanner: Boolean,
        fromStartup: Boolean,
        automatic: Boolean,
        byZap: Boolean,
    ) {
        if (channel.isBlocked) return
        clearAutoSkip()
        if (!automatic) autoSkips = 0
        reachedByZap = byZap
        if (!fromStartup && _state.value.startup !is StartupState.Ready) {
            // The user picked a channel while start-up was still searching: their choice wins.
            startupJob?.cancel()
            _state.update { it.copy(startup = StartupState.Ready) }
        }
        val s = settings.value
        if (!unlockedThisSession && ParentalPin.isRestricted(channel, s)) {
            _state.update { it.copy(pinRequestFor = channel) }
            return
        }
        if (fromFilter != null && fromFilter != lineupFilter.value) setLineupFilter(fromFilter)

        val current = _state.value.channel
        if (current != null && current.id != channel.id) previousChannel = current
        _state.update { it.copy(channel = channel, numberEntry = null) }
        currentChannelId.value = channel.id
        playbackRecoveries = 0
        playbackRecoveryJob?.cancel()
        if (showBanner) showBanner(channel)
        if (!foreground.value) {
            // Remember the choice, but start the stream only when the app is visible again.
            startJob?.cancel()
            resumeOnForeground = true
            return
        }
        resumeOnForeground = false

        val t = now()
        val last = lastTuneAt
        val rapid = !fromStartup && last != null && t - last < RAPID_ZAP_WINDOW_MS
        lastTuneAt = t
        startJob?.cancel()
        if (rapid) playback.stop() // never let the old channel keep talking under the new banner
        startJob = viewModelScope.launch {
            if (rapid) delay(ZAP_SETTLE_MS)
            if (!foreground.value) {
                resumeOnForeground = true
                return@launch
            }
            val streams = channels.getStreams(channel.id)
            if (streams.isEmpty()) {
                playback.stop()
                _events.trySend(WatchEvent.Message(R.string.playback_error_generic))
                return@launch
            }
            playback.play(PlayRequest(channel, streams))
        }
    }

    fun tuneById(channelId: Long, fromFilter: ChannelFilter? = null) {
        viewModelScope.launch { channels.getChannel(channelId)?.let { tune(it, fromFilter) } }
    }

    /** Deep link from a reminder notification or the TV launcher: tune by stable channel key. */
    fun tuneByKey(channelKey: String) {
        viewModelScope.launch {
            settingsRepo.awaitLoaded()
            val channel = channels.getChannelByKey(channelKey) ?: return@launch
            if (_state.value.startup !is StartupState.Ready) {
                startupJob?.cancel()
                _state.update { it.copy(startup = StartupState.Ready) }
            }
            tune(channel)
        }
    }

    fun zapNext() = zap(+1)

    fun zapPrevious() = zap(-1)

    private fun zap(direction: Int, automatic: Boolean = false) {
        if (_state.value.startup !is StartupState.Ready) return
        lastZapDirection = if (direction >= 0) +1 else -1
        if (!zapsThroughAll(lineupFilter.value, lineup.value, playback.state.value)) {
            zapWithin(lineup.value, direction, automatic)
            return
        }
        // The list cannot be used for changing channels: go through all channels (H1, TV review 3).
        val all = allChannels.value
        if (all != null) {
            if (zapWithin(all, direction, automatic)) announceAllChannels()
            return
        }
        if (allChannelsZapJob?.isActive == true) return // the first press is still waiting for the list
        allChannelsZapJob = viewModelScope.launch {
            val loaded = withTimeoutOrNull(ALL_CHANNELS_WAIT_MS) { allChannels.filterNotNull().first() } ?: return@launch
            if (zapWithin(loaded, direction, automatic)) announceAllChannels()
        }
    }

    /** Tunes the neighbour of the current channel in [list]. False when there is no other channel to go to. */
    private fun zapWithin(list: List<Channel>, direction: Int, automatic: Boolean): Boolean {
        val current = _state.value.channel
        val target = Lineups.neighbor(list, current?.id, current?.number, direction) ?: return false
        if (target.id == current?.id) return false
        tuneInternal(target, fromFilter = null, showBanner = true, fromStartup = false, automatic = automatic, byZap = true)
        return true
    }

    private fun zapsThroughAll(filter: ChannelFilter, list: List<Channel>, ps: PlaybackState): Boolean =
        filter != ChannelFilter.All && Lineups.needsAllChannels(list, failingId = (ps as? PlaybackState.Failed)?.channel?.id)

    /** Says once per list, in plain words, why Up/Down now go through all channels. */
    private fun announceAllChannels() {
        val filter = lineupFilter.value
        if (allChannelsNoticeFor == filter) return
        allChannelsNoticeFor = filter
        val favorites = filter is ChannelFilter.Favorites
        val text = when (Lineups.allChannelsReason(lineup.value)) {
            AllChannelsReason.TOO_FEW -> if (favorites) R.string.zap_all_too_few_favorites else R.string.zap_all_too_few_in_list
            AllChannelsReason.NONE_WORKING -> if (favorites) R.string.zap_all_favorites_not_playing else R.string.zap_all_list_not_playing
        }
        _events.trySend(WatchEvent.Message(text))
    }

    /** Keeps [WatchUiState.zapsThroughAllChannels] and [WatchUiState.canChangeChannel] up to date for the UIs. */
    private fun observeZapList() {
        viewModelScope.launch {
            combine(allChannelsNeeded, lineup, allChannels, currentChannelId) { needed, list, all, currentId ->
                val effective = if (needed) all else list
                // Unknown (still loading) counts as "can change": a hint must never flicker away while a list loads.
                val canChange = effective == null || effective.isEmpty() || effective.any { it.id != currentId }
                needed to canChange
            }.distinctUntilChanged().collect { (needed, canChange) ->
                _state.update { it.copy(zapsThroughAllChannels = needed, canChangeChannel = canChange) }
            }
        }
    }

    /** Whether an automatic skip has somewhere to go. */
    private fun hasOtherChannelToZapTo(): Boolean {
        val list = if (zapsThroughAll(lineupFilter.value, lineup.value, playback.state.value)) allChannels.value ?: return true else lineup.value
        val currentId = _state.value.channel?.id
        return list.any { it.id != currentId }
    }

    /** Jump back to the channel watched before the current one. */
    fun previousChannel() {
        val prev = previousChannel
        if (prev != null) {
            tune(prev)
            return
        }
        val currentId = _state.value.channel?.id ?: return
        viewModelScope.launch { history.previousWatched(currentId)?.let { tune(it) } }
    }

    fun retry() {
        val channel = _state.value.channel ?: return
        if (playback.state.value is PlaybackState.Idle) tune(channel, showBanner = false) else playback.retry()
    }

    fun togglePause() {
        when (val s = playback.state.value) {
            is PlaybackState.Playing -> if (s.isPaused) playback.resume() else playback.pause()
            else -> Unit
        }
    }

    /** The viewer chose the list Up/Down follow. */
    fun setLineupFilter(filter: ChannelFilter) {
        if (filter != lineupFilter.value) {
            // Their own choice: turning Simple Mode off later keeps it, and Simple Mode no longer puts favourites first.
            filterBeforeSimpleMode = null
            if (settings.value.simpleMode) listChosenInSimpleMode = true
        }
        applyLineupFilter(filter)
    }

    /**
     * The channels of [filter] in display order, for a list the viewer is looking at before it is the Up/Down list (the TV
     * channel list shows a list without changing where Up/Down go, TV review 5 E). A category list is All channels while
     * categories are off (D42).
     */
    fun channelsIn(filter: ChannelFilter): Flow<List<Channel>> =
        combine(sortMode, settings.map { it.showCategories }.distinctUntilChanged()) { sort, cats -> sort to cats }
            .flatMapLatest { (sort, cats) -> lineupFlow(CategoryLists.usable(filter, cats), sort) }

    /**
     * The viewer chose [list] and pressed OK on [channel] in it (TV channel list, a Browse screen): from now on Up/Down go
     * through that list (D6). Looking at a list never changes them, only this does. Returns the list Up/Down follow from
     * now on when this changed it — the UI says so once — else null.
     */
    fun tuneFromChosenList(channel: Channel, list: ChannelFilter): ChannelFilter? {
        val before = lineupFilter.value
        tune(channel, fromFilter = list)
        return lineupFilter.value.takeIf { it != before }
    }

    private fun applyLineupFilter(wanted: ChannelFilter) {
        // A category list (from a restored screen, say) is never used while categories are off (D42).
        val filter = CategoryLists.usable(wanted, settings.value.showCategories)
        if (filter != lineupFilter.value) allChannelsNoticeFor = null
        lineupFilter.value = filter
        _state.update { it.copy(lineupFilter = filter) }
    }

    private fun lineupFlow(filter: ChannelFilter, sort: SortMode): Flow<List<Channel>> = when (filter) {
        is ChannelFilter.Favorites -> favorites.observeFavorites(filter.groupId).map { list -> list.filterNot { it.isBlocked } }
        ChannelFilter.Recent -> history.observeRecent(50).map { list -> list.filterNot { it.isBlocked } }
        else -> channels.observeLineup(filter, sort)
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Numeric entry
    // ---------------------------------------------------------------------------------------------------------------

    fun onDigit(digit: Int) {
        if (!settings.value.numericEntryEnabled || digit !in 0..9) return
        val entry = Lineups.appendDigit(_state.value.numberEntry, digit)
        _state.update { it.copy(numberEntry = entry) }
        numberJob?.cancel()
        if (entry.length >= Lineups.MAX_NUMBER_DIGITS) {
            commitNumberEntry()
        } else {
            val timeout = if (settings.value.simpleMode) NUMBER_TIMEOUT_SIMPLE_MS else NUMBER_TIMEOUT_MS
            numberJob = viewModelScope.launch {
                delay(timeout)
                commitNumberEntry()
            }
        }
    }

    /** OK pressed while digits are shown, or the entry timed out. */
    fun commitNumberEntry() {
        numberJob?.cancel()
        val number = _state.value.numberEntry?.toIntOrNull()
        _state.update { it.copy(numberEntry = null) }
        if (number == null || number <= 0) return
        viewModelScope.launch {
            val channel = channels.getChannelByNumber(number)?.takeUnless { it.isBlocked }
            if (channel == null) {
                _events.send(WatchEvent.Message(R.string.number_entry_not_found, listOf(number)))
            } else {
                tune(channel)
            }
        }
    }

    fun cancelNumberEntry() {
        numberJob?.cancel()
        _state.update { it.copy(numberEntry = null) }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Banner
    // ---------------------------------------------------------------------------------------------------------------

    /** Show the info banner for the current channel again (Info key / tap). */
    fun showInfo() {
        _state.value.channel?.let { showBanner(it) }
    }

    fun dismissBanner() {
        bannerJob?.cancel()
        _state.update { it.copy(banner = null) }
    }

    private fun showBanner(channel: Channel) {
        val hint = showHintOnFirstBanner
        showHintOnFirstBanner = false
        _state.update { it.copy(banner = ChannelBanner(channel, hint, now())) }
        bannerJob?.cancel()
        val s = settings.value
        var seconds = s.infoOverlaySeconds.coerceIn(2, 30)
        if (s.simpleMode) seconds = maxOf(seconds, 8)
        if (hint) seconds = maxOf(seconds, 8)
        bannerJob = viewModelScope.launch {
            delay(seconds * 1_000L)
            _state.update { if (it.banner?.channel?.id == channel.id) it.copy(banner = null) else it }
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Favorites, picture, tracks, sleep timer, parental lock
    // ---------------------------------------------------------------------------------------------------------------

    fun toggleFavorite(channel: Channel? = _state.value.channel) {
        val target = channel ?: return
        viewModelScope.launch {
            val nowFavorite = favorites.toggleFavorite(target.id)
            _events.send(WatchEvent.Message(if (nowFavorite) R.string.favorite_added else R.string.favorite_removed))
        }
    }

    fun setAspectMode(mode: AspectMode) {
        viewModelScope.launch { settingsRepo.update { it.copy(aspectMode = mode) } }
    }

    fun cycleAspectMode() {
        val modes = AspectMode.entries
        val next = modes[(modes.indexOf(settings.value.aspectMode) + 1) % modes.size]
        setAspectMode(next)
    }

    fun selectAudioTrack(id: String?) = playback.selectAudioTrack(id)

    fun selectSubtitleTrack(id: String?) = playback.selectSubtitleTrack(id)

    /** [minutes] null or 0 turns the timer off. */
    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _state.update { it.copy(sleepTimerEndsAt = null) }
            return
        }
        val endsAt = now() + minutes * 60_000L
        _state.update { it.copy(sleepTimerEndsAt = endsAt) }
        sleepJob = viewModelScope.launch {
            delay(minutes * 60_000L)
            playback.stop()
            _state.update { it.copy(sleepTimerEndsAt = null) }
            _events.send(WatchEvent.SleepTimerEnded)
        }
    }

    /** Returns false for a wrong PIN. On success the pending channel is tuned and the lock stays open this session. */
    fun submitPin(pin: String): Boolean {
        val pending = _state.value.pinRequestFor ?: return true
        if (!ParentalPin.verify(pin, settings.value.parentalPinHash)) return false
        unlockedThisSession = true
        _state.update { it.copy(pinRequestFor = null) }
        tune(pending)
        return true
    }

    fun cancelPinRequest() {
        _state.update { it.copy(pinRequestFor = null) }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Lifecycle and recovery
    // ---------------------------------------------------------------------------------------------------------------

    /** Activity stopped (not in picture-in-picture): stop the stream so no audio keeps playing in the background. */
    fun onBackground() {
        foreground.value = false
        clearAutoSkip()
        failedWhenLeft = playback.state.value is PlaybackState.Failed
        startJob?.cancel()
        playbackRecoveryJob?.cancel()
        if (_state.value.startup is StartupState.Ready && _state.value.channel != null) resumeOnForeground = true
        if (playback.state.value !is PlaybackState.Idle) playback.stop()
    }

    /** Activity visible again: resume the channel that was playing. */
    fun onForeground() {
        foreground.value = true
        if (!resumeOnForeground) return
        resumeOnForeground = false
        val channel = _state.value.channel ?: return
        lastTuneAt = null // a resume is not a rapid zap: start immediately
        if (_state.value.startup !is StartupState.Ready) return
        if (failedWhenLeft) {
            // Do not greet the viewer with the same error again: go back to the last channel that really played.
            failedWhenLeft = false
            viewModelScope.launch {
                val last = history.lastWatched()?.takeUnless { it.isBlocked || it.id == channel.id }
                if (last != null) tune(last) else tune(channel, showBanner = false)
            }
        } else {
            tune(channel, showBanner = false)
        }
    }

    /**
     * A channel that fails (for any reason other than no internet) moves on to the next channel after a visible
     * countdown, at most [MAX_AUTO_SKIPS] times in a row, so a dead channel never strands the viewer:
     * - in Simple Mode always;
     * - otherwise only when it was reached by changing channels and [AppSettings.skipFailedWhenZapping] is on. A channel
     *   chosen directly (number, list, guide, search, resume) keeps the "not working" panel.
     * The skip continues in the direction of the last channel change.
     */
    private fun observeAutoSkip() {
        viewModelScope.launch {
            playback.state.collect { s ->
                when {
                    s is PlaybackState.Playing -> {
                        autoSkips = 0
                        clearAutoSkip()
                    }
                    s is PlaybackState.Failed && s.kind != FailureKind.NO_NETWORK && skipsFailedChannel() &&
                        foreground.value && _state.value.startup is StartupState.Ready &&
                        s.channel.id == _state.value.channel?.id && autoSkips < MAX_AUTO_SKIPS &&
                        hasOtherChannelToZapTo() -> scheduleAutoSkip(s.channel.id)
                    else -> Unit
                }
            }
        }
    }

    /** Whether the tuned channel, should it fail, is skipped automatically (see [observeAutoSkip]). */
    private fun skipsFailedChannel(): Boolean {
        val s = settings.value
        return s.simpleMode || (reachedByZap && s.skipFailedWhenZapping)
    }

    private fun scheduleAutoSkip(failedChannelId: Long) {
        autoSkipJob?.cancel()
        _state.update { it.copy(autoSkipAt = now() + AUTO_SKIP_DELAY_MS) }
        autoSkipJob = viewModelScope.launch {
            delay(AUTO_SKIP_DELAY_MS)
            _state.update { it.copy(autoSkipAt = null) }
            val ps = playback.state.value
            if (ps is PlaybackState.Failed && ps.channel.id == failedChannelId && foreground.value && skipsFailedChannel()) {
                autoSkips++
                zap(lastZapDirection, automatic = true)
            }
        }
    }

    /**
     * Any key press / touch while the countdown runs: the viewer stays on this channel. Outside Simple Mode that makes
     * it a channel they chose, so trying it again and failing shows the panel instead of a new countdown.
     */
    fun cancelAutoSkip() {
        if (autoSkipJob?.isActive == true || _state.value.autoSkipAt != null) reachedByZap = false
        clearAutoSkip()
    }

    private fun clearAutoSkip() {
        autoSkipJob?.cancel()
        autoSkipJob = null
        if (_state.value.autoSkipAt != null) _state.update { it.copy(autoSkipAt = null) }
    }

    /**
     * Turning Simple Mode on mid-session puts favorites first right away (when there are any); turning it off goes
     * back to the list Up/Down followed before, unless the viewer has chosen another list since.
     */
    private fun observeSimpleModeToggle() {
        val myFavorites = ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID)
        viewModelScope.launch {
            settings.map { it.simpleMode }.distinctUntilChanged().drop(1).collect { simple ->
                listChosenInSimpleMode = false
                if (simple) {
                    if (lineupFilter.value != myFavorites && favorites.observeFavorites(FavoriteGroup.DEFAULT_ID).first().isNotEmpty()) {
                        val before = lineupFilter.value
                        applyLineupFilter(myFavorites)
                        filterBeforeSimpleMode = before
                    }
                } else {
                    val before = filterBeforeSimpleMode
                    filterBeforeSimpleMode = null
                    if (before != null && lineupFilter.value == myFavorites) applyLineupFilter(before)
                }
            }
        }
    }

    /**
     * Favourites added while Simple Mode is on (TV review 5 B): as soon as two or more of them work, Up/Down go through
     * favourites and the viewer is told once — unless the viewer chose another Up/Down list since Simple Mode was switched
     * on. The state when Simple Mode is switched on (or at start-up) is left to [observeSimpleModeToggle] / start-up.
     * D31's fallback still applies the other way: favourites Up/Down cannot use make them go through all channels.
     */
    private fun observeFavoritesInSimpleMode() {
        val myFavorites = ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID)
        viewModelScope.launch {
            settings.map { it.simpleMode }.distinctUntilChanged()
                .flatMapLatest { on -> if (on) favorites.observeFavorites(FavoriteGroup.DEFAULT_ID).drop(1) else emptyFlow() }
                .collect { favs ->
                    if (!startupLineupDecided || listChosenInSimpleMode || lineupFilter.value == myFavorites) return@collect
                    val working = favs.count { !it.isBlocked && !it.isTemporarilyUnavailable }
                    if (working < SIMPLE_MODE_MIN_FAVORITES) return@collect
                    val before = lineupFilter.value
                    applyLineupFilter(myFavorites)
                    if (filterBeforeSimpleMode == null) filterBeforeSimpleMode = before
                    _events.trySend(WatchEvent.Message(R.string.zap_favorites_now))
                }
        }
    }

    /**
     * Turning "Channel categories" off while Up/Down go through a category list puts them on all channels and says so
     * once (D42); a category list remembered for when Simple Mode is turned off becomes all channels too.
     */
    private fun observeCategoriesSetting() {
        viewModelScope.launch {
            settings.map { it.showCategories }.distinctUntilChanged().collect { on ->
                if (on) return@collect
                if (filterBeforeSimpleMode is ChannelFilter.Category) filterBeforeSimpleMode = ChannelFilter.All
                if (lineupFilter.value is ChannelFilter.Category) {
                    applyLineupFilter(ChannelFilter.All)
                    _events.trySend(WatchEvent.Message(R.string.categories_off_all_channels))
                }
            }
        }
    }

    private fun observeNetwork() {
        viewModelScope.launch {
            network.isOnline.drop(1).collect { online ->
                if (!online) return@collect
                when (_state.value.startup) {
                    StartupState.NoInternet -> retryStartup()
                    StartupState.Ready -> {
                        val ps = playback.state.value
                        if (foreground.value && ps is PlaybackState.Failed && ps.kind in RECOVERABLE_ON_RECONNECT &&
                            ps.channel.id == _state.value.channel?.id
                        ) {
                            playback.retry()
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    /**
     * A channel that failed only because the network was unreachable is retried on a short bounded backoff
     * (5 s, 15 s, 45 s) even when no connectivity change is reported. Any other channel change resets the budget.
     */
    private fun observeNetworkFailures() {
        viewModelScope.launch {
            playback.state.collect { s ->
                when {
                    s is PlaybackState.Playing -> playbackRecoveries = 0
                    s is PlaybackState.Failed && s.kind == FailureKind.NO_NETWORK &&
                        s.channel.id == _state.value.channel?.id && _state.value.startup is StartupState.Ready &&
                        playbackRecoveries < PLAYBACK_RECOVERY_DELAYS_MS.size -> {
                        val wait = PLAYBACK_RECOVERY_DELAYS_MS[playbackRecoveries++]
                        playbackRecoveryJob?.cancel()
                        playbackRecoveryJob = viewModelScope.launch {
                            delay(wait)
                            val now = playback.state.value
                            if (foreground.value && now is PlaybackState.Failed && now.channel.id == s.channel.id) playback.retry()
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    /** Records history after a channel has really played for a few seconds. */
    private fun observePlaybackOutcomes() {
        viewModelScope.launch {
            playback.state
                .map { s -> (s as? PlaybackState.Playing)?.channel?.id }
                .distinctUntilChanged()
                .collect { playingId ->
                    historyJob?.cancel()
                    if (playingId != null && playingId == _state.value.channel?.id) {
                        historyJob = viewModelScope.launch {
                            delay(HISTORY_AFTER_MS)
                            if (_state.value.channel?.id == playingId) history.recordWatched(playingId)
                        }
                    }
                }
        }
    }

    /** Keeps the tuned channel snapshot fresh (favorite flag, name, number changes). */
    private fun observeCurrentChannel() {
        viewModelScope.launch {
            currentChannelId
                .flatMapLatest { id -> if (id == null) emptyFlow() else channels.observeChannel(id) }
                .filterNotNull()
                .collect { fresh ->
                    if (fresh.isBlocked && _state.value.channel?.id == fresh.id) {
                        leaveBlockedChannel(fresh)
                        return@collect
                    }
                    _state.update { st ->
                        if (st.channel?.id == fresh.id) {
                            st.copy(channel = fresh, banner = st.banner?.let { b -> if (b.channel.id == fresh.id) b.copy(channel = fresh) else b })
                        } else st
                    }
                }
        }
    }

    /** The playing channel was just blocked: move to the next channel, or stop when there is none. */
    private fun leaveBlockedChannel(blocked: Channel) {
        val next = Lineups.neighbor(lineup.value.filterNot { it.id == blocked.id || it.isBlocked }, null, blocked.number, +1)
        if (next != null) {
            tune(next)
        } else {
            startJob?.cancel()
            playback.stop()
            currentChannelId.value = null
            _state.update { it.copy(channel = null, banner = null) }
        }
    }

    private fun observeSettingsForPlayback() {
        viewModelScope.launch {
            settings.map { it.toPlaybackConfig() }.distinctUntilChanged().collect { playback.updateConfig(it) }
        }
    }

    /** Now-playing titles for list rows; pass only the ids currently on screen. */
    fun nowPlaying(channelIds: Collection<Long>): Flow<Map<Long, Program>> =
        if (channelIds.isEmpty() || !settings.value.epgEnabled) flowOf(emptyMap()) else epg.observeNowPlaying(channelIds)

    override fun onCleared() {
        playback.setChannelSkipHandler(null)
    }

    private fun <T> Flow<T>.stateInLazily(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    companion object {
        const val FIRST_LAUNCH_ATTEMPTS = 6
        const val RAPID_ZAP_WINDOW_MS = 450L
        const val ZAP_SETTLE_MS = 300L
        /** Restarted after every digit, so four-digit numbers can be typed at a relaxed pace; OK commits at once. */
        const val NUMBER_TIMEOUT_MS = 3_000L
        const val NUMBER_TIMEOUT_SIMPLE_MS = 5_000L
        const val AUTO_SKIP_DELAY_MS = 6_000L
        const val MAX_AUTO_SKIPS = 5
        /** Working favourites Simple Mode needs before it puts favourites first by itself (TV review 5 B). */
        const val SIMPLE_MODE_MIN_FAVORITES = 2
        /** How long the first press after a list became unusable waits for all channels to load. */
        const val ALL_CHANNELS_WAIT_MS = 5_000L
        const val HISTORY_AFTER_MS = 4_000L
        const val OFFLINE_RETRY_BASE_MS = 10_000L
        const val MAX_OFFLINE_RETRIES = 5
        val PLAYBACK_RECOVERY_DELAYS_MS = longArrayOf(5_000L, 15_000L, 45_000L)
        private val RECOVERABLE_ON_RECONNECT = setOf(FailureKind.NO_NETWORK, FailureKind.TIMEOUT, FailureKind.SERVER_ERROR, FailureKind.UNKNOWN)

        fun factory(graph: AppGraph): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                WatchViewModel(
                    channels = graph.channels,
                    playlists = graph.playlists,
                    epg = graph.epg,
                    favorites = graph.favorites,
                    history = graph.history,
                    settingsRepo = graph.settings,
                    network = graph.network,
                    playback = graph.playback,
                )
            }
        }
    }
}

fun AppSettings.toPlaybackConfig() = PlaybackConfig(
    connectTimeoutSeconds = connectTimeoutSeconds,
    maxAutoRetries = maxAutoRetries,
    bufferProfile = bufferProfile,
    decoderMode = decoderMode,
    preferredAudioLanguage = preferredAudioLanguage,
    subtitlesEnabled = subtitlesEnabled,
    preferredSubtitleLanguage = preferredSubtitleLanguage,
)
