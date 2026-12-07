package com.riyadm.tellybari.feature.tv.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.LiveBadge
import com.riyadm.tellybari.core.designsystem.component.ProgramProgressBar
import com.riyadm.tellybari.core.designsystem.component.ScrimEdge
import com.riyadm.tellybari.core.designsystem.component.TellyIconButton
import com.riyadm.tellybari.core.designsystem.component.VideoScrim
import com.riyadm.tellybari.core.designsystem.component.fullScrim
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.NowNext
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.feature.tv.components.FocusOnShow
import com.riyadm.tellybari.feature.tv.components.KeyHint
import com.riyadm.tellybari.feature.tv.components.KeyHintRow
import com.riyadm.tellybari.feature.tv.components.TvTimeFormat
import com.riyadm.tellybari.feature.tv.components.containFocus
import kotlinx.coroutines.delay

/**
 * Minimal playback controls (OK in fullscreen): channel, now playing, and Previous / Play-Pause / Next / Favorite /
 * Info / Guide. Left/Right move between the buttons; Up/Down never zap while the controls are open. The focused
 * button's name is written beside the row, so icons are never the only cue.
 *
 * LIVE and Play/Pause appear only while this channel is really playing; otherwise (failed, still connecting) the
 * middle button is **Try again**. [legend] says what the keys do *in this bar* ([◀][▶] Choose a button, [OK] Select,
 * [Back] Close): while it is open, Left/Right move between the buttons, so the fullscreen meanings are not shown here.
 *
 * The bar hides by itself after [com.riyadm.tellybari.core.designsystem.theme.TellyTimeouts.controlsHideMs] without a
 * key press (10 s, 15 s in Simple Mode); the player then ignores arrows for a moment (see PlayerScreen).
 */
@Composable
fun PlaybackControls(
    channel: Channel,
    nowNext: NowNext,
    playback: PlaybackState,
    nowMillis: Long,
    times: TvTimeFormat,
    initialButton: String?,
    activityToken: Long,
    onActivity: () -> Unit,
    onFocusedButton: (String) -> Unit,
    onAutoHide: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onFavorite: () -> Unit,
    onInfo: () -> Unit,
    onGuide: () -> Unit,
    modifier: Modifier = Modifier,
    refocusToken: Any? = Unit,
    buttonsGroup: FocusRequester = remember { FocusRequester() },
    onRetry: () -> Unit = {},
    legend: List<KeyHint> = emptyList(),
    /** False when there is no other channel: Previous / Next would do nothing, so they are left out. */
    canChangeChannel: Boolean = true,
    /** A button was activated with OK (remembered for the next open, see [ControlsStart]). */
    onActivatedButton: (String) -> Unit = {},
) {
    val c = Telly.colors
    val playing = (playback as? PlaybackState.Playing)?.takeIf { it.channel.id == channel.id }
    val paused = playing?.isPaused == true
    val buttons = listOf(
        ControlButton(KEY_PREVIOUS, TellyIcons.PreviousChannel, stringResource(R.string.action_previous_channel), onPrevious),
        if (playing != null) {
            ControlButton(
                KEY_PLAY,
                if (paused) TellyIcons.Play else TellyIcons.Pause,
                stringResource(if (paused) R.string.action_play else R.string.action_pause),
                onPlayPause,
            )
        } else {
            // Same slot (and focus memory) as Play/Pause, so the controls never open without a focused button.
            ControlButton(KEY_PLAY, TellyIcons.Refresh, stringResource(R.string.action_retry), onRetry)
        },
        ControlButton(KEY_NEXT, TellyIcons.NextChannel, stringResource(R.string.action_next_channel), onNext),
        ControlButton(
            KEY_FAVORITE,
            if (channel.isFavorite) TellyIcons.Star else TellyIcons.StarOutline,
            stringResource(if (channel.isFavorite) R.string.action_remove_favorite else R.string.action_add_favorite),
            onFavorite,
            selected = channel.isFavorite,
        ),
        ControlButton(KEY_INFO, TellyIcons.Info, stringResource(R.string.quick_channel_info), onInfo),
        ControlButton(KEY_GUIDE, TellyIcons.Guide, stringResource(R.string.quick_guide), onGuide),
    ).filter { canChangeChannel || (it.key != KEY_PREVIOUS && it.key != KEY_NEXT) }
    val requesters = remember { ALL_KEYS.associateWith { FocusRequester() } }
    val startKey = initialButton?.takeIf { k -> buttons.any { it.key == k } } ?: KEY_PLAY
    val focusedKey = remember { androidx.compose.runtime.mutableStateOf(startKey) }

    val hideAfter = Telly.timeouts.controlsHideMs
    LaunchedEffect(activityToken, hideAfter) {
        delay(hideAfter)
        onAutoHide()
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxHeight < FULL_SCRIM_BELOW) {
            // On a short canvas (640 x 360 dp) the controls and key legend reach the top: darken the whole picture.
            Box(Modifier.fillMaxSize().fullScrim(c.scrim))
        } else {
            VideoScrim(ScrimEdge.Bottom, Modifier.fillMaxWidth().fillMaxHeight(0.8f).align(Alignment.BottomCenter))
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .semantics { paneTitle = channel.name }
                .padding(horizontal = Telly.spacing.tvSafeHorizontal, vertical = Telly.spacing.tvSafeVertical)
                .onPreviewKeyEvent {
                    onActivity()
                    false
                },
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg)) {
                ChannelLogo(url = channel.logoUrl, name = channel.name, size = 56.dp)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
                        Text(text = channel.number.toString(), style = Telly.type.headline, color = c.textSecondary)
                        Text(
                            text = channel.name,
                            style = Telly.type.headline,
                            color = c.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (playing != null) LiveBadge()
                    }
                    val now = nowNext.now?.takeIf { nowMillis < it.endMillis }
                    if (now != null) {
                        Text(
                            text = stringResource(R.string.program_time_range, times.time(now.startMillis), times.time(now.endMillis)) +
                                "  ·  " + now.title,
                            style = Telly.type.body,
                            color = c.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        ProgramProgressBar(now.progressAt(nowMillis), Modifier.padding(top = Telly.spacing.xs))
                    } else {
                        Text(text = stringResource(R.string.program_unavailable), style = Telly.type.body, color = c.textSecondary)
                    }
                }
                Text(text = times.time(nowMillis), style = Telly.type.headline, color = c.textPrimary)
            }
            // A flow row: on a narrow (640 dp) canvas the focused button's name moves under the buttons instead of
            // being cut short.
            FlowRow(
                Modifier.focusRequester(buttonsGroup).focusRestorer().containFocus(),
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                for (b in buttons) {
                    TellyIconButton(
                        icon = b.icon,
                        contentDescription = b.label,
                        onClick = {
                            onActivatedButton(b.key)
                            b.onClick()
                        },
                        selected = b.selected,
                        size = 64.dp,
                        modifier = Modifier
                            .focusRequester(requesters.getValue(b.key))
                            .onFocusChanged {
                                if (it.isFocused) {
                                    focusedKey.value = b.key
                                    onFocusedButton(b.key)
                                }
                            },
                    )
                }
                Text(
                    text = buttons.firstOrNull { it.key == focusedKey.value }?.label.orEmpty(),
                    style = Telly.type.title,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = Telly.spacing.md),
                )
            }
            if (legend.isNotEmpty()) KeyHintRow(legend, style = Telly.type.label)
        }
    }
    FocusOnShow(requesters.getValue(startKey), refocusToken)
}

private data class ControlButton(
    val key: String,
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
    val selected: Boolean? = null,
)

private val FULL_SCRIM_BELOW = 450.dp

const val KEY_PREVIOUS = "previous"
const val KEY_PLAY = "play"
const val KEY_NEXT = "next"
const val KEY_FAVORITE = "favorite"
const val KEY_INFO = "info"
const val KEY_GUIDE = "guide"
private val ALL_KEYS = listOf(KEY_PREVIOUS, KEY_PLAY, KEY_NEXT, KEY_FAVORITE, KEY_INFO, KEY_GUIDE)
