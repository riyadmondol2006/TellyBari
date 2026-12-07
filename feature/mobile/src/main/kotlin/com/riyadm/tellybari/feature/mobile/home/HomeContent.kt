package com.riyadm.tellybari.feature.mobile.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLockup
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelLogoPlate
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.SectionHeader
import com.riyadm.tellybari.core.designsystem.component.TellyCard
import com.riyadm.tellybari.core.designsystem.component.TellyFilterChip
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.homeViewModel
import com.riyadm.tellybari.core.ui.text.Labels
import com.riyadm.tellybari.core.ui.text.categoryLabel
import com.riyadm.tellybari.core.ui.text.currentLocale
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.app.MobileNav
import com.riyadm.tellybari.feature.mobile.channels.FacetKind
import com.riyadm.tellybari.feature.mobile.channels.FacetPickerSheet
import com.riyadm.tellybari.feature.mobile.channels.FilterFacets
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.common.RowPeek
import com.riyadm.tellybari.feature.mobile.common.fadeHorizontalEdges
import com.riyadm.tellybari.feature.mobile.common.isLargeText
import com.riyadm.tellybari.feature.mobile.common.textScale
import com.riyadm.tellybari.feature.mobile.layout.MobileTab

private const val CHIP_PREVIEW = 12

/** Natural width (dp) of a channel tile in the Home rows at the default text size. */
private const val CHANNEL_TILE_DP = 120f

/**
 * Home sections (HomeViewModel): continue watching, favorites, recently watched, and browse by category /
 * country / language. Shown on Live TV when nothing is tuned (start-up "Show the home screen") and in More › Home.
 */
@Composable
fun HomeContent(vm: WatchViewModel, nav: MobileNav, contentPadding: PaddingValues, showWelcome: Boolean) {
    val homeVm = homeViewModel()
    val home by homeVm.state.collectAsStateWithLifecycle()
    val groups by vm.favoriteGroups.collectAsStateWithLifecycle()
    val c = Telly.colors
    val locale = currentLocale()
    var picker by rememberSaveable { mutableStateOf<FacetKind?>(null) }
    val browse: (ChannelFilter) -> Unit = { f ->
        vm.setLineupFilter(f)
        nav.selectTab(MobileTab.CHANNELS)
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        if (showWelcome) {
            item(key = "welcome") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Telly.spacing.xl, vertical = Telly.spacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TellyBariLockup(height = 40.dp)
                    Text(
                        text = stringResource(R.string.mobile_choose_channel),
                        style = Telly.type.title,
                        color = c.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = Telly.spacing.lg),
                    )
                }
            }
        }
        home.continueWatching?.let { ch ->
            item(key = "continue") {
                Section(stringResource(UiR.string.home_continue_watching)) {
                    ContinueCard(ch) { nav.watch(ch, null) }
                }
            }
        }
        if (home.favorites.isNotEmpty()) {
            item(key = "favorites") {
                Section(stringResource(UiR.string.home_favorites)) {
                    ChannelRail(home.favorites) { nav.watch(it, ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID)) }
                }
            }
        }
        if (home.recent.isNotEmpty()) {
            item(key = "recent") {
                Section(stringResource(UiR.string.home_recent)) {
                    ChannelRail(home.recent) { nav.watch(it, ChannelFilter.Recent) }
                }
            }
        }
        if (home.categories.isNotEmpty()) {
            item(key = "categories") {
                Section(stringResource(UiR.string.home_by_category)) {
                    FacetChips(
                        facets = home.categories,
                        label = { categoryLabel(it.id) },
                        onPick = { browse(ChannelFilter.Category(it.id)) },
                        onMore = { picker = FacetKind.CATEGORY },
                    )
                }
            }
        }
        if (home.countries.isNotEmpty()) {
            item(key = "countries") {
                Section(stringResource(UiR.string.home_by_country)) {
                    FacetChips(
                        facets = home.countries,
                        label = {
                            val flag = Labels.flagEmoji(it.id)
                            (if (flag.isEmpty()) "" else "$flag ") + Labels.countryName(it.id, locale)
                        },
                        onPick = { browse(ChannelFilter.Country(it.id)) },
                        onMore = { picker = FacetKind.COUNTRY },
                    )
                }
            }
        }
        if (home.languages.isNotEmpty()) {
            item(key = "languages") {
                Section(stringResource(UiR.string.home_by_language)) {
                    FacetChips(
                        facets = home.languages,
                        label = { Labels.languageName(it.id, locale) },
                        onPick = { browse(ChannelFilter.Language(it.id)) },
                        onMore = { picker = FacetKind.LANGUAGE },
                    )
                }
            }
        }
        // Categories are empty while they are off (D42), so "nothing here" also needs no countries or languages.
        val nothingToBrowse = home.categories.isEmpty() && home.countries.isEmpty() && home.languages.isEmpty()
        if (home.loaded && home.continueWatching == null && home.favorites.isEmpty() && nothingToBrowse) {
            item(key = "empty") {
                Text(
                    stringResource(UiR.string.list_empty),
                    style = Telly.type.body,
                    color = c.textSecondary,
                    modifier = Modifier.padding(Telly.spacing.xl),
                )
            }
        }
    }
    picker?.takeUnless { it == FacetKind.CATEGORY && home.categories.isEmpty() }?.let { kind ->
        FacetPickerSheet(
            kind = kind,
            facets = FilterFacets(home.categories, home.countries, home.languages, groups),
            current = null,
            onSelect = browse,
            onDismiss = { picker = null },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = Telly.spacing.md)) {
        SectionHeader(title = title, modifier = Modifier.padding(horizontal = Telly.spacing.lg))
        content()
    }
}

@Composable
private fun ContinueCard(channel: Channel, onWatch: () -> Unit) {
    TellyCard(
        onClick = onWatch,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Telly.spacing.lg),
    ) {
        val identity = @Composable { m: Modifier ->
            Row(m, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg)) {
                ChannelLogo(url = channel.logoUrl, name = channel.name, size = 64.dp, plate = ChannelLogoPlate.Light)
                Column(Modifier.weight(1f)) {
                    ChannelNumberBadge(channel.number, emphasized = true)
                    Text(channel.name, style = Telly.type.title, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        val watch = @Composable { m: Modifier ->
            MobileButton(text = stringResource(UiR.string.action_watch), onClick = onWatch, icon = TellyIcons.Play, modifier = m)
        }
        if (isLargeText()) {
            // Large text: the button goes under the name, so the name is not squeezed into a narrow column.
            Column(Modifier.padding(Telly.spacing.lg), verticalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
                identity(Modifier.fillMaxWidth())
                watch(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                Modifier.padding(Telly.spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
            ) {
                identity(Modifier.weight(1f))
                watch(Modifier)
            }
        }
    }
}

@Composable
private fun ChannelRail(channels: List<Channel>, onWatch: (Channel) -> Unit) {
    val state = rememberLazyListState()
    val pad = Telly.spacing.lg
    val gap = Telly.spacing.md
    // Wider with the text size, so names wrap between words instead of being cut.
    val base = CHANNEL_TILE_DP * textScale().coerceIn(1f, 2f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // The last tile on screen is cut through its middle, so the row never looks finished when it is not.
        val tileWidth = RowPeek.tileWidth(maxWidth.value, pad.value, pad.value, gap.value, base, channels.size).dp
        ChannelRailRow(channels, state, tileWidth, onWatch)
    }
}

@Composable
private fun ChannelRailRow(channels: List<Channel>, state: LazyListState, tileWidth: Dp, onWatch: (Channel) -> Unit) {
    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = Telly.spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        modifier = Modifier.fadeHorizontalEdges(state),
    ) {
        items(channels, key = { it.id }) { ch ->
            TellyCard(onClick = { onWatch(ch) }, modifier = Modifier.width(tileWidth)) {
                Column(
                    Modifier.padding(Telly.spacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
                ) {
                    ChannelLogo(url = ch.logoUrl, name = ch.name, size = 64.dp, plate = ChannelLogoPlate.Light)
                    ChannelNumberBadge(ch.number)
                    Text(
                        ch.name,
                        style = Telly.type.caption,
                        maxLines = 3,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun FacetChips(
    facets: List<Facet>,
    label: @Composable (Facet) -> String,
    onPick: (Facet) -> Unit,
    onMore: () -> Unit,
) {
    FlowRow(
        Modifier.padding(horizontal = Telly.spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
    ) {
        for (f in facets.take(CHIP_PREVIEW)) {
            TellyFilterChip(label = label(f), selected = false, count = f.count, onClick = { onPick(f) })
        }
        if (facets.size > CHIP_PREVIEW) {
            TellyFilterChip(
                label = stringResource(R.string.mobile_see_all),
                selected = false,
                leadingIcon = TellyIcons.ChevronRight,
                onClick = onMore,
            )
        }
    }
}
