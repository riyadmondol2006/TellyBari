package com.riyadm.tellybari.feature.mobile.favorites

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.FavoritesRepository
import com.riyadm.tellybari.core.ui.appGraph
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Favorites tab state (mobile only): favorite groups, the channels of the selected group in the user's order,
 * reordering with an optimistic local order (no flicker while the database catches up), membership edits.
 * Uses the FavoritesRepository contract only.
 */
class MobileFavoritesViewModel(private val favorites: FavoritesRepository) : ViewModel() {

    val groups: StateFlow<List<FavoriteGroup>> = favorites.observeGroups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val selected = MutableStateFlow(FavoriteGroup.DEFAULT_ID)
    val selectedGroupId: StateFlow<Long> = selected.asStateFlow()

    private val pendingOrder = MutableStateFlow<List<Long>?>(null)

    val channels: StateFlow<List<Channel>> = selected
        .flatMapLatest { id -> favorites.observeFavorites(id) }
        .combine(pendingOrder) { list, order -> Reorder.applyOrder(list, order) { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectGroup(id: Long) {
        pendingOrder.value = null
        selected.value = id
    }

    /** Persists a new complete order of the selected group. */
    fun setOrder(orderedIds: List<Long>) {
        pendingOrder.value = orderedIds
        val group = selected.value
        viewModelScope.launch { favorites.reorder(group, orderedIds) }
    }

    fun move(from: Int, to: Int) {
        val ids = channels.value.map { it.id }
        val moved = Reorder.move(ids, from, to)
        if (moved != ids) setOrder(moved)
    }

    fun removeFromSelected(channelId: Long) {
        val group = selected.value
        pendingOrder.value = pendingOrder.value?.minus(channelId)
        viewModelScope.launch { favorites.removeFromGroup(channelId, group) }
    }

    fun createGroup(name: String, thenAddChannel: Long? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val group = favorites.createGroup(name.trim())
            if (thenAddChannel != null) favorites.addToGroup(thenAddChannel, group.id)
        }
    }

    fun renameGroup(id: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { favorites.renameGroup(id, name.trim()) }
    }

    fun deleteGroup(id: Long) {
        if (id == FavoriteGroup.DEFAULT_ID) return
        if (selected.value == id) selectGroup(FavoriteGroup.DEFAULT_ID)
        viewModelScope.launch { favorites.deleteGroup(id) }
    }

    suspend fun groupsOf(channelId: Long): Set<Long> = favorites.groupsOf(channelId)

    fun setMembership(channelId: Long, groupId: Long, member: Boolean) {
        viewModelScope.launch {
            if (member) favorites.addToGroup(channelId, groupId) else favorites.removeFromGroup(channelId, groupId)
        }
    }

    companion object {
        fun factory(favorites: FavoritesRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { MobileFavoritesViewModel(favorites) }
        }
    }
}

/** Activity-scoped, so the Favorites tab and the channel actions sheet share it. */
@Composable
fun mobileFavoritesViewModel(): MobileFavoritesViewModel {
    val graph = LocalContext.current.appGraph
    val owner = (LocalActivity.current as? ComponentActivity) ?: checkNotNull(LocalViewModelStoreOwner.current)
    return viewModel(viewModelStoreOwner = owner, factory = MobileFavoritesViewModel.factory(graph.favorites))
}
