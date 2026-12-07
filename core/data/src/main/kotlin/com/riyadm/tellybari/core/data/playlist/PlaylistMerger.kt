package com.riyadm.tellybari.core.data.playlist

import androidx.room.withTransaction
import com.riyadm.tellybari.core.data.buildSearchText
import com.riyadm.tellybari.core.data.chunkedUpdate
import com.riyadm.tellybari.core.data.db.ChannelCategoryEntity
import com.riyadm.tellybari.core.data.db.ChannelEntity
import com.riyadm.tellybari.core.data.db.ChannelLanguageEntity
import com.riyadm.tellybari.core.data.db.ChannelNumberEntity
import com.riyadm.tellybari.core.data.db.EpgSourceEntity
import com.riyadm.tellybari.core.data.db.StreamEntity
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.data.joinList
import com.riyadm.tellybari.core.data.splitList
import com.riyadm.tellybari.core.parsing.ParsedChannel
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
        val newNumbers = StableNumbering.assignNew(numberMap, channels.map { it.key }, reserved)
        if (newNumbers.isNotEmpty()) {
            db.numberDao().insertAll(newNumbers.map { (k, v) -> ChannelNumberEntity(k, v) })
            numberMap.putAll(newNumbers)
        }

        val activeElsewhere = streamDao.channelsActiveInOtherSources(sourceId).toHashSet()
        val streamIndex = HashMap<Long, HashMap<String, Long>>()
        val sourceStreams = ArrayList<Pair<Long, Long>>() // (streamId, channelId) of this source
        for (s in streamDao.allSlim()) {
            streamIndex.getOrPut(s.channelId) { HashMap(2) }[s.url] = s.id
            if (s.sourceId == sourceId) sourceStreams += s.id to s.channelId
        }

        var inserted = 0
        var updated = 0
        var streamsInserted = 0
        val seenChannelIds = HashSet<Long>(channels.size * 2)
        val seenStreamIds = HashSet<Long>(channels.size * 2)

        for (parsed in channels) {
            val order = (sourceId shl 32) + parsed.order
            val categories = parsed.categories.joinList()
            val old = existing[parsed.key]
            val channelId: Long
            if (old == null) {
                val languages = parsed.languages
                val auto = numberMap.getValue(parsed.key)
                channelId = channelDao.insert(
                    ChannelEntity(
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
                    ),
                )
                if (parsed.categories.isNotEmpty()) {
                    categoryDao.insertAll(parsed.categories.map { ChannelCategoryEntity(channelId, it) })
                }
                if (languages.isNotEmpty()) {
                    languageDao.insertAll(languages.map { ChannelLanguageEntity(channelId, it) })
                }
                inserted++
            } else {
                channelId = old.id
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
                        channelDao.updateMetadata(
                            id = old.id,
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
                            now = now,
                        )
                        updated++
                    }
                    if (old.categories != categories) {
                        categoryDao.deleteFor(old.id)
                        if (parsed.categories.isNotEmpty()) {
                            categoryDao.insertAll(parsed.categories.map { ChannelCategoryEntity(old.id, it) })
                        }
                    }
                    if (parsed.languages.isNotEmpty() && old.languages != languagesJoined) {
                        languageDao.deleteFor(old.id)
                        languageDao.insertAll(parsed.languages.map { ChannelLanguageEntity(old.id, it) })
                    }
                }
            }
            seenChannelIds += channelId

            val known = streamIndex[channelId]
            var gotNewStream = false
            for (s in parsed.streams) {
                val existingStreamId = known?.get(s.url)
                if (existingStreamId != null) {
                    streamDao.updateFromImport(
                        id = existingStreamId,
                        userAgent = s.userAgent,
                        referrer = s.referrer,
                        qualityLabel = s.qualityLabel,
                        geoBlocked = s.isGeoBlocked,
                        not24x7 = s.isNot24x7,
                        sourceId = sourceId,
                        order = s.order,
                    )
                    seenStreamIds += existingStreamId
                } else {
                    val id = streamDao.insert(
                        StreamEntity(
                            channelId = channelId,
                            url = s.url,
                            userAgent = s.userAgent,
                            referrer = s.referrer,
                            qualityLabel = s.qualityLabel,
                            geoBlocked = s.isGeoBlocked,
                            not24x7 = s.isNot24x7,
                            sourceId = sourceId,
                            playlistOrder = s.order,
                        ),
                    )
                    seenStreamIds += id
                    streamsInserted++
                    gotNewStream = true
                }
            }
            // New URLs deserve a fresh chance even if every old stream failed recently.
            if (gotNewStream && old?.unavailableUntil != null) channelDao.setUnavailableUntil(channelId, null)
        }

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

    /** Guide URLs declared by the playlist header become EPG sources (fromPlaylist = true). */
    private suspend fun syncPlaylistEpgSources(sourceId: Long, epgUrls: List<String>) {
        val dao = db.sourceDao()
        val current = dao.epgSources()
        for (url in epgUrls) {
            if (current.none { it.url == url }) {
                dao.insertEpg(EpgSourceEntity(url = url, fromPlaylist = true, playlistSourceId = sourceId))
            }
        }
        for (old in current) {
            if (old.fromPlaylist && old.playlistSourceId == sourceId && old.url !in epgUrls) {
                dao.deleteEpg(old.id)
                db.programDao().deleteForSource(old.id)
            }
        }
    }

    companion object {
        const val DEFAULT_PURGE_AFTER_MILLIS = 30L * 24 * 60 * 60 * 1000
    }
}
