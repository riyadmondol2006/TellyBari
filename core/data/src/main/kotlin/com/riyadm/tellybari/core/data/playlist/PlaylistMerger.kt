package com.riyadm.tellybari.core.data.playlist

import androidx.room.withTransaction
import com.riyadm.tellybari.core.data.buildSearchText
import com.riyadm.tellybari.core.data.chunkedUpdate
import com.riyadm.tellybari.core.data.db.ChannelCategoryEntity
import com.riyadm.tellybari.core.data.db.ChannelEntity
import com.riyadm.tellybari.core.data.db.ChannelLanguageEntity
import com.riyadm.tellybari.core.data.db.ChannelNumberEntity
import com.riyadm.tellybari.core.data.db.EpgSourceEntity
import com.riyadm.tellybari.core.data.db.MetaEntity
import com.riyadm.tellybari.core.data.db.StreamEntity
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.data.joinList
import com.riyadm.tellybari.core.data.splitList
import com.riyadm.tellybari.core.parsing.ParsedChannel
import com.riyadm.tellybari.core.parsing.ParsedStream
import com.riyadm.tellybari.core.parsing.SearchText
import com.riyadm.tellybari.core.parsing.StableNumbering

/** Outcome of merging one playlist into the database. */
data class MergeStats(
    val channels: Int,
    val inserted: Int,
    val updated: Int,
    val streamsInserted: Int,
    val streamsRemoved: Int,
    val missingNow: Int,
    val purged: Int,
)

/**
 * Transactional merge of one playlist source into the catalog. Everything happens in a single transaction:
 * either the whole new playlist is applied or nothing changes.
 *
 * Guarantees:
 * - channel rows are matched by key, so row ids (and everything referencing them) stay stable;
 * - favorites, history, hidden/blocked, custom numbers and the number map are never touched (they are keyed by
 *   channel key in their own tables) and are re-applied to the channel rows afterwards;
 * - automatic numbers are assigned only to keys that never had one ([StableNumbering]);
 * - channels that left the playlist are kept with in_playlist = 0; unreferenced ones are purged after
 *   [purgeAfterMillis];
 * - stream health statistics survive because stream rows are matched by (channel, url).
 */
class PlaylistMerger(
    private val db: TellyBariDatabase,
    private val purgeAfterMillis: Long = DEFAULT_PURGE_AFTER_MILLIS,
    /**
     * The viewer's country (preferred country setting, else device region). New channels from this country get the
     * lowest new numbers, so on a fresh install channel 1, 2, 3 … are local channels — like a TV bought locally.
     * Existing numbers never change.
     */
    private val homeCountry: () -> String? = { null },
) {

    suspend fun merge(
        sourceId: Long,
        channels: List<ParsedChannel>,
        epgUrls: List<String>,
        now: Long,
    ): MergeStats = db.withTransaction {
        val channelDao = db.channelDao()
        val streamDao = db.streamDao()
        val categoryDao = db.categoryDao()
        val languageDao = db.languageDao()

        val existing = HashMap<String, ChannelEntity>()
        for (c in channelDao.allEntities()) existing[c.key] = c

        // Numbers: keep every existing assignment, give new keys numbers after the current maximum.
        val numberMap = HashMap<String, Int>()
        for (n in db.numberDao().all()) numberMap[n.channelKey] = n.number
        val reserved = db.prefsDao().customNumbers().toHashSet()
        val home = runCatching { homeCountry() }.getOrNull()?.uppercase()
        val numberingOrder = if (home == null) {
            channels.map { it.key }
        } else {
            // Stable partition: home-country channels first, each group keeps playlist order.
            val (local, rest) = channels.partition { it.countryCode == home }
            local.map { it.key } + rest.map { it.key }
        }
        val newNumbers = StableNumbering.assignNew(numberMap, numberingOrder, reserved)
        if (newNumbers.isNotEmpty()) {
            db.numberDao().insertAll(newNumbers.map { (k, v) -> ChannelNumberEntity(k, v) })
            numberMap.putAll(newNumbers)
        }

        val activeElsewhere = streamDao.channelsActiveInOtherSources(sourceId).toHashSet()
        val streamIndex = HashMap<Long, HashMap<String, StreamEntity>>()
        val sourceStreams = ArrayList<Pair<Long, Long>>() // (streamId, channelId) of this source
        for (s in streamDao.allEntities()) {
            streamIndex.getOrPut(s.channelId) { HashMap(2) }[s.url] = s
            if (s.sourceId == sourceId) sourceStreams += s.id to s.channelId
        }

        var sharesStreams = false
        var inserted = 0
        var updated = 0
        var streamsInserted = 0
        val seenChannelIds = HashSet<Long>(channels.size * 2)
        val seenStreamIds = HashSet<Long>(channels.size * 2)

        // Everything is collected first and written with a handful of bulk statements: per-row DAO calls cost
        // ~5 ms each on a phone, which turned an 11k-channel first import into a minute (measured on a Pixel 6).
        val newChannels = ArrayList<ChannelEntity>()
        val newParsed = ArrayList<ParsedChannel>()
        val channelUpdates = ArrayList<ChannelEntity>()
        val categoryRewriteIds = ArrayList<Long>()
        val languageRewriteIds = ArrayList<Long>()
        val categoryRows = ArrayList<ChannelCategoryEntity>()
        val languageRows = ArrayList<ChannelLanguageEntity>()
        val streamInserts = ArrayList<StreamEntity>()
        val streamUpdates = ArrayList<StreamEntity>()
        val clearUnavailableIds = ArrayList<Long>()

        for (parsed in channels) {
            val order = (sourceId shl 32) + parsed.order
            val categories = parsed.categories.joinList()
            val old = existing[parsed.key]
            if (old == null) {
                val languages = parsed.languages
                val auto = numberMap.getValue(parsed.key)
                newChannels += ChannelEntity(
                    key = parsed.key,
                    name = parsed.name,
                    nameSort = SearchText.fold(parsed.name),
                    searchText = buildSearchText(parsed.name, parsed.tvgId, parsed.countryCode, parsed.categories, languages),
                    tvgId = parsed.tvgId,
                    logoUrl = parsed.logoUrl,
                    countryCode = parsed.countryCode,
                    categories = categories,
                    languages = languages.joinList(),
                    qualityLabel = parsed.qualityLabel,
                    geoBlocked = parsed.isGeoBlocked,
                    not24x7 = parsed.isNot24x7,
                    sourceId = sourceId,
                    playlistOrder = order,
                    autoNumber = auto,
                    customNumber = null,
                    number = auto,
                    hidden = false,
                    blocked = false,
                    inPlaylist = true,
                    missingSince = null,
                    streamCount = parsed.streams.size,
                    unavailableUntil = null,
                    firstSeenAt = now,
                    updatedAt = now,
                )
                newParsed += parsed
                inserted++
                continue
            }

            val channelId = old.id
            // Lowest source id provides metadata; take over when we are that source or the owner dropped it.
            val takeOver = old.sourceId == sourceId || old.sourceId > sourceId || old.id !in activeElsewhere
            if (takeOver) {
                // Languages come from enrichment unless the playlist itself declares them.
                val languages = if (parsed.languages.isNotEmpty()) parsed.languages else old.languages.splitList()
                val languagesJoined = languages.joinList()
                val searchText = buildSearchText(parsed.name, parsed.tvgId, parsed.countryCode, parsed.categories, languages)
                val changed = old.name != parsed.name || old.tvgId != parsed.tvgId || old.logoUrl != parsed.logoUrl ||
                    old.countryCode != parsed.countryCode || old.categories != categories ||
                    old.languages != languagesJoined || old.qualityLabel != parsed.qualityLabel ||
                    old.geoBlocked != parsed.isGeoBlocked || old.not24x7 != parsed.isNot24x7 ||
                    old.sourceId != sourceId || old.playlistOrder != order || old.searchText != searchText
                if (changed) {
                    channelUpdates += old.copy(
                        name = parsed.name,
                        nameSort = SearchText.fold(parsed.name),
                        searchText = searchText,
                        tvgId = parsed.tvgId,
                        logoUrl = parsed.logoUrl,
                        countryCode = parsed.countryCode,
                        categories = categories,
                        languages = languagesJoined,
                        qualityLabel = parsed.qualityLabel,
                        geoBlocked = parsed.isGeoBlocked,
                        not24x7 = parsed.isNot24x7,
                        sourceId = sourceId,
                        playlistOrder = order,
                        updatedAt = now,
                    )
                    updated++
                }
                if (old.categories != categories) {
                    categoryRewriteIds += old.id
                    parsed.categories.mapTo(categoryRows) { ChannelCategoryEntity(old.id, it) }
                }
                if (parsed.languages.isNotEmpty() && old.languages != languagesJoined) {
                    languageRewriteIds += old.id
                    parsed.languages.mapTo(languageRows) { ChannelLanguageEntity(old.id, it) }
                }
            }
            seenChannelIds += channelId

            val known = streamIndex[channelId]
            var gotNewStream = false
            for (s in parsed.streams) {
                val existingStream = known?.get(s.url)
                if (existingStream != null) {
                    if (existingStream.inPlaylist && existingStream.sourceId != sourceId) sharesStreams = true
                    val refreshed = existingStream.copy(
                        userAgent = s.userAgent,
                        referrer = s.referrer,
                        qualityLabel = s.qualityLabel,
                        geoBlocked = s.isGeoBlocked,
                        not24x7 = s.isNot24x7,
                        sourceId = sourceId,
                        playlistOrder = s.order,
                        inPlaylist = true,
                    )
                    if (refreshed != existingStream) streamUpdates += refreshed
                    seenStreamIds += existingStream.id
                } else {
                    streamInserts += newStream(channelId, s, sourceId)
                    gotNewStream = true
                }
            }
            // New URLs deserve a fresh chance even if every old stream failed recently.
            if (gotNewStream && old.unavailableUntil != null) clearUnavailableIds += channelId
        }

        // New channels: one bulk insert, then their categories, languages and streams.
        if (newChannels.isNotEmpty()) {
            val ids = ArrayList<Long>(newChannels.size)
            newChannels.chunkedUpdate { ids += channelDao.insertAll(it) }
            for ((i, parsed) in newParsed.withIndex()) {
                val id = ids[i]
                seenChannelIds += id
                parsed.categories.mapTo(categoryRows) { ChannelCategoryEntity(id, it) }
                parsed.languages.mapTo(languageRows) { ChannelLanguageEntity(id, it) }
                for (s in parsed.streams) streamInserts += newStream(id, s, sourceId)
            }
        }
        categoryRewriteIds.chunkedUpdate { categoryDao.deleteForIds(it) }
        languageRewriteIds.chunkedUpdate { languageDao.deleteForIds(it) }
        channelUpdates.chunkedUpdate { channelDao.updateAll(it) }
        categoryRows.chunkedUpdate { categoryDao.insertAll(it) }
        languageRows.chunkedUpdate { languageDao.insertAll(it) }
        streamUpdates.chunkedUpdate { streamDao.updateAll(it) }
        streamInserts.chunkedUpdate { chunk -> seenStreamIds += streamDao.insertAll(chunk) }
        streamsInserted = streamInserts.size
        clearUnavailableIds.chunkedUpdate { channelDao.clearUnavailable(it) }

        // Streams of this source that were not seen: drop them when their channel is still listed (the URL
        // changed), keep them as "not in playlist" when the whole channel left (it may be a favorite).
        val toDelete = ArrayList<Long>()
        val toDeactivate = ArrayList<Long>()
        for ((streamId, channelId) in sourceStreams) {
            if (streamId in seenStreamIds) continue
            if (channelId in seenChannelIds) toDelete += streamId else toDeactivate += streamId
        }
        toDelete.chunkedUpdate { streamDao.deleteIds(it) }
        toDeactivate.chunkedUpdate { streamDao.markNotInPlaylist(it) }

        channelDao.recomputePresence()
        channelDao.markMissing(now)
        channelDao.clearMissing()
        channelDao.applyPrefsAndNumbers()
        channelDao.recomputeEffectiveNumbers()
        val purged = channelDao.purgeMissing(now - purgeAfterMillis)

        syncPlaylistEpgSources(sourceId, epgUrls)
        if (sharesStreams) db.metaDao().put(MetaEntity(KEY_SHARED_STREAMS, "1"))

        val missingNow = existing.values.count { it.inPlaylist && it.id !in seenChannelIds && it.id !in activeElsewhere }
        MergeStats(
            channels = channels.size,
            inserted = inserted,
            updated = updated,
            streamsInserted = streamsInserted,
            streamsRemoved = toDelete.size,
            missingNow = missingNow,
            purged = purged,
        )
    }

    private fun newStream(channelId: Long, s: ParsedStream, sourceId: Long) = StreamEntity(
        channelId = channelId,
        url = s.url,
        userAgent = s.userAgent,
        referrer = s.referrer,
        qualityLabel = s.qualityLabel,
        geoBlocked = s.isGeoBlocked,
        not24x7 = s.isNot24x7,
        sourceId = sourceId,
        playlistOrder = s.order,
    )

    /** Guide URLs declared by the playlist header become EPG sources (fromPlaylist = true), at most [MAX_EPG_SOURCES]. */
    private suspend fun syncPlaylistEpgSources(sourceId: Long, epgUrls: List<String>) {
        val dao = db.sourceDao()
        val current = dao.epgSources()
        val wanted = epgUrls.take(MAX_EPG_SOURCES)
        for (url in wanted) {
            if (current.none { it.url == url }) {
                dao.insertEpg(EpgSourceEntity(url = url, fromPlaylist = true, playlistSourceId = sourceId))
            }
        }
        for (old in current) {
            if (old.fromPlaylist && old.playlistSourceId == sourceId && old.url !in wanted) {
                dao.deleteEpg(old.id)
                db.programDao().deleteForSource(old.id)
            }
        }
    }

    /**
     * Versions before the limit stored every declared guide. [merge] corrects that, but it does not run while a playlist
     * stays the same. They were stored in the order declared, so the first ones are the ones to keep.
     */
    suspend fun dropSurplusEpgSources(sourceId: Long) = db.withTransaction {
        val dao = db.sourceDao()
        for (old in dao.epgSources().filter { it.fromPlaylist && it.playlistSourceId == sourceId }.drop(MAX_EPG_SOURCES)) {
            dao.deleteEpg(old.id)
            db.programDao().deleteForSource(old.id)
        }
    }

    companion object {
        /**
         * Set once two sources listed the same address of the same channel. Such a stream is one row that belongs to the source
         * imported last, and goes with it although the other one still lists it.
         */
        const val KEY_SHARED_STREAMS = "streams.shared"
        const val DEFAULT_PURGE_AFTER_MILLIS = 30L * 24 * 60 * 60 * 1000

        /** Public lists declare over 100 guides, some of them 200 MB; every one is downloaded at each guide refresh. */
        const val MAX_EPG_SOURCES = 8
    }
}
