package com.riyadm.tellybari.feature.mobile.channels

import android.content.res.Resources
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellyMobileSurface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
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
import com.riyadm.tellybari.feature.mobile.common.RowPeek
import com.riyadm.tellybari.feature.mobile.common.fadeHorizontalEdges
import com.riyadm.tellybari.feature.mobile.common.latinQuantityString
import java.text.Collator

enum class FacetKind { CATEGORY, COUNTRY, LANGUAGE, GROUP }

/** Facet lists shown by the filter row (all from the shared WatchViewModel). */
data class FilterFacets(
    val categories: List<Facet> = emptyList(),
    val countries: List<Facet> = emptyList(),
    val languages: List<Facet> = emptyList(),
    val groups: List<FavoriteGroup> = emptyList(),
    /**
     * Offer the Categories chip. The shared ViewModels give no categories while Settings › Channels › "Channel
     * categories" is off (D42), so by default it follows [categories].
     */
    val showCategories: Boolean = categories.isNotEmpty(),
)

fun channelCountText(resources: Resources, count: Int): String =
    resources.latinQuantityString(UiR.plurals.channel_count, count, count)

/**
 * All channels / Favorites / Recent / Categories / Countries / Languages. The last three (and Favorites when there are
 * several groups) open a picker with channel counts. The selected chip shows a check mark and the chosen name.
 * The chips fade out at an edge while more can be scrolled to that side ([fadeHorizontalEdges]), and the row is cut
 * through a chip, not after a whole one or at a sliver: "All channels" becomes "All" when that cuts more clearly.
 */
@Composable
fun LineupFilterRow(
    filter: ChannelFilter,
    facets: FilterFacets,
    onFilter: (ChannelFilter) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = Telly.spacing.lg),
    showRecent: Boolean = true,
) {
    var picker by rememberSaveable { mutableStateOf<FacetKind?>(null) }
    val groupName = (filter as? ChannelFilter.Favorites)?.let { f -> facets.groups.firstOrNull { it.id == f.groupId }?.name }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val gap = Telly.spacing.sm
    val startPad = contentPadding.calculateStartPadding(LocalLayoutDirection.current)
    // "All channels", or "All" when that cuts the row more clearly: with large text the long label left only a sliver
    // of the next chip on screen, which reads as the end of the row (review 4).
    val longLabel = stringResource(UiR.string.filter_all_channels)
    val shortLabel = stringResource(R.string.mobile_filter_all)
    val measurer = rememberTextMeasurer()
    val chipText = Telly.type.body
    val shorterBy = remember(longLabel, shortLabel, chipText, density) {
        val px = measurer.measure(longLabel, chipText).size.width - measurer.measure(shortLabel, chipText).size.width
        with(density) { px.toDp().value }
    }
    val showCategories = facets.showCategories
    val chipCount = 4 + (if (showRecent) 1 else 0) + (if (showCategories) 1 else 0)
    var viewport by remember { mutableFloatStateOf(0f) }
    // Width of the first chip with the long label, measured only while it shows it (so the choice cannot flip back
    // and forth); measured again when the selection changes its check mark.
    var firstLong by remember(filter == ChannelFilter.All) { mutableFloatStateOf(0f) }
    val otherWidths = remember(chipCount) { mutableStateMapOf<Int, Float>() }
    val short by remember(chipCount, shorterBy, startPad, gap) {
        derivedStateOf {
            val others = (1 until chipCount).map { otherWidths[it] ?: return@derivedStateOf false }
            viewport > 0f && firstLong > 0f &&
                RowPeek.preferShortFirst(viewport, startPad.value, gap.value, listOf(firstLong) + others, shorterBy)
        }
    }
    // Chip widths in row order (index 0 is "All").
    fun Modifier.measured(index: Int): Modifier = onSizeChanged {
        otherWidths[index] = with(density) { it.width.toDp().value }
    }
    Row(
        modifier = modifier
            // The width available to the row (not its own width, which depends on the label chosen here).
            .layout { measurable, constraints ->
                if (constraints.hasBoundedWidth) viewport = with(density) { constraints.maxWidth.toDp().value }
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .fadeHorizontalEdges(scroll)
            .horizontalScroll(scroll)
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        val showsShort = short
        val r = if (showRecent) 1 else 0
        val k = if (showCategories) 1 else 0
        TellyFilterChip(
            label = if (showsShort) shortLabel else longLabel,
            selected = filter == ChannelFilter.All,
            onClick = { onFilter(ChannelFilter.All) },
            modifier = Modifier.onSizeChanged { if (!showsShort) firstLong = with(density) { it.width.toDp().value } },
        )
        TellyFilterChip(
            label = if (filter is ChannelFilter.Favorites && groupName != null) groupName else stringResource(UiR.string.filter_favorites),
            selected = filter is ChannelFilter.Favorites,
            modifier = Modifier.measured(1),
            leadingIcon = TellyIcons.Star,
            onClick = {
                if (facets.groups.size > 1) picker = FacetKind.GROUP else onFilter(ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID))
            },
        )
        if (showRecent) {
            TellyFilterChip(
                label = stringResource(UiR.string.filter_recent),
                selected = filter == ChannelFilter.Recent,
                modifier = Modifier.measured(2),
                leadingIcon = TellyIcons.History,
                onClick = { onFilter(ChannelFilter.Recent) },
            )
        }
        if (showCategories) {
            TellyFilterChip(
                label = if (filter is ChannelFilter.Category) categoryLabel(filter.id) else stringResource(UiR.string.filter_categories),
                selected = filter is ChannelFilter.Category,
                modifier = Modifier.measured(2 + r),
                leadingIcon = TellyIcons.Category,
                onClick = { picker = FacetKind.CATEGORY },
            )
        }
        TellyFilterChip(
            label = if (filter is ChannelFilter.Country) countryLabel(filter.code) else stringResource(UiR.string.filter_countries),
            selected = filter is ChannelFilter.Country,
            modifier = Modifier.measured(2 + r + k),
            leadingIcon = TellyIcons.Globe,
            onClick = { picker = FacetKind.COUNTRY },
        )
        TellyFilterChip(
            label = if (filter is ChannelFilter.Language) languageLabel(filter.code) else stringResource(UiR.string.filter_languages),
            selected = filter is ChannelFilter.Language,
            modifier = Modifier.measured(3 + r + k),
            leadingIcon = TellyIcons.Language,
            onClick = { picker = FacetKind.LANGUAGE },
        )
    }
    picker?.takeUnless { it == FacetKind.CATEGORY && !showCategories }?.let { kind ->
        FacetPickerSheet(
            kind = kind,
            facets = facets,
            current = filter,
            onSelect = { onFilter(it) },
            onDismiss = { picker = null },
        )
    }
}

/**
 * The lineup's list choice: in Simple Mode [SimpleLineupChoice], otherwise the scrolling chips of [LineupFilterRow]
 * (Live TV, the fullscreen channel panel, the guide; the Channels tab always has every chip).
 */
@Composable
fun LineupChoice(
    filter: ChannelFilter,
    facets: FilterFacets,
    onFilter: (ChannelFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (Telly.simpleMode) {
        SimpleLineupChoice(filter, facets, onFilter, modifier)
    } else {
        LineupFilterRow(filter, facets, onFilter, modifier)
    }
}

/**
 * Simple Mode's list choice (review 5: a sideways-scrolling chip row hides choices from older viewers): two large
 * buttons side by side that never scroll — ★ Favorites (first: Simple Mode's own list) and All channels. A list chosen
 * elsewhere (Recently watched, a country, a language or a category from the Channels tab) is shown as a third, selected
 * button (it opens that list's picker), so the viewer sees which list Previous / Next go through; one tap on the others
 * goes back. Favorites opens the group picker when there are several groups, as the chip does. Labels wrap with large
 * text.
 */
@Composable
fun SimpleLineupChoice(
    filter: ChannelFilter,
    facets: FilterFacets,
    onFilter: (ChannelFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    var picker by rememberSaveable { mutableStateOf<FacetKind?>(null) }
    val groupName = (filter as? ChannelFilter.Favorites)?.let { f -> facets.groups.firstOrNull { it.id == f.groupId }?.name }
    // The list chosen elsewhere: its label, icon and the picker that changes it (Recently watched has none).
    val other: Triple<String, ImageVector, FacetKind?>? = when (filter) {
        ChannelFilter.Recent -> Triple(stringResource(UiR.string.filter_recent), TellyIcons.History, null)
        is ChannelFilter.Category -> Triple(categoryLabel(filter.id), TellyIcons.Category, FacetKind.CATEGORY)
        is ChannelFilter.Country -> Triple(countryLabel(filter.code), TellyIcons.Globe, FacetKind.COUNTRY)
        is ChannelFilter.Language -> Triple(languageLabel(filter.code), TellyIcons.Language, FacetKind.LANGUAGE)
        else -> null
    }
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max)
            .padding(horizontal = Telly.spacing.lg)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
    ) {
        val button = Modifier
            .weight(1f)
            .fillMaxHeight()
        SimpleChoiceButton(
            label = if (filter is ChannelFilter.Favorites && groupName != null) groupName else stringResource(UiR.string.filter_favorites),
            icon = TellyIcons.Star,
            selected = filter is ChannelFilter.Favorites,
            onClick = {
                if (facets.groups.size > 1) picker = FacetKind.GROUP else onFilter(ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID))
            },
            modifier = button,
        )
        SimpleChoiceButton(
            label = stringResource(UiR.string.filter_all_channels),
            icon = TellyIcons.ChannelList,
            selected = filter == ChannelFilter.All,
            onClick = { onFilter(ChannelFilter.All) },
            modifier = button,
        )
        if (other != null) {
            val (label, icon, kind) = other
            SimpleChoiceButton(
                label = label,
                icon = icon,
                selected = true,
                onClick = { if (kind != null) picker = kind else onFilter(filter) },
                modifier = button,
            )
        }
    }
    picker?.takeUnless { it == FacetKind.CATEGORY && !facets.showCategories }?.let { kind ->
        FacetPickerSheet(kind = kind, facets = facets, current = filter, onSelect = { onFilter(it) }, onDismiss = { picker = null })
    }
}

/** One of [SimpleLineupChoice]'s buttons: icon (a check mark when selected) and a label that wraps, at least 56 dp tall. */
@Composable
private fun SimpleChoiceButton(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    TellyMobileSurface(
        onClick = onClick,
        selected = selected,
        variant = TellyFocusVariant.Card,
        role = Role.RadioButton,
        modifier = modifier,
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .heightIn(min = SIMPLE_CHOICE_MIN_HEIGHT)
                .padding(horizontal = Telly.spacing.md, vertical = Telly.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm, Alignment.CenterHorizontally),
        ) {
            Icon(if (selected) TellyIcons.Check else icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Text(
                text = label,
                style = Telly.type.bodyStrong,
                color = LocalContentColor.current,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private val SIMPLE_CHOICE_MIN_HEIGHT = 56.dp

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
