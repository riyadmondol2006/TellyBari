package com.riyadm.tellybari.feature.mobile.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.fullScrim
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.text.filterLabel
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.channels.ChannelRow
import com.riyadm.tellybari.feature.mobile.channels.ChannelRowsFitting
import com.riyadm.tellybari.feature.mobile.channels.FavoriteToggleWidth
import com.riyadm.tellybari.feature.mobile.channels.FilterFacets
import com.riyadm.tellybari.feature.mobile.channels.LineupFilterRow
import com.riyadm.tellybari.feature.mobile.channels.rememberNowPlaying

/**
 * Fullscreen slide-in channel list (button in the controls, or an edge swipe from the left that starts just
 * inside the system Back-gesture area). Shows the shared lineup, so picking a filter here also changes where
 * next/previous goes. Tap outside, Back or the close button closes it.
 */
@Composable
fun ChannelPanel(
    vm: WatchViewModel,
    open: Boolean,
    widthFraction: Float,
    onClose: () -> Unit,
    onChannelActions: (Channel) -> Unit,
) {
    val motion = Telly.motion
    val c = Telly.colors
    AnimatedVisibility(
        visible = open,
        enter = fadeIn(tween(motion.duration(motion.slow))),
        exit = fadeOut(tween(motion.duration(motion.medium))),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .fullScrim(c.scrim)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The width setting is tuned for a 960 dp TV; phones need a wider share for readable names.
        val width = min(maxWidth * 0.92f, max(360.dp, maxWidth * widthFraction * 1.3f))
        AnimatedVisibility(
            visible = open,
            enter = slideInHorizontally(tween(motion.duration(motion.slow), easing = motion.enter)) { -it },
            exit = slideOutHorizontally(tween(motion.duration(motion.medium), easing = motion.exit)) { -it },
        ) {
            PanelContent(vm, Modifier.width(width).fillMaxHeight(), onClose, onChannelActions)
        }
    }
}

@Composable
private fun PanelContent(vm: WatchViewModel, modifier: Modifier, onClose: () -> Unit, onChannelActions: (Channel) -> Unit) {
    val c = Telly.colors
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val lineup by vm.lineup.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val countries by vm.countries.collectAsStateWithLifecycle()
    val languages by vm.languages.collectAsStateWithLifecycle()
    val groups by vm.favoriteGroups.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val nowPlaying by rememberNowPlaying(vm, listState, settings.epgEnabled)
    val currentId = state.channel?.id
    val groupName = (state.lineupFilter as? ChannelFilter.Favorites)?.let { f ->
        groups.firstOrNull { it.id == f.groupId }?.name
    }

    LaunchedEffect(Unit) {
        val index = lineup.indexOfFirst { it.id == currentId }
        if (index > 2) listState.scrollToItem(index - 2)
    }

    Column(
        modifier
            .background(c.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = Telly.spacing.lg, end = Telly.spacing.xs, top = Telly.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = filterLabel(state.lineupFilter, groupName),
                style = Telly.type.title,
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            IconButton(onClick = onClose) {
                Icon(TellyIcons.Close, contentDescription = stringResource(R.string.mobile_channel_list_close))
            }
        }
        LineupFilterRow(
            filter = state.lineupFilter,
            facets = FilterFacets(categories, countries, languages, groups),
            onFilter = vm::setLineupFilter,
            modifier = Modifier.padding(vertical = Telly.spacing.sm),
        )
        if (lineup.isEmpty()) {
            Text(
                text = stringResource(
                    if (state.lineupFilter is ChannelFilter.Favorites) UiR.string.favorites_empty else UiR.string.list_empty,
                ),
                style = Telly.type.body,
                color = c.textSecondary,
                modifier = Modifier.padding(Telly.spacing.xl),
            )
        }
        ChannelRowsFitting(trailing = FavoriteToggleWidth, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = Telly.spacing.xs, vertical = Telly.spacing.xs),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(lineup, key = { it.id }, contentType = { "channel" }) { channel ->
                    ChannelRow(
                        channel = channel,
                        nowProgram = nowPlaying[channel.id],
                        playing = channel.id == currentId,
                        onClick = {
                            vm.tune(channel, state.lineupFilter)
                            onClose()
                        },
                        onLongClick = { onChannelActions(channel) },
                        onToggleFavorite = { vm.toggleFavorite(channel) },
                    )
                }
            }
        }
    }
}
