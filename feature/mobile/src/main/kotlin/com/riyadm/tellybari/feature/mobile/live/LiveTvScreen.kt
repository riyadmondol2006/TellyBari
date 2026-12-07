package com.riyadm.tellybari.feature.mobile.live

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.TellyButtonSize
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.text.filterLabel
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.app.MobileNav
import com.riyadm.tellybari.feature.mobile.channels.ChannelRow
import com.riyadm.tellybari.feature.mobile.channels.ChannelRowsFitting
import com.riyadm.tellybari.feature.mobile.channels.FavoriteToggleWidth
import com.riyadm.tellybari.feature.mobile.channels.FilterFacets
import com.riyadm.tellybari.feature.mobile.channels.LineupChoice
import com.riyadm.tellybari.feature.mobile.channels.rememberNowPlaying
import com.riyadm.tellybari.feature.mobile.common.KeepItemVisible
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.common.fadeScrollEnd
import com.riyadm.tellybari.feature.mobile.home.HomeContent
import com.riyadm.tellybari.feature.mobile.layout.MobileGeometry
import com.riyadm.tellybari.feature.mobile.layout.MobileTab
import com.riyadm.tellybari.feature.mobile.layout.PlayerMode
import kotlinx.coroutines.launch

/**
 * Live TV tab. Portrait: the player (placed by MobileApp) at the top, then the current channel card with large
 * Previous / Next buttons (always visible: it never scrolls away), and below it a list with the quick actions, the
 * filter chips and the lineup. Wide windows: player + channel card + quick actions on the left, lineup on the right.
 * The lineup opens scrolled to the playing channel and keeps it visible after every channel change.
 *
 * When the card does not fit its share of the space (large text, small phones; [CardFit]) it is **stacked**: the
 * channel information becomes the first item of the list (it scrolls, nothing is squeezed or cut), and Previous /
 * Next are pinned at the bottom, where they never move. The list then opens at the top, on the information. When the
 * information alone fills the list, a "Channel list" button under it scrolls down to the channels.
 * Nothing tuned (start-up set to "home screen"): the home sections.
 *
 * [onChannelInfoHidden] is told whether the channel information has been scrolled out of view (stacked card only), so
 * the player shows the channel banner on the video only then (otherwise the card already says the same).
 */
@Composable
fun LiveTvScreen(
    vm: WatchViewModel,
    settingsVm: SettingsViewModel,
    geometry: MobileGeometry,
    nav: MobileNav,
    onChannelInfoHidden: (Boolean) -> Unit = {},
) {
    val reportHidden by rememberUpdatedState(onChannelInfoHidden)
    DisposableEffect(Unit) { onDispose { reportHidden(false) } }
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val channel = state.channel
    val pad = geometry.contentPadding
    if (channel == null || geometry.player == PlayerMode.HIDDEN) {
        HomeContent(
            vm = vm,
            nav = nav,
            contentPadding = PaddingValues(
                start = pad.left.dp,
                top = pad.top.dp,
                end = pad.right.dp,
                bottom = pad.bottom.dp + Telly.spacing.lg,
            ),
            showWelcome = true,
        )
        return
    }
    val player = geometry.playerInContent
    if (geometry.player == PlayerMode.SIDE) {
        Row(Modifier.fillMaxSize()) {
            BoxWithConstraints(
                Modifier
                    .width((player.x + player.width).dp)
                    .fillMaxHeight()
                    .padding(top = player.bottom.dp, start = player.x.dp),
            ) {
                val (text, stacked) = cardTextFor(maxWidth, settings, maxHeight.value, CardFit.SIDE_MAX_FRACTION)
                val cardMax = maxHeight * CardFit.SIDE_MAX_FRACTION
                Column(Modifier.fillMaxSize()) {
                    if (!stacked) Card(vm, channel, nav, text, Modifier.heightIn(max = cardMax))
                    val actionsScroll = rememberScrollState()
                    var infoHeight by remember { mutableIntStateOf(Int.MAX_VALUE) }
                    val infoHidden by remember(stacked) { derivedStateOf { stacked && actionsScroll.value >= infoHeight } }
                    LaunchedEffect(infoHidden) { reportHidden(infoHidden) }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .then(if (stacked) Modifier.fadeScrollEnd(actionsScroll, vertical = true) else Modifier)
                            .verticalScroll(actionsScroll)
                            .padding(bottom = if (stacked) 0.dp else pad.bottom.dp),
                    ) {
                        if (stacked) CardInfo(vm, channel, Modifier.onSizeChanged { infoHeight = it.height })
                        Actions(vm, settingsVm, channel, nav)
                    }
                    if (stacked) {
                        Divider()
                        CardButtons(vm, channel, nav, Modifier.padding(bottom = pad.bottom.dp))
                    }
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Telly.colors.surface),
            ) {
                LineupList(
                    vm = vm,
                    nav = nav,
                    contentPadding = PaddingValues(top = pad.top.dp, end = pad.right.dp, bottom = pad.bottom.dp + Telly.spacing.lg),
                    actions = null,
                )
            }
        }
    } else {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(top = player.bottom.dp),
        ) {
            val (text, stacked) = cardTextFor(maxWidth - (pad.left + pad.right).dp, settings, maxHeight.value)
            val cardMax = maxHeight * CardFit.MAX_FRACTION
            Column(Modifier.fillMaxSize()) {
                if (!stacked) {
                    Card(
                        vm,
                        channel,
                        nav,
                        text,
                        Modifier
                            .heightIn(max = cardMax)
                            .padding(start = pad.left.dp, end = pad.right.dp),
                    )
                    Divider()
                }
                LineupList(
                    vm = vm,
                    nav = nav,
                    contentPadding = PaddingValues(start = pad.left.dp, end = pad.right.dp, bottom = pad.bottom.dp + Telly.spacing.lg),
                    actions = { Actions(vm, settingsVm, channel, nav) },
                    info = if (stacked) ({ CardInfo(vm, channel) }) else null,
                    onInfoHidden = { reportHidden(it) },
                    modifier = Modifier.weight(1f),
                )
                if (stacked) {
                    Divider()
                    CardButtons(vm, channel, nav, Modifier.padding(start = pad.left.dp, end = pad.right.dp))
                }
            }
        }
    }
}

@Composable
private fun Divider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Telly.colors.outline),
    )
}

/** "Favorites", "News", … for the card's "Showing:" line; null when the lineup is All channels. */
@Composable
private fun lineupFilterLabel(vm: WatchViewModel): String? {
    val state by vm.state.collectAsStateWithLifecycle()
    val groups by vm.favoriteGroups.collectAsStateWithLifecycle()
    val filter = state.lineupFilter
    val groupName = (filter as? ChannelFilter.Favorites)?.let { f -> groups.firstOrNull { it.id == f.groupId }?.name }
    return if (filter == ChannelFilter.All) null else filterLabel(filter, groupName)
}

/** The pinned card (information + buttons), used when it fits. */
@Composable
private fun Card(vm: WatchViewModel, channel: Channel, nav: MobileNav, text: CardText, modifier: Modifier) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val playback by vm.playbackState.collectAsStateWithLifecycle()
    val nowNext by vm.nowNext.collectAsStateWithLifecycle()
    CurrentChannelCard(
        channel = channel,
        nowNext = nowNext,
        playback = playback,
        settings = settings,
        onToggleFavorite = { vm.toggleFavorite(channel) },
        onPrevious = vm::zapPrevious,
        onNext = vm::zapNext,
        onRetry = vm::retry,
        onChannelList = { nav.selectTab(MobileTab.CHANNELS) },
        filterLabel = lineupFilterLabel(vm),
        text = text,
        modifier = modifier,
    )
}

/** Stacked card, part 1: the channel information (with "Showing: …"), scrolling with the list. */
@Composable
private fun CardInfo(vm: WatchViewModel, channel: Channel, modifier: Modifier = Modifier) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val playback by vm.playbackState.collectAsStateWithLifecycle()
    val nowNext by vm.nowNext.collectAsStateWithLifecycle()
    ChannelCardInfo(
        channel = channel,
        nowNext = nowNext,
        playback = playback,
        settings = settings,
        onToggleFavorite = { vm.toggleFavorite(channel) },
        filterLabel = lineupFilterLabel(vm),
        modifier = modifier,
    )
}

/** Stacked card, part 2: Try again / Channel list (failed channel) and Previous / Next, pinned at the bottom. */
@Composable
private fun CardButtons(vm: WatchViewModel, channel: Channel, nav: MobileNav, modifier: Modifier) {
    val playback by vm.playbackState.collectAsStateWithLifecycle()
    ChannelCardButtons(
        channel = channel,
        playback = playback,
        onPrevious = vm::zapPrevious,
        onNext = vm::zapNext,
        onRetry = vm::retry,
        onChannelList = { nav.selectTab(MobileTab.CHANNELS) },
        modifier = modifier,
    )
}

@Composable
private fun Actions(vm: WatchViewModel, settingsVm: SettingsViewModel, channel: Channel, nav: MobileNav) {
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    QuickActionsRow(
        channel = channel,
        sleepEndsAt = state.sleepTimerEndsAt,
        simpleMode = settings.simpleMode,
        onToggleFavorite = { vm.toggleFavorite(channel) },
        onOpen = nav::openSheet,
        onPreviousChannel = vm::previousChannel,
        onToggleSimpleMode = { settingsVm.update { it.copy(simpleMode = !it.simpleMode) } },
    )
}

/**
 * The shared lineup (what next/previous goes through) with its filter chips, optionally preceded by [actions].
 * Opens scrolled to the playing channel and keeps it visible after every channel change or filter change.
 *
 * With [info] (stacked card) the channel information is the first item; [onInfoHidden] is told when it has scrolled
 * out of view. While no channel row is in view at the top of the list (large text: the information, the quick actions
 * and the list choice fill it, and the list would not look like it has channels), a "Channel list ⌄" button under the
 * list scrolls down to the playing channel.
 */
@Composable
private fun LineupList(
    vm: WatchViewModel,
    nav: MobileNav,
    contentPadding: PaddingValues,
    actions: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    info: (@Composable () -> Unit)? = null,
    onInfoHidden: (Boolean) -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val lineup by vm.lineup.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val countries by vm.countries.collectAsStateWithLifecycle()
    val languages by vm.languages.collectAsStateWithLifecycle()
    val groups by vm.favoriteGroups.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val nowPlaying: Map<Long, Program> by rememberNowPlaying(vm, listState, settings.epgEnabled)
    val currentId = state.channel?.id
    val filter = state.lineupFilter
    // Items before the first channel row: the channel information (stacked card), the quick actions (portrait only)
    // and the filter chips.
    val headerCount = (if (info != null) 1 else 0) + (if (actions != null) 1 else 0) + 1
    // With the information at the top of the list, it stays in view while the list is there (Previous / Next must not
    // scroll it away); once the viewer has scrolled into the lineup, the playing row is followed as usual.
    val holdAtTop = info != null
    KeepItemVisible(listState, trigger = currentId to filter, hold = { holdAtTop && listState.firstVisibleItemIndex == 0 }) {
        lineup.indexOfFirst { it.id == currentId }.takeIf { it >= 0 }?.plus(headerCount)
    }
    val infoHidden by remember(holdAtTop) { derivedStateOf { holdAtTop && listState.firstVisibleItemIndex > 0 } }
    val currentOnInfoHidden by rememberUpdatedState(onInfoHidden)
    LaunchedEffect(infoHidden) { currentOnInfoHidden(infoHidden) }
    val peekPx = with(LocalDensity.current) { MIN_PEEK.roundToPx() }
    // At the top of the list, no channel row is in view (less than [MIN_PEEK] of one, under the faded edge): the
    // information alone, or with the quick actions and the list choice (Simple Mode's larger buttons at 1.5), fills it.
    val infoFillsList by remember(holdAtTop, peekPx, headerCount) {
        derivedStateOf {
            val layout = listState.layoutInfo
            val visible = layout.visibleItemsInfo
            val firstRow = visible.firstOrNull { it.index >= headerCount }
            holdAtTop && visible.firstOrNull()?.index == 0 &&
                (firstRow == null || firstRow.offset >= layout.viewportEndOffset - peekPx)
        }
    }
    val scope = rememberCoroutineScope()
    val reduced = Telly.motion.reduced
    Column(modifier.fillMaxSize()) {
        ChannelRowsFitting(trailing = FavoriteToggleWidth, modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                contentPadding = contentPadding,
                // Stacked card: the list ends at the pinned Previous / Next; fade a row cut by that edge.
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (info != null) Modifier.fadeScrollEnd(listState, vertical = true) else Modifier),
            ) {
                if (info != null) item(key = "info", contentType = "info") { info() }
                if (actions != null) item(key = "actions", contentType = "actions") { actions() }
                item(key = "filters", contentType = "filters") {
                    LineupChoice(
                        filter = filter,
                        facets = FilterFacets(categories, countries, languages, groups),
                        onFilter = vm::setLineupFilter,
                        modifier = Modifier.padding(vertical = Telly.spacing.sm),
                    )
                }
                items(lineup, key = { it.id }, contentType = { "channel" }) { channel ->
                    ChannelRow(
                        channel = channel,
                        nowProgram = nowPlaying[channel.id],
                        playing = channel.id == currentId,
                        onClick = { vm.tune(channel, filter) },
                        onLongClick = { nav.openChannelActions(channel) },
                        onToggleFavorite = { vm.toggleFavorite(channel) },
                        modifier = Modifier.padding(horizontal = Telly.spacing.xs),
                    )
                }
                if (lineup.isEmpty()) {
                    item(key = "empty", contentType = "empty") {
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
            }
        }
        val motion = Telly.motion
        AnimatedVisibility(
            visible = infoFillsList,
            enter = fadeIn(tween(motion.duration(motion.fast))) + expandVertically(tween(motion.duration(motion.fast))),
            exit = fadeOut(tween(motion.duration(motion.fast))) + shrinkVertically(tween(motion.duration(motion.fast))),
        ) {
            Box(Modifier.fillMaxWidth().padding(top = Telly.spacing.xs), contentAlignment = Alignment.Center) {
                MobileButton(
                    text = stringResource(R.string.mobile_channel_list_button),
                    icon = TellyIcons.ChevronDown,
                    trailingIcon = true,
                    style = TellyButtonStyle.Secondary,
                    size = TellyButtonSize.Regular,
                    contentDescription = stringResource(R.string.mobile_show_lineup_description),
                    onClick = {
                        // To the playing channel with one row above it (the chips when it is the first channel).
                        val row = lineup.indexOfFirst { it.id == currentId }
                        val target = if (row >= 0) row + headerCount - 1 else headerCount - 1
                        scope.launch { if (reduced) listState.scrollToItem(target) else listState.animateScrollToItem(target) }
                    },
                )
            }
        }
    }
}

/** Less than this of the list after the stacked channel information counts as "nothing else visible". */
private val MIN_PEEK = 32.dp
