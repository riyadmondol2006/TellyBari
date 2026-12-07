package com.riyadm.tellybari.feature.mobile.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.LiveBadge
import com.riyadm.tellybari.core.designsystem.component.ScrimEdge
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyIconButton
import com.riyadm.tellybari.core.designsystem.component.VideoScrim
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.NowNext
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.app.QuickSheet
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.live.isPlaying

/**
 * On-video controls (shown on tap, hidden after a few seconds). Every gesture has a button here:
 * previous / play-pause / next channel, favorite, picture-in-picture, options, channel list, full screen.
 */
@Composable
fun PlayerControls(
    vm: WatchViewModel,
    channel: Channel,
    playback: PlaybackState,
    nowNext: NowNext,
    sleepEndsAt: Long?,
    fullscreen: Boolean,
    actions: PlayerActions,
    onInteraction: () -> Unit,
    onHide: () -> Unit,
    /** The channel failed: the error panel in the middle has its own actions, so no transport row over it. */
    failed: Boolean = false,
) {
    val c = Telly.colors
    val canPause = playback is PlaybackState.Playing
    val paused = (playback as? PlaybackState.Playing)?.isPaused == true
    val favoriteLabel = stringResource(if (channel.isFavorite) UiR.string.action_remove_favorite else UiR.string.action_add_favorite)
    val playPause: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { size ->
        TellyIconButton(
            icon = if (paused) TellyIcons.Play else TellyIcons.Pause,
            contentDescription = stringResource(if (paused) UiR.string.action_play else UiR.string.action_pause),
            onClick = {
                vm.togglePause()
                onInteraction()
            },
            enabled = canPause,
            size = size,
        )
    }
    val prev: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { size ->
        TellyIconButton(
            icon = TellyIcons.PreviousChannel,
            contentDescription = stringResource(UiR.string.action_previous_channel),
            onClick = {
                vm.zapPrevious()
                onInteraction()
            },
            size = size,
        )
    }
    val next: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { size ->
        TellyIconButton(
            icon = TellyIcons.NextChannel,
            contentDescription = stringResource(UiR.string.action_next_channel),
            onClick = {
                vm.zapNext()
                onInteraction()
            },
            size = size,
        )
    }

    Box(Modifier.fillMaxSize()) {
        VideoScrim(ScrimEdge.Top, Modifier.fillMaxWidth().fillMaxHeight(if (fullscreen) 0.35f else 0.45f).align(Alignment.TopCenter))
        VideoScrim(ScrimEdge.Bottom, Modifier.fillMaxWidth().fillMaxHeight(if (fullscreen) 0.35f else 0.45f).align(Alignment.BottomCenter))

        if (fullscreen) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(Telly.spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
            ) {
                TellyIconButton(
                    icon = TellyIcons.Back,
                    contentDescription = stringResource(UiR.string.action_exit_fullscreen),
                    onClick = actions.exitFullscreen,
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "${channel.number}  ${channel.name}",
                        style = Telly.type.title,
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = nowNext.now?.title ?: stringResource(UiR.string.program_unavailable),
                        style = Telly.type.caption,
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TellyIconButton(
                    icon = if (channel.isFavorite) TellyIcons.Star else TellyIcons.StarOutline,
                    contentDescription = favoriteLabel,
                    selected = channel.isFavorite,
                    onClick = {
                        vm.toggleFavorite()
                        onInteraction()
                    },
                )
                actions.enterPip?.let { pip ->
                    TellyIconButton(
                        icon = TellyIcons.PictureInPicture,
                        contentDescription = stringResource(UiR.string.action_picture_in_picture),
                        onClick = pip,
                    )
                }
                TellyIconButton(
                    icon = TellyIcons.More,
                    contentDescription = stringResource(R.string.mobile_more_options),
                    onClick = {
                        onHide()
                        actions.openSheet(QuickSheet.OPTIONS)
                    },
                )
            }
            if (!failed) Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xxl),
            ) {
                prev(64.dp)
                playPause(80.dp)
                next(64.dp)
            }
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(Telly.spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
            ) {
                MobileButton(
                    text = stringResource(UiR.string.nav_channels),
                    icon = TellyIcons.ChannelList,
                    style = TellyButtonStyle.Secondary,
                    onClick = {
                        onHide()
                        actions.setPanelOpen(true)
                    },
                )
                Spacer(Modifier.weight(1f))
                SleepRemainingText(sleepEndsAt)
                TellyIconButton(
                    icon = TellyIcons.Fullscreen,
                    contentDescription = stringResource(UiR.string.action_exit_fullscreen),
                    onClick = actions.exitFullscreen,
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(Telly.spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
            ) {
                if (isPlaying(channel, playback)) LiveBadge()
                SleepRemainingText(sleepEndsAt)
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(Telly.spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
            ) {
                actions.enterPip?.let { pip ->
                    TellyIconButton(
                        icon = TellyIcons.PictureInPicture,
                        contentDescription = stringResource(UiR.string.action_picture_in_picture),
                        onClick = pip,
                    )
                }
                TellyIconButton(
                    icon = TellyIcons.More,
                    contentDescription = stringResource(R.string.mobile_more_options),
                    onClick = {
                        onHide()
                        actions.openSheet(QuickSheet.OPTIONS)
                    },
                )
            }
            if (!failed) Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xl),
            ) {
                prev(48.dp)
                playPause(64.dp)
                next(48.dp)
            }
            TellyIconButton(
                icon = TellyIcons.Fullscreen,
                contentDescription = stringResource(UiR.string.action_fullscreen),
                onClick = {
                    onHide()
                    actions.enterFullscreen()
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(Telly.spacing.xs),
            )
        }
    }
}
