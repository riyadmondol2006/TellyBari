package com.riyadm.tellybari.core.ui.fakes

import android.app.PendingIntent
import androidx.media3.common.Player
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.AddSourceResult
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.BackupRepository
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.ChannelRepository
import com.riyadm.tellybari.core.model.EpgRepository
import com.riyadm.tellybari.core.model.EpgSource
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.FavoritesRepository
import com.riyadm.tellybari.core.model.HistoryRepository
import com.riyadm.tellybari.core.model.NetworkMonitor
import com.riyadm.tellybari.core.model.NowNext
import com.riyadm.tellybari.core.model.PlaylistRepository
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.model.ProgramReminder
import com.riyadm.tellybari.core.model.RefreshResult
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.model.ReminderRepository
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.model.SortMode
import com.riyadm.tellybari.core.model.StreamSource
import com.riyadm.tellybari.core.playback.PlayRequest
import com.riyadm.tellybari.core.playback.PlaybackConfig
import com.riyadm.tellybari.core.playback.PlaybackController
import com.riyadm.tellybari.core.playback.PlaybackDiagnostics
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.playback.TrackOptions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

fun channel(id: Long, number: Int = id.toInt(), name: String = "Channel $id", categories: List<String> = emptyList()) =
    Channel(id = id, key = "key$id", number = number, name = name, categories = categories)

/** In-memory catalog shared by the channel / favorites / history fakes. */
class FakeStore {
    val channels = MutableStateFlow<List<Channel>>(emptyList())
    val favoriteIds = MutableStateFlow<List<Long>>(emptyList())
    val history = MutableStateFlow<List<Long>>(emptyList())
}

class FakeChannels(private val store: FakeStore) : ChannelRepository {
    var candidates: List<Channel> = emptyList()

    private fun decorate(c: Channel) = c.copy(isFavorite = c.id in store.favoriteIds.value)

    override fun observeLineup(filter: ChannelFilter, sort: SortMode): Flow<List<Channel>> =
        combine(store.channels, store.favoriteIds) { list, _ ->
            list.filter { !it.isHidden && !it.isBlocked }
                .filter { c ->
                    when (filter) {
                        is ChannelFilter.Category -> filter.id in c.categories
                        else -> true
                    }
                }
                .sortedBy { it.number }
                .map(::decorate)
        }

    override fun search(query: String, filter: ChannelFilter, limit: Int): Flow<List<Channel>> =
        store.channels.map { l -> l.filter { it.name.contains(query, ignoreCase = true) }.take(limit) }

    override fun observeChannel(id: Long): Flow<Channel?> =
        combine(store.channels, store.favoriteIds) { list, _ -> list.firstOrNull { it.id == id }?.let(::decorate) }

    override suspend fun getChannel(id: Long) = store.channels.value.firstOrNull { it.id == id }
    override suspend fun getChannelByKey(key: String) = store.channels.value.firstOrNull { it.key == key }
    override suspend fun getChannelByNumber(number: Int) = store.channels.value.firstOrNull { it.number == number }
    override suspend fun getStreams(channelId: Long) =
        listOf(StreamSource(id = channelId * 10, channelId = channelId, url = "https://example.invalid/$channelId.m3u8"))

    override fun observeCategories(): Flow<List<Facet>> = store.channels.map { list ->
        list.flatMap { it.categories }.groupingBy { it }.eachCount().map { (id, n) -> Facet(id, n) }.sortedByDescending { it.count }
    }
    override fun observeCountries(): Flow<List<Facet>> = flowOf(emptyList())
    override fun observeLanguages(): Flow<List<Facet>> = flowOf(emptyList())
    override fun observeHiddenChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override fun observeBlockedChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun setHidden(channelId: Long, hidden: Boolean) = Unit
    override suspend fun setBlocked(channelId: Long, blocked: Boolean) = Unit
    override suspend fun setCustomNumber(channelId: Long, number: Int?) = true
    override suspend fun count() = store.channels.value.size
    override suspend fun firstLaunchCandidates(limit: Int) = candidates.take(limit)
}

class FakePlaylists(private val store: FakeStore) : PlaylistRepository {
    var nextResult: RefreshResult = RefreshResult.Updated(0)
    var onRefresh: () -> Unit = {}
    var refreshCalls = 0
    override val refreshState = MutableStateFlow<RefreshState>(RefreshState.Idle)
    override suspend fun refresh(force: Boolean): RefreshResult {
        refreshCalls++
        onRefresh()
        return nextResult
    }
    override fun observeSources(): Flow<List<PlaylistSource>> = flowOf(emptyList())
    val addedNames = mutableListOf<String>()
    override suspend fun addSource(name: String, url: String): Result<PlaylistSource> {
        addedNames += name
        return Result.failure(UnsupportedOperationException())
    }
    val accounts = mutableListOf<SourceAccount>()

    /** The provider's server; a test may let it wait. */
    var onAddAccount: suspend (SourceAccount) -> AddSourceResult = { AddSourceResult.Failed(AddSourceError.SERVER_UNREACHABLE) }
    override suspend fun addAccount(account: SourceAccount): AddSourceResult {
        accounts += account
        return onAddAccount(account)
    }
    override suspend fun removeSource(id: Long) = Unit
    override suspend fun setSourceEnabled(id: Long, enabled: Boolean) = Unit
    override fun schedulePeriodicRefresh() = Unit
}

class FakeEpg : EpgRepository {
    override val refreshState = MutableStateFlow<RefreshState>(RefreshState.Idle)
    override suspend fun refresh(force: Boolean): RefreshResult = RefreshResult.NotModified
    override fun observeNowNext(channelId: Long): Flow<NowNext> = flowOf(NowNext.EMPTY)
    override fun observeNowPlaying(channelIds: Collection<Long>): Flow<Map<Long, Program>> = flowOf(emptyMap())
    override fun observePrograms(channelIds: Collection<Long>, fromMillis: Long, toMillis: Long) = flowOf(emptyMap<Long, List<Program>>())
    override suspend fun getProgram(programId: Long): Program? = null
    override fun observeSources(): Flow<List<EpgSource>> = flowOf(emptyList())
    override suspend fun addSource(url: String) = Result.failure<EpgSource>(UnsupportedOperationException())
    override suspend fun removeSource(id: Long) = Unit
    override suspend fun setSourceEnabled(id: Long, enabled: Boolean) = Unit
    override fun schedulePeriodicRefresh() = Unit
}

class FakeFavorites(private val store: FakeStore) : FavoritesRepository {
    override fun observeGroups(): Flow<List<FavoriteGroup>> = flowOf(listOf(FavoriteGroup(FavoriteGroup.DEFAULT_ID, "Favorites", 0)))
    override fun observeFavorites(groupId: Long): Flow<List<Channel>> =
        combine(store.channels, store.favoriteIds) { list, ids -> ids.mapNotNull { id -> list.firstOrNull { it.id == id }?.copy(isFavorite = true) } }
    override suspend fun toggleFavorite(channelId: Long): Boolean {
        val ids = store.favoriteIds.value
        return if (channelId in ids) {
            store.favoriteIds.value = ids - channelId
            false
        } else {
            store.favoriteIds.value = ids + channelId
            true
        }
    }
    override suspend fun addToGroup(channelId: Long, groupId: Long) = Unit
    override suspend fun removeFromGroup(channelId: Long, groupId: Long) = Unit
    override suspend fun reorder(groupId: Long, orderedChannelIds: List<Long>) = Unit
    override suspend fun createGroup(name: String) = FavoriteGroup(2, name, 1)
    override suspend fun renameGroup(groupId: Long, name: String) = Unit
    override suspend fun deleteGroup(groupId: Long) = Unit
    override suspend fun groupsOf(channelId: Long): Set<Long> = emptySet()
}

class FakeHistory(private val store: FakeStore) : HistoryRepository {
    override fun observeRecent(limit: Int): Flow<List<Channel>> =
        combine(store.channels, store.history) { list, ids -> ids.mapNotNull { id -> list.firstOrNull { it.id == id } }.take(limit) }
    override suspend fun recordWatched(channelId: Long) {
        store.history.value = listOf(channelId) + (store.history.value - channelId)
    }
    override suspend fun lastWatched(): Channel? = store.history.value.firstOrNull()?.let { id -> store.channels.value.firstOrNull { it.id == id } }
    override suspend fun previousWatched(currentChannelId: Long): Channel? =
        store.history.value.firstOrNull { it != currentChannelId }?.let { id -> store.channels.value.firstOrNull { it.id == id } }
    override suspend fun clear() {
        store.history.value = emptyList()
    }
}

class FakeSettings(initial: AppSettings = AppSettings()) : SettingsRepository {
    override val settings = MutableStateFlow(initial)
    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        settings.value = transform(settings.value)
    }
    override suspend fun resetToDefaults() {
        settings.value = AppSettings()
    }
}

class FakeNetwork(online: Boolean = true) : NetworkMonitor {
    override val isOnline = MutableStateFlow(online)
}

/**
 * Playback fake. By default every play() goes Connecting → Playing synchronously; [outcomes] can make a channel
 * fail, or [manual] leaves it Connecting so the test decides.
 */
class FakePlayback : PlaybackController {
    val requests = mutableListOf<PlayRequest>()
    val outcomes = mutableMapOf<Long, FailureKind>()
    var manual = false
    var stops = 0
    var retries = 0
    var skipHandler: ((Int) -> Unit)? = null

    override val player: Player get() = error("not used in unit tests")
    override val state = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    override val tracks: StateFlow<TrackOptions> = MutableStateFlow(TrackOptions())
    override val diagnostics: StateFlow<PlaybackDiagnostics> = MutableStateFlow(PlaybackDiagnostics())

    override fun play(request: PlayRequest) {
        requests += request
        state.value = PlaybackState.Connecting(request.channel, 0, request.streams.size, 0)
        if (manual) return
        val fail = outcomes[request.channel.id]
        state.value = if (fail != null) PlaybackState.Failed(request.channel, fail, "test") else PlaybackState.Playing(request.channel)
    }

    override fun retry() {
        retries++
        state.value.channel?.let { c -> state.value = PlaybackState.Playing(c) }
    }
    override fun stop() {
        stops++
        state.value = PlaybackState.Idle
    }
    override fun pause() = Unit
    override fun resume() = Unit
    override fun selectAudioTrack(trackId: String?) = Unit
    override fun selectSubtitleTrack(trackId: String?) = Unit
    override fun setAudioOnly(enabled: Boolean) = Unit
    override fun updateConfig(config: PlaybackConfig) = Unit
    override fun setChannelSkipHandler(handler: ((direction: Int) -> Unit)?) {
        skipHandler = handler
    }
    override fun setSessionActivity(intent: PendingIntent) = Unit
    override fun release() = Unit
}

class FakeBackup : BackupRepository {
    override suspend fun exportJson() = "{}"
    override suspend fun importJson(json: String) = Result.success(Unit)
}

class FakeReminders : ReminderRepository {
    override fun observeReminders(): Flow<List<ProgramReminder>> = flowOf(emptyList())
    override suspend fun setReminder(program: Program, channel: Channel) = Unit
    override suspend fun cancelReminder(programId: Long) = Unit
}
