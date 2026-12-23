package com.riyadm.tellybari.core.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.AddSourceResult
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.BackupRepository
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelRepository
import com.riyadm.tellybari.core.model.EpgRepository
import com.riyadm.tellybari.core.model.EpgSource
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.FavoritesRepository
import com.riyadm.tellybari.core.model.PlaylistRepository
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshResult
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.ui.AppGraph
import com.riyadm.tellybari.core.ui.ParentalPin
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.browse.CategoryLists
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel as EventChannel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SettingsEvent {
    data class Message(val text: Int) : SettingsEvent

    /** Backup JSON ready; the UI writes it to the file the user picked. */
    data class BackupReady(val json: String) : SettingsEvent
}

/** What the "add account" form shows besides its fields. */
sealed interface AddAccountState {
    data object Editing : AddAccountState

    /** Signing in; may take ten seconds and more. */
    data object Checking : AddAccountState

    /** Nothing was saved; the form stays as it was typed. */
    data class Failed(val error: AddSourceError) : AddAccountState

    /** Saved; its channels are being downloaded in the background. */
    data object Added : AddAccountState
}

/**
 * Backs both the TV and the mobile settings screens. Every setting writes through to DataStore immediately;
 * there is no "Save" step.
 */
class SettingsViewModel(
    private val settingsRepo: SettingsRepository,
    private val channels: ChannelRepository,
    private val playlists: PlaylistRepository,
    private val epg: EpgRepository,
    private val favorites: FavoritesRepository,
    private val backup: BackupRepository,
    private val clearImages: suspend () -> Unit = {},
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepo.settings
    val playlistSources: StateFlow<List<PlaylistSource>> = playlists.observeSources().lazy(emptyList())
    val epgSources: StateFlow<List<EpgSource>> = epg.observeSources().lazy(emptyList())
    val playlistRefresh: StateFlow<RefreshState> = playlists.refreshState
    val epgRefresh: StateFlow<RefreshState> = epg.refreshState
    val hiddenChannels: StateFlow<List<Channel>> = channels.observeHiddenChannels().lazy(emptyList())
    val blockedChannels: StateFlow<List<Channel>> = channels.observeBlockedChannels().lazy(emptyList())
    val favoriteGroups: StateFlow<List<FavoriteGroup>> = favorites.observeGroups().lazy(emptyList())
    val countries: StateFlow<List<Facet>> = channels.observeCountries().lazy(emptyList())
    val languages: StateFlow<List<Facet>> = channels.observeLanguages().lazy(emptyList())
    /** Every category, for parental locks (shown whether or not category lists are on), in display order. */
    val categories: StateFlow<List<Facet>> = channels.observeCategories().map(CategoryLists::order).lazy(emptyList())

    private val _events = EventChannel<SettingsEvent>(EventChannel.BUFFERED)
    val events: Flow<SettingsEvent> = _events.receiveAsFlow()

    private val _addAccountState = MutableStateFlow<AddAccountState>(AddAccountState.Editing)
    val addAccountState: StateFlow<AddAccountState> = _addAccountState.asStateFlow()
    private var addAccountJob: Job? = null

    fun update(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            settingsRepo.update(transform)
            // Refresh schedules follow their interval settings.
            playlists.schedulePeriodicRefresh()
            epg.schedulePeriodicRefresh()
        }
    }

    fun restoreDefaults() {
        viewModelScope.launch {
            settingsRepo.resetToDefaults()
            _events.send(SettingsEvent.Message(R.string.settings_restore_defaults_done))
        }
    }

    fun refreshPlaylist() {
        viewModelScope.launch {
            val result = playlists.refresh(force = true)
            val msg = when (result) {
                is RefreshResult.Updated, RefreshResult.NotModified -> R.string.settings_refresh_up_to_date
                is RefreshResult.Failed -> R.string.settings_refresh_failed
            }
            _events.send(SettingsEvent.Message(msg))
        }
    }

    fun refreshEpg() {
        viewModelScope.launch { epg.refresh(force = true) }
    }

    /** Returns null when the URL is acceptable and the source was added, otherwise an error string id. */
    fun addPlaylist(name: String, url: String, onResult: (Int?) -> Unit) {
        if (!isHttpUrl(url)) return onResult(R.string.settings_invalid_url)
        viewModelScope.launch {
            // Without a name the repository uses the server's host: the full link may contain a login.
            val r = playlists.addSource(name.trim(), url.trim())
            onResult(if (r.isSuccess) null else R.string.settings_invalid_url)
            if (r.isSuccess) playlists.refresh()
        }
    }

    /** Signs in and saves the account; follow [addAccountState]. A second press while it is checking does nothing. */
    fun addAccount(account: SourceAccount) {
        if (_addAccountState.value == AddAccountState.Checking) return
        _addAccountState.value = AddAccountState.Checking
        addAccountJob = viewModelScope.launch {
            val result = playlists.addAccount(account)
            // Cancelled while the answer was on its way: the form has moved on, or a newer check is running.
            ensureActive()
            _addAccountState.value = when (result) {
                is AddSourceResult.Added -> AddAccountState.Added
                is AddSourceResult.Failed -> AddAccountState.Failed(result.error)
            }
        }
    }

    /** Stops waiting for a running check and forgets the last result (form opened, closed, cancelled or edited). */
    fun resetAddAccount() {
        addAccountJob?.cancel()
        addAccountJob = null
        _addAccountState.value = AddAccountState.Editing
    }

    fun removePlaylist(id: Long) {
        if (id == PlaylistSource.DEFAULT_ID) return
        viewModelScope.launch { playlists.removeSource(id) }
    }

    fun setPlaylistEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            playlists.setSourceEnabled(id, enabled)
            playlists.refresh()
        }
    }

    fun addEpgSource(url: String, onResult: (Int?) -> Unit) {
        if (!isHttpUrl(url)) return onResult(R.string.settings_invalid_url)
        viewModelScope.launch {
            val r = epg.addSource(url.trim())
            onResult(if (r.isSuccess) null else R.string.settings_invalid_url)
            if (r.isSuccess) epg.refresh()
        }
    }

    fun removeEpgSource(id: Long) {
        viewModelScope.launch { epg.removeSource(id) }
    }

    fun setEpgSourceEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            epg.setSourceEnabled(id, enabled)
            if (enabled) epg.refresh()
        }
    }

    fun setHidden(channelId: Long, hidden: Boolean) {
        viewModelScope.launch { channels.setHidden(channelId, hidden) }
    }

    fun setBlocked(channelId: Long, blocked: Boolean) {
        viewModelScope.launch { channels.setBlocked(channelId, blocked) }
    }

    fun setCustomNumber(channelId: Long, number: Int?, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = channels.setCustomNumber(channelId, number)
            if (!ok) _events.send(SettingsEvent.Message(R.string.settings_custom_number_taken))
            onResult(ok)
        }
    }

    fun createFavoriteGroup(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { favorites.createGroup(name.trim()) }
    }

    fun renameFavoriteGroup(id: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { favorites.renameGroup(id, name.trim()) }
    }

    fun deleteFavoriteGroup(id: Long) {
        if (id == FavoriteGroup.DEFAULT_ID) return
        viewModelScope.launch { favorites.deleteGroup(id) }
    }

    fun reorderFavorites(groupId: Long, orderedIds: List<Long>) {
        viewModelScope.launch { favorites.reorder(groupId, orderedIds) }
    }

    fun exportBackup() {
        viewModelScope.launch { _events.send(SettingsEvent.BackupReady(backup.exportJson())) }
    }

    fun importBackup(json: String) {
        viewModelScope.launch {
            val ok = backup.importJson(json).isSuccess
            _events.send(SettingsEvent.Message(if (ok) R.string.settings_restore_done else R.string.settings_restore_failed))
        }
    }

    fun clearImageCache() {
        viewModelScope.launch {
            clearImages()
            _events.send(SettingsEvent.Message(R.string.settings_cache_cleared))
        }
    }

    /** Sets a new PIN (4 digits). */
    fun setParentalPin(pin: String): Boolean {
        if (!ParentalPin.isValidPin(pin)) return false
        update { it.copy(parentalPinHash = ParentalPin.hash(pin)) }
        return true
    }

    fun verifyParentalPin(pin: String): Boolean = ParentalPin.verify(pin, settings.value.parentalPinHash)

    fun clearParentalPin() = update { it.copy(parentalPinHash = null, restrictedCategories = emptySet()) }

    private fun <T> Flow<T>.lazy(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    companion object {
        fun isHttpUrl(url: String): Boolean {
            val u = url.trim()
            if (u.length > 2048 || u.any { it.isWhitespace() }) return false
            val lower = u.lowercase()
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
            val host = u.substringAfter("://").substringBefore('/').substringBefore('?').substringAfterLast('@')
            return host.isNotEmpty()
        }

        fun factory(graph: AppGraph): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SettingsViewModel(
                    graph.settings, graph.channels, graph.playlists, graph.epg, graph.favorites, graph.backup,
                    clearImages = { graph.clearImageCache() },
                )
            }
        }
    }
}
