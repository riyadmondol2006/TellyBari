package com.riyadm.tellybari.core.data.epg

import androidx.room.withTransaction
import com.riyadm.tellybari.core.data.Clock
import com.riyadm.tellybari.core.data.DataLog
import com.riyadm.tellybari.core.data.account.sourceType
import com.riyadm.tellybari.core.data.db.EpgSourceEntity
import com.riyadm.tellybari.core.data.db.ProgramEntity
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.data.net.DownloadLimits
import com.riyadm.tellybari.core.data.net.DownloadOutcome
import com.riyadm.tellybari.core.data.net.MetadataDownloader
import com.riyadm.tellybari.core.data.playlist.PlaylistMerger
import com.riyadm.tellybari.core.data.tickerFlow
import com.riyadm.tellybari.core.data.withBackgroundPriority
import com.riyadm.tellybari.core.data.work.BackgroundScheduler
import com.riyadm.tellybari.core.data.work.SingleFlight
import com.riyadm.tellybari.core.model.EpgRepository
import com.riyadm.tellybari.core.model.EpgSource
import com.riyadm.tellybari.core.model.NowNext
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.RefreshResult
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.parsing.EpgMatcher
import com.riyadm.tellybari.core.parsing.EpgTarget
import com.riyadm.tellybari.core.parsing.UrlRules
import com.riyadm.tellybari.core.parsing.XmltvLimits
import com.riyadm.tellybari.core.parsing.XmltvParser
import com.riyadm.tellybari.core.parsing.XmltvProgrammeFilter
import com.riyadm.tellybari.core.parsing.XmltvRejectedException
import com.riyadm.tellybari.core.parsing.XmltvStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

data class EpgConfig(
    /** Compressed download cap. The kanya.io US guide was 4.8 MB on 2026-12-07. */
    val download: DownloadLimits = DownloadLimits(
        maxBytes = 60L * 1024 * 1024,
        maxDecodedBytes = 400L * 1024 * 1024,
        callTimeoutSeconds = 600,
    ),
    val xmltv: XmltvLimits = XmltvLimits(),
    /** Only programmes overlapping [now - pastMillis, now + futureMillis] are stored. */
    val pastMillis: Long = 6 * HOUR,
    val futureMillis: Long = 3 * 24 * HOUR,
    val batchSize: Int = 2_000,
    /** Preferred XMLTV `lang` values for titles, best first. */
    val languages: List<String> = listOf("en"),
) {
    private companion object {
        const val HOUR = 3_600_000L
    }
}

data class EpgImportStats(val sourceId: Long, val xmltv: XmltvStats, val stored: Int, val matchedChannels: Int, val bytes: Long, val decodedBytes: Long)

class DefaultEpgRepository(
    private val db: TellyBariDatabase,
    private val downloader: MetadataDownloader,
    private val settings: SettingsRepository,
    private val scheduler: BackgroundScheduler,
    private val clock: Clock,
    appScope: CoroutineScope,
    private val xmlParserFactory: () -> XmlPullParser,
    private val config: EpgConfig = EpgConfig(),
) : EpgRepository {

    private val singleFlight = SingleFlight<RefreshResult>(appScope)
    private val _refreshState = MutableStateFlow<RefreshState>(RefreshState.Idle)
    override val refreshState: StateFlow<RefreshState> = _refreshState.asStateFlow()

    /** Diagnostics of the most recent import per source (for the diagnostics screen / tests). */
    @Volatile
    var lastImportStats: List<EpgImportStats> = emptyList()
        private set

    override suspend fun refresh(force: Boolean): RefreshResult = singleFlight.run {
        try {
            doRefresh(force)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DataLog.w("Epg", "guide refresh failed", e)
            RefreshResult.Failed(RefreshFailure.IO_ERROR, e.javaClass.simpleName).also {
                _refreshState.value = RefreshState.Done(it, clock.nowMillis())
            }
        }
    }

    private suspend fun doRefresh(force: Boolean): RefreshResult {
        if (!settings.settings.value.epgEnabled) return RefreshResult.NotModified
        _refreshState.value = RefreshState.Running(null)
        val now = clock.nowMillis()
        db.programDao().deleteEndedBefore(now - config.pastMillis)
        db.reminderDao().deleteStartedBefore(now - config.pastMillis)
        val sources = sourcesInUse()
        val targets = db.channelDao().epgTargets().map { EpgTarget(it.id, it.tvgId, it.name, it.countryCode) }
        val results = ArrayList<RefreshResult>()
        val stats = ArrayList<EpgImportStats>()
        sources.forEachIndexed { index, source ->
            if (!force && source.wasTooLarge(now)) {
                results += RefreshResult.Failed(RefreshFailure.TOO_LARGE)
                return@forEachIndexed
            }
            // Its account may have been removed or switched off while the guides before it were downloaded.
            if (db.sourceDao().epgInUse(source.id) == 0) return@forEachIndexed
            _refreshState.value = RefreshState.Running(index.toFloat() / sources.size)
            val (result, stat) = importSource(source, targets, force)
            results += result
            if (stat != null) stats += stat
        }
        lastImportStats = stats
        val overall = when {
            results.any { it is RefreshResult.Updated } ->
                RefreshResult.Updated(results.filterIsInstance<RefreshResult.Updated>().sumOf { it.itemCount })
            results.all { it is RefreshResult.NotModified } -> RefreshResult.NotModified
            else -> results.first { it is RefreshResult.Failed }
        }
        _refreshState.value = RefreshState.Done(overall, clock.nowMillis())
        return overall
    }

    private suspend fun importSource(
        source: EpgSourceEntity,
        targets: List<EpgTarget>,
        force: Boolean,
    ): Pair<RefreshResult, EpgImportStats?> {
        val runStartedAt = clock.nowMillis()
        if (targets.isEmpty()) return RefreshResult.NotModified to null
        val windowStart = runStartedAt - config.pastMillis
        val windowEnd = runStartedAt + config.futureMillis
        val matcher = EpgMatcher(targets)
        val programDao = db.programDao()
        var stored = 0
        val matchedChannels = HashSet<Long>()
        // Programmes are kept in memory and written in one transaction only after the whole document parsed, so a
        // dropped connection or truncated file never leaves a half-updated guide. Only an unusually large guide
        // (more than MAX_BUFFERED_PROGRAMMES matches or MAX_BUFFERED_CHARS of text, which guides of provider accounts
        // do reach) falls back to writing in batches while parsing.
        val batch = ArrayList<ProgramEntity>(config.batchSize)
        var batchChars = 0L
        var streaming = false
        fun flush() {
            if (batch.isEmpty()) return
            val copy = ArrayList(batch)
            batch.clear()
            db.runInTransaction {
                if (db.sourceDao().epgInUseBlocking(source.id) == 0) throw GuideNotWantedException()
                programDao.insertAllBlocking(copy)
            }
        }

        val outcome = try {
            downloader.download(
                url = source.url,
                etag = source.etag.takeUnless { force },
                lastModified = source.lastModified.takeUnless { force },
                limits = config.download,
            ) { input ->
                val stats = XmltvParser(config.xmltv).parse(
                    parser = xmlParserFactory(),
                    input = input,
                    filter = XmltvProgrammeFilter { channelId, start, stop ->
                        val end = stop ?: start
                        end > windowStart && start < windowEnd && matcher.resolve(channelId).isNotEmpty()
                    },
                    preferredLanguages = config.languages,
                    onChannel = { matcher.declare(it) },
                    onProgramme = { p ->
                        for (channelId in matcher.resolve(p.channelId)) {
                            matchedChannels += channelId
                            batch += ProgramEntity(
                                id = ProgramEntity.idFor(channelId, p.startMillis),
                                channelId = channelId,
                                startMs = p.startMillis,
                                stopMs = p.stopMillis,
                                title = p.title,
                                subtitle = p.subtitle,
                                description = p.description,
                                category = p.category,
                                iconUrl = p.iconUrl,
                                epgSourceId = source.id,
                                importedAt = runStartedAt,
                            )
                            stored++
                            batchChars += p.title.length + (p.subtitle?.length ?: 0) + (p.description?.length ?: 0)
                            if (batch.size >= MAX_BUFFERED_PROGRAMMES || batchChars >= MAX_BUFFERED_CHARS) streaming = true
                            if (streaming && batch.size >= config.batchSize) flush()
                        }
                    },
                )
                stats
            }
        } catch (_: GuideNotWantedException) {
            discard(source.id)
            return RefreshResult.NotModified to null
        } catch (e: XmlPullParserException) {
            // Not its message: that quotes the line, which may hold a signed address.
            DownloadOutcome.Failed(RefreshFailure.INVALID_CONTENT, "XML error in line ${e.lineNumber}")
        } catch (e: XmltvRejectedException) {
            DownloadOutcome.Failed(RefreshFailure.INVALID_CONTENT, e.message)
        } catch (e: IllegalStateException) {
            DownloadOutcome.Failed(RefreshFailure.INVALID_CONTENT, e.javaClass.simpleName)
        }

        val sourceDao = db.sourceDao()
        return when (outcome) {
            is DownloadOutcome.NotModified -> {
                updateSource(source.id) { it.copy(lastAttemptAt = runStartedAt, lastSuccessAt = runStartedAt, lastError = null) }
                RefreshResult.NotModified to null
            }
            is DownloadOutcome.Failed -> {
                sourceDao.markEpgAttempt(source.id, runStartedAt, outcome.reason.name)
                DataLog.w("Epg", "guide ${UrlRules.hostForLog(source.url)} failed: ${outcome.reason} ${outcome.detail.orEmpty()}")
                RefreshResult.Failed(outcome.reason, outcome.detail) to null
            }
            is DownloadOutcome.Success -> {
                if (outcome.value.channels == 0 && outcome.value.programmes == 0 && outcome.value.filtered == 0) {
                    // An empty/truncated document must not wipe the guide we have.
                    sourceDao.markEpgAttempt(source.id, runStartedAt, RefreshFailure.INVALID_CONTENT.name)
                    return RefreshResult.Failed(RefreshFailure.INVALID_CONTENT, "empty guide") to null
                }
                // Write everything, then drop programmes of this source that were not in this download, atomically.
                val rows = ArrayList(batch)
                batch.clear()
                val wanted = withBackgroundPriority {
                    db.runInTransaction<Boolean> {
                        // Removed during the download: written now, its programmes would belong to no guide and stay for good.
                        if (sourceDao.epgInUseBlocking(source.id) == 0) return@runInTransaction false
                        rows.chunked(config.batchSize).forEach { programDao.insertAllBlocking(it) }
                        programDao.deleteStaleFromSourceBlocking(source.id, runStartedAt)
                        true
                    }
                }
                if (!wanted) {
                    discard(source.id)
                    return RefreshResult.NotModified to null
                }
                updateSource(source.id) {
                    it.copy(
                        etag = outcome.etag,
                        lastModified = outcome.lastModified,
                        contentSha256 = outcome.sha256,
                        lastAttemptAt = runStartedAt,
                        lastSuccessAt = clock.nowMillis(),
                        lastError = null,
                    )
                }
                val stat = EpgImportStats(source.id, outcome.value, stored, matchedChannels.size, outcome.bytes, outcome.decodedBytes)
                DataLog.i(
                    "Epg",
                    "guide ${UrlRules.hostForLog(source.url)}: ${outcome.bytes} B (${outcome.decodedBytes} B xml), " +
                        "channels=${outcome.value.channels} programmes=${outcome.value.programmes} stored=$stored " +
                        "matchedChannels=${matchedChannels.size} matches=${matcher.matchCounts}",
                )
                RefreshResult.Updated(stored) to stat
            }
        }
    }

    /** On the row as it is now: the viewer may have switched the guide off during the download. */
    private suspend fun updateSource(id: Long, change: (EpgSourceEntity) -> EpgSourceEntity) = db.withTransaction {
        db.sourceDao().epgSources().firstOrNull { it.id == id }?.let { db.sourceDao().updateEpg(change(it)) }
    }

    /** The programmes of a guide that is not wanted any more. Should it be switched on again, "not modified" must not be the answer. */
    private suspend fun discard(id: Long) = db.withTransaction {
        db.programDao().deleteForSource(id)
        updateSource(id) { it.copy(etag = null, lastModified = null, contentSha256 = null) }
    }

    private class GuideNotWantedException : RuntimeException()

    override fun observeNowNext(channelId: Long): Flow<NowNext> = tickerFlow(MINUTE, clock).flatMapLatest { now ->
        db.programDao().observeUpcoming(channelId, now).map { list ->
            val current = list.firstOrNull { it.startMs <= now }
            val next = if (current != null) list.getOrNull(1) else list.firstOrNull()
            NowNext(current?.toModel(), next?.toModel())
        }
    }.distinctUntilChanged()

    override fun observeNowPlaying(channelIds: Collection<Long>): Flow<Map<Long, Program>> {
        if (channelIds.isEmpty()) return flowOf(emptyMap())
        val chunks = channelIds.distinct().chunked(CHUNK)
        return tickerFlow(MINUTE, clock).flatMapLatest { now ->
            combine(chunks.map { db.programDao().observeLive(it, now) }) { parts ->
                parts.asSequence().flatMap { it.asSequence() }.associate { it.channelId to it.toModel() }
            }
        }.distinctUntilChanged()
    }

    override fun observePrograms(channelIds: Collection<Long>, fromMillis: Long, toMillis: Long): Flow<Map<Long, List<Program>>> {
        if (channelIds.isEmpty() || toMillis <= fromMillis) return flowOf(emptyMap())
        val chunks = channelIds.distinct().chunked(CHUNK)
        return combine(chunks.map { db.programDao().observeRange(it, fromMillis, toMillis) }) { parts ->
            parts.asSequence().flatMap { it.asSequence() }.groupBy({ it.channelId }, { it.toModel() })
        }
    }

    override suspend fun getProgram(programId: Long): Program? = db.programDao().get(programId)?.toModel()

    override fun observeSources(): Flow<List<EpgSource>> = db.sourceDao().observeEpg().map { list ->
        list.map { EpgSource(it.id, it.urlToShow(), it.enabled, it.fromPlaylist, it.lastSuccessAt) }
    }

    override suspend fun addSource(url: String): Result<EpgSource> {
        val clean = url.trim()
        if (!UrlRules.isHttpUrl(clean)) return Result.failure(IllegalArgumentException("Only http:// and https:// guide URLs are supported"))
        val dao = db.sourceDao()
        if (dao.epgByUrl(clean) != null) return Result.failure(IllegalStateException("This guide is already added"))
        dao.insertEpg(EpgSourceEntity(url = clean))
        val stored = dao.epgByUrl(clean) ?: return Result.failure(IllegalStateException("Could not save the guide source"))
        return Result.success(EpgSource(stored.id, stored.url, stored.enabled, stored.fromPlaylist, stored.lastSuccessAt))
    }

    override suspend fun removeSource(id: Long) {
        db.sourceDao().deleteEpg(id)
        db.programDao().deleteForSource(id)
    }

    override suspend fun setSourceEnabled(id: Long, enabled: Boolean) {
        db.withTransaction {
            db.sourceDao().setEpgEnabled(id, enabled)
            // In both cases: a guide switched off with an older version has no programmes but still its validators.
            discard(id)
        }
    }

    override fun schedulePeriodicRefresh() {
        val s = settings.settings.value
        scheduler.scheduleEpgRefresh(s.epgRefreshHours, s.epgEnabled)
    }

    /** True when an enabled guide source was never loaded or is older than the refresh interval. */
    suspend fun isStale(): Boolean {
        val s = settings.settings.value
        if (!s.epgEnabled) return false
        val now = clock.nowMillis()
        val interval = s.epgRefreshHours * 3_600_000L
        return sourcesInUse().filter { !it.wasTooLarge(now) }.any { src ->
            val last = src.lastSuccessAt
            last == null || now - last >= interval || last > now
        }
    }

    /**
     * A guide of a provider account is asked for with the login, so nothing is sent for an account that is switched off.
     * Guides of switched-off playlists stay in use: other lists have the same channels.
     */
    private suspend fun sourcesInUse(): List<EpgSourceEntity> {
        val offAccounts = db.sourceDao().playlists().filter { !it.enabled && it.sourceType() != SourceType.M3U }.map { it.id }
        val inUse = db.sourceDao().epgSources().filter { it.enabled && (it.playlistSourceId == null || it.playlistSourceId !in offAccounts) }
        // The limit for playlists also holds here: a switched-off one is not refreshed, so what an older version stored for it
        // is never cleaned up.
        val perPlaylist = HashMap<Long, Int>()
        return inUse.filter { epg ->
            val playlist = epg.playlistSourceId.takeIf { epg.fromPlaylist } ?: return@filter true
            perPlaylist.merge(playlist, 1, Int::plus)!! <= PlaylistMerger.MAX_EPG_SOURCES
        }
    }

    /**
     * A guide over the limit is over it again an hour later: wait for the next regular refresh instead of downloading up
     * to the limit at every start of the app. "Refresh now" (force) still tries.
     */
    private fun EpgSourceEntity.wasTooLarge(now: Long): Boolean {
        val attempt = lastAttemptAt ?: return false
        val interval = settings.settings.value.epgRefreshHours * 3_600_000L
        // The periodic refresh may run a little early.
        return lastError == RefreshFailure.TOO_LARGE.name && now - attempt in 0 until interval - RETRY_SLACK
    }

    /** Guides of accounts, and of playlists such accounts export, have the login in their query. */
    private fun EpgSourceEntity.urlToShow(): String = if (fromPlaylist) UrlRules.withoutLogin(url) else url

    private fun ProgramEntity.toModel() = Program(
        id = id,
        channelId = channelId,
        title = title,
        subtitle = subtitle,
        description = description,
        startMillis = startMs,
        endMillis = stopMs,
        category = category,
        iconUrl = iconUrl,
    )

    private companion object {
        const val MINUTE = 60_000L
        const val CHUNK = 500

        /** ~13k matched programmes today (a few MB); beyond this, write while parsing to bound memory. */
        const val MAX_BUFFERED_PROGRAMMES = 60_000

        /** 16 MB at two bytes each; 60,000 long descriptions alone could fill the heap of a TV with 1 GB of memory. */
        const val MAX_BUFFERED_CHARS = 8_000_000L
        const val RETRY_SLACK = 1_800_000L
    }
}
