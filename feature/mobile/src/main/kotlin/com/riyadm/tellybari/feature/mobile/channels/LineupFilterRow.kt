package com.riyadm.tellybari.feature.mobile.channels

import android.content.res.Resources
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.riyadm.tellybari.core.designsystem.component.TellyFilterChip
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.home.HomeViewModel
import com.riyadm.tellybari.core.ui.text.Labels
import com.riyadm.tellybari.core.ui.text.categoryLabel
import com.riyadm.tellybari.core.ui.text.countryLabel
import com.riyadm.tellybari.core.ui.text.currentLocale
import com.riyadm.tellybari.core.ui.text.languageLabel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.common.Choice
import com.riyadm.tellybari.feature.mobile.common.ChoiceSheet
import com.riyadm.tellybari.feature.mobile.common.fadeScrollEnd
import com.riyadm.tellybari.feature.mobile.common.latinQuantityString
import java.text.Collator

enum class FacetKind { CATEGORY, COUNTRY, LANGUAGE, GROUP }

/** Facet lists shown by the filter row (all from the shared WatchViewModel). */
data class FilterFacets(
    val categories: List<Facet> = emptyList(),
    val countries: List<Facet> = emptyList(),
    val languages: List<Facet> = emptyList(),
    val groups: List<FavoriteGroup> = emptyList(),
)

fun channelCountText(resources: Resources, count: Int): String =
    resources.latinQuantityString(UiR.plurals.channel_count, count, count)

/**
 * All / Favorites / Recent / Categories / Countries / Languages. The last three (and Favorites when there are
 * several groups) open a picker with channel counts. The selected chip shows a check mark and the chosen name.
 * [fadeEnd] fades the chips out at the end edge while more can be scrolled to (rows that end next to other controls).
 */
@Composable
fun LineupFilterRow(
    filter: ChannelFilter,
    facets: FilterFacets,
    onFilter: (ChannelFilter) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = Telly.spacing.lg),
    showRecent: Boolean = true,
    fadeEnd: Boolean = false,
) {
    var picker by rememberSaveable { mutableStateOf<FacetKind?>(null) }
    val groupName = (filter as? ChannelFilter.Favorites)?.let { f -> facets.groups.firstOrNull { it.id == f.groupId }?.name }
    val scroll = rememberScrollState()
    Row(
        modifier = modifier
            .then(if (fadeEnd) Modifier.fadeScrollEnd(scroll, vertical = false) else Modifier)
            .horizontalScroll(scroll)
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
    ) {
        TellyFilterChip(
            label = stringResource(UiR.string.filter_all_channels),
            selected = filter == ChannelFilter.All,
            onClick = { onFilter(ChannelFilter.All) },
        )
        TellyFilterChip(
            label = if (filter is ChannelFilter.Favorites && groupName != null) groupName else stringResource(UiR.string.filter_favorites),
            selected = filter is ChannelFilter.Favorites,
            leadingIcon = TellyIcons.Star,
            onClick = {
                if (facets.groups.size > 1) picker = FacetKind.GROUP else onFilter(ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID))
            },
        )
        if (showRecent) {
            TellyFilterChip(
                label = stringResource(UiR.string.filter_recent),
                selected = filter == ChannelFilter.Recent,
                leadingIcon = TellyIcons.History,
                onClick = { onFilter(ChannelFilter.Recent) },
            )
        }
        TellyFilterChip(
            label = if (filter is ChannelFilter.Category) categoryLabel(filter.id) else stringResource(UiR.string.filter_categories),
            selected = filter is ChannelFilter.Category,
            leadingIcon = TellyIcons.Category,
            onClick = { picker = FacetKind.CATEGORY },
        )
        TellyFilterChip(
            label = if (filter is ChannelFilter.Country) countryLabel(filter.code) else stringResource(UiR.string.filter_countries),
            selected = filter is ChannelFilter.Country,
            leadingIcon = TellyIcons.Globe,
            onClick = { picker = FacetKind.COUNTRY },
        )
        TellyFilterChip(
            label = if (filter is ChannelFilter.Language) languageLabel(filter.code) else stringResource(UiR.string.filter_languages),
            selected = filter is ChannelFilter.Language,
            leadingIcon = TellyIcons.Language,
            onClick = { picker = FacetKind.LANGUAGE },
        )
    }
    picker?.let { kind ->
        FacetPickerSheet(
            kind = kind,
            facets = facets,
            current = filter,
            onSelect = { onFilter(it) },
            onDismiss = { picker = null },
        )
    }
}

/** Picker for one facet kind; returns the matching [ChannelFilter]. */
@Composable
fun FacetPickerSheet(
    kind: FacetKind,
    facets: FilterFacets,
    current: ChannelFilter?,
    onSelect: (ChannelFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    val resources = LocalResources.current
    val locale = currentLocale()
    when (kind) {
        FacetKind.CATEGORY -> {
            val ordered = remember(facets.categories) { HomeViewModel.orderCategories(facets.categories) }
            val choices = ordered.map { f ->
                Choice<ChannelFilter>(ChannelFilter.Category(f.id), categoryLabel(f.id), channelCountText(resources, f.count))
            }
            ChoiceSheet(
                title = stringResource(UiR.string.filter_categories),
                choices = choices,
                selected = current ?: ChannelFilter.All,
                onSelect = onSelect,
                onDismiss = onDismiss,
            )
        }
        FacetKind.COUNTRY -> {
            val choices = remember(facets.countries, locale) {
                val collator = Collator.getInstance(locale)
                facets.countries
                    .map { f ->
                        val name = Labels.countryName(f.id, locale)
                        val flag = Labels.flagEmoji(f.id)
                        Choice<ChannelFilter>(
                            ChannelFilter.Country(f.id),
                            if (flag.isEmpty()) name else "$flag  $name",
                            channelCountText(resources, f.count),
                        ) to name
                    }
                    .sortedWith { a, b -> collator.compare(a.second, b.second) }
                    .map { it.first }
            }
            ChoiceSheet(
                title = stringResource(UiR.string.filter_countries),
                choices = choices,
                selected = current ?: ChannelFilter.All,
                onSelect = onSelect,
                onDismiss = onDismiss,
                searchHint = stringResource(R.string.mobile_search_countries),
            )
        }
        FacetKind.LANGUAGE -> {
            val choices = remember(facets.languages, locale) {
                val collator = Collator.getInstance(locale)
                facets.languages
                    .map { f ->
                        Choice<ChannelFilter>(
                            ChannelFilter.Language(f.id),
                            Labels.languageName(f.id, locale),
                            channelCountText(resources, f.count),
                        )
                    }
                    .sortedWith { a, b -> collator.compare(a.label, b.label) }
            }
            ChoiceSheet(
                title = stringResource(UiR.string.filter_languages),
                choices = choices,
                selected = current ?: ChannelFilter.All,
                onSelect = onSelect,
                onDismiss = onDismiss,
                searchHint = stringResource(R.string.mobile_search_languages),
            )
        }
        FacetKind.GROUP -> {
            val choices = facets.groups.sortedBy { it.position }.map { g ->
                Choice<ChannelFilter>(ChannelFilter.Favorites(g.id), g.name, channelCountText(resources, g.channelCount))
            }
            ChoiceSheet(
                title = stringResource(UiR.string.filter_favorites),
                choices = choices,
                selected = current ?: ChannelFilter.All,
                onSelect = onSelect,
                onDismiss = onDismiss,
            )
        }
    }
}
