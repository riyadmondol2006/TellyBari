package com.riyadm.tellybari.feature.tv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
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
import com.riyadm.tellybari.core.ui.text.Labels
import com.riyadm.tellybari.feature.tv.components.KeyHintRow
import kotlinx.coroutines.delay

/**
 * "This channel is not working" over the (black) video. Deliberately has **no buttons**: the remote works exactly as
 * in fullscreen and the panel says so with large key chips ("OK  Try again", "▲ ▼  Change channel", "◀  Channel list",
 * "▶  Options"). In Simple Mode a countdown says when the next channel will be tried; any key cancels it.
 */
@Composable
fun FailedChannelPanel(
    channel: Channel,
    kind: FailureKind,
    hints: List<String>,
    autoSkipAt: Long?,
    modifier: Modifier = Modifier,
) {
    val c = Telly.colors
    BoxWithConstraints(modifier.fillMaxSize().fullScrim(c.scrimStrong), contentAlignment = Alignment.Center) {
        // 1280 x 720 at xhdpi is a 640 x 360 dp canvas: drop the icon and the explanatory line there.
        val compact = maxHeight < COMPACT_HEIGHT
        Column(
            Modifier
                .widthIn(max = 820.dp)
                .padding(horizontal = Telly.spacing.tvSafeHorizontal, vertical = Telly.spacing.tvSafeVertical),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) Telly.spacing.sm else Telly.spacing.md),
        ) {
            Text(
                text = "${channel.number}  ${channel.name}",
                style = Telly.type.title,
                color = c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!compact) {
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
            if (!compact) {
                Text(
                    text = stringResource(R.string.playback_error_hint),
                    style = Telly.type.body,
                    color = c.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            if (autoSkipAt != null) AutoSkipCountdown(autoSkipAt)
            KeyHintRow(
                hints = hints,
                style = Telly.type.title,
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md, Alignment.CenterHorizontally),
                modifier = Modifier.padding(top = Telly.spacing.sm),
            )
        }
    }
}

/** "Going to the next channel in 4…" + "Press any button to stay". Ticks every 200 ms so the number never lags. */
@Composable
private fun AutoSkipCountdown(at: Long) {
    val c = Telly.colors
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(at) {
        while (true) {
            now = System.currentTimeMillis()
            delay(200)
        }
    }
    val seconds = ((at - now + 999) / 1000).coerceAtLeast(0).toInt()
    Column(
        Modifier
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .background(c.surfaceHigh, RoundedCornerShape(Telly.radius.lg))
            .border(2.dp, c.focus, RoundedCornerShape(Telly.radius.lg))
            .padding(horizontal = Telly.spacing.xl, vertical = Telly.spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.auto_skip_countdown, seconds),
            style = Telly.type.headline,
            color = c.textPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.auto_skip_cancel_hint),
            style = Telly.type.bodyStrong,
            color = c.textPrimary,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * What stays on screen after Back on a failed channel: never a blank black screen, but a small strip at the top saying
 * the channel is not available and which keys lead on ("Channel not available · ▲ ▼ Change channel · ◀ Channel list").
 */
@Composable
fun FailedChannelStrip(channel: Channel, hints: List<String>, modifier: Modifier = Modifier) {
    val c = Telly.colors
    val shape = RoundedCornerShape(Telly.radius.pill)
    Box(
        modifier
            .fillMaxSize()
            .padding(horizontal = Telly.spacing.tvSafeHorizontal, vertical = Telly.spacing.tvSafeVertical),
        contentAlignment = Alignment.TopCenter,
    ) {
        Row(
            Modifier
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .background(c.surface, shape)
                .border(1.dp, c.outlineStrong, shape)
                .padding(horizontal = Telly.spacing.xl, vertical = Telly.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        ) {
            Icon(TellyIcons.TvOff, contentDescription = null, tint = c.warning, modifier = Modifier.size(24.dp))
            Text(
                text = (listOf("${channel.number}  " + stringResource(R.string.channel_failed_short)) + hints).joinToString("   ·   "),
                style = Telly.type.bodyStrong,
                color = c.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val COMPACT_HEIGHT = 450.dp
