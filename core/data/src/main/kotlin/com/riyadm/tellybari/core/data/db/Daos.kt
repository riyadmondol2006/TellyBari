package com.riyadm.tellybari.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.RawQuery
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

/** SQLite's default bound-parameter limit is 999 on older Android versions; stay well below it. */
internal const val SQL_CHUNK = 500

data class FacetRow(val id: String, val count: Int)

data class StreamSlim(
    val id: Long,
    @androidx.room.ColumnInfo(name = "channel_id") val channelId: Long,
    val url: String,
    @androidx.room.ColumnInfo(name = "source_id") val sourceId: Long,
)

data class EpgTargetRow(
    val id: Long,
    @androidx.room.ColumnInfo(name = "tvg_id") val tvgId: String?,
    val name: String,
    @androidx.room.ColumnInfo(name = "country_code") val countryCode: String?,
)

data class FavoriteGroupRow(
    val id: Long,
    val name: String,
    val position: Int,
    @androidx.room.ColumnInfo(name = "channel_count") val channelCount: Int,
)

private const val CHANNEL_COLUMNS =
    "c.*, EXISTS(SELECT 1 FROM favorite_items f WHERE f.channel_key = c.`key`) AS is_favorite"

@Dao
interface ChannelDao {
    @RawQuery(
        observedEntities = [
            ChannelEntity::class, FavoriteItemEntity::class, HistoryEntity::class,
            ChannelCategoryEntity::class, ChannelLanguageEntity::class,
        ],
    )
    fun observeRows(query: SupportSQLiteQuery): Flow<List<ChannelRow>>

    @RawQuery
    suspend fun queryRows(query: SupportSQLiteQuery): List<ChannelRow>

    @Query("SELECT $CHANNEL_COLUMNS FROM channels c WHERE c.id = :id")
    suspend fun getRow(id: Long): ChannelRow?

    @Query("SELECT $CHANNEL_COLUMNS FROM channels c WHERE c.id = :id")
    fun observeRow(id: Long): Flow<ChannelRow?>

    @Query("SELECT $CHANNEL_COLUMNS FROM channels c WHERE c.`key` = :key")
    suspend fun getRowByKey(key: String): ChannelRow?

    /** Custom numbers win over automatic ones when both use the same number. */
    @Query(
        "SELECT $CHANNEL_COLUMNS FROM channels c WHERE c.number = :number AND c.blocked = 0 " +
            "ORDER BY c.custom_number IS NULL, c.in_playlist DESC, c.id LIMIT 1",
    )
    suspend fun getRowByNumber(number: Int): ChannelRow?

    @Query("SELECT $CHANNEL_COLUMNS FROM channels c WHERE c.`key` IN (:keys)")
    suspend fun getRowsByKeys(keys: List<String>): List<ChannelRow>

    @Query("SELECT COUNT(*) FROM channels")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM channels WHERE in_playlist = 1")
    suspend fun countInPlaylist(): Int

    @Query("SELECT * FROM channels")
    suspend fun allEntities(): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE id = :id")
    suspend fun getEntity(id: Long): ChannelEntity?

    @Query("SELECT `key` FROM channels WHERE id = :id")
    suspend fun keyOf(id: Long): String?

    @Insert
    suspend fun insert(channel: ChannelEntity): Long

    /** Bulk insert in one prepared statement; ids are returned in input order. */
    @Insert
    suspend fun insertAll(channels: List<ChannelEntity>): List<Long>

    /** Bulk update by primary key in one prepared statement. */
    @Update
    suspend fun updateAll(channels: List<ChannelEntity>)

    @Query("UPDATE channels SET unavailable_until = NULL WHERE id IN (:ids)")
    suspend fun clearUnavailable(ids: List<Long>)

    @Query(
        """UPDATE channels SET name = :name, name_sort = :nameSort, search_text = :searchText, tvg_id = :tvgId,
           logo_url = :logoUrl, country_code = :countryCode, categories = :categories, languages = :languages,
           quality_label = :qualityLabel, geo_blocked = :geoBlocked, not_24x7 = :not24x7, source_id = :sourceId,
           playlist_order = :playlistOrder, updated_at = :now WHERE id = :id""",
    )
    suspend fun updateMetadata(
        id: Long,
        name: String,
        nameSort: String,
        searchText: String,
        tvgId: String?,
        logoUrl: String?,
        countryCode: String?,
        categories: String,
        languages: String,
        qualityLabel: String?,
        geoBlocked: Boolean,
        not24x7: Boolean,
        sourceId: Long,
        playlistOrder: Long,
        now: Long,
    )

    @Query("UPDATE channels SET languages = :languages, search_text = :searchText WHERE id = :id")
    suspend fun updateLanguages(id: Long, languages: String, searchText: String)

    /** Re-derives presence and stream counts from the streams table. */
    @Query(
        """UPDATE channels SET
           in_playlist = EXISTS(SELECT 1 FROM streams s WHERE s.channel_id = channels.id AND s.in_playlist = 1),
           stream_count = (SELECT COUNT(*) FROM streams s WHERE s.channel_id = channels.id)""",
    )
    suspend fun recomputePresence()

    @Query("UPDATE channels SET missing_since = :now WHERE in_playlist = 0 AND missing_since IS NULL")
    suspend fun markMissing(now: Long)

    @Query("UPDATE channels SET missing_since = NULL WHERE in_playlist = 1 AND missing_since IS NOT NULL")
    suspend fun clearMissing()

    /** Copies channel_prefs and channel_numbers into the denormalised columns of every channel. */
    @Query(
        """UPDATE channels SET
           hidden = COALESCE((SELECT p.hidden FROM channel_prefs p WHERE p.channel_key = channels.`key`), 0),
           blocked = COALESCE((SELECT p.blocked FROM channel_prefs p WHERE p.channel_key = channels.`key`), 0),
           custom_number = (SELECT p.custom_number FROM channel_prefs p WHERE p.channel_key = channels.`key`),
           auto_number = COALESCE((SELECT n.number FROM channel_numbers n WHERE n.channel_key = channels.`key`), auto_number)""",
    )
    suspend fun applyPrefsAndNumbers()

    @Query("UPDATE channels SET number = COALESCE(custom_number, auto_number)")
    suspend fun recomputeEffectiveNumbers()

    @Query(
        """UPDATE channels SET
           hidden = COALESCE((SELECT p.hidden FROM channel_prefs p WHERE p.channel_key = channels.`key`), 0),
           blocked = COALESCE((SELECT p.blocked FROM channel_prefs p WHERE p.channel_key = channels.`key`), 0),
           custom_number = (SELECT p.custom_number FROM channel_prefs p WHERE p.channel_key = channels.`key`)
           WHERE `key` = :key""",
    )
    suspend fun applyPrefsFor(key: String)

    @Query("UPDATE channels SET number = COALESCE(custom_number, auto_number) WHERE `key` = :key")
    suspend fun recomputeEffectiveNumberFor(key: String)

    /**
     * Deletes channels that left the playlist before [cutoff] and are not referenced by any user data.
     * Their automatic number stays reserved in channel_numbers.
     */
    @Query(
        """DELETE FROM channels WHERE in_playlist = 0 AND missing_since IS NOT NULL AND missing_since < :cutoff
           AND `key` NOT IN (SELECT channel_key FROM favorite_items)
           AND `key` NOT IN (SELECT channel_key FROM history)
           AND `key` NOT IN (SELECT channel_key FROM channel_prefs)
           AND `key` NOT IN (SELECT channel_key FROM reminders)""",
    )
    suspend fun purgeMissing(cutoff: Long): Int

    @Query("UPDATE channels SET unavailable_until = :until WHERE id = :id")
    suspend fun setUnavailableUntil(id: Long, until: Long?)

    /** Distinct end times of temporary unavailability (usually none or a handful). */
    @Query("SELECT DISTINCT unavailable_until FROM channels WHERE unavailable_until IS NOT NULL")
    fun observeUnavailableUntil(): Flow<List<Long>>

    // Facet counts follow the lineup's visibility rules, including channels left out while they do not work
    // ([hideUnavailableAt] non-null), so "News 1105 channels" never opens a list of 1103 (TV review 5, L6).
    @Query(
        """SELECT cc.category AS id, COUNT(*) AS count FROM channel_categories cc
           JOIN channels c ON c.id = cc.channel_id
           WHERE c.hidden = 0 AND c.blocked = 0 AND c.in_playlist = 1
           AND (:hideUnavailableAt IS NULL OR c.unavailable_until IS NULL OR c.unavailable_until <= :hideUnavailableAt)
           GROUP BY cc.category ORDER BY count DESC, id""",
    )
    fun observeCategoryFacets(hideUnavailableAt: Long?): Flow<List<FacetRow>>

    @Query(
        """SELECT c.country_code AS id, COUNT(*) AS count FROM channels c
           WHERE c.country_code IS NOT NULL AND c.hidden = 0 AND c.blocked = 0 AND c.in_playlist = 1
           AND (:hideUnavailableAt IS NULL OR c.unavailable_until IS NULL OR c.unavailable_until <= :hideUnavailableAt)
           GROUP BY c.country_code ORDER BY count DESC, id""",
    )
    fun observeCountryFacets(hideUnavailableAt: Long?): Flow<List<FacetRow>>

    @Query(
        """SELECT cl.language AS id, COUNT(*) AS count FROM channel_languages cl
           JOIN channels c ON c.id = cl.channel_id
           WHERE c.hidden = 0 AND c.blocked = 0 AND c.in_playlist = 1
           AND (:hideUnavailableAt IS NULL OR c.unavailable_until IS NULL OR c.unavailable_until <= :hideUnavailableAt)
           GROUP BY cl.language ORDER BY count DESC, id""",
    )
    fun observeLanguageFacets(hideUnavailableAt: Long?): Flow<List<FacetRow>>

    @Query("SELECT $CHANNEL_COLUMNS FROM channels c WHERE c.hidden = 1 ORDER BY c.number")
    fun observeHidden(): Flow<List<ChannelRow>>

    @Query("SELECT $CHANNEL_COLUMNS FROM channels c WHERE c.blocked = 1 ORDER BY c.number")
    fun observeBlocked(): Flow<List<ChannelRow>>

    /** Is [number] used as the effective number of a channel other than [exceptKey]? */
    @Query("SELECT EXISTS(SELECT 1 FROM channels WHERE number = :number AND `key` != :exceptKey)")
    suspend fun isNumberUsedByOther(number: Int, exceptKey: String): Boolean

    @Query("SELECT id, tvg_id, name, country_code FROM channels WHERE in_playlist = 1 OR stream_count > 0")
    suspend fun epgTargets(): List<EpgTargetRow>

    @Query("SELECT id FROM channels WHERE `key` = :key")
    suspend fun idForKey(key: String): Long?
}

@Dao
interface CategoryDao {
    @Query("DELETE FROM channel_categories WHERE channel_id = :channelId")
    suspend fun deleteFor(channelId: Long)

    @Query("DELETE FROM channel_categories WHERE channel_id IN (:channelIds)")
    suspend fun deleteForIds(channelIds: List<Long>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(rows: List<ChannelCategoryEntity>)
}

@Dao
interface LanguageDao {
    @Query("DELETE FROM channel_languages WHERE channel_id = :channelId")
    suspend fun deleteFor(channelId: Long)

    @Query("DELETE FROM channel_languages WHERE channel_id IN (:channelIds)")
    suspend fun deleteForIds(channelIds: List<Long>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(rows: List<ChannelLanguageEntity>)
}

@Dao
interface StreamDao {
    @Query("SELECT id, channel_id, url, source_id FROM streams")
    suspend fun allSlim(): List<StreamSlim>

    @Insert
    suspend fun insert(stream: StreamEntity): Long

    @Insert
    suspend fun insertAll(streams: List<StreamEntity>): List<Long>

    @Query("SELECT * FROM streams")
    suspend fun allEntities(): List<StreamEntity>

    @Update
    suspend fun updateAll(streams: List<StreamEntity>)

    @Query(
        """UPDATE streams SET user_agent = :userAgent, referrer = :referrer, quality_label = :qualityLabel,
           geo_blocked = :geoBlocked, not_24x7 = :not24x7, source_id = :sourceId, playlist_order = :order,
           in_playlist = 1 WHERE id = :id""",
    )
    suspend fun updateFromImport(
        id: Long,
        userAgent: String?,
        referrer: String?,
        qualityLabel: String?,
        geoBlocked: Boolean,
        not24x7: Boolean,
        sourceId: Long,
        order: Int,
    )

    @Query("DELETE FROM streams WHERE id IN (:ids)")
    suspend fun deleteIds(ids: List<Long>)

    @Query("UPDATE streams SET in_playlist = 0 WHERE id IN (:ids)")
    suspend fun markNotInPlaylist(ids: List<Long>)

    @Query("SELECT * FROM streams WHERE channel_id = :channelId")
    suspend fun forChannel(channelId: Long): List<StreamEntity>

    @Query("SELECT * FROM streams WHERE channel_id IN (:channelIds)")
    suspend fun forChannels(channelIds: List<Long>): List<StreamEntity>

    @Query("SELECT * FROM streams WHERE id = :id")
    suspend fun get(id: Long): StreamEntity?

    @Query("UPDATE streams SET last_success_at = :now, consecutive_failures = 0 WHERE id = :id")
    suspend fun recordSuccess(id: Long, now: Long)

    @Query(
        """UPDATE streams SET last_failure_at = :now, last_failure_kind = :kind,
           consecutive_failures = consecutive_failures + 1 WHERE id = :id""",
    )
    suspend fun recordFailure(id: Long, now: Long, kind: String)

    @Query("UPDATE streams SET in_playlist = 0 WHERE source_id = :sourceId")
    suspend fun deactivateSource(sourceId: Long)

    @Query("DELETE FROM streams WHERE source_id = :sourceId")
    suspend fun deleteForSource(sourceId: Long)

    /** Channels whose streams succeeded since [since]. */
    @Query("SELECT DISTINCT channel_id FROM streams WHERE last_success_at >= :since")
    suspend fun channelsWithSuccessSince(since: Long): List<Long>

    @Query("SELECT DISTINCT channel_id FROM streams WHERE in_playlist = 1 AND source_id != :sourceId")
    suspend fun channelsActiveInOtherSources(sourceId: Long): List<Long>
}

private const val EPG_IN_USE = """SELECT COUNT(*) FROM epg_sources e LEFT JOIN playlist_sources p ON p.id = e.playlist_source_id
    WHERE e.id = :id AND e.enabled = 1 AND (p.id IS NULL OR p.enabled = 1 OR p.type = 'M3U')"""

@Dao
interface SourceDao {
    @Query("SELECT * FROM playlist_sources ORDER BY id")
    fun observePlaylists(): Flow<List<PlaylistSourceEntity>>

    @Query("SELECT * FROM playlist_sources ORDER BY id")
    suspend fun playlists(): List<PlaylistSourceEntity>

    @Query("SELECT * FROM playlist_sources WHERE id = :id")
    suspend fun playlist(id: Long): PlaylistSourceEntity?

    /** The playlist link [url]; accounts on the same address are not meant (see [account]). */
    @Query("SELECT * FROM playlist_sources WHERE url = :url AND account_key = ''")
    suspend fun playlistByUrl(url: String): PlaylistSourceEntity?

    @Query("SELECT * FROM playlist_sources WHERE url = :url AND account_key = :accountKey")
    suspend fun account(url: String, accountKey: String): PlaylistSourceEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylist(source: PlaylistSourceEntity): Long

    @androidx.room.Update
    suspend fun updatePlaylist(source: PlaylistSourceEntity)

    @Query("DELETE FROM playlist_sources WHERE id = :id AND is_built_in = 0")
    suspend fun deletePlaylist(id: Long)

    @Query("UPDATE playlist_sources SET enabled = :enabled WHERE id = :id")
    suspend fun setPlaylistEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE playlist_sources SET last_attempt_at = :now, last_error = :error WHERE id = :id")
    suspend fun markPlaylistAttempt(id: Long, now: Long, error: String?)

    @Query("SELECT * FROM epg_sources ORDER BY id")
    fun observeEpg(): Flow<List<EpgSourceEntity>>

    @Query("SELECT * FROM epg_sources ORDER BY id")
    suspend fun epgSources(): List<EpgSourceEntity>

    /** 1 while guide [id] is wanted: not removed or switched off, nor its account (guides of switched-off playlists stay in use). */
    @Query(EPG_IN_USE)
    suspend fun epgInUse(id: Long): Int

    @Query(EPG_IN_USE)
    fun epgInUseBlocking(id: Long): Int

    /** Makes the next refresh import every other source in full. */
    @Query("UPDATE playlist_sources SET etag = NULL, last_modified = NULL, content_sha256 = NULL WHERE id != :id")
    suspend fun forgetValidatorsExcept(id: Long)

    @Query("SELECT * FROM epg_sources WHERE url = :url")
    suspend fun epgByUrl(url: String): EpgSourceEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEpg(source: EpgSourceEntity): Long

    @androidx.room.Update
    suspend fun updateEpg(source: EpgSourceEntity)

    @Query("DELETE FROM epg_sources WHERE id = :id")
    suspend fun deleteEpg(id: Long)

    @Query("UPDATE epg_sources SET enabled = :enabled WHERE id = :id")
    suspend fun setEpgEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE epg_sources SET last_attempt_at = :now, last_error = :error WHERE id = :id")
    suspend fun markEpgAttempt(id: Long, now: Long, error: String?)
}

@Dao
interface NumberDao {
    @Query("SELECT * FROM channel_numbers")
    suspend fun all(): List<ChannelNumberEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(rows: List<ChannelNumberEntity>)
}

@Dao
interface PrefsDao {
    @Query("SELECT * FROM channel_prefs WHERE channel_key = :key")
    suspend fun get(key: String): ChannelPrefEntity?

    @Query("SELECT * FROM channel_prefs")
    suspend fun all(): List<ChannelPrefEntity>

    @Upsert
    suspend fun upsert(pref: ChannelPrefEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(prefs: List<ChannelPrefEntity>)

    @Query("SELECT custom_number FROM channel_prefs WHERE custom_number IS NOT NULL")
    suspend fun customNumbers(): List<Int>

    @Query("SELECT channel_key FROM channel_prefs WHERE blocked = 1")
    suspend fun blockedKeys(): List<String>

    @Query("SELECT EXISTS(SELECT 1 FROM channel_prefs WHERE custom_number = :number AND channel_key != :exceptKey)")
    suspend fun isCustomNumberUsedByOther(number: Int, exceptKey: String): Boolean

    /** Removes rows that no longer carry any choice. */
    @Query("DELETE FROM channel_prefs WHERE channel_key = :key AND hidden = 0 AND blocked = 0 AND custom_number IS NULL")
    suspend fun deleteIfEmpty(key: String)

    @Query("DELETE FROM channel_prefs")
    suspend fun deleteAll()
}

@Dao
interface FavoriteDao {
    @Query(
        """SELECT g.id, g.name, g.position,
           (SELECT COUNT(*) FROM favorite_items f JOIN channels c ON c.`key` = f.channel_key WHERE f.group_id = g.id)
           AS channel_count FROM favorite_groups g ORDER BY g.position, g.id""",
    )
    fun observeGroups(): Flow<List<FavoriteGroupRow>>

    @Query("SELECT * FROM favorite_groups ORDER BY position, id")
    suspend fun groups(): List<FavoriteGroupEntity>

    @Query("SELECT * FROM favorite_groups WHERE id = :id")
    suspend fun group(id: Long): FavoriteGroupEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGroup(group: FavoriteGroupEntity): Long

    @Query("UPDATE favorite_groups SET name = :name WHERE id = :id")
    suspend fun renameGroup(id: Long, name: String)

    @Query("DELETE FROM favorite_groups WHERE id = :id")
    suspend fun deleteGroup(id: Long)

    @Query("DELETE FROM favorite_groups")
    suspend fun deleteAllGroups()

    @Query("SELECT COALESCE(MAX(position), -1) FROM favorite_groups")
    suspend fun maxGroupPosition(): Int

    @Query(
        """SELECT c.*, 1 AS is_favorite FROM favorite_items f JOIN channels c ON c.`key` = f.channel_key
           WHERE f.group_id = :groupId ORDER BY f.position, f.added_at""",
    )
    fun observeChannels(groupId: Long): Flow<List<ChannelRow>>

    @Query("SELECT * FROM favorite_items WHERE group_id = :groupId ORDER BY position, added_at")
    suspend fun items(groupId: Long): List<FavoriteItemEntity>

    @Query("SELECT * FROM favorite_items ORDER BY group_id, position, added_at")
    suspend fun allItems(): List<FavoriteItemEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_items WHERE group_id = :groupId AND channel_key = :key)")
    suspend fun contains(groupId: Long, key: String): Boolean

    @Query("SELECT COALESCE(MAX(position), -1) FROM favorite_items WHERE group_id = :groupId")
    suspend fun maxItemPosition(groupId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItem(item: FavoriteItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<FavoriteItemEntity>)

    @Query("DELETE FROM favorite_items WHERE group_id = :groupId AND channel_key = :key")
    suspend fun deleteItem(groupId: Long, key: String)

    @Query("UPDATE favorite_items SET position = :position WHERE group_id = :groupId AND channel_key = :key")
    suspend fun setPosition(groupId: Long, key: String, position: Int)

    @Query("SELECT group_id FROM favorite_items WHERE channel_key = :key")
    suspend fun groupsOf(key: String): List<Long>
}

@Dao
interface HistoryDao {
    @Query(
        """SELECT c.*, EXISTS(SELECT 1 FROM favorite_items f WHERE f.channel_key = c.`key`) AS is_favorite
           FROM history h JOIN channels c ON c.`key` = h.channel_key
           ORDER BY h.last_watched_at DESC LIMIT :limit""",
    )
    fun observeRecent(limit: Int): Flow<List<ChannelRow>>

    @Query(
        """SELECT c.*, EXISTS(SELECT 1 FROM favorite_items f WHERE f.channel_key = c.`key`) AS is_favorite
           FROM history h JOIN channels c ON c.`key` = h.channel_key
           WHERE h.channel_key != :exceptKey ORDER BY h.last_watched_at DESC LIMIT 1""",
    )
    suspend fun mostRecentExcept(exceptKey: String): ChannelRow?

    @Upsert
    suspend fun upsert(entry: HistoryEntity)

    @Query(
        """DELETE FROM history WHERE channel_key NOT IN
           (SELECT channel_key FROM history ORDER BY last_watched_at DESC LIMIT :keep)""",
    )
    suspend fun trim(keep: Int)

    @Query("DELETE FROM history")
    suspend fun clear()
}

@Dao
interface ProgramDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAllBlocking(programs: List<ProgramEntity>)

    @Query("DELETE FROM programs WHERE epg_source_id = :sourceId AND imported_at < :runStartedAt")
    suspend fun deleteStaleFromSource(sourceId: Long, runStartedAt: Long): Int

    @Query("DELETE FROM programs WHERE epg_source_id = :sourceId AND imported_at < :runStartedAt")
    fun deleteStaleFromSourceBlocking(sourceId: Long, runStartedAt: Long): Int

    @Query("DELETE FROM programs WHERE epg_source_id = :sourceId")
    suspend fun deleteForSource(sourceId: Long)

    @Query("DELETE FROM programs WHERE stop_ms < :before")
    suspend fun deleteEndedBefore(before: Long): Int

    @Query("SELECT * FROM programs WHERE channel_id = :channelId AND stop_ms > :now ORDER BY start_ms LIMIT 2")
    fun observeUpcoming(channelId: Long, now: Long): Flow<List<ProgramEntity>>

    @Query("SELECT * FROM programs WHERE channel_id IN (:channelIds) AND start_ms <= :now AND stop_ms > :now")
    fun observeLive(channelIds: List<Long>, now: Long): Flow<List<ProgramEntity>>

    @Query(
        """SELECT * FROM programs WHERE channel_id IN (:channelIds) AND start_ms < :to AND stop_ms > :from
           ORDER BY channel_id, start_ms""",
    )
    fun observeRange(channelIds: List<Long>, from: Long, to: Long): Flow<List<ProgramEntity>>

    @Query("SELECT * FROM programs WHERE id = :id")
    suspend fun get(id: Long): ProgramEntity?

    @Query("SELECT COUNT(*) FROM programs")
    suspend fun count(): Int
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY start_ms")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE program_id = :programId")
    suspend fun get(programId: Long): ReminderEntity?

    @Upsert
    suspend fun upsert(reminder: ReminderEntity)

    @Query("DELETE FROM reminders WHERE program_id = :programId")
    suspend fun delete(programId: Long)

    @Query("DELETE FROM reminders WHERE start_ms < :before")
    suspend fun deleteStartedBefore(before: Long)
}

@Dao
interface MetaDao {
    @Query("SELECT value FROM meta WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Upsert
    suspend fun put(entry: MetaEntity)

    @Query("DELETE FROM meta WHERE `key` = :key")
    suspend fun delete(key: String)
}
