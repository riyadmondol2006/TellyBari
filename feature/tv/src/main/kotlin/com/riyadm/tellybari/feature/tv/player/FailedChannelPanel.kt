package com.riyadm.tellybari.feature.tv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.fullScrim
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.core.ui.text.Labels
import com.riyadm.tellybari.core.ui.text.latinStringResource
import com.riyadm.tellybari.feature.tv.components.KeyHint
import com.riyadm.tellybari.feature.tv.components.KeyHintGrid
import com.riyadm.tellybari.feature.tv.components.KeyHintItem
import kotlinx.coroutines.delay

/**
 * "This channel is not working" over the (black) video. Deliberately has **no buttons**: the remote works exactly as
 * in fullscreen and the panel says so with large key hints in a two-by-two grid ([OK] Try again, [▲][▼] Change channel,
 * [◀] Channel list, [▶] Options). When the channel is skipped automatically (Simple Mode, or reached by changing channels) a countdown
 * says when the next channel will be tried; any key cancels it.
 */
@Composable
fun FailedChannelPanel(
    channel: Channel,
    kind: FailureKind,
    hints: List<KeyHint>,
    /** Seconds until the next channel is tried automatically, or null. */
    autoSkipSeconds: Int?,
    modifier: Modifier = Modifier,
) {
    val c = Telly.colors
    BoxWithConstraints(modifier.fillMaxSize().fullScrim(c.scrimStrong), contentAlignment = Alignment.Center) {
        // 1280 x 720 at xhdpi is a 640 x 360 dp canvas: smaller type, no icon and no explanatory line there.
        val compact = maxHeight < COMPACT_HEIGHT
        // Extra large text takes as much room as a shorter screen: leave out the icon and the explanatory line (the key
        // hints say the same), keeping the large type (TV review 4, M3).
        val dropExtras = compact || maxHeight / Telly.textScale < COMPACT_HEIGHT
        Column(
            Modifier
                .widthIn(max = 820.dp)
                .padding(horizontal = Telly.spacing.tvSafeHorizontal, vertical = if (compact) Telly.spacing.sm else Telly.spacing.tvSafeVertical),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) Telly.spacing.sm else Telly.spacing.md),
        ) {
            Text(
                text = "${channel.number}  ${channel.name}",
                style = if (compact) Telly.type.bodyStrong else Telly.type.title,
                color = c.textSecondary,
                maxLines = 2,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
            if (!dropExtras) {
                Box(Modifier.size(72.dp).background(c.surfaceRaised, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (kind == FailureKind.NO_NETWORK) TellyIcons.WifiOff else TellyIcons.TvOff,
                        contentDescription = null,
                        tint = c.warning,
                        modifier = Modifier.size(36.dp),
                    )
                }
            }
            Text(
                text = stringResource(Labels.failureMessage(kind)),
                style = if (compact) Telly.type.headline else Telly.type.display,
                color = c.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            if (!dropExtras) {
                Text(
                    text = stringResource(R.string.playback_error_hint),
                    style = Telly.type.body,
                    color = c.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            if (autoSkipSeconds != null) AutoSkipCountdown(autoSkipSeconds, compact)
            // Two by two, so no key is left alone on a line of its own.
            KeyHintGrid(
                hints = hints,
                style = if (compact) Telly.type.bodyStrong else Telly.type.title,
                modifier = Modifier.padding(top = Telly.spacing.sm),
            )
        }
    }
}

/**
 * "Going to the next channel in 4…" + "Press any button to stay", with a bar that empties as the time runs out. Not a
 * button: a plain panel without the focus ring's colour or outline (TV review 4, L8).
 */
@Composable
private fun AutoSkipCountdown(seconds: Int, compact: Boolean) {
    val c = Telly.colors
    Column(
        Modifier
            .width(IntrinsicSize.Max)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .background(c.surfaceHigh, RoundedCornerShape(Telly.radius.lg))
            .padding(horizontal = Telly.spacing.xl, vertical = Telly.spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = latinStringResource(R.string.auto_skip_countdown, seconds),
            style = if (compact) Telly.type.title else Telly.type.headline,
            color = c.textPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.auto_skip_cancel_hint),
            style = Telly.type.bodyStrong,
            color = c.textPrimary,
            textAlign = TextAlign.Center,
        )
        // Time left, as a bar that empties (decoration: the text above says the seconds).
        val left = (seconds.toFloat() / AUTO_SKIP_SECONDS).coerceIn(0f, 1f)
        Box(
            Modifier
                .padding(top = Telly.spacing.sm, bottom = Telly.spacing.xs)
                .fillMaxWidth()
                .height(COUNTDOWN_BAR_HEIGHT)
                .clearAndSetSemantics { }
                .background(c.outline, CircleShape),
        ) {
            Box(Modifier.fillMaxWidth(left).fillMaxHeight().background(c.textSecondary, CircleShape))
        }
    }
}

private const val AUTO_SKIP_SECONDS = (WatchViewModel.AUTO_SKIP_DELAY_MS / 1000).toInt()
private val COUNTDOWN_BAR_HEIGHT = 8.dp

/**
 * What stays on screen after Back on a failed channel: never a blank black screen, but a small strip at the top left
 * saying the channel is not available and which keys lead on ("Channel not available · [OK] Try again · [▲][▼] Change
 * channel · [◀] Channel list"). It keeps clear of the top-right corner, where typed channel numbers appear.
 */
@Composable
fun FailedChannelStrip(channel: Channel, hints: List<KeyHint>, modifier: Modifier = Modifier) {
    val c = Telly.colors
    val shape = RoundedCornerShape(Telly.radius.lg)
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .padding(horizontal = Telly.spacing.tvSafeHorizontal, vertical = Telly.spacing.tvSafeVertical),
        contentAlignment = Alignment.TopStart,
    ) {
        Row(
            Modifier
                .widthIn(max = maxWidth * STRIP_WIDTH_FRACTION)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .background(c.surface, shape)
                .border(1.dp, c.outlineStrong, shape)
                .padding(horizontal = Telly.spacing.xl, vertical = Telly.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        ) {
            Icon(TellyIcons.TvOff, contentDescription = null, tint = c.warning, modifier = Modifier.size(24.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${channel.number}  " + stringResource(R.string.channel_failed_short),
                    style = Telly.type.bodyStrong,
                    color = c.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                for (h in hints) KeyHintItem(h, style = Telly.type.bodyStrong)
            }
        }
    }
}

private val COMPACT_HEIGHT = 450.dp
private const val STRIP_WIDTH_FRACTION = 0.62f

/**
 * Whole seconds left until [autoSkipAt] (epoch millis), updated five times a second; null when no skip is pending.
 * Ends at 0, so it never ticks on after the ViewModel has moved on.
 */
@Composable
fun rememberAutoSkipSeconds(autoSkipAt: Long?): Int? {
    var seconds by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(autoSkipAt) {
        if (autoSkipAt == null) {
            seconds = null
            return@LaunchedEffect
        }
        while (true) {
            val left = ((autoSkipAt - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0).toInt()
            seconds = left
            if (left == 0) break
            delay(200)
        }
    }
    return seconds?.takeIf { autoSkipAt != null }
}
