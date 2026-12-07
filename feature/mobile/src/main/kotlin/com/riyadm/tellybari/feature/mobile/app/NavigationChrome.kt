package com.riyadm.tellybari.feature.mobile.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.layout.EdgesDp
import com.riyadm.tellybari.feature.mobile.layout.MobileTab

val MobileTab.icon: ImageVector
    get() = when (this) {
        MobileTab.LIVE -> TellyIcons.LiveTv
        MobileTab.CHANNELS -> TellyIcons.ChannelList
        MobileTab.FAVORITES -> TellyIcons.Star
        MobileTab.GUIDE -> TellyIcons.Guide
        MobileTab.MORE -> TellyIcons.More
    }

@Composable
fun MobileTab.label(): String = stringResource(
    when (this) {
        MobileTab.LIVE -> UiR.string.nav_live_tv
        MobileTab.CHANNELS -> UiR.string.nav_channels
        MobileTab.FAVORITES -> UiR.string.nav_favorites
        MobileTab.GUIDE -> UiR.string.nav_guide
        MobileTab.MORE -> UiR.string.nav_more
    },
)

/** Phone portrait navigation. Selected tab = indicator pill + filled icon colour + selected semantics. */
@Composable
fun MobileBottomBar(selected: MobileTab, onSelect: (MobileTab) -> Unit, padding: EdgesDp, modifier: Modifier = Modifier) {
    val c = Telly.colors
    NavigationBar(
        modifier = modifier,
        containerColor = c.surface,
        contentColor = c.textPrimary,
        windowInsets = WindowInsets(left = padding.left.dp, right = padding.right.dp, bottom = padding.bottom.dp),
    ) {
        for (tab in MobileTab.entries) {
            NavigationBarItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = null, modifier = Modifier.size(24.dp)) },
                label = {
                    Text(
                        tab.label(),
                        style = Telly.type.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = c.onSelected,
                    selectedTextColor = c.textPrimary,
                    indicatorColor = c.selected,
                    unselectedIconColor = c.textSecondary,
                    unselectedTextColor = c.textSecondary,
                ),
            )
        }
    }
}

/** Tablet / landscape navigation. */
@Composable
fun MobileRail(selected: MobileTab, onSelect: (MobileTab) -> Unit, padding: EdgesDp, modifier: Modifier = Modifier) {
    val c = Telly.colors
    NavigationRail(
        modifier = modifier,
        containerColor = c.surface,
        contentColor = c.textPrimary,
        windowInsets = WindowInsets(left = padding.left.dp, top = padding.top.dp, bottom = padding.bottom.dp),
    ) {
        Spacer(Modifier.weight(1f))
        for (tab in MobileTab.entries) {
            NavigationRailItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = null, modifier = Modifier.size(24.dp)) },
                label = {
                    Text(
                        tab.label(),
                        style = Telly.type.label,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = c.onSelected,
                    selectedTextColor = c.textPrimary,
                    indicatorColor = c.selected,
                    unselectedIconColor = c.textSecondary,
                    unselectedTextColor = c.textSecondary,
                ),
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

/**
 * Mini player above the navigation on every tab except Live TV. The video thumbnail is the real player surface,
 * placed by MobileApp over the first [thumbEnd] of this bar. Tap = back to Live TV.
 */
@Composable
fun MiniPlayerBar(
    channel: Channel?,
    nowTitle: String?,
    playback: PlaybackState,
    thumbEnd: Dp,
    bottomInset: Dp,
    onOpen: () -> Unit,
    onTogglePause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Telly.colors
    val openLabel = stringResource(R.string.mobile_open_live_tv)
    val paused = (playback as? PlaybackState.Playing)?.isPaused == true
    val status = when (playback) {
        is PlaybackState.Connecting -> stringResource(UiR.string.playback_connecting)
        is PlaybackState.Buffering -> stringResource(UiR.string.playback_buffering)
        is PlaybackState.Failed -> stringResource(UiR.string.playback_error_generic)
        is PlaybackState.Playing -> if (paused) stringResource(UiR.string.playback_paused) else nowTitle
        PlaybackState.Idle -> nowTitle
    }
    Column(modifier.background(c.surfaceRaised)) {
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(c.outline),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(onClickLabel = openLabel, role = Role.Button, onClick = onOpen)
                .padding(bottom = bottomInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(thumbEnd + Telly.spacing.md))
            Column(Modifier.weight(1f)) {
                Text(
                    text = channel?.let { "${it.number}  ${it.name}" }.orEmpty(),
                    style = Telly.type.rowTitle,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (status != null) {
                    Text(
                        text = status,
                        style = Telly.type.caption,
                        color = secondaryContentColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (playback is PlaybackState.Playing) {
                IconButton(onClick = onTogglePause) {
                    Icon(
                        imageVector = if (paused) TellyIcons.Play else TellyIcons.Pause,
                        contentDescription = stringResource(if (paused) UiR.string.action_play else UiR.string.action_pause),
                    )
                }
            }
            IconButton(onClick = onOpen, modifier = Modifier.padding(end = Telly.spacing.xs)) {
                Icon(TellyIcons.ChevronUp, contentDescription = openLabel)
            }
        }
    }
}
