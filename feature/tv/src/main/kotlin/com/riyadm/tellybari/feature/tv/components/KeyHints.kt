package com.riyadm.tellybari.feature.tv.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.RemoteAction
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.feature.tv.R as TvR

/**
 * One remote key and what it does: the key(s) drawn as small keycaps ("▲" "▼", "OK", "Back") followed by plain text
 * ("Change channel"). Never focusable and deliberately not shaped like a button (no pill, no outline ring): it explains
 * the remote, it is not something to select.
 */
@Immutable
data class KeyHint(val keys: List<String>, val label: String)

/** A single key cap: the key's symbol or name on a small, square-ish raised key. */
@Composable
fun Keycap(key: String, style: TextStyle, modifier: Modifier = Modifier) {
    val c = Telly.colors
    val radius = Telly.radius.xs
    val edge = with(LocalDensity.current) { KEYCAP_EDGE.toPx() }
    // At least as wide as it is tall, so a single arrow reads as a key, not a sliver.
    val minWidth = with(LocalDensity.current) { (if (style.lineHeight.isSp) style.lineHeight else style.fontSize).toDp() }
    Text(
        text = key,
        style = style.copy(fontWeight = FontWeight.Bold),
        color = c.textPrimary,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .widthIn(min = minWidth)
            .drawBehind {
                // A key seen slightly from above: the cap, with a darker lower edge (depth), no outline ring.
                val r = CornerRadius(radius.toPx())
                drawRoundRect(c.outlineStrong, cornerRadius = r)
                drawRoundRect(c.surfaceHigh, size = Size(size.width, size.height - edge), cornerRadius = r, topLeft = Offset.Zero)
            }
            .padding(start = Telly.spacing.sm, end = Telly.spacing.sm, top = Telly.spacing.xxs, bottom = Telly.spacing.xxs + KEYCAP_EDGE),
    )
}

/** Keycaps + plain text, read as one phrase by screen readers ("▲ ▼ Change channel"). */
@Composable
fun KeyHintItem(hint: KeyHint, modifier: Modifier = Modifier, style: TextStyle = Telly.type.bodyStrong) {
    val description = (hint.keys + hint.label).joinToString(" ")
    Row(
        modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
    ) {
        for (k in hint.keys) Keycap(k, style)
        Text(
            text = hint.label,
            style = style,
            color = Telly.colors.textPrimary,
            maxLines = 2,
            modifier = Modifier.padding(start = Telly.spacing.xs),
        )
    }
}

/** Hints that wrap onto a second line on narrow canvases (640 dp) or in longer languages instead of being cut. */
@Composable
fun KeyHintRow(
    hints: List<KeyHint>,
    modifier: Modifier = Modifier,
    style: TextStyle = Telly.type.bodyStrong,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(Telly.spacing.xl),
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        for (h in hints) KeyHintItem(h, style = style)
    }
}

/** "▲ ▼  Change channel". */
@Composable
fun zapHint(): KeyHint = KeyHint(listOf("▲", "▼"), stringResource(TvR.string.tv_hint_change_channel))

/** "OK  Try again" (failed channel). */
@Composable
fun retryHint(): KeyHint = KeyHint(listOf(KEY_OK), stringResource(TvR.string.tv_hint_try_again))

/** "Back  Close". */
@Composable
fun backCloseHint(): KeyHint = KeyHint(listOf(stringResource(TvR.string.tv_key_back)), stringResource(TvR.string.tv_hint_close))

/** What D-pad Left does in fullscreen, written for the viewer's own mapping; null when it does nothing. */
@Composable
fun leftKeyHint(settings: AppSettings): KeyHint? = when (settings.dpadLeftAction) {
    RemoteAction.NONE -> null
    RemoteAction.OPEN_CHANNEL_LIST -> KeyHint(listOf("◀"), stringResource(TvR.string.tv_hint_channel_list))
    else -> KeyHint(listOf("◀"), remoteActionLabel(settings.dpadLeftAction))
}

/** What D-pad Right does in fullscreen; null when it does nothing. */
@Composable
fun rightKeyHint(settings: AppSettings): KeyHint? = when (settings.dpadRightAction) {
    RemoteAction.NONE -> null
    RemoteAction.OPEN_QUICK_ACTIONS -> KeyHint(listOf("▶"), stringResource(TvR.string.tv_hint_options))
    else -> KeyHint(listOf("▶"), remoteActionLabel(settings.dpadRightAction))
}

/**
 * What holding OK does on a channel; null when it does nothing. With the default (favourite) mapping the text follows
 * the channel: "Hold to add to Favorites" or "Hold to remove from Favorites".
 */
@Composable
fun holdOkHint(settings: AppSettings, isFavorite: Boolean = false): KeyHint? = when (settings.longPressOkAction) {
    RemoteAction.NONE -> null
    RemoteAction.TOGGLE_FAVORITE -> KeyHint(
        listOf(KEY_OK),
        stringResource(if (isFavorite) TvR.string.tv_hint_hold_remove_favorite else TvR.string.tv_hint_hold_add_favorite),
    )
    else -> KeyHint(listOf(KEY_OK), stringResource(TvR.string.tv_hint_hold_action, remoteActionLabel(settings.longPressOkAction)))
}

/** The key that opens Options in fullscreen with the viewer's mapping ("▶", "Menu" or "◀"), or null when none does. */
@Composable
fun optionsKey(settings: AppSettings): String? = when (RemoteAction.OPEN_QUICK_ACTIONS) {
    settings.dpadRightAction -> "▶"
    settings.menuAction -> stringResource(TvR.string.tv_key_menu)
    settings.dpadLeftAction -> "◀"
    else -> null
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

/** The OK key's own label: Latin in every language, as printed on remotes. */
const val KEY_OK = "OK"

private val KEYCAP_EDGE = 3.dp
