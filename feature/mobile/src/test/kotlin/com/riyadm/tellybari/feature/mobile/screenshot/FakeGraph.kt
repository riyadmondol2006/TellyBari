package com.riyadm.tellybari.feature.mobile.screenshot

import android.app.Application
import android.app.PendingIntent
import androidx.media3.common.Player
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.AddSourceResult
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.AppUpdate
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
import com.riyadm.tellybari.core.model.UpdateRepository
import com.riyadm.tellybari.core.model.UpdateState
import com.riyadm.tellybari.core.playback.PlayRequest
import com.riyadm.tellybari.core.playback.PlaybackConfig
import com.riyadm.tellybari.core.playback.PlaybackController
import com.riyadm.tellybari.core.playback.PlaybackDiagnostics
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.playback.TrackOptions
import com.riyadm.tellybari.core.playback.VideoInfo
import com.riyadm.tellybari.core.ui.AppGraph
import com.riyadm.tellybari.core.ui.AppGraphOwner
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/*
 * Test-only fake data layer for the mobile screenshot tests. All names are synthetic ("Demo …"); no network.
 */

/** Robolectric application that serves [FakeGraph] through `Context.appGraph`. */
class TestApp : Application(), AppGraphOwner {
    override val graph: AppGraph get() = current

    companion object {
        var current: FakeGraph = FakeGraph()
    }
}

private val DemoChannels = listOf(
    Channel(1, "k1", 1, "Demo News 24", countryCode = "BD", categories = listOf("news"), languages = listOf("ben"), qualityLabel = "1080p"),
    Channel(2, "k2", 2, "Demo Sports One", countryCode = "IN", categories = listOf("sports"), languages = listOf("eng")),
    Channel(3, "k3", 3, "Demo Kids Fun", countryCode = "GB", categories = listOf("kids"), languages = listOf("eng")),
    Channel(4, "k4", 4, "Demo Music Hits", countryCode = "BD", categories = listOf("music"), languages = listOf("ben"), isNot24x7 = true),
    Channel(5, "k5", 5, "Demo Movies Plus", countryCode = "US", categories = listOf("movies"), languages = listOf("eng")),
    Channel(6, "k6", 6, "Demo Weather", countryCode = "US", categories = listOf("weather"), languages = listOf("eng")),
    Channel(7, "k7", 7, "Demo Cooking", countryCode = "IN", categories = listOf("cooking"), languages = listOf("hin")),
    Channel(8, "k8", 8, "Demo Documentary", countryCode = "GB", categories = listOf("documentary"), languages = listOf("eng")),
    Channel(9, "k9", 9, "Demo Bangla Drama", countryCode = "BD", categories = listOf("entertainment"), languages = listOf("ben")),
    Channel(10, "k10", 10, "Demo Parliament", countryCode = "GB", categories = listOf("legislative"), languages = listOf("eng")),
)

/** Programs for channels 1-5 around [now] (half-hour grid); 6-10 have no guide data. */
fun demoPrograms(now: Long): Map<Long, List<Program>> {
    val slot = 30 * 60_000L
    val start = now - now % slot - 2 * slot
    val titles = listOf("Morning Bulletin", "World Today", "Match Highlights", "Cartoon Time", "Top 20", "Feature Film", "Late Edition")
    return (1L..5L).associateWith { ch ->
        (0 until 12).map { i ->
            val len = if ((i + ch) % 3 == 0L) 2 * slot else slot
            val s = start + i * slot
            Program(
                id = ch * 100 + i,
                channelId = ch,
                title = titles[((i + ch) % titles.size).toInt()],
                description = "Demo description for the screenshot test.",
                startMillis = s,
                endMillis = s + len,
            )
        }.distinctBy { it.startMillis }
    }
}

class FakeGraph(
    val channelList: List<Channel> = DemoChannels,
    favoriteIds: List<Long> = listOf(1, 4, 9),
    historyIds: List<Long> = listOf(1, 2),
    settings: AppSettings = AppSettings(),
    /** Suspend the first playlist download forever (to show "Getting your channels ready"). */
    val hangOnRefresh: Boolean = false,
    val candidates: List<Channel> = emptyList(),
    val now: () -> Long = System::currentTimeMillis,
    /** Channels whose playback fails (timeout), to show the error overlay and the Simple Mode countdown. */
    val failingChannelIds: Set<Long> = emptySet(),
    /** Channel lists shown in Settings › Advanced › Extra channel lists (default: only the built-in one). */
    val playlistSources: List<PlaylistSource> = listOf(
        PlaylistSource(PlaylistSource.DEFAULT_ID, PlaylistSource.DEFAULT_NAME, PlaylistSource.DEFAULT_URL, isBuiltIn = true),
    ),
    /** Guide sources shown in Settings › Program guide › Guide sources. */
    val epgSources: List<EpgSource> = emptyList(),
    /** In-app update state; null = a build that cannot update itself (no update UI). */
    val updateState: UpdateState? = null,
) : AppGraph {
    /** What the provider's server says when an account is added; a test may let it wait. */
    var onAddAccount: suspend (SourceAccount) -> AddSourceResult = { AddSourceResult.Failed(AddSourceError.SERVER_UNREACHABLE) }

    private val favIds = MutableStateFlow(favoriteIds)
    private val hist = MutableStateFlow(historyIds)
    private val settingsFlow = MutableStateFlow(settings)

    private fun decorate(c: Channel) = c.copy(isFavorite = c.id in favIds.value)

    override val channels = object : ChannelRepository {
        override fun observeLineup(filter: ChannelFilter, sort: SortMode): Flow<List<Channel>> = favIds.map {
            channelList.filter { c ->
                when (filter) {
                    is ChannelFilter.Category -> filter.id in c.categories
                    is ChannelFilter.Country -> c.countryCode == filter.code
                    is ChannelFilter.Language -> filter.code in c.languages
                    else -> true
                }
            }.map(::decorate)
        }

        override fun search(query: String, filter: ChannelFilter, limit: Int): Flow<List<Channel>> =
            favIds.map { channelList.filter { it.name.contains(query, ignoreCase = true) }.map(::decorate) }

        override fun observeChannel(id: Long): Flow<Channel?> = favIds.map { channelList.firstOrNull { it.id == id }?.let(::decorate) }
        override suspend fun getChannel(id: Long) = channelList.firstOrNull { it.id == id }?.let(::decorate)
        override suspend fun getChannelByKey(key: String) = channelList.firstOrNull { it.key == key }?.let(::decorate)
        override suspend fun getChannelByNumber(number: Int) = channelList.firstOrNull { it.number == number }?.let(::decorate)
        override suspend fun getStreams(channelId: Long) =
            listOf(StreamSource(id = channelId, channelId = channelId, url = "https://example.invalid/$channelId.m3u8"))

        private fun facets(sel: (Channel) -> List<String>): Flow<List<Facet>> = flowOf(
            channelList.flatMap(sel).groupingBy { it }.eachCount().map { (k, v) -> Facet(k, v) }.sortedByDescending { it.count },
        )

        override fun observeCategories() = facets { it.categories }
        override fun observeCountries() = facets { listOfNotNull(it.countryCode) }
        override fun observeLanguages() = facets { it.languages }
        override fun observeHiddenChannels(): Flow<List<Channel>> = flowOf(emptyList())
        override fun observeBlockedChannels(): Flow<List<Channel>> = flowOf(emptyList())
        override suspend fun setHidden(channelId: Long, hidden: Boolean) = Unit
        override suspend fun setBlocked(channelId: Long, blocked: Boolean) = Unit
        override suspend fun setCustomNumber(channelId: Long, number: Int?) = true
        override suspend fun count() = channelList.size
        override suspend fun firstLaunchCandidates(limit: Int) = candidates.take(limit)
    }

    override val playlists = object : PlaylistRepository {
        override val refreshState = MutableStateFlow<RefreshState>(RefreshState.Idle)
        override suspend fun refresh(force: Boolean): RefreshResult {
            if (hangOnRefresh) {
                refreshState.value = RefreshState.Running(0.42f)
                awaitCancellation()
            }
            return RefreshResult.NotModified
        }

        override fun observeSources(): Flow<List<PlaylistSource>> = flowOf(playlistSources)

        override suspend fun addSource(name: String, url: String) = Result.failure<PlaylistSource>(UnsupportedOperationException())
        override suspend fun addAccount(account: SourceAccount): AddSourceResult = onAddAccount(account)
        override suspend fun removeSource(id: Long) = Unit
        override suspend fun setSourceEnabled(id: Long, enabled: Boolean) = Unit
        override fun schedulePeriodicRefresh() = Unit
    }

    override val epg = object : EpgRepository {
        private fun all() = demoPrograms(now())
        override val refreshState = MutableStateFlow<RefreshState>(RefreshState.Idle)
        override suspend fun refresh(force: Boolean): RefreshResult = RefreshResult.NotModified
        override fun observeNowNext(channelId: Long): Flow<NowNext> {
            val t = now()
            val list = all()[channelId].orEmpty()
            val current = list.firstOrNull { it.isLiveAt(t) }
            return flowOf(NowNext(current, list.firstOrNull { it.startMillis >= (current?.endMillis ?: t) }))
        }

        override fun observeNowPlaying(channelIds: Collection<Long>): Flow<Map<Long, Program>> {
            val t = now()
            val live = all().filterKeys { it in channelIds }.mapNotNull { (k, v) -> v.firstOrNull { it.isLiveAt(t) }?.let { k to it } }
            return flowOf(live.toMap())
        }

        override fun observePrograms(channelIds: Collection<Long>, fromMillis: Long, toMillis: Long) =
            flowOf(channelIds.associateWith { id -> all()[id].orEmpty().filter { it.endMillis > fromMillis && it.startMillis < toMillis } })

        override suspend fun getProgram(programId: Long): Program? = null
        override fun observeSources(): Flow<List<EpgSource>> = flowOf(epgSources)
        override suspend fun addSource(url: String) = Result.failure<EpgSource>(UnsupportedOperationException())
        override suspend fun removeSource(id: Long) = Unit
        override suspend fun setSourceEnabled(id: Long, enabled: Boolean) = Unit
        override fun schedulePeriodicRefresh() = Unit
    }

    override val favorites = object : FavoritesRepository {
        override fun observeGroups(): Flow<List<FavoriteGroup>> =
            favIds.map { listOf(FavoriteGroup(FavoriteGroup.DEFAULT_ID, "Favorites", 0, it.size), FavoriteGroup(2, "Family", 1, 2)) }

        override fun observeFavorites(groupId: Long): Flow<List<Channel>> =
            favIds.map { ids -> ids.mapNotNull { id -> channelList.firstOrNull { it.id == id }?.copy(isFavorite = true) } }

        override suspend fun toggleFavorite(channelId: Long): Boolean {
            val nowFav = channelId !in favIds.value
            favIds.value = if (nowFav) favIds.value + channelId else favIds.value - channelId
            return nowFav
        }

        override suspend fun addToGroup(channelId: Long, groupId: Long) = Unit
        override suspend fun removeFromGroup(channelId: Long, groupId: Long) {
            favIds.value = favIds.value - channelId
        }

        override suspend fun reorder(groupId: Long, orderedChannelIds: List<Long>) {
            favIds.value = orderedChannelIds
        }

        override suspend fun createGroup(name: String) = FavoriteGroup(3, name, 2)
        override suspend fun renameGroup(groupId: Long, name: String) = Unit
        override suspend fun deleteGroup(groupId: Long) = Unit
        override suspend fun groupsOf(channelId: Long): Set<Long> =
            if (channelId in favIds.value) setOf(FavoriteGroup.DEFAULT_ID) else emptySet()
    }

    override val history = object : HistoryRepository {
        override fun observeRecent(limit: Int): Flow<List<Channel>> =
            combine(hist, favIds) { ids, _ ->
                ids.mapNotNull { id -> channelList.firstOrNull { it.id == id }?.let(::decorate) }.take(limit)
            }

        override suspend fun recordWatched(channelId: Long) = Unit
        override suspend fun lastWatched(): Channel? = hist.value.firstOrNull()?.let { id -> channelList.firstOrNull { it.id == id } }
        override suspend fun previousWatched(currentChannelId: Long): Channel? = null
        override suspend fun clear() = Unit
    }

    override val settings = object : SettingsRepository {
        override val settings: StateFlow<AppSettings> = settingsFlow
        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            settingsFlow.value = transform(settingsFlow.value)
        }

        override suspend fun resetToDefaults() {
            settingsFlow.value = AppSettings()
        }
    }

    override val reminders = object : ReminderRepository {
        override fun observeReminders(): Flow<List<ProgramReminder>> = flowOf(emptyList())
        override suspend fun setReminder(program: Program, channel: Channel) = Unit
        override suspend fun cancelReminder(programId: Long) = Unit
    }

    override val backup = object : BackupRepository {
        override suspend fun exportJson() = "{}"
        override suspend fun importJson(json: String) = Result.success(Unit)
    }

    override val network = object : NetworkMonitor {
        override val isOnline = MutableStateFlow(true)
    }

    override val playback = object : PlaybackController {
        override val player: Player get() = error("No real player in screenshot tests")
        override val state = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
        override val tracks: StateFlow<TrackOptions> = MutableStateFlow(TrackOptions())
        override val diagnostics: StateFlow<PlaybackDiagnostics> = MutableStateFlow(PlaybackDiagnostics())
        override fun play(request: PlayRequest) {
            state.value = if (request.channel.id in failingChannelIds) {
                PlaybackState.Failed(request.channel, FailureKind.TIMEOUT, "test")
            } else {
                PlaybackState.Playing(request.channel, video = VideoInfo(1920, 1080, 25f, "avc1"))
            }
        }

        override fun retry() = Unit
        override fun stop() {
            state.value = PlaybackState.Idle
        }

        override fun pause() = Unit
        override fun resume() = Unit
        override fun selectAudioTrack(trackId: String?) = Unit
        override fun selectSubtitleTrack(trackId: String?) = Unit
        override fun setAudioOnly(enabled: Boolean) = Unit
        override fun updateConfig(config: PlaybackConfig) = Unit
        override fun setChannelSkipHandler(handler: ((direction: Int) -> Unit)?) = Unit
        override fun setSessionActivity(intent: PendingIntent) = Unit
        override fun release() = Unit
    }

    override val updates = object : UpdateRepository {
        override val isSupported = updateState != null
        override val state = MutableStateFlow(updateState ?: UpdateState.Idle)
        override suspend fun check(manual: Boolean) = Unit
        override fun downloadAndInstall(update: AppUpdate) = Unit
        override fun dismiss() {
            state.value = UpdateState.Idle
        }
    }
}
