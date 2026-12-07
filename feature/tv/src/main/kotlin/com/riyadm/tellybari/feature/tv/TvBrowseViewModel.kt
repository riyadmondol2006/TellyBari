package com.riyadm.tellybari.feature.tv

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.ChannelRepository
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.FavoritesRepository
import com.riyadm.tellybari.core.model.HistoryRepository
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.ui.AppGraph
import com.riyadm.tellybari.core.ui.appGraph
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Small TV-only helper for screens that list channels without changing the zapping lineup (the Browse screen
 * behind Home's category/country/language cards, favourite-group editing, channel pickers in Settings) and for
 * favourite-group membership in the channel info dialog. Only repository interfaces from :core:model are used.
 */
class TvBrowseViewModel(
    private val channels: ChannelRepository,
    private val favorites: FavoritesRepository,
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    /** Channels of [filter] in the user's sort order, excluding hidden/blocked ones (same as the lineup). */
    fun channelsFor(filter: ChannelFilter): Flow<List<Channel>> = when (filter) {
        is ChannelFilter.Favorites -> favorites.observeFavorites(filter.groupId).map { l -> l.filterNot { it.isBlocked } }
        ChannelFilter.Recent -> history.observeRecent(RECENT_LIMIT).map { l -> l.filterNot { it.isBlocked } }
        else -> settings.settings.map { it.sortMode }.distinctUntilChanged().flatMapLatest { channels.observeLineup(filter, it) }
    }

    fun favoritesIn(groupId: Long): Flow<List<Channel>> = favorites.observeFavorites(groupId)

    fun recent(): Flow<List<Channel>> = history.observeRecent(RECENT_LIMIT)

    fun channelByKey(key: String?): Flow<Channel?> = flow { emit(key?.let { channels.getChannelByKey(it) }) }

    fun groupsOf(channelId: Long): Flow<Set<Long>> = flow { emit(favorites.groupsOf(channelId)) }

    fun setInGroup(channelId: Long, groupId: Long, member: Boolean, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            if (member) favorites.addToGroup(channelId, groupId) else favorites.removeFromGroup(channelId, groupId)
            onDone()
        }
    }

    /** Moves [channelId] one step within [groupId] ([delta] -1 = up, +1 = down) and persists the new order. */
    fun move(groupId: Long, current: List<Channel>, channelId: Long, delta: Int) {
        val ids = current.map { it.id }.toMutableList()
        val from = ids.indexOf(channelId)
        val to = from + delta
        if (from < 0 || to !in ids.indices) return
        ids.add(to, ids.removeAt(from))
        viewModelScope.launch { favorites.reorder(groupId, ids) }
    }

    companion object {
        const val RECENT_LIMIT = 50

        fun factory(graph: AppGraph): ViewModelProvider.Factory = viewModelFactory {
            initializer { TvBrowseViewModel(graph.channels, graph.favorites, graph.history, graph.settings) }
        }

        val DEFAULT_GROUP = FavoriteGroup.DEFAULT_ID
    }
}

@Composable
fun tvBrowseViewModel(): TvBrowseViewModel {
    val graph = LocalContext.current.appGraph
    return viewModel(factory = TvBrowseViewModel.factory(graph))
}
