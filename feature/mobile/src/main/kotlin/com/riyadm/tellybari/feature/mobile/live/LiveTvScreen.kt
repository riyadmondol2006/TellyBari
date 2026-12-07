package com.riyadm.tellybari.feature.mobile.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.app.MobileNav
import com.riyadm.tellybari.feature.mobile.channels.ChannelRow
import com.riyadm.tellybari.feature.mobile.channels.FilterFacets
import com.riyadm.tellybari.feature.mobile.channels.LineupFilterRow
import com.riyadm.tellybari.feature.mobile.channels.rememberNowPlaying
import com.riyadm.tellybari.feature.mobile.home.HomeContent
import com.riyadm.tellybari.feature.mobile.layout.MobileGeometry
import com.riyadm.tellybari.feature.mobile.layout.PlayerMode

/**
 * Live TV tab. Portrait: the player (placed by MobileApp) at the top, then the current channel, quick actions and
 * the lineup. Wide windows: player + channel card on the left, lineup on the right. Nothing tuned (start-up set to
 * "home screen"): the home sections.
 */
@Composable
fun LiveTvScreen(vm: WatchViewModel, geometry: MobileGeometry, nav: MobileNav) {
    val state by vm.state.collectAsStateWithLifecycle()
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
            Column(
                Modifier
                    .width((player.x + player.width).dp)
                    .fillMaxHeight(),
            ) {
                Spacer(Modifier.height(player.bottom.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = player.x.dp, bottom = pad.bottom.dp),
                ) {
                    CardAndActions(vm, channel, nav)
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
                    header = null,
                )
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.height(player.bottom.dp))
            LineupList(
                vm = vm,
                nav = nav,
                contentPadding = PaddingValues(start = pad.left.dp, end = pad.right.dp, bottom = pad.bottom.dp + Telly.spacing.lg),
                header = { item(key = "card", contentType = "card") { CardAndActions(vm, channel, nav) } },
            )
        }
    }
}

@Composable
private fun CardAndActions(vm: WatchViewModel, channel: Channel, nav: MobileNav) {
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val playback by vm.playbackState.collectAsStateWithLifecycle()
    val nowNext by vm.nowNext.collectAsStateWithLifecycle()
    Column {
        CurrentChannelCard(
            channel = channel,
            nowNext = nowNext,
            playback = playback,
            settings = settings,
            onToggleFavorite = { vm.toggleFavorite(channel) },
        )
        QuickActionsRow(
            channel = channel,
            sleepEndsAt = state.sleepTimerEndsAt,
            onToggleFavorite = { vm.toggleFavorite(channel) },
            onOpen = nav::openSheet,
            onPreviousChannel = vm::previousChannel,
        )
    }
}

/** The shared lineup (what next/previous goes through) with its filter chips. */
@Composable
private fun LineupList(
    vm: WatchViewModel,
    nav: MobileNav,
    contentPadding: PaddingValues,
    header: (LazyListScope.() -> Unit)?,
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
    LazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        header?.invoke(this)
        item(key = "filters", contentType = "filters") {
            LineupFilterRow(
                filter = filter,
                facets = FilterFacets(categories, countries, languages, groups),
                onFilter = vm::setLineupFilter,
                modifier = Modifier.padding(vertical = Telly.spacing.sm),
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
    }
}
