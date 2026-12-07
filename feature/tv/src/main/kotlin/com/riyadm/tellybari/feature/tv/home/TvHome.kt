package com.riyadm.tellybari.feature.tv.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelLogoPlate
import com.riyadm.tellybari.core.designsystem.component.FavoriteMark
import com.riyadm.tellybari.core.designsystem.component.SectionHeader
import com.riyadm.tellybari.core.designsystem.component.TellyCard
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.component.scrollEdgeFade
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.home.HomeUiState
import com.riyadm.tellybari.core.ui.homeViewModel
import com.riyadm.tellybari.core.ui.text.Labels
import com.riyadm.tellybari.core.ui.text.categoryLabel
import com.riyadm.tellybari.core.ui.text.countryLabel
import com.riyadm.tellybari.core.ui.text.languageLabel
import com.riyadm.tellybari.core.ui.text.latinPluralResource
import com.riyadm.tellybari.core.ui.text.latinStringResource
import com.riyadm.tellybari.feature.tv.components.FocusMemory
import com.riyadm.tellybari.feature.tv.components.TvScreen
import com.riyadm.tellybari.feature.tv.components.rememberFocusMemory
import com.riyadm.tellybari.feature.tv.R as TvR

/** Home (optional; never required to watch): rows of channels and ways to browse, plus Guide / Search / Settings. */
@Composable
fun TvHome(
    onTune: (Channel) -> Unit,
    onBrowse: (ChannelFilter) -> Unit,
    onLiveTv: () -> Unit,
    onGuide: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val vm = homeViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    TvScreen(title = stringResource(R.string.home_title), onBack = onBack) {
        TvHomeContent(state, onTune, onBrowse, onLiveTv, onGuide, onSearch, onSettings)
    }
}

@Composable
fun TvHomeContent(
    state: HomeUiState,
    onTune: (Channel) -> Unit,
    onBrowse: (ChannelFilter) -> Unit,
    onLiveTv: () -> Unit,
    onGuide: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) {
    val memory = rememberFocusMemory()
    if (!state.loaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TellyLoadingIndicator() }
        return
    }
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().scrollEdgeFade(listState, Telly.colors.background, Telly.spacing.listEdgeFade),
        contentPadding = PaddingValues(bottom = Telly.spacing.tvSafeVertical + 32.dp),
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
    ) {
        item(key = "top") {
            HomeRow(title = state.continueWatching?.let { stringResource(R.string.home_continue_watching) }) {
                state.continueWatching?.let { ch ->
                    item(key = "continue") {
                        ChannelCard(ch, onClick = { onTune(ch) }, memory = memory, key = "continue", isDefault = true, wide = true)
                    }
                }
                item(key = "live") {
                    ActionCard(TellyIcons.LiveTv, stringResource(R.string.nav_live_tv), onLiveTv, memory, "live", isDefault = state.continueWatching == null)
                }
                item(key = "guide") { ActionCard(TellyIcons.Guide, stringResource(R.string.home_guide), onGuide, memory, "guide") }
                item(key = "search") { ActionCard(TellyIcons.Search, stringResource(R.string.action_search), onSearch, memory, "search") }
                item(key = "settings") { ActionCard(TellyIcons.Settings, stringResource(R.string.home_settings), onSettings, memory, "settings") }
            }
        }
        item(key = "favorites") {
            if (state.favorites.isEmpty()) {
                Column(Modifier.padding(vertical = Telly.spacing.sm)) {
                    SectionHeader(stringResource(R.string.home_favorites))
                    Text(text = stringResource(TvR.string.tv_favorites_empty), style = Telly.type.body, color = Telly.colors.textSecondary)
                }
            } else {
                HomeRow(stringResource(R.string.home_favorites)) {
                    items(state.favorites, key = { "f${it.id}" }) { ch ->
                        ChannelCard(ch, onClick = { onTune(ch) }, memory = memory, key = "f${ch.id}")
                    }
                }
            }
        }
        if (state.recent.isNotEmpty()) {
            item(key = "recent") {
                HomeRow(stringResource(R.string.home_recent)) {
                    items(state.recent, key = { "r${it.id}" }) { ch ->
                        ChannelCard(ch, onClick = { onTune(ch) }, memory = memory, key = "r${ch.id}")
                    }
                }
            }
        }
        facetRow("categories", R.string.home_by_category, state.categories, memory, { categoryLabel(it) }, { ChannelFilter.Category(it) }, onBrowse)
        facetRow(
            "countries",
            R.string.home_by_country,
            state.countries,
            memory,
            { if (it.isBlank()) stringResource(R.string.unknown_country) else (Labels.flagEmoji(it) + " " + countryLabel(it)).trim() },
            { ChannelFilter.Country(it) },
            onBrowse,
        )
        facetRow(
            "languages",
            R.string.home_by_language,
            state.languages,
            memory,
            { if (it.isBlank()) stringResource(R.string.unknown_language) else languageLabel(it) },
            { ChannelFilter.Language(it) },
            onBrowse,
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.facetRow(
    key: String,
    title: Int,
    facets: List<Facet>,
    memory: FocusMemory,
    label: @Composable (String) -> String,
    filterOf: (String) -> ChannelFilter,
    onBrowse: (ChannelFilter) -> Unit,
) {
    if (facets.isEmpty()) return
    item(key = key) {
        HomeRow(stringResource(title)) {
            items(facets, key = { "$key-${it.id}" }) { f ->
                FacetCard(label(f.id), f.count, onClick = { onBrowse(filterOf(f.id)) }, memory = memory, key = "$key-${f.id}")
            }
        }
    }
}

@Composable
private fun HomeRow(title: String?, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) SectionHeader(title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = Telly.spacing.listFocusPadding, vertical = Telly.spacing.listFocusPadding),
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
            content = content,
        )
    }
}

@Composable
fun ChannelCard(
    channel: Channel,
    onClick: () -> Unit,
    memory: FocusMemory?,
    key: String,
    modifier: Modifier = Modifier,
    isDefault: Boolean = false,
    wide: Boolean = false,
    nowTitle: String? = null,
) {
    val m = memory?.run { Modifier.trackFocus(key, isDefault) } ?: Modifier
    // The card grows with the text size, so Large / Extra large show as much of a name as Normal (TV review 4, M3).
    val scale = Telly.textScale
    TellyCard(onClick = onClick, modifier = modifier.then(m)) {
        Column(
            Modifier.size(width = (if (wide) 280.dp else 196.dp) * scale, height = 168.dp * scale).padding(Telly.spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
        ) {
            Box {
                ChannelLogo(url = channel.logoUrl, name = channel.name, size = 72.dp, plate = ChannelLogoPlate.Light)
                if (channel.isFavorite) FavoriteMark(Modifier.align(Alignment.TopEnd).padding(2.dp), size = 18.dp)
            }
            Text(
                text = channel.name,
                style = Telly.type.bodyStrong,
                color = LocalContentColor.current,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Text(
                text = nowTitle ?: latinStringResource(R.string.channel_number, channel.number),
                style = Telly.type.caption,
                color = secondaryContentColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ActionCard(icon: ImageVector, label: String, onClick: () -> Unit, memory: FocusMemory, key: String, isDefault: Boolean = false) {
    TellyCard(onClick = onClick, modifier = with(memory) { Modifier.trackFocus(key, isDefault) }) {
        Column(
            Modifier.size(width = 168.dp, height = 168.dp).padding(Telly.spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.md, Alignment.CenterVertically),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp))
            Text(text = label, style = Telly.type.bodyStrong, color = LocalContentColor.current, maxLines = 2, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun FacetCard(label: String, count: Int, onClick: () -> Unit, memory: FocusMemory, key: String) {
    TellyCard(onClick = onClick, modifier = with(memory) { Modifier.trackFocus(key) }) {
        Column(
            Modifier.size(width = 196.dp, height = 96.dp).padding(Telly.spacing.md),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(text = label, style = Telly.type.rowTitle, color = LocalContentColor.current, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = latinPluralResource(R.plurals.channel_count, count, count),
                style = Telly.type.caption,
                color = secondaryContentColor(),
            )
        }
    }
}
