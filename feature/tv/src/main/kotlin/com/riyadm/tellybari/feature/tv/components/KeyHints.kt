package com.riyadm.tellybari.feature.tv.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.RemoteAction
import com.riyadm.tellybari.core.ui.R

/**
 * One remote key and what it does, e.g. "▲ ▼  Change channel". Never focusable: it explains the remote, it is not a
 * button. Light text on a solid dark chip with an outline, so it reads over any video frame.
 */
@Composable
fun KeyHintChip(text: String, modifier: Modifier = Modifier, style: TextStyle = Telly.type.bodyStrong) {
    val c = Telly.colors
    val shape = RoundedCornerShape(Telly.radius.pill)
    Text(
        text = text,
        style = style,
        color = c.textPrimary,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .background(c.surfaceHigh, shape)
            .border(1.dp, c.outlineStrong, shape)
            .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.sm),
    )
}

/** Chips that wrap onto a second line on narrow canvases (640 dp) or in longer languages instead of being cut. */
@Composable
fun KeyHintRow(
    hints: List<String>,
    modifier: Modifier = Modifier,
    style: TextStyle = Telly.type.bodyStrong,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(Telly.spacing.md),
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        for (h in hints) KeyHintChip(h, style = style)
    }
}

/** "▲ ▼  Change channel". */
@Composable
fun zapHint(): String = stringResource(R.string.key_hint_change_channel)

/** What D-pad Left does in fullscreen, written for the viewer's own mapping; null when it does nothing. */
@Composable
fun leftKeyHint(settings: AppSettings): String? = when (settings.dpadLeftAction) {
    RemoteAction.NONE -> null
    RemoteAction.OPEN_CHANNEL_LIST -> stringResource(R.string.key_hint_channel_list)
    else -> "◀  " + remoteActionLabel(settings.dpadLeftAction)
}

/** What D-pad Right does in fullscreen; null when it does nothing. */
@Composable
fun rightKeyHint(settings: AppSettings): String? = when (settings.dpadRightAction) {
    RemoteAction.NONE -> null
    RemoteAction.OPEN_QUICK_ACTIONS -> stringResource(R.string.key_hint_options)
    else -> "▶  " + remoteActionLabel(settings.dpadRightAction)
}

/** What holding OK does in fullscreen; null when it does nothing. */
@Composable
fun holdOkHint(settings: AppSettings): String? = when (settings.longPressOkAction) {
    RemoteAction.NONE -> null
    RemoteAction.TOGGLE_FAVORITE -> stringResource(R.string.key_hint_hold_ok_favorite)
    else -> stringResource(com.riyadm.tellybari.feature.tv.R.string.tv_key_hint_hold_ok, remoteActionLabel(settings.longPressOkAction))
}

/** Plain name of a configurable remote action ("Open program guide"). */
@Composable
fun remoteActionLabel(a: RemoteAction): String = stringResource(
    when (a) {
        RemoteAction.NONE -> R.string.remote_action_none
        RemoteAction.OPEN_CHANNEL_LIST -> R.string.remote_action_channel_list
        RemoteAction.OPEN_QUICK_ACTIONS -> R.string.remote_action_quick_actions
        RemoteAction.TOGGLE_CONTROLS -> R.string.remote_action_controls
        RemoteAction.OPEN_GUIDE -> R.string.remote_action_guide
        RemoteAction.OPEN_SETTINGS -> R.string.remote_action_settings
        RemoteAction.TOGGLE_FAVORITE -> R.string.remote_action_favorite
        RemoteAction.PREVIOUS_CHANNEL -> R.string.remote_action_previous
    },
)
