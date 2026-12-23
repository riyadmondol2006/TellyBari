package com.riyadm.tellybari.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/*
 * Contracts between the data layer (:core:data) and everything above it (:core:ui, :feature:*).
 * All functions are main-safe: implementations switch to their own dispatchers.
 * All Flows re-emit when underlying data changes (Room invalidation / DataStore).
 */

interface ChannelRepository {
    /**
     * Channels for zapping and the channel list, in [sort] order. Excludes hidden and blocked channels,
     * and temporarily unavailable ones when [AppSettings.hideUnavailableChannels] is on.
     * Must stay fast with 20,000+ channels (indexed queries, no per-row joins in Kotlin).
     */
    fun observeLineup(filter: ChannelFilter, sort: SortMode): Flow<List<Channel>>

    /** Local, accent/case-insensitive search over name, tvg-id, country and category. Empty query -> empty list. */
    fun search(query: String, filter: ChannelFilter = ChannelFilter.All, limit: Int = 200): Flow<List<Channel>>

    fun observeChannel(id: Long): Flow<Channel?>

    suspend fun getChannel(id: Long): Channel?

    suspend fun getChannelByKey(key: String): Channel?

    suspend fun getChannelByNumber(number: Int): Channel?

    /** Streams for a channel, best first: recent success, fewest recent failures, then playlist order. */
    suspend fun getStreams(channelId: Long): List<StreamSource>

    /** Visible channel count per category / country / language, for filter chips. Sorted by count desc. */
    fun observeCategories(): Flow<List<Facet>>
    fun observeCountries(): Flow<List<Facet>>
    fun observeLanguages(): Flow<List<Facet>>

    fun observeHiddenChannels(): Flow<List<Channel>>
    fun observeBlockedChannels(): Flow<List<Channel>>

    suspend fun setHidden(channelId: Long, hidden: Boolean)
    suspend fun setBlocked(channelId: Long, blocked: Boolean)

    /** Set or clear (null) a custom number. Returns false when [number] is already used by another channel. */
    suspend fun setCustomNumber(channelId: Long, number: Int?): Boolean

    /** Total channels currently stored (including hidden). 0 means nothing cached yet. */
    suspend fun count(): Int

    /**
     * Ordered candidates for the very first automatic channel, per the first-launch rules
     * (curated reliable news/general channels, preferred/device country, declared quality, HTTPS,
     * not geo-blocked, recent success). Returns at most [limit] channels.
     */
    suspend fun firstLaunchCandidates(limit: Int = 8): List<Channel>
}

interface PlaylistRepository {
    val refreshState: StateFlow<RefreshState>

    /**
     * Download (conditional GET), parse, validate and transactionally merge every enabled playlist.
     * Never replaces good data with an empty/corrupt download. Safe to call while playing.
     * [force] skips the conditional request headers.
     */
    suspend fun refresh(force: Boolean = false): RefreshResult

    fun observeSources(): Flow<List<PlaylistSource>>

    /** Validates the URL scheme (http/https only) before saving. */
    suspend fun addSource(name: String, url: String): Result<PlaylistSource>

    /**
     * Adds the viewer's own provider account. Signs in first, so a typing mistake is reported right away and nothing is
     * saved; the channels are then downloaded in the background. May take several seconds.
     */
    suspend fun addAccount(account: SourceAccount): AddSourceResult

    suspend fun removeSource(id: Long)

    suspend fun setSourceEnabled(id: Long, enabled: Boolean)

    /** (Re)schedule the periodic background refresh (WorkManager) using the current settings. */
    fun schedulePeriodicRefresh()
}

interface EpgRepository {
    val refreshState: StateFlow<RefreshState>

    /** Download and import guide data for channels in the database. Never blocks startup or playback. */
    suspend fun refresh(force: Boolean = false): RefreshResult

    fun observeNowNext(channelId: Long): Flow<NowNext>

    /** Now-playing title for many channels at once (sidebar / lists). Missing key = no data. */
    fun observeNowPlaying(channelIds: Collection<Long>): Flow<Map<Long, Program>>

    /** Programs overlapping [fromMillis, toMillis) for the guide grid, grouped by channel id. */
    fun observePrograms(channelIds: Collection<Long>, fromMillis: Long, toMillis: Long): Flow<Map<Long, List<Program>>>

    suspend fun getProgram(programId: Long): Program?

    fun observeSources(): Flow<List<EpgSource>>

    suspend fun addSource(url: String): Result<EpgSource>

    suspend fun removeSource(id: Long)

    suspend fun setSourceEnabled(id: Long, enabled: Boolean)

    fun schedulePeriodicRefresh()
}

interface FavoritesRepository {
    fun observeGroups(): Flow<List<FavoriteGroup>>

    /** Channels in a group in the user's custom order. */
    fun observeFavorites(groupId: Long = FavoriteGroup.DEFAULT_ID): Flow<List<Channel>>

    /** Adds to / removes from the default group. Returns the new state (true = now a favorite). */
    suspend fun toggleFavorite(channelId: Long): Boolean

    suspend fun addToGroup(channelId: Long, groupId: Long)

    suspend fun removeFromGroup(channelId: Long, groupId: Long)

    /** Persist a new order for a group. [orderedChannelIds] is the complete group content. */
    suspend fun reorder(groupId: Long, orderedChannelIds: List<Long>)

    suspend fun createGroup(name: String): FavoriteGroup

    suspend fun renameGroup(groupId: Long, name: String)

    /** The default group cannot be deleted. */
    suspend fun deleteGroup(groupId: Long)

    /** Group ids the channel belongs to. */
    suspend fun groupsOf(channelId: Long): Set<Long>
}

interface HistoryRepository {
    /** Most recent first, de-duplicated by channel. */
    fun observeRecent(limit: Int = 30): Flow<List<Channel>>

    suspend fun recordWatched(channelId: Long)

    /** The channel watched most recently (for resume-on-launch). */
    suspend fun lastWatched(): Channel?

    /** The channel watched before the current one (for the "previous channel" shortcut). */
    suspend fun previousWatched(currentChannelId: Long): Channel?

    suspend fun clear()
}

interface SettingsRepository {
    /** Always has a value (defaults until the store is read). */
    val settings: StateFlow<AppSettings>

    /** Suspends until the persisted settings have been read once, then returns them. */
    suspend fun awaitLoaded(): AppSettings = settings.value

    suspend fun update(transform: (AppSettings) -> AppSettings)

    suspend fun resetToDefaults()
}

interface ReminderRepository {
    fun observeReminders(): Flow<List<ProgramReminder>>

    /** Schedules a local notification shortly before the program starts. */
    suspend fun setReminder(program: Program, channel: Channel)

    suspend fun cancelReminder(programId: Long)
}

/** Export/import favorites, channel customisations, playlists and settings as a JSON document. */
interface BackupRepository {
    suspend fun exportJson(): String

    /** Validates fully before applying anything; applies atomically. */
    suspend fun importJson(json: String): Result<Unit>
}

/** Connectivity, for recovering playback and refreshes when the network returns. */
interface NetworkMonitor {
    val isOnline: StateFlow<Boolean>
}
