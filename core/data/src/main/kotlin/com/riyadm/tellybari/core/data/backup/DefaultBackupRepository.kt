package com.riyadm.tellybari.core.data.backup

import androidx.room.withTransaction
import com.riyadm.tellybari.core.data.Clock
import com.riyadm.tellybari.core.data.db.ChannelPrefEntity
import com.riyadm.tellybari.core.data.db.DEFAULT_GROUP_NAME
import com.riyadm.tellybari.core.data.db.EpgSourceEntity
import com.riyadm.tellybari.core.data.db.FavoriteGroupEntity
import com.riyadm.tellybari.core.data.db.FavoriteItemEntity
import com.riyadm.tellybari.core.data.db.PlaylistSourceEntity
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.data.settings.SettingsJson
import com.riyadm.tellybari.core.data.settings.SettingsSanitizer
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.BackupRepository
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.parsing.UrlRules
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/** Versioned backup document. Only user choices — never the downloaded catalog. */
@Serializable
data class BackupDocument(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val exportedAt: Long = 0,
    val settings: AppSettings = AppSettings(),
    val favoriteGroups: List<BackupGroup> = emptyList(),
    val hidden: List<String> = emptyList(),
    val blocked: List<String> = emptyList(),
    /** channel key -> custom number */
    val customNumbers: Map<String, Int> = emptyMap(),
    /** Whether the built-in IPTV-org playlist is enabled. */
    val builtInPlaylistEnabled: Boolean = true,
    val playlists: List<BackupPlaylist> = emptyList(),
    val epgSources: List<BackupEpgSource> = emptyList(),
) {
    companion object {
        const val FORMAT = "tellybari-backup"
        const val VERSION = 1
    }
}

@Serializable
data class BackupGroup(
    val id: Long,
    val name: String,
    val position: Int,
    @SerialName("channelKeys") val channelKeys: List<String>,
)

@Serializable
data class BackupPlaylist(val name: String, val url: String, val enabled: Boolean = true)

@Serializable
data class BackupEpgSource(val url: String, val enabled: Boolean = true)

class InvalidBackupException(message: String) : IllegalArgumentException(message)

/**
 * Export/import of user data. Import parses and validates the whole document first; database changes are applied
 * in one transaction (all or nothing); settings are written after the transaction succeeded.
 *
 * Import semantics: favorites, hidden/blocked and custom numbers are *replaced* by the backup's content;
 * playlists and guide sources from the backup are *added* (existing ones are never deleted).
 */
class DefaultBackupRepository(
    private val db: TellyBariDatabase,
    private val settings: SettingsRepository,
    private val clock: Clock,
) : BackupRepository {

    override suspend fun exportJson(): String {
        val groups = db.favoriteDao().groups()
        val items = db.favoriteDao().allItems().groupBy { it.groupId }
        val prefs = db.prefsDao().all()
        val playlists = db.sourceDao().playlists()
        val doc = BackupDocument(
            exportedAt = clock.nowMillis(),
            settings = settings.settings.value,
            favoriteGroups = groups.map { g ->
                BackupGroup(g.id, g.name, g.position, items[g.id].orEmpty().sortedBy { it.position }.map { it.channelKey })
            },
            hidden = prefs.filter { it.hidden }.map { it.channelKey }.sorted(),
            blocked = prefs.filter { it.blocked }.map { it.channelKey }.sorted(),
            customNumbers = prefs.mapNotNull { p -> p.customNumber?.let { p.channelKey to it } }.toMap(),
            builtInPlaylistEnabled = playlists.firstOrNull { it.isBuiltIn }?.enabled ?: true,
            playlists = playlists.filter { !it.isBuiltIn }.map { BackupPlaylist(it.name, it.url, it.enabled) },
            epgSources = db.sourceDao().epgSources().filter { !it.fromPlaylist }.map { BackupEpgSource(it.url, it.enabled) },
        )
        return SettingsJson.encodeToString(BackupDocument.serializer(), doc)
    }

    override suspend fun importJson(json: String): Result<Unit> {
        val doc = try {
            parseAndValidate(json)
        } catch (e: InvalidBackupException) {
            return Result.failure(e)
        }
        val now = clock.nowMillis()
        // With a parental PIN set, a backup must not be a way around it: keep the current PIN, locked categories
        // and blocked channels (a backup may add blocks, never remove them).
        val current = settings.awaitLoaded()
        val pinActive = current.parentalPinHash != null
        val currentlyBlocked = if (pinActive) db.prefsDao().blockedKeys().toSet() else emptySet()
        db.withTransaction {
            // Favorites: replace all groups and items.
            val favorites = db.favoriteDao()
            favorites.deleteAllGroups()
            val groups = doc.favoriteGroups.sortedBy { it.position }
            if (groups.none { it.id == FavoriteGroup.DEFAULT_ID }) {
                favorites.insertGroup(FavoriteGroupEntity(FavoriteGroup.DEFAULT_ID, DEFAULT_GROUP_NAME, 0))
            }
            for ((index, g) in groups.withIndex()) {
                val id = if (g.id == FavoriteGroup.DEFAULT_ID) {
                    favorites.insertGroup(FavoriteGroupEntity(FavoriteGroup.DEFAULT_ID, g.name, index))
                    FavoriteGroup.DEFAULT_ID
                } else {
                    favorites.insertGroup(FavoriteGroupEntity(name = g.name, position = index))
                }
                favorites.insertItems(g.channelKeys.distinct().mapIndexed { pos, key -> FavoriteItemEntity(id, key, pos, now) })
            }

            // Per-channel choices: replace.
            val prefs = db.prefsDao()
            prefs.deleteAll()
            val blocked = doc.blocked.toSet() + currentlyBlocked
            val keys = (doc.hidden + blocked + doc.customNumbers.keys).toSet()
            val hidden = doc.hidden.toSet()
            prefs.insertAll(
                keys.map { key ->
                    ChannelPrefEntity(key, key in hidden, key in blocked, doc.customNumbers[key], now)
                },
            )
            db.channelDao().applyPrefsAndNumbers()
            db.channelDao().recomputeEffectiveNumbers()

            // Sources: add what is missing.
            val sources = db.sourceDao()
            sources.playlists().firstOrNull { it.isBuiltIn }?.let { builtIn ->
                if (builtIn.enabled != doc.builtInPlaylistEnabled) sources.setPlaylistEnabled(builtIn.id, doc.builtInPlaylistEnabled)
            }
            for (p in doc.playlists) {
                if (sources.playlistByUrl(p.url) == null) {
                    sources.insertPlaylist(PlaylistSourceEntity(name = p.name, url = p.url, enabled = p.enabled))
                }
            }
            for (e in doc.epgSources) {
                if (sources.epgByUrl(e.url) == null) sources.insertEpg(EpgSourceEntity(url = e.url, enabled = e.enabled))
            }
        }
        settings.update {
            if (pinActive) {
                doc.settings.copy(parentalPinHash = current.parentalPinHash, restrictedCategories = current.restrictedCategories)
            } else {
                doc.settings
            }
        }
        return Result.success(Unit)
    }

    /** Parses [json] and checks every value. Throws [InvalidBackupException] describing the first problem. */
    fun parseAndValidate(json: String): BackupDocument {
        if (json.length > MAX_JSON_CHARS) throw InvalidBackupException("Backup file is too large")
        val doc = try {
            SettingsJson.decodeFromString(BackupDocument.serializer(), json)
        } catch (e: SerializationException) {
            throw InvalidBackupException("Not a valid backup file")
        } catch (e: IllegalArgumentException) {
            throw InvalidBackupException("Not a valid backup file")
        }
        fun check(ok: Boolean, message: String) {
            if (!ok) throw InvalidBackupException(message)
        }
        check(doc.format == BackupDocument.FORMAT, "Not a TellyBari backup")
        check(doc.version in 1..BackupDocument.VERSION, "Backup version ${doc.version} is not supported by this app version")
        check(doc.favoriteGroups.size <= MAX_GROUPS, "Too many favorite groups")
        check(doc.favoriteGroups.map { it.id }.toSet().size == doc.favoriteGroups.size, "Duplicate favorite group ids")
        for (g in doc.favoriteGroups) {
            check(g.name.isNotBlank() && g.name.length <= MAX_NAME, "Invalid favorite group name")
            check(g.channelKeys.size <= MAX_KEYS, "Too many favorites in a group")
            g.channelKeys.forEach { check(isValidKey(it), "Invalid channel key") }
        }
        check(doc.hidden.size <= MAX_KEYS && doc.blocked.size <= MAX_KEYS && doc.customNumbers.size <= MAX_KEYS, "Too many entries")
        (doc.hidden + doc.blocked + doc.customNumbers.keys).forEach { check(isValidKey(it), "Invalid channel key") }
        check(doc.customNumbers.values.all { it in 1..99_999 }, "Invalid custom channel number")
        check(doc.customNumbers.values.toSet().size == doc.customNumbers.size, "Duplicate custom channel numbers")
        check(doc.playlists.size <= MAX_SOURCES && doc.epgSources.size <= MAX_SOURCES, "Too many sources")
        doc.playlists.forEach {
            check(UrlRules.isHttpUrl(it.url), "Playlist URLs must use http or https")
            check(it.name.isNotBlank() && it.name.length <= MAX_NAME, "Invalid playlist name")
        }
        doc.epgSources.forEach { check(UrlRules.isHttpUrl(it.url), "Guide URLs must use http or https") }
        return doc.copy(settings = SettingsSanitizer.sanitize(doc.settings))
    }

    private fun isValidKey(key: String) = key.isNotBlank() && key.length <= MAX_KEY_LENGTH && key.none { it.isISOControl() }

    private companion object {
        const val MAX_JSON_CHARS = 5 * 1024 * 1024
        const val MAX_GROUPS = 100
        const val MAX_KEYS = 50_000
        const val MAX_KEY_LENGTH = 512
        const val MAX_NAME = 100
        const val MAX_SOURCES = 50
    }
}
