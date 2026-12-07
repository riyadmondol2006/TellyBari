package com.riyadm.tellybari.core.data.playlist

import androidx.room.withTransaction
import com.riyadm.tellybari.core.data.Clock
import com.riyadm.tellybari.core.data.DataLog
import com.riyadm.tellybari.core.data.db.PlaylistSourceEntity
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.data.net.DownloadLimits
import com.riyadm.tellybari.core.data.net.DownloadOutcome
import com.riyadm.tellybari.core.data.net.MetadataDownloader
import com.riyadm.tellybari.core.data.work.BackgroundScheduler
import com.riyadm.tellybari.core.data.work.SingleFlight
import com.riyadm.tellybari.core.model.PlaylistRepository
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.RefreshResult
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.parsing.AssembledPlaylist
import com.riyadm.tellybari.core.parsing.Countries
import com.riyadm.tellybari.core.parsing.M3uLimits
import com.riyadm.tellybari.core.parsing.M3uParseResult
import com.riyadm.tellybari.core.parsing.M3uParser
import com.riyadm.tellybari.core.parsing.PlaylistAssembler
import com.riyadm.tellybari.core.parsing.UrlRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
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
        sources.forEachIndexed { index, source ->
            val result = refreshSource(source, force) { fraction ->
                _refreshState.value = RefreshState.Running(((index + fraction) / sources.size).coerceIn(0f, 1f))
            }
            results += result
            DataLog.i("Playlist", "source ${source.id} (${UrlRules.hostForLog(source.url)}): $result")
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
        val started = clock.nowMillis()
        progress(0f)
        val outcome = downloader.download(
            url = source.url,
            etag = source.etag.takeUnless { force || source.channelCount == 0 },
            lastModified = source.lastModified.takeUnless { force || source.channelCount == 0 },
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
                sourceDao.updatePlaylist(
                    (sourceDao.playlist(source.id) ?: source).copy(lastAttemptAt = started, lastSuccessAt = started, lastError = null),
                )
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
                        "unsupported=${stats.unsupportedSchemes} duplicates=${parsed.playlist.duplicateUrls}",
                )
                val previous = source.channelCount
                val failure = when {
                    count == 0 -> "no playable entries"
                    previous >= config.dropCheckMinChannels && count < previous * config.minRetainedFraction ->
                        "channel count dropped from $previous to $count"
                    else -> null
                }
                if (failure != null) {
                    sourceDao.markPlaylistAttempt(source.id, started, RefreshFailure.INVALID_CONTENT.name)
                    return RefreshResult.Failed(RefreshFailure.INVALID_CONTENT, failure)
                }
                val unchanged = !force && outcome.sha256 == source.contentSha256 && previous > 0
                if (!unchanged) {
                    progress(0.8f)
                    merger.merge(source.id, parsed.playlist.channels, parsed.result.header.epgUrls, clock.nowMillis())
                }
                val current = sourceDao.playlist(source.id) ?: source
                sourceDao.updatePlaylist(
                    current.copy(
                        etag = outcome.etag,
                        lastModified = outcome.lastModified,
                        contentSha256 = outcome.sha256,
                        lastSuccessAt = clock.nowMillis(),
                        lastAttemptAt = started,
                        channelCount = count,
                        lastError = null,
                    ),
                )
                progress(1f)
                if (unchanged) RefreshResult.NotModified else RefreshResult.Updated(count)
            }
        }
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
        appScope.launch { refresh() }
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
        }
    }

    override suspend fun setSourceEnabled(id: Long, enabled: Boolean) {
        val source = db.sourceDao().playlist(id) ?: return
        if (source.enabled == enabled) return
        val now = clock.nowMillis()
        db.withTransaction {
            if (enabled) {
                db.sourceDao().setPlaylistEnabled(id, true)
            } else {
                // Forget validators so re-enabling performs a full import instead of a 304.
                db.sourceDao().updatePlaylist(source.copy(enabled = false, etag = null, lastModified = null, contentSha256 = null))
                db.streamDao().deactivateSource(id)
                db.channelDao().recomputePresence()
                db.channelDao().markMissing(now)
            }
        }
        if (enabled) appScope.launch { refresh(force = true) }
    }

    override fun schedulePeriodicRefresh() {
        scheduler.schedulePlaylistRefresh(settings.settings.value.playlistRefreshHours)
    }

    /** True when the built-in (or every enabled) playlist was never imported or is older than the refresh interval. */
    suspend fun isStale(): Boolean {
        val intervalMs = settings.settings.value.playlistRefreshHours * 3_600_000L
        val now = clock.nowMillis()
        return db.sourceDao().playlists().filter { it.enabled }.any { s ->
            val last = s.lastSuccessAt
            last == null || s.channelCount == 0 || now - last >= intervalMs || last > now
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
    )

    private companion object {
        const val MAX_NAME_LENGTH = 100
    }
}
