package com.riyadm.tellybari.core.data.user

import androidx.room.withTransaction
import com.riyadm.tellybari.core.data.Clock
import com.riyadm.tellybari.core.data.db.FavoriteGroupEntity
import com.riyadm.tellybari.core.data.db.FavoriteItemEntity
import com.riyadm.tellybari.core.data.db.HistoryEntity
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.data.toModel
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.FavoritesRepository
import com.riyadm.tellybari.core.model.HistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Favorites are stored by channel key, so they survive refreshes and channels leaving/returning. */
class DefaultFavoritesRepository(
    private val db: TellyBariDatabase,
    private val clock: Clock,
) : FavoritesRepository {
    private val dao get() = db.favoriteDao()

    override fun observeGroups(): Flow<List<FavoriteGroup>> = dao.observeGroups().map { rows ->
        rows.map { FavoriteGroup(it.id, it.name, it.position, it.channelCount) }
    }

    /** All channels of the group in the user's order (including hidden ones, so they can be managed). */
    override fun observeFavorites(groupId: Long): Flow<List<Channel>> = dao.observeChannels(groupId).map { rows ->
        val now = clock.nowMillis()
        rows.map { it.toModel(now) }
    }

    override suspend fun toggleFavorite(channelId: Long): Boolean = db.withTransaction {
        val key = db.channelDao().keyOf(channelId) ?: return@withTransaction false
        ensureDefaultGroup()
        if (dao.contains(FavoriteGroup.DEFAULT_ID, key)) {
            dao.deleteItem(FavoriteGroup.DEFAULT_ID, key)
            false
        } else {
            append(FavoriteGroup.DEFAULT_ID, key)
            true
        }
    }

    override suspend fun addToGroup(channelId: Long, groupId: Long) {
        db.withTransaction {
            val key = db.channelDao().keyOf(channelId) ?: return@withTransaction
            if (groupId == FavoriteGroup.DEFAULT_ID) ensureDefaultGroup()
            if (dao.group(groupId) == null) return@withTransaction
            if (!dao.contains(groupId, key)) append(groupId, key)
        }
    }

    override suspend fun removeFromGroup(channelId: Long, groupId: Long) {
        val key = db.channelDao().keyOf(channelId) ?: return
        dao.deleteItem(groupId, key)
    }

    override suspend fun reorder(groupId: Long, orderedChannelIds: List<Long>) {
        db.withTransaction {
            val keysById = HashMap<Long, String>()
            for (id in orderedChannelIds.distinct()) db.channelDao().keyOf(id)?.let { keysById[id] = it }
            val ordered = orderedChannelIds.distinct().mapNotNull { keysById[it] }
            val current = dao.items(groupId).map { it.channelKey }
            // Items not mentioned (e.g. not currently in the catalog) keep their relative order after the given ones.
            val rest = current.filter { it !in ordered }
            (ordered.filter { it in current } + rest).forEachIndexed { index, key -> dao.setPosition(groupId, key, index) }
        }
    }

    override suspend fun createGroup(name: String): FavoriteGroup = db.withTransaction {
        val clean = cleanName(name)
        val position = dao.maxGroupPosition() + 1
        val id = dao.insertGroup(FavoriteGroupEntity(name = clean, position = position))
        FavoriteGroup(id, clean, position, 0)
    }

    override suspend fun renameGroup(groupId: Long, name: String) {
        dao.renameGroup(groupId, cleanName(name))
    }

    override suspend fun deleteGroup(groupId: Long) {
        if (groupId == FavoriteGroup.DEFAULT_ID) return
        dao.deleteGroup(groupId)
    }

    override suspend fun groupsOf(channelId: Long): Set<Long> {
        val key = db.channelDao().keyOf(channelId) ?: return emptySet()
        return dao.groupsOf(key).toSet()
    }

    private suspend fun append(groupId: Long, key: String) {
        dao.insertItem(FavoriteItemEntity(groupId, key, dao.maxItemPosition(groupId) + 1, clock.nowMillis()))
    }

    private suspend fun ensureDefaultGroup() {
        if (dao.group(FavoriteGroup.DEFAULT_ID) == null) {
            dao.insertGroup(FavoriteGroupEntity(FavoriteGroup.DEFAULT_ID, com.riyadm.tellybari.core.data.db.DEFAULT_GROUP_NAME, 0))
        }
    }

    private fun cleanName(name: String): String {
        val clean = name.trim().replace(Regex("\\s+"), " ").take(MAX_GROUP_NAME)
        require(clean.isNotEmpty()) { "Group name must not be empty" }
        return clean
    }

    companion object {
        const val MAX_GROUP_NAME = 60
    }
}

/** Watch history: one row per channel key, newest first, bounded to [maxEntries]. */
class DefaultHistoryRepository(
    private val db: TellyBariDatabase,
    private val clock: Clock,
    private val maxEntries: Int = 200,
) : HistoryRepository {
    private val dao get() = db.historyDao()

    override fun observeRecent(limit: Int): Flow<List<Channel>> = dao.observeRecent(limit.coerceIn(1, maxEntries)).map { rows ->
        val now = clock.nowMillis()
        rows.map { it.toModel(now) }
    }

    override suspend fun recordWatched(channelId: Long) {
        val key = db.channelDao().keyOf(channelId) ?: return
        db.withTransaction {
            dao.upsert(HistoryEntity(key, clock.nowMillis()))
            dao.trim(maxEntries)
        }
    }

    override suspend fun lastWatched(): Channel? = dao.mostRecentExcept("")?.toModel(clock.nowMillis())

    override suspend fun previousWatched(currentChannelId: Long): Channel? {
        val key = db.channelDao().keyOf(currentChannelId) ?: ""
        return dao.mostRecentExcept(key)?.toModel(clock.nowMillis())
    }

    override suspend fun clear() {
        dao.clear()
    }
}
