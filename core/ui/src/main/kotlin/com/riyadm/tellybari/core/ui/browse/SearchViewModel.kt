package com.riyadm.tellybari.core.ui.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelRepository
import com.riyadm.tellybari.core.ui.AppGraph
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

data class SearchUiState(
    val query: String = "",
    val results: List<Channel> = emptyList(),
    /** True while a non-empty query is waiting for its first results. */
    val searching: Boolean = false,
)

/** Fast local channel search (the data layer folds accents/case; Bengali works as typed). */
class SearchViewModel(private val channels: ChannelRepository) : ViewModel() {

    private val query = MutableStateFlow("")

    val queryText: StateFlow<String> = query.asStateFlow()

    val state: StateFlow<SearchUiState> = query
        .debounce { if (it.isBlank()) 0L else DEBOUNCE_MS }
        .map { it.trim() }
        .distinctUntilChanged()
        .flatMapLatest { q ->
            if (q.isEmpty()) {
                flowOf(SearchUiState())
            } else {
                channels.search(q, limit = MAX_RESULTS)
                    .map { SearchUiState(query = q, results = it, searching = false) }
                    .onStart { emit(SearchUiState(query = q, searching = true)) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    fun setQuery(text: String) {
        query.value = text.take(MAX_QUERY_LENGTH)
    }

    fun clear() {
        query.value = ""
    }

    companion object {
        const val DEBOUNCE_MS = 120L
        const val MAX_RESULTS = 200
        const val MAX_QUERY_LENGTH = 80

        fun factory(graph: AppGraph): ViewModelProvider.Factory = viewModelFactory {
            initializer { SearchViewModel(graph.channels) }
        }
    }
}
