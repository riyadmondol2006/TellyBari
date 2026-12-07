package com.riyadm.tellybari.feature.tv.sidebar

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.TellyListItem
import com.riyadm.tellybari.core.designsystem.component.scrollEdgeFade
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.text.Labels
import com.riyadm.tellybari.core.ui.text.categoryLabel
import com.riyadm.tellybari.core.ui.text.countryLabel
import com.riyadm.tellybari.core.ui.text.languageLabel
import com.riyadm.tellybari.core.ui.text.latinPluralResource
import com.riyadm.tellybari.feature.tv.components.tryRequestFocus
import kotlinx.coroutines.android.awaitFrame

/** One entry of the filter column. */
private data class FilterEntry(
    val key: String,
    val label: String,
    val icon: ImageVector?,
    val supporting: String? = null,
    val selected: Boolean? = null,
    val opensPage: Boolean = false,
    /**
     * A name that does not fit takes a second line ("Parliament & government", long country names, "Recently watched" at
     * Extra large text) instead of being cut short.
     */
    val wraps: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
internal fun FilterColumn(
    data: SidebarData,
    page: FacetPage,
    onPage: (FacetPage) -> Unit,
    focusRequester: FocusRequester,
    onSelect: (ChannelFilter) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    /** Coming back from Search opened here: focus "Search channels" (the first entry) instead of the current list. */
    focusSearchEntry: Boolean = false,
) {
    val root = FacetPage.ROOT
    val entries = when (page.takeUnless { it == FacetPage.CATEGORIES && !data.showCategories } ?: root) {
        FacetPage.CATEGORIES -> facetEntries(
            title = stringResource(R.string.filter_categories),
            facets = data.categories,
            label = { categoryLabel(it) },
            filterOf = { ChannelFilter.Category(it) },
            current = data.filter,
            onBack = { onPage(root) },
            onSelect = onSelect,
        )
        FacetPage.COUNTRIES -> facetEntries(
            title = stringResource(R.string.filter_countries),
            facets = data.countries,
            label = { if (it.isBlank()) stringResource(R.string.unknown_country) else (Labels.flagEmoji(it) + " " + countryLabel(it)).trim() },
            filterOf = { ChannelFilter.Country(it) },
            current = data.filter,
            onBack = { onPage(root) },
            onSelect = onSelect,
        )
        FacetPage.LANGUAGES -> facetEntries(
            title = stringResource(R.string.filter_languages),
            facets = data.languages,
            label = { if (it.isBlank()) stringResource(R.string.unknown_language) else languageLabel(it) },
            filterOf = { ChannelFilter.Language(it) },
            current = data.filter,
            onBack = { onPage(root) },
            onSelect = onSelect,
        )
        FacetPage.ROOT -> rootEntries(data, onSelect, onSearch, onPage)
    }
    val initialIndex = if (focusSearchEntry && page == FacetPage.ROOT) {
        entries.indexOfFirst { it.key == "search" }.coerceAtLeast(0)
    } else {
        entries.indexOfFirst { it.selected == true }.let { if (it < 0) 0 else it }
    }
    val listState = remember(page) { LazyListState(firstVisibleItemIndex = (initialIndex - 3).coerceAtLeast(0)) }

    LaunchedEffect(page) {
        awaitFrame()
        focusRequester.tryRequestFocus()
    }

    Column(modifier.padding(start = Telly.spacing.tvSafeHorizontal / 2 - Telly.spacing.sm, top = Telly.spacing.tvSafeVertical)) {
        Text(
            text = stringResource(com.riyadm.tellybari.feature.tv.R.string.tv_lists),
            style = Telly.type.title,
            color = Telly.colors.textSecondary,
            modifier = Modifier.padding(start = Telly.spacing.md + Telly.spacing.sm, bottom = Telly.spacing.sm),
        )
        LazyColumn(
            state = listState,
            // Room on both sides for the focused row's ring and scale (wider rows scale further; Simple Mode's ring is wider),
            // so the ring is never clipped on the right (TV review 5 G).
            contentPadding = PaddingValues(
                start = Telly.spacing.listFocusPadding,
                end = Telly.spacing.listFocusPadding,
                top = Telly.spacing.sm,
                bottom = Telly.spacing.sm + Telly.spacing.tvSafeVertical,
            ),
            modifier = Modifier.fillMaxSize().scrollEdgeFade(listState, Telly.colors.surface, Telly.spacing.listEdgeFade),
        ) {
            itemsIndexed(entries, key = { _, e -> e.key }) { index, e ->
                TellyListItem(
                    headline = e.label,
                    supporting = e.supporting,
                    selected = e.selected,
                    onClick = e.onClick,
                    headlineMaxLines = if (e.wraps) 2 else 1,
                    leading = e.icon?.let { icon -> { Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp)) } },
                    trailing = if (e.opensPage) {
                        { Icon(TellyIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(22.dp)) }
                    } else {
                        null
                    },
                    modifier = if (index == initialIndex) Modifier.focusRequester(focusRequester) else Modifier,
                )
            }
        }
    }
}

@Composable
private fun rootEntries(
    data: SidebarData,
    onSelect: (ChannelFilter) -> Unit,
    onSearch: () -> Unit,
    onPage: (FacetPage) -> Unit,
): List<FilterEntry> {
    val f = data.filter
    val groups = data.favoriteGroups.ifEmpty { listOf(FavoriteGroup(FavoriteGroup.DEFAULT_ID, "", 0)) }
    val favoritesLabel = stringResource(R.string.filter_favorites)
    val favoriteEntries = groups.sortedBy { it.position }.map { g ->
        val filter = ChannelFilter.Favorites(g.id)
        FilterEntry(
            key = "fav-${g.id}",
            label = if (g.id == FavoriteGroup.DEFAULT_ID) favoritesLabel else g.name,
            icon = TellyIcons.Star,
            supporting = if (data.favoriteGroups.isEmpty()) null else latinPluralResource(R.plurals.channel_count, g.channelCount, g.channelCount),
            selected = f == filter,
            onClick = { onSelect(filter) },
        )
    }
    val category = (f as? ChannelFilter.Category)?.let { categoryLabel(it.id) }
    val country = (f as? ChannelFilter.Country)?.let { countryLabel(it.code) }
    val language = (f as? ChannelFilter.Language)?.let { languageLabel(it.code) }
    return buildList {
        // Search first: from anywhere in the channel list it is Left, Up, OK.
        add(FilterEntry("search", stringResource(R.string.search_hint), TellyIcons.Search, onClick = onSearch))
        add(FilterEntry("all", stringResource(R.string.filter_all_channels), TellyIcons.ChannelList, selected = f == ChannelFilter.All) { onSelect(ChannelFilter.All) })
        addAll(favoriteEntries)
        add(FilterEntry("recent", stringResource(R.string.filter_recent), TellyIcons.History, selected = f == ChannelFilter.Recent) { onSelect(ChannelFilter.Recent) })
        // Only while "Channel categories" is on (D42).
        if (data.showCategories) {
            add(FilterEntry("categories", stringResource(R.string.filter_categories), TellyIcons.Category, supporting = category, selected = if (category != null) true else null, opensPage = true) { onPage(FacetPage.CATEGORIES) })
        }
        add(FilterEntry("countries", stringResource(R.string.filter_countries), TellyIcons.Globe, supporting = country, selected = if (country != null) true else null, opensPage = true) { onPage(FacetPage.COUNTRIES) })
        add(FilterEntry("languages", stringResource(R.string.filter_languages), TellyIcons.Language, supporting = language, selected = if (language != null) true else null, opensPage = true) { onPage(FacetPage.LANGUAGES) })
    }
}

@Composable
private fun facetEntries(
    title: String,
    facets: List<Facet>,
    label: @Composable (String) -> String,
    filterOf: (String) -> ChannelFilter,
    current: ChannelFilter,
    onBack: () -> Unit,
    onSelect: (ChannelFilter) -> Unit,
): List<FilterEntry> = buildList {
    add(FilterEntry("back", title, TellyIcons.ChevronLeft, supporting = stringResource(R.string.action_back), onClick = onBack))
    for (facet in facets) {
        val filter = filterOf(facet.id)
        add(
            FilterEntry(
                key = "facet-${facet.id}",
                label = label(facet.id),
                icon = null,
                supporting = latinPluralResource(R.plurals.channel_count, facet.count, facet.count),
                selected = current == filter,
                wraps = true,
                onClick = { onSelect(filter) },
            ),
        )
    }
}
