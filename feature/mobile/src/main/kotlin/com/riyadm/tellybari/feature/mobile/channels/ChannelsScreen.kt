package com.riyadm.tellybari.feature.mobile.channels

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.SectionHeader
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.searchViewModel
import com.riyadm.tellybari.core.ui.text.filterLabel
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.app.MobileNav
import com.riyadm.tellybari.feature.mobile.common.SearchField
import com.riyadm.tellybari.feature.mobile.common.imeOverlapPadding
import com.riyadm.tellybari.feature.mobile.common.latinQuantityString
import com.riyadm.tellybari.feature.mobile.common.windowHeightDp
import com.riyadm.tellybari.feature.mobile.layout.EdgesDp

/** Windows lower than this (a phone held sideways) use the compact one-row header. */
const val COMPACT_HEIGHT_DP = 480

/**
 * Channels tab: search as you type, the lineup filter chips (shared with Live TV: picking a filter here is also
 * what next/previous goes through) and the full channel list. Tap = watch, long-press = channel actions.
 */
@Composable
fun ChannelsScreen(vm: WatchViewModel, padding: EdgesDp, nav: MobileNav, belowContent: Dp) {
    val search = searchViewModel()
    val query by search.queryText.collectAsStateWithLifecycle()
    val results by search.state.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val lineup by vm.lineup.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val countries by vm.countries.collectAsStateWithLifecycle()
    val languages by vm.languages.collectAsStateWithLifecycle()
    val groups by vm.favoriteGroups.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val nowPlaying by rememberNowPlaying(vm, listState, settings.epgEnabled)
    val focus = LocalFocusManager.current
    val resources = LocalResources.current
    val searching = query.isNotBlank()
    val filter = state.lineupFilter
    val currentId = state.channel?.id
    val groupName = (filter as? ChannelFilter.Favorites)?.let { f -> groups.firstOrNull { it.id == f.groupId }?.name }

    // A new filter or search starts at the top of the list (but returning to the tab keeps the position).
    var listKey by rememberSaveable { mutableStateOf("$filter|$searching") }
    LaunchedEffect(filter, searching) {
        val key = "$filter|$searching"
        if (key != listKey) {
            listKey = key
            listState.scrollToItem(0)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .imeOverlapPadding(belowContent)
            .padding(start = padding.left.dp, top = padding.top.dp, end = padding.right.dp),
    ) {
        // Phone held sideways: search and filters share one row so more channels fit.
        val compact = windowHeightDp() < COMPACT_HEIGHT_DP
        val search: @Composable (Modifier) -> Unit = { m ->
            SearchField(
                value = query,
                onValueChange = search::setQuery,
                hint = stringResource(UiR.string.search_hint),
                onSearch = { focus.clearFocus() },
                modifier = m,
            )
        }
        val filters: @Composable (Modifier) -> Unit = { m ->
            LineupFilterRow(
                filter = filter,
                facets = FilterFacets(categories, countries, languages, groups),
                onFilter = vm::setLineupFilter,
                modifier = m,
            )
        }
        if (compact) {
            Row(
                Modifier.padding(start = Telly.spacing.lg, top = Telly.spacing.sm, bottom = Telly.spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                search(Modifier.width(280.dp))
                if (!searching) filters(Modifier.weight(1f))
            }
        } else {
            search(
                Modifier
                    .fillMaxWidth()
                    .padding(start = Telly.spacing.lg, end = Telly.spacing.lg, top = Telly.spacing.md),
            )
            if (!searching) filters(Modifier.padding(vertical = Telly.spacing.sm))
        }
        ChannelRowsFitting(trailing = FavoriteToggleWidth, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Telly.spacing.xs,
                    end = Telly.spacing.xs,
                    bottom = padding.bottom.dp + Telly.spacing.lg,
                ),
            ) {
                if (searching) {
                    when {
                        results.searching -> item(key = "searching") {
                            TellyLoadingIndicator(modifier = Modifier.padding(Telly.spacing.xl))
                        }
                        results.results.isEmpty() -> item(key = "none") {
                            Text(
                                text = stringResource(UiR.string.search_no_results, query.trim()),
                                style = Telly.type.body,
                                color = Telly.colors.textSecondary,
                                modifier = Modifier
                                    .padding(Telly.spacing.xl)
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        else -> item(key = "count") {
                            Text(
                                text = resources.latinQuantityString(UiR.plurals.channel_count, results.results.size, results.results.size),
                                style = Telly.type.caption,
                                color = Telly.colors.textSecondary,
                                modifier = Modifier
                                    .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.sm)
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                    }
                    items(results.results, key = { it.id }, contentType = { "channel" }) { channel ->
                        ChannelRow(
                            channel = channel,
                            nowProgram = nowPlaying[channel.id],
                            playing = channel.id == currentId,
                            onClick = {
                                focus.clearFocus()
                                nav.watch(channel, null)
                            },
                            onLongClick = { nav.openChannelActions(channel) },
                            onToggleFavorite = { vm.toggleFavorite(channel) },
                        )
                    }
                } else {
                    item(key = "header", contentType = "header") {
                        SectionHeader(
                            title = filterLabel(filter, groupName),
                            supporting = lineup.size.takeIf { it > 0 }?.let { n ->
                                resources.latinQuantityString(UiR.plurals.channel_count, n, n)
                            },
                            modifier = Modifier.padding(horizontal = Telly.spacing.md),
                        )
                    }
                    if (lineup.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                text = stringResource(
                                    when (filter) {
                                        is ChannelFilter.Favorites -> UiR.string.favorites_empty
                                        ChannelFilter.Recent -> UiR.string.recent_empty
                                        else -> UiR.string.list_empty
                                    },
                                ),
                                style = Telly.type.body,
                                color = Telly.colors.textSecondary,
                                modifier = Modifier.padding(Telly.spacing.xl),
                            )
                        }
                    }
                    items(lineup, key = { it.id }, contentType = { "channel" }) { channel ->
                        ChannelRow(
                            channel = channel,
                            nowProgram = nowPlaying[channel.id],
                            playing = channel.id == currentId,
                            onClick = { nav.watch(channel, filter) },
                            onLongClick = { nav.openChannelActions(channel) },
                            onToggleFavorite = { vm.toggleFavorite(channel) },
                        )
                    }
                }
            }
        }
    }
}
