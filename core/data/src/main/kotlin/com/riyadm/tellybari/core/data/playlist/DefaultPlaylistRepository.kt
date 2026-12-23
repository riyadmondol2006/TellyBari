package com.riyadm.tellybari.core.data.playlist

import androidx.room.withTransaction
import com.riyadm.tellybari.core.data.Clock
import com.riyadm.tellybari.core.data.DataLog
import com.riyadm.tellybari.core.data.account.AccountChannels
import com.riyadm.tellybari.core.data.account.AccountSourceClient
import com.riyadm.tellybari.core.data.account.LoginResult
import com.riyadm.tellybari.core.data.account.sourceType
import com.riyadm.tellybari.core.data.account.toEntity
import com.riyadm.tellybari.core.data.account.toLogin
import com.riyadm.tellybari.core.data.db.MetaEntity
import com.riyadm.tellybari.core.data.db.PlaylistSourceEntity
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.data.net.DownloadLimits
import com.riyadm.tellybari.core.data.net.DownloadOutcome
import com.riyadm.tellybari.core.data.net.MetadataDownloader
import com.riyadm.tellybari.core.data.work.BackgroundScheduler
import com.riyadm.tellybari.core.data.work.SingleFlight
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.AddSourceResult
import com.riyadm.tellybari.core.model.PlaylistRepository
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.RefreshResult
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.parsing.AssembledPlaylist
import com.riyadm.tellybari.core.parsing.CategoryTaxonomy
import com.riyadm.tellybari.core.parsing.Countries
import com.riyadm.tellybari.core.parsing.M3uLimits
import com.riyadm.tellybari.core.parsing.M3uParseResult
import com.riyadm.tellybari.core.parsing.M3uParser
import com.riyadm.tellybari.core.parsing.PlaylistAssembler
import com.riyadm.tellybari.core.parsing.UrlRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStreamReader

/** Tunables of the playlist pipeline. Defaults are the production values. */
data class PlaylistConfig(
    val download: DownloadLimits = DownloadLimits(maxBytes = 40L * 1024 * 1024, maxDecodedBytes = 80L * 1024 * 1024),
    val parse: M3uLimits = M3uLimits(),
    /** Sanity check: an import may not shrink a source below this fraction of its previous channel count… */
    val minRetainedFraction: Double = 0.5,
    /** …once the previous import had at least this many channels. */
    val dropCheckMinChannels: Int = 50,
)

private data class ParsedPlaylist(val result: M3uParseResult, val playlist: AssembledPlaylist)

class DefaultPlaylistRepository(
    private val db: TellyBariDatabase,
    private val downloader: MetadataDownloader,
    private val settings: SettingsRepository,
    private val scheduler: BackgroundScheduler,
    private val clock: Clock,
    private val appScope: CoroutineScope,
    private val config: PlaylistConfig = PlaylistConfig(),
    private val languageEnricher: LanguageEnricher? = null,
    /** Called (in [appScope]) after a refresh stored new data, e.g. to refresh the guide. */
    private val onPlaylistsUpdated: suspend () -> Unit = {},
    private val deviceCountry: () -> String? = { java.util.Locale.getDefault().country },
    /** Curated categories for the built-in IPTV-org list (D42); user-added lists keep their own group titles. */
    private val curatedCategories: CuratedCategories = CuratedCategories.foldOnly(),
    /** One per account type that can be added. */
    private val accountClients: List<AccountSourceClient> = emptyList(),
) : PlaylistRepository {

    private val merger = PlaylistMerger(
        db,
        homeCountry = {
            Countries.normalize(settings.settings.value.preferredCountry) ?: Countries.normalize(deviceCountry())
        },
    )
    private val singleFlight = SingleFlight<RefreshResult>(appScope)
    private val _refreshState = MutableStateFlow<RefreshState>(RefreshState.Idle)
    override val refreshState: StateFlow<RefreshState> = _refreshState.asStateFlow()

    override suspend fun refresh(force: Boolean): RefreshResult = singleFlight.run {
        try {
            doRefresh(force)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DataLog.w("Playlist", "refresh failed", e)
            RefreshResult.Failed(RefreshFailure.IO_ERROR, e.javaClass.simpleName).also {
                _refreshState.value = RefreshState.Done(it, clock.nowMillis())
            }
        }
    }

    private suspend fun doRefresh(force: Boolean): RefreshResult {
        _refreshState.value = RefreshState.Running(null)
        val sources = db.sourceDao().playlists().filter { it.enabled }
        val results = ArrayList<RefreshResult>(sources.size)
        // A switched-off list is not refreshed, so what an older version stored for it is cleaned up here.
        db.sourceDao().playlists().filter { !it.enabled }.forEach { merger.dropSurplusEpgSources(it.id) }
        sources.forEachIndexed { index, listed ->
            // As it is now: it may have been changed, switched off or removed while the ones before it were downloaded.
            val source = db.sourceDao().playlist(listed.id)?.takeIf { it.enabled }
            val result = if (source == null) {
                RefreshResult.NotModified
            } else {
                refreshSource(source, force) { fraction ->
                    _refreshState.value = RefreshState.Running(((index + fraction) / sources.size).coerceIn(0f, 1f))
                }
            }
            results += result
            DataLog.i("Playlist", "source ${listed.id} (${UrlRules.hostForLog(listed.url)}): $result")
        }
        val overall = when {
            results.any { it is RefreshResult.Updated } -> RefreshResult.Updated(db.channelDao().countInPlaylist())
            results.all { it is RefreshResult.NotModified } -> RefreshResult.NotModified
            else -> results.first { it is RefreshResult.Failed }
        }
        _refreshState.value = RefreshState.Done(overall, clock.nowMillis())
        val builtInUpdated = sources.zip(results).any { (s, r) -> s.isBuiltIn && r is RefreshResult.Updated }
        if (overall is RefreshResult.Updated || builtInUpdated) {
            appScope.launch {
                runCatching { languageEnricher?.enrichIfNeeded(force = builtInUpdated) }
                    .onFailure { DataLog.w("Playlist", "language enrichment failed", it) }
                runCatching { onPlaylistsUpdated() }
            }
        } else if (sources.any { it.isBuiltIn } && languageEnricher != null) {
            appScope.launch { runCatching { languageEnricher.enrichIfNeeded(force = false) } }
        }
        return overall
    }

    private suspend fun refreshSource(source: PlaylistSourceEntity, force: Boolean, progress: (Float) -> Unit): RefreshResult {
        if (source.sourceType() != SourceType.M3U) return refreshAccount(source, force, progress)
        val started = clock.nowMillis()
        progress(0f)
        val curated = if (source.isBuiltIn) curatedCategories.load() else null
        // Imported with other curated categories (or before there were any): download and merge again in full, even
        // when IPTV-org's file did not change, so existing installs get the new categories with the next refresh.
        val categoriesOutdated = curated != null && db.metaDao().get(KEY_CATEGORIES_VERSION) != curated.version
        // Imported by a version with other import rules: once more in full, or an unchanged file would keep the old result.
        val rulesOutdated = db.metaDao().get(rulesKey(source.id)) != IMPORT_RULES_VERSION
        val revalidate = force || categoriesOutdated || rulesOutdated || source.channelCount == 0
        val outcome = downloader.download(
            url = source.url,
            etag = source.etag.takeUnless { revalidate },
            lastModified = source.lastModified.takeUnless { revalidate },
            limits = config.download,
            onProgress = { read, total -> if (total > 0) progress((read.toFloat() / total * 0.7f).coerceAtMost(0.7f)) },
        ) { input ->
            val assembler = PlaylistAssembler()
            val result = M3uParser(config.parse).parse(InputStreamReader(input, Charsets.UTF_8)) { assembler.add(it) }
            ParsedPlaylist(result, assembler.build())
        }
        val sourceDao = db.sourceDao()
        return when (outcome) {
            is DownloadOutcome.NotModified -> {
                db.withTransaction {
                    sourceDao.playlist(source.id)?.let {
                        sourceDao.updatePlaylist(it.copy(lastAttemptAt = started, lastSuccessAt = started, lastError = null))
                    }
                }
                merger.dropSurplusEpgSources(source.id)
                RefreshResult.NotModified
            }
            is DownloadOutcome.Failed -> {
                sourceDao.markPlaylistAttempt(source.id, started, outcome.reason.name)
                RefreshResult.Failed(outcome.reason, outcome.detail)
            }
            is DownloadOutcome.Success -> {
                val parsed = outcome.value
                val count = parsed.playlist.channels.size
                val stats = parsed.result.stats
                DataLog.i(
                    "Playlist",
                    "parsed ${outcome.bytes} bytes: entries=${stats.entries} channels=$count malformed=${stats.malformed} " +
                        "unsupported=${stats.unsupportedSchemes} webPages=${stats.webPages} duplicates=${parsed.playlist.duplicateUrls}",
                )
                val previous = source.channelCount
                // Pages of video sites counted as channels before they were skipped: their absence is no sign of a bad file.
                val failure = implausible(previous, count, skipped = stats.webPages)
                if (failure != null) {
                    sourceDao.markPlaylistAttempt(source.id, started, RefreshFailure.INVALID_CONTENT.name)
                    return RefreshResult.Failed(RefreshFailure.INVALID_CONTENT, failure)
                }
                val unchanged = !force && !categoriesOutdated && !rulesOutdated && outcome.sha256 == source.contentSha256 && previous > 0
                progress(0.8f)
                val channels = when {
                    unchanged -> emptyList()
                    curated == null -> parsed.playlist.channels
                    else -> {
                        if (categoriesOutdated) keepParentalLocksOnFoldedCategories()
                        parsed.playlist.channels.map { it.copy(categories = curated.overrides.categoriesFor(it.key, it.categories)) }
                    }
                }
                val stored = store(source.id, imported = { current ->
                    // Told to import in full again while this ran (see forgetSharedStreams), which this run did not do.
                    val incomplete = unchanged && current.contentSha256 != source.contentSha256
                    current.copy(
                        etag = outcome.etag.takeUnless { incomplete },
                        lastModified = outcome.lastModified.takeUnless { incomplete },
                        contentSha256 = outcome.sha256.takeUnless { incomplete },
                        lastSuccessAt = clock.nowMillis(),
                        lastAttemptAt = started,
                        channelCount = count,
                        lastError = null,
                    )
                }) {
                    if (unchanged) {
                        merger.dropSurplusEpgSources(source.id)
                    } else {
                        merger.merge(source.id, channels, parsed.result.header.epgUrls, clock.nowMillis())
                        if (curated != null) db.metaDao().put(MetaEntity(KEY_CATEGORIES_VERSION, curated.version))
                        db.metaDao().put(MetaEntity(rulesKey(source.id), IMPORT_RULES_VERSION))
                    }
                }
                if (!stored) return RefreshResult.NotModified
                progress(1f)
                if (unchanged) RefreshResult.NotModified else RefreshResult.Updated(count)
            }
        }
    }

    /**
     * Writes what a refresh of source [id] brought, all or nothing. False when the source was removed or switched off while it
     * was being downloaded: checked in the same transaction, so its channels cannot come back and it stays off.
     */
    private suspend fun store(
        id: Long,
        imported: (PlaylistSourceEntity) -> PlaylistSourceEntity,
        merge: suspend () -> Unit,
    ): Boolean = db.withTransaction {
        if (db.sourceDao().playlist(id)?.enabled != true) return@withTransaction false
        merge()
        db.sourceDao().playlist(id)?.let { db.sourceDao().updatePlaylist(imported(it)) }
        true
    }

    /** Why an import of [count] channels must not replace [previous] good ones, or null when it may. */
    private fun implausible(previous: Int, count: Int, skipped: Int = 0): String? = when {
        count == 0 -> "no playable entries"
        previous >= config.dropCheckMinChannels && count + skipped < previous * config.minRetainedFraction ->
            "channel count dropped from $previous to $count"
        else -> null
    }

    private suspend fun refreshAccount(source: PlaylistSourceEntity, force: Boolean, progress: (Float) -> Unit): RefreshResult {
        val started = clock.nowMillis()
        val sourceDao = db.sourceDao()
        progress(0f)

        suspend fun failed(reason: RefreshFailure, detail: String?): RefreshResult {
            sourceDao.markPlaylistAttempt(source.id, started, reason.name)
            return RefreshResult.Failed(reason, detail)
        }

        val client = accountClients.firstOrNull { it.type == source.sourceType() }
            ?: return failed(RefreshFailure.INVALID_CONTENT, "accounts of type ${source.type} are not supported")
        val loaded = when (val r = client.loadChannels(source.toLogin(), source.id) { progress((it * 0.7f).coerceIn(0f, 0.7f)) }) {
            is AccountChannels.Failed -> return failed(r.reason, r.detail)
            is AccountChannels.Loaded -> r
        }
        val count = loaded.playlist.channels.size
        implausible(source.channelCount, count)?.let { return failed(RefreshFailure.INVALID_CONTENT, it) }
        val unchanged = !force && source.channelCount > 0 && loaded.contentSha256 != null && loaded.contentSha256 == source.contentSha256
        progress(0.8f)
        val stored = store(source.id, imported = { current ->
            val incomplete = unchanged && current.contentSha256 != source.contentSha256
            current.copy(
                contentSha256 = loaded.contentSha256.takeUnless { incomplete },
                lastSuccessAt = clock.nowMillis(),
                lastAttemptAt = started,
                channelCount = count,
                lastError = null,
            )
        }) {
            if (!unchanged) merger.merge(source.id, loaded.playlist.channels, loaded.epgUrls, clock.nowMillis())
        }
        if (!stored) return RefreshResult.NotModified
        progress(1f)
        return if (unchanged) RefreshResult.NotModified else RefreshResult.Updated(count)
    }

    override suspend fun addAccount(account: SourceAccount): AddSourceResult {
        val client = accountClients.firstOrNull { it.type == account.type }
            ?: return AddSourceResult.Failed(AddSourceError.WRONG_SERVER_TYPE)
        val login = when (val r = client.normalize(account)) {
            is LoginResult.Invalid -> return AddSourceResult.Failed(r.error)
            is LoginResult.Valid -> r.login
        }
        val dao = db.sourceDao()
        if (dao.account(login.address, login.key) != null) return AddSourceResult.Failed(AddSourceError.ALREADY_ADDED)
        client.checkLogin(login)?.let { return AddSourceResult.Failed(it) }
        // From here on it counts as added: a Cancel at this moment must not leave an account whose channels never load.
        return withContext(NonCancellable) {
            val id = dao.insertPlaylist(
                login.toEntity(account.name.trim().take(MAX_NAME_LENGTH).ifEmpty { UrlRules.hostForLog(login.address) }),
            )
            val stored = dao.playlist(id)
            if (stored == null) {
                // The insert is ignored when the same account was added twice at the same moment.
                AddSourceResult.Failed(AddSourceError.ALREADY_ADDED)
            } else {
                appScope.launch { refreshAdded() }
                AddSourceResult.Added(stored.toModel())
            }
        }
    }

    /**
     * To be called after sources were added (typed in or restored from a backup), switched on or have to be imported in full
     * again. A
     * refresh that was already running then does not know about it: refresh once more.
     */
    suspend fun refreshAdded(force: Boolean = false) {
        refresh(force)
        val leftOver = db.sourceDao().playlists().any { it.enabled && (it.lastAttemptAt == null || (it.contentSha256 == null && it.lastError == null)) }
        if (leftOver) refresh()
    }

    override fun observeSources(): Flow<List<PlaylistSource>> = db.sourceDao().observePlaylists().map { list ->
        list.map { it.toModel() }
    }

    override suspend fun addSource(name: String, url: String): Result<PlaylistSource> {
        val cleanUrl = url.trim()
        if (!UrlRules.isHttpUrl(cleanUrl)) return Result.failure(IllegalArgumentException("Only http:// and https:// playlist URLs are supported"))
        val cleanName = name.trim().take(MAX_NAME_LENGTH).ifEmpty { UrlRules.hostForLog(cleanUrl) }
        val dao = db.sourceDao()
        if (dao.playlistByUrl(cleanUrl) != null) return Result.failure(IllegalStateException("This playlist is already added"))
        val id = dao.insertPlaylist(PlaylistSourceEntity(name = cleanName, url = cleanUrl))
        val stored = dao.playlist(id) ?: return Result.failure(IllegalStateException("Could not save the playlist"))
        appScope.launch { refreshAdded() }
        return Result.success(stored.toModel())
    }

    override suspend fun removeSource(id: Long) {
        val source = db.sourceDao().playlist(id) ?: return
        if (source.isBuiltIn) {
            DataLog.w("Playlist", "the built-in playlist cannot be removed; disable it instead")
            return
        }
        val now = clock.nowMillis()
        db.withTransaction {
            db.streamDao().deleteForSource(id)
            for (epg in db.sourceDao().epgSources()) {
                if (epg.fromPlaylist && epg.playlistSourceId == id) {
                    db.sourceDao().deleteEpg(epg.id)
                    db.programDao().deleteForSource(epg.id)
                }
            }
            db.sourceDao().deletePlaylist(id)
            db.channelDao().recomputePresence()
            db.channelDao().markMissing(now)
            forgetSharedStreams(id)
        }.also { othersAreIncomplete -> if (othersAreIncomplete) appScope.launch { refreshAdded() } }
    }

    /**
     * A stream that two sources list is stored once and went with source [id] just now (see
     * [PlaylistMerger.KEY_SHARED_STREAMS]). True when the other sources therefore have to be imported again in full.
     */
    private suspend fun forgetSharedStreams(id: Long): Boolean {
        if (db.metaDao().get(PlaylistMerger.KEY_SHARED_STREAMS) == null) return false
        db.sourceDao().forgetValidatorsExcept(id)
        return true
    }

    override suspend fun setSourceEnabled(id: Long, enabled: Boolean) {
        val source = db.sourceDao().playlist(id) ?: return
        if (source.enabled == enabled) return
        val now = clock.nowMillis()
        var othersAreIncomplete = false
        db.withTransaction {
            if (enabled) {
                // As if it had never been imported: a refresh that is running and passed over it is then followed by another.
                db.sourceDao().updatePlaylist(source.copy(enabled = true, etag = null, lastModified = null, contentSha256 = null, lastError = null))
            } else {
                // Forget validators so re-enabling performs a full import instead of a 304.
                db.sourceDao().updatePlaylist(source.copy(enabled = false, etag = null, lastModified = null, contentSha256 = null))
                db.streamDao().deactivateSource(id)
                db.channelDao().recomputePresence()
                db.channelDao().markMissing(now)
                othersAreIncomplete = forgetSharedStreams(id)
            }
        }
        if (enabled) appScope.launch { refreshAdded(force = true) } else if (othersAreIncomplete) appScope.launch { refreshAdded() }
    }

    override fun schedulePeriodicRefresh() {
        scheduler.schedulePlaylistRefresh(settings.settings.value.playlistRefreshHours)
    }

    /**
     * True when an enabled playlist was never imported or is older than the refresh interval, or when the built-in list
     * was imported with other curated categories than this version of the app has (it is then imported again in full).
     */
    suspend fun isStale(): Boolean {
        val intervalMs = settings.settings.value.playlistRefreshHours * 3_600_000L
        val now = clock.nowMillis()
        val enabled = db.sourceDao().playlists().filter { it.enabled }
        val old = enabled.any { s ->
            val last = s.lastSuccessAt
            last == null || s.channelCount == 0 || now - last >= intervalMs || last > now
        }
        return old || (enabled.any { it.isBuiltIn } && categoriesOutdated())
    }

    /** The built-in list's stored categories were made with another version of the curated categories. */
    suspend fun categoriesOutdated(): Boolean = db.metaDao().get(KEY_CATEGORIES_VERSION) != curatedCategories.load().version

    /**
     * Parental controls lock categories by id. Ids that the curated categories fold away (e.g. "animation" -> "kids")
     * would stop matching the built-in channels, silently unlocking them, so their curated id is locked as well. A lock
     * is never removed: a parent who locked "comedy" now also locks "entertainment", which contains those channels.
     */
    private suspend fun keepParentalLocksOnFoldedCategories() {
        settings.update { s ->
            val added = s.restrictedCategories.mapNotNull { CategoryTaxonomy.foldOne(it) }.toSet() - s.restrictedCategories
            if (added.isEmpty()) s else s.copy(restrictedCategories = s.restrictedCategories + added)
        }
    }

    private fun PlaylistSourceEntity.toModel() = PlaylistSource(
        id = id,
        name = name,
        url = url,
        enabled = enabled,
        isBuiltIn = isBuiltIn,
        lastSuccessAt = lastSuccessAt,
        lastAttemptAt = lastAttemptAt,
        channelCount = channelCount,
        type = sourceType(),
        accountLabel = macAddress ?: username,
        lastError = lastError?.let { e -> RefreshFailure.entries.firstOrNull { it.name == e } },
    )

    private companion object {
        const val MAX_NAME_LENGTH = 100
        const val KEY_CATEGORIES_VERSION = "categories.version"

        /** Raise it when the same playlist file has to be imported differently (1: no links to web pages, at most 8 guides). */
        const val IMPORT_RULES_VERSION = "1"

        fun rulesKey(sourceId: Long) = "import.rules.$sourceId"
    }
}
