package com.riyadm.tellybari.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Schema v1. Two kinds of tables:
 *
 * - Catalog (rebuilt from downloads): channels, streams, channel_categories, channel_languages, programs.
 * - User data, keyed by the stable channel *key* (never by row id), so it survives refreshes, a channel
 *   disappearing and returning, purges and reinstalls via backup: channel_numbers, channel_prefs,
 *   favorite_groups/favorite_items, history, reminders.
 *
 * The channels table carries denormalised copies of hidden/blocked/custom number/effective number so lineup
 * queries are single indexed scans. They are re-derived from channel_prefs after every import.
 */

@Entity(tableName = "playlist_sources", indices = [Index(value = ["url", "account_key"], unique = true)])
data class PlaylistSourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    @ColumnInfo(name = "is_built_in") val isBuiltIn: Boolean = false,
    val etag: String? = null,
    @ColumnInfo(name = "last_modified") val lastModified: String? = null,
    @ColumnInfo(name = "content_sha256") val contentSha256: String? = null,
    @ColumnInfo(name = "last_success_at") val lastSuccessAt: Long? = null,
    @ColumnInfo(name = "last_attempt_at") val lastAttemptAt: Long? = null,
    /** Channels produced by the last accepted import (used for the "drastic drop" sanity check). */
    @ColumnInfo(name = "channel_count") val channelCount: Int = 0,
    @ColumnInfo(name = "last_error") val lastError: String? = null,
    /** Name of a [com.riyadm.tellybari.core.model.SourceType]. */
    @ColumnInfo(defaultValue = "M3U") val type: String = "M3U",
    /** Empty for playlists; for accounts what tells two of them on one server apart ("XTREAM:user", "STALKER:mac"). */
    @ColumnInfo(name = "account_key", defaultValue = "") val accountKey: String = "",
    val username: String? = null,
    /** Plain text in the app's private storage, like the logins inside playlist links. Never log or show it. */
    val password: String? = null,
    @ColumnInfo(name = "mac_address") val macAddress: String? = null,
) {
    override fun toString(): String = "PlaylistSourceEntity(id=$id, type=$type, enabled=$enabled, channelCount=$channelCount)"
}

@Entity(tableName = "epg_sources", indices = [Index(value = ["url"], unique = true), Index("playlist_source_id")])
data class EpgSourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val enabled: Boolean = true,
    @ColumnInfo(name = "from_playlist") val fromPlaylist: Boolean = false,
    /** Playlist whose header declared this guide (null for user-added sources). */
    @ColumnInfo(name = "playlist_source_id") val playlistSourceId: Long? = null,
    val etag: String? = null,
    @ColumnInfo(name = "last_modified") val lastModified: String? = null,
    @ColumnInfo(name = "content_sha256") val contentSha256: String? = null,
    @ColumnInfo(name = "last_success_at") val lastSuccessAt: Long? = null,
    @ColumnInfo(name = "last_attempt_at") val lastAttemptAt: Long? = null,
    @ColumnInfo(name = "last_error") val lastError: String? = null,
) {
    /** The address of an account's guide has the login in it. */
    override fun toString(): String = "EpgSourceEntity(id=$id, enabled=$enabled, fromPlaylist=$fromPlaylist)"
}

@Entity(
    tableName = "channels",
    indices = [
        Index(value = ["key"], unique = true),
        Index("number"),
        Index("name_sort"),
        Index("country_code"),
        Index("playlist_order"),
        Index("tvg_id"),
    ],
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val name: String,
    /** [com.riyadm.tellybari.core.parsing.SearchText.fold] of the name: NAME sort and search ranking. */
    @ColumnInfo(name = "name_sort") val nameSort: String,
    /** Folded name, tvg-id, country code and names, categories, languages — token-prefix search target. */
    @ColumnInfo(name = "search_text") val searchText: String,
    @ColumnInfo(name = "tvg_id") val tvgId: String?,
    @ColumnInfo(name = "logo_url") val logoUrl: String?,
    @ColumnInfo(name = "country_code") val countryCode: String?,
    /** ';'-joined copy of channel_categories (read path). */
    val categories: String,
    /** ';'-joined copy of channel_languages (read path). */
    val languages: String,
    @ColumnInfo(name = "quality_label") val qualityLabel: String?,
    @ColumnInfo(name = "geo_blocked") val geoBlocked: Boolean,
    @ColumnInfo(name = "not_24x7") val not24x7: Boolean,
    /** Playlist that currently provides the metadata (lowest id wins). */
    @ColumnInfo(name = "source_id") val sourceId: Long,
    /** (sourceId shl 32) + entry position: the original playlist order across sources. */
    @ColumnInfo(name = "playlist_order") val playlistOrder: Long,
    @ColumnInfo(name = "auto_number") val autoNumber: Int,
    @ColumnInfo(name = "custom_number") val customNumber: Int?,
    /** Effective number: custom ?: auto. */
    val number: Int,
    val hidden: Boolean,
    val blocked: Boolean,
    @ColumnInfo(name = "in_playlist") val inPlaylist: Boolean,
    @ColumnInfo(name = "missing_since") val missingSince: Long?,
    @ColumnInfo(name = "stream_count") val streamCount: Int,
    /** Set while every stream failed recently; see StreamHealthPolicy. */
    @ColumnInfo(name = "unavailable_until") val unavailableUntil: Long?,
    @ColumnInfo(name = "first_seen_at") val firstSeenAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** A channel row plus derived flags, as returned by lineup/search queries. */
data class ChannelRow(
    @Embedded val channel: ChannelEntity,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean,
)

@Entity(
    tableName = "streams",
    foreignKeys = [ForeignKey(ChannelEntity::class, ["id"], ["channel_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["channel_id", "url"], unique = true), Index("source_id")],
)
data class StreamEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "channel_id") val channelId: Long,
    val url: String,
    @ColumnInfo(name = "user_agent") val userAgent: String?,
    val referrer: String?,
    @ColumnInfo(name = "quality_label") val qualityLabel: String?,
    @ColumnInfo(name = "geo_blocked") val geoBlocked: Boolean,
    @ColumnInfo(name = "not_24x7") val not24x7: Boolean,
    @ColumnInfo(name = "source_id") val sourceId: Long,
    @ColumnInfo(name = "playlist_order") val playlistOrder: Int,
    /** False when the stream is no longer listed but kept because its channel is kept (e.g. a favorite). */
    @ColumnInfo(name = "in_playlist") val inPlaylist: Boolean = true,
    @ColumnInfo(name = "last_success_at") val lastSuccessAt: Long? = null,
    @ColumnInfo(name = "last_failure_at") val lastFailureAt: Long? = null,
    @ColumnInfo(name = "last_failure_kind") val lastFailureKind: String? = null,
    @ColumnInfo(name = "consecutive_failures") val consecutiveFailures: Int = 0,
)

@Entity(
    tableName = "channel_categories",
    primaryKeys = ["channel_id", "category"],
    foreignKeys = [ForeignKey(ChannelEntity::class, ["id"], ["channel_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("category")],
)
data class ChannelCategoryEntity(
    @ColumnInfo(name = "channel_id") val channelId: Long,
    val category: String,
)

@Entity(
    tableName = "channel_languages",
    primaryKeys = ["channel_id", "language"],
    foreignKeys = [ForeignKey(ChannelEntity::class, ["id"], ["channel_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("language")],
)
data class ChannelLanguageEntity(
    @ColumnInfo(name = "channel_id") val channelId: Long,
    val language: String,
)

/** Automatic numbers, forever: never purged, so a returning channel gets its old number. */
@Entity(tableName = "channel_numbers", indices = [Index(value = ["number"], unique = true)])
data class ChannelNumberEntity(
    @PrimaryKey @ColumnInfo(name = "channel_key") val channelKey: String,
    val number: Int,
)

/** Per-channel user choices, keyed by channel key. */
@Entity(tableName = "channel_prefs", indices = [Index(value = ["custom_number"], unique = true)])
data class ChannelPrefEntity(
    @PrimaryKey @ColumnInfo(name = "channel_key") val channelKey: String,
    val hidden: Boolean = false,
    val blocked: Boolean = false,
    @ColumnInfo(name = "custom_number") val customNumber: Int? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "favorite_groups")
data class FavoriteGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int,
)

@Entity(
    tableName = "favorite_items",
    primaryKeys = ["group_id", "channel_key"],
    foreignKeys = [ForeignKey(FavoriteGroupEntity::class, ["id"], ["group_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("channel_key")],
)
data class FavoriteItemEntity(
    @ColumnInfo(name = "group_id") val groupId: Long,
    @ColumnInfo(name = "channel_key") val channelKey: String,
    val position: Int,
    @ColumnInfo(name = "added_at") val addedAt: Long,
)

/** One row per channel (de-duplicated), most recent watch time. */
@Entity(tableName = "history", indices = [Index("last_watched_at")])
data class HistoryEntity(
    @PrimaryKey @ColumnInfo(name = "channel_key") val channelKey: String,
    @ColumnInfo(name = "last_watched_at") val lastWatchedAt: Long,
)

/**
 * Programme ids are deterministic: (channelId shl 32) or (start in epoch seconds), so the same programme keeps its
 * id across guide refreshes and reminders/UI references stay valid.
 */
@Entity(
    tableName = "programs",
    foreignKeys = [ForeignKey(ChannelEntity::class, ["id"], ["channel_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["channel_id", "start_ms"]), Index("stop_ms"), Index("epg_source_id")],
)
data class ProgramEntity(
    @PrimaryKey val id: Long,
    @ColumnInfo(name = "channel_id") val channelId: Long,
    @ColumnInfo(name = "start_ms") val startMs: Long,
    @ColumnInfo(name = "stop_ms") val stopMs: Long,
    val title: String,
    val subtitle: String?,
    val description: String?,
    val category: String?,
    @ColumnInfo(name = "icon_url") val iconUrl: String?,
    @ColumnInfo(name = "epg_source_id") val epgSourceId: Long,
    @ColumnInfo(name = "imported_at") val importedAt: Long,
) {
    companion object {
        fun idFor(channelId: Long, startMs: Long): Long = (channelId shl 32) or ((startMs / 1000) and 0xFFFF_FFFFL)
    }
}

@Entity(tableName = "reminders", indices = [Index("start_ms")])
data class ReminderEntity(
    @PrimaryKey @ColumnInfo(name = "program_id") val programId: Long,
    @ColumnInfo(name = "channel_id") val channelId: Long,
    @ColumnInfo(name = "channel_key") val channelKey: String,
    @ColumnInfo(name = "channel_name") val channelName: String,
    val title: String,
    @ColumnInfo(name = "start_ms") val startMs: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** Small key/value store for data-layer bookkeeping (e.g. language enrichment ETag). */
@Entity(tableName = "meta")
data class MetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)
