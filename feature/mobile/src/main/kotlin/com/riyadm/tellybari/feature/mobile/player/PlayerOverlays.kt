package com.riyadm.tellybari.feature.mobile.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ErrorPanel
import com.riyadm.tellybari.core.designsystem.component.LiveBadge
import com.riyadm.tellybari.core.designsystem.component.ProgramProgressBar
import com.riyadm.tellybari.core.designsystem.component.QualityBadge
import com.riyadm.tellybari.core.designsystem.component.ScrimEdge
import com.riyadm.tellybari.core.designsystem.component.TellyButton
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.component.fullScrim
import com.riyadm.tellybari.core.designsystem.component.videoScrim
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.NowNext
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.text.Labels
import com.riyadm.tellybari.core.ui.watch.ChannelBanner
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.common.guideZone
import com.riyadm.tellybari.feature.mobile.common.minutesLeft
import com.riyadm.tellybari.feature.mobile.common.redactUrl
import com.riyadm.tellybari.feature.mobile.common.rememberTimeFormatter
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Current time, refreshed every [periodMs] (program progress, minutes left). */
@Composable
fun rememberNow(periodMs: Long = 30_000L): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(periodMs)
            value = System.currentTimeMillis()
        }
    }
    return now
}

/** Connecting / loading / paused indicator in the middle of the video. */
@Composable
fun PlaybackStatus(playback: PlaybackState, channel: Channel?, compact: Boolean, modifier: Modifier = Modifier) {
    val label = when (playback) {
        is PlaybackState.Connecting -> stringResource(
            if (playback.streamIndex > 0) UiR.string.playback_trying_alternative else UiR.string.playback_connecting,
        )
        is PlaybackState.Buffering -> stringResource(UiR.string.playback_buffering)
        else -> null
    }
    val c = Telly.colors
    if (label != null && channel != null) {
        Box(
            modifier
                .background(c.scrim, RoundedCornerShape(Telly.radius.lg))
                .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.md),
        ) {
            TellyLoadingIndicator(size = if (compact) 32.dp else 44.dp, label = label)
        }
    } else if (playback is PlaybackState.Playing && playback.isPaused) {
        Row(
            modifier
                .background(c.scrim, RoundedCornerShape(Telly.radius.pill))
                .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        ) {
            Icon(TellyIcons.Pause, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(20.dp))
            Text(stringResource(UiR.string.playback_paused), style = Telly.type.bodyStrong, color = c.textPrimary)
        }
    }
}

/** Channel banner after a channel change: number, logo, name, LIVE, now/next (or "unavailable"), first-run hint. */
@Composable
fun ChannelBannerOverlay(banner: ChannelBanner, nowNext: NowNext, settings: AppSettings, fullscreen: Boolean) {
    val c = Telly.colors
    val channel = banner.channel
    val fmt = rememberTimeFormatter(settings.guideZone())
    val now = rememberNow()
    val program = nowNext.now?.takeIf { it.isLiveAt(now) }
    val insets = if (fullscreen) {
        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
    } else {
        Modifier
    }
    Box(
        Modifier
            .fillMaxWidth()
            .videoScrim(ScrimEdge.Bottom, c.scrimStrong),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(insets)
                .padding(
                    start = Telly.spacing.lg,
                    end = Telly.spacing.lg,
                    top = if (fullscreen) Telly.spacing.xxxl else Telly.spacing.xl,
                    bottom = if (fullscreen) Telly.spacing.lg else Telly.spacing.sm,
                ),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
            ) {
                Text(
                    text = channel.number.toString(),
                    style = if (fullscreen) Telly.type.channelNumberHero else Telly.type.headline,
                    color = c.textPrimary,
                    maxLines = 1,
                )
                ChannelLogo(url = channel.logoUrl, name = channel.name, size = if (fullscreen) 56.dp else 36.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = channel.name,
                        style = if (fullscreen) Telly.type.headline else Telly.type.title,
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    if (fullscreen) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LiveBadge()
                            channel.qualityLabel?.let { QualityBadge(it) }
                        }
                    }
                }
                if (!fullscreen) LiveBadge()
            }
            if (program != null) {
                Text(
                    text = stringResource(UiR.string.program_now) + "  " + program.title + "   " +
                        stringResource(UiR.string.program_time_range, fmt.time(program.startMillis), fmt.time(program.endMillis)),
                    style = Telly.type.body,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (fullscreen) {
                    ProgramProgressBar(progress = program.progressAt(now), modifier = Modifier.widthIn(max = 480.dp))
                    nowNext.next?.let { next ->
                        Text(
                            text = stringResource(UiR.string.program_next) + "  " + next.title + "   " + fmt.time(next.startMillis),
                            style = Telly.type.caption,
                            color = c.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else if (settings.epgEnabled) {
                Text(
                    text = stringResource(UiR.string.program_unavailable),
                    style = Telly.type.caption,
                    color = c.textSecondary,
                    maxLines = 1,
                )
            }
            if (banner.showHint) {
                Text(
                    text = stringResource(UiR.string.hint_touch),
                    style = Telly.type.bodyStrong,
                    color = c.accentBright,
                    maxLines = 3,
                )
            }
        }
    }
}

/** Failure over the video: plain-language reason + large Try again / Next channel. */
@Composable
fun PlaybackErrorOverlay(kind: FailureKind, fullscreen: Boolean, onRetry: () -> Unit, onNext: () -> Unit) {
    val c = Telly.colors
    val title = stringResource(Labels.failureMessage(kind))
    val icon = if (kind == FailureKind.NO_NETWORK) TellyIcons.WifiOff else TellyIcons.Warning
    Box(
        Modifier
            .fillMaxSize()
            .fullScrim(c.scrimStrong),
        contentAlignment = Alignment.Center,
    ) {
        if (fullscreen) {
            ErrorPanel(
                title = title,
                message = stringResource(UiR.string.playback_error_hint),
                primaryActionLabel = stringResource(UiR.string.action_retry),
                onPrimaryAction = onRetry,
                secondaryActionLabel = stringResource(UiR.string.action_next_channel),
                onSecondaryAction = onNext,
                icon = icon,
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .verticalScroll(rememberScrollState()),
            )
        } else {
            Column(
                Modifier
                    .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.sm)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
            ) {
                Icon(icon, contentDescription = null, tint = c.warning, modifier = Modifier.size(28.dp))
                Text(
                    text = title,
                    style = Telly.type.bodyStrong,
                    color = c.textPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm)) {
                    TellyButton(text = stringResource(UiR.string.action_retry), onClick = onRetry, style = TellyButtonStyle.Primary)
                    TellyButton(text = stringResource(UiR.string.action_next_channel), onClick = onNext, style = TellyButtonStyle.Secondary)
                }
            }
        }
    }
}

/** Level pill while dragging for brightness or volume. */
@Composable
fun AdjustIndicator(zone: GestureZone, level: Float, modifier: Modifier = Modifier) {
    val c = Telly.colors
    val percent = (level * 100).roundToInt()
    val text = when (zone) {
        GestureZone.BRIGHTNESS -> stringResource(R.string.mobile_brightness, percent)
        else -> stringResource(R.string.mobile_volume, percent)
    }
    Column(
        modifier
            .background(c.scrimStrong, RoundedCornerShape(Telly.radius.lg))
            .padding(horizontal = Telly.spacing.xl, vertical = Telly.spacing.lg)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
    ) {
        if (zone == GestureZone.BRIGHTNESS) {
            SunGlyph(color = c.textPrimary, modifier = Modifier.size(32.dp))
        } else {
            Icon(TellyIcons.Volume, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(32.dp))
        }
        Text(text, style = Telly.type.bodyStrong, color = c.textPrimary)
        val accent = c.accentBright
        val track = c.outlineStrong
        Canvas(
            Modifier
                .width(140.dp)
                .height(6.dp),
        ) {
            val r = CornerRadius(size.height / 2f)
            drawRoundRect(track, cornerRadius = r)
            drawRoundRect(accent, size = Size(size.width * level.coerceIn(0f, 1f), size.height), cornerRadius = r)
        }
    }
}

/** Simple sun (brightness) glyph; the icon set has no brightness icon. Decorative. */
@Composable
private fun SunGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.2f
        val stroke = size.minDimension * 0.08f
        drawCircle(color, radius = r, center = Offset(cx, cy), style = Stroke(stroke))
        for (i in 0 until 8) {
            val a = (i * PI / 4).toFloat()
            val inner = r + stroke * 1.6f
            val outer = size.minDimension * 0.46f
            drawLine(
                color = color,
                start = Offset(cx + cos(a) * inner, cy + sin(a) * inner),
                end = Offset(cx + cos(a) * outer, cy + sin(a) * outer),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** Optional technical overlay ("Show playback details on screen"). Stream address shown without credentials/query. */
@Composable
fun DiagnosticsOverlay(vm: WatchViewModel, modifier: Modifier = Modifier) {
    val d by vm.diagnostics.collectAsStateWithLifecycle()
    val c = Telly.colors
    val lines = diagnosticsLines(d)
    Column(
        modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Start))
            .padding(Telly.spacing.sm)
            .background(c.scrimStrong, RoundedCornerShape(Telly.radius.sm))
            .padding(Telly.spacing.sm)
            .widthIn(max = 320.dp),
    ) {
        for ((label, value) in lines) {
            Text("$label: $value", style = Telly.type.label, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Label/value pairs for the diagnostics overlay and page. Only measured values; unknown = "None". */
@Composable
fun diagnosticsLines(d: com.riyadm.tellybari.core.playback.PlaybackDiagnostics): List<Pair<String, String>> {
    val none = stringResource(UiR.string.diag_none)
    return listOf(
        stringResource(UiR.string.diag_source) to (redactUrl(d.streamUrl) ?: none),
        stringResource(UiR.string.diag_attempt) to
            if (d.streamCount > 0) "${d.streamIndex + 1}/${d.streamCount} · ${d.attempt + 1}" else none,
        stringResource(UiR.string.diag_startup) to (d.lastStartupLatencyMs?.let { "$it ms" } ?: none),
        stringResource(UiR.string.diag_resolution) to (d.resolution ?: none),
        stringResource(UiR.string.diag_codecs) to listOfNotNull(d.videoCodec, d.audioCodec).joinToString(" / ").ifEmpty { none },
        stringResource(UiR.string.diag_bitrate) to (d.bitrateEstimate?.let { "${it / 1000} kbit/s" } ?: none),
        stringResource(UiR.string.diag_buffer) to "${d.bufferedMs / 100 / 10.0} s",
        stringResource(UiR.string.diag_dropped) to d.droppedFrames.toString(),
        stringResource(UiR.string.diag_last_error) to (d.lastErrorKind?.name ?: none),
    )
}

/** Minutes until the sleep timer fires, refreshed every 15 s; null when off. */
@Composable
fun sleepMinutesLeft(endsAt: Long?): Int? {
    if (endsAt == null) return null
    val now = rememberNow(15_000L)
    return minutesLeft(endsAt, now)
}

@Composable
fun SleepRemainingText(endsAt: Long?, modifier: Modifier = Modifier) {
    val minutes = sleepMinutesLeft(endsAt) ?: return
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xs)) {
        Icon(TellyIcons.SleepTimer, contentDescription = null, tint = Telly.colors.textPrimary, modifier = Modifier.size(18.dp))
        Text(stringResource(UiR.string.sleep_remaining, minutes), style = Telly.type.caption, color = Telly.colors.textPrimary)
    }
}
