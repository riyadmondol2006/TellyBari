package com.riyadm.tellybari.core.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelRepository
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.FavoritesRepository
import com.riyadm.tellybari.core.model.HistoryRepository
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.ui.AppGraph
import com.riyadm.tellybari.core.ui.browse.CategoryLists
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class HomeUiState(
    val continueWatching: Channel? = null,
    val favorites: List<Channel> = emptyList(),
    val recent: List<Channel> = emptyList(),
    /** Curated categories in display order, then the rest by size ([CategoryLists.order]); empty while they are off. */
    val categories: List<Facet> = emptyList(),
    /** Preferred country first, then by channel count. */
    val countries: List<Facet> = emptyList(),
    val languages: List<Facet> = emptyList(),
    val loaded: Boolean = false,
)

class HomeViewModel(
    channels: ChannelRepository,
    favorites: FavoritesRepository,
    history: HistoryRepository,
    settings: SettingsRepository,
) : ViewModel() {

    val state: StateFlow<HomeUiState> = combine(
        favorites.observeFavorites(FavoriteGroup.DEFAULT_ID),
        history.observeRecent(ROW_LIMIT + 1),
        settings.settings.map { it.showCategories }.distinctUntilChanged()
            .flatMapLatest { on -> if (on) channels.observeCategories() else flowOf(emptyList()) },
        channels.observeCountries(),
        combine(channels.observeLanguages(), settings.settings) { l, s -> l to s },
    ) { favs, recent, categories, countries, (languages, s) ->
        HomeUiState(
            continueWatching = recent.firstOrNull(),
            favorites = favs.take(ROW_LIMIT),
            recent = recent.drop(1).take(ROW_LIMIT),
            categories = orderCategories(categories),
            countries = preferFirst(countries, s.preferredCountry),
            languages = preferFirst(languages, s.preferredChannelLanguage),
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    companion object {
        const val ROW_LIMIT = 20

        fun orderCategories(all: List<Facet>): List<Facet> = CategoryLists.order(all)

        fun preferFirst(all: List<Facet>, preferred: String?): List<Facet> {
            if (preferred == null) return all
            val match = all.firstOrNull { it.id.equals(preferred, ignoreCase = true) } ?: return all
            return listOf(match) + (all - match)
        }

        fun factory(graph: AppGraph): ViewModelProvider.Factory = viewModelFactory {
            initializer { HomeViewModel(graph.channels, graph.favorites, graph.history, graph.settings) }
        }
    }
}

