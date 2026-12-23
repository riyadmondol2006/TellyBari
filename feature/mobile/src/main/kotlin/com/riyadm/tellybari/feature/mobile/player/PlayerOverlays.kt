package com.riyadm.tellybari.feature.mobile.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.LiveBadge
import com.riyadm.tellybari.core.designsystem.component.ProgramProgressBar
import com.riyadm.tellybari.core.designsystem.component.QualityBadge
import com.riyadm.tellybari.core.designsystem.component.ScrimEdge
import com.riyadm.tellybari.core.designsystem.component.TellyButtonSize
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
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.common.guideZone
import com.riyadm.tellybari.feature.mobile.common.isLargeText
import com.riyadm.tellybari.feature.mobile.common.latinStringResource
import com.riyadm.tellybari.feature.mobile.common.minutesLeft
import com.riyadm.tellybari.feature.mobile.common.redactUrl
import com.riyadm.tellybari.feature.mobile.common.rememberTimeFormatter
import com.riyadm.tellybari.feature.mobile.live.isPlaying
import com.riyadm.tellybari.feature.mobile.live.qualityOf
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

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

/**
 * Channel banner after a channel change: number, logo, name (up to two lines), LIVE while the channel plays, now/next
 * (or "unavailable"), first-run hint. With [hintOnly] (the channel card under the video already shows the channel)
 * only the first-run hint is shown.
 */
@Composable
fun ChannelBannerOverlay(
    banner: ChannelBanner,
    nowNext: NowNext,
    playback: PlaybackState,
    settings: AppSettings,
    fullscreen: Boolean,
    hintOnly: Boolean = false,
) {
    val c = Telly.colors
    if (hintOnly) {
        if (banner.showHint) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .videoScrim(ScrimEdge.Bottom, c.scrimStrong)
                    .padding(start = Telly.spacing.lg, end = Telly.spacing.lg, top = Telly.spacing.xl, bottom = Telly.spacing.sm),
            ) {
                Text(
                    text = stringResource(GestureTexts.hint(settings)),
                    style = Telly.type.bodyStrong,
                    color = c.accentBright,
                    maxLines = 4,
                )
            }
        }
        return
    }
    val channel = banner.channel
    val playing = isPlaying(channel, playback)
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
                        // Two lines: with large text one line cut even short names ("Demo Ne…").
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    if (fullscreen) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (playing) LiveBadge()
                            // No technical badges in Simple Mode ("1080p").
                            if (!Telly.simpleMode) qualityOf(channel, playback)?.let { QualityBadge(it) }
                        }
                    }
                }
                if (!fullscreen && playing) LiveBadge()
            }
            if (program != null) {
                // The time goes after the title only when both fit on the line: never "Cartoon Time 8:30 …".
                val nowTitle = stringResource(UiR.string.program_now) + "  " + program.title
                val range = stringResource(UiR.string.program_time_range, fmt.time(program.startMillis), fmt.time(program.endMillis))
                OneLine(
                    full = "$nowTitle   $range",
                    short = nowTitle,
                    style = Telly.type.body,
                    color = c.textPrimary,
                )
                if (fullscreen) {
                    ProgramProgressBar(progress = program.progressAt(now), modifier = Modifier.widthIn(max = 480.dp))
                    nowNext.next?.let { next ->
                        val nextTitle = stringResource(UiR.string.program_next) + "  " + next.title
                        OneLine(
                            full = nextTitle + "   " + fmt.time(next.startMillis),
                            short = nextTitle,
                            style = Telly.type.caption,
                            color = c.textSecondary,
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
                    text = stringResource(GestureTexts.hint(settings)),
                    style = Telly.type.bodyStrong,
                    color = c.accentBright,
                    maxLines = 4,
                )
            }
        }
    }
}

/**
 * One line of the banner: [full] when it fits on one line, otherwise [short] (cut with "…" only if even that is too
 * long), so a trailing time is left out whole instead of being cut ("8:30 …").
 */
@Composable
private fun OneLine(full: String, short: String, style: TextStyle, color: Color) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val maxPx = constraints.maxWidth.coerceAtLeast(1)
        val fits = remember(full, style, maxPx) {
            measurer.measure(full, style, maxLines = 1, constraints = Constraints(maxWidth = maxPx)).hasVisualOverflow.not()
        }
        Text(
            text = if (fits) full else short,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Whole seconds until [autoSkipAt] (epoch millis), refreshed every 250 ms; null when no skip is pending. */
@Composable
fun rememberSecondsUntil(autoSkipAt: Long?): Int? {
    if (autoSkipAt == null) return null
    val seconds by produceState(AutoSkip.secondsLeft(autoSkipAt, System.currentTimeMillis()), autoSkipAt) {
        while (true) {
            value = AutoSkip.secondsLeft(autoSkipAt, System.currentTimeMillis())
            if (value <= 0) break
            delay(250)
        }
    }
    return seconds
}

/** Pure countdown maths for the Simple Mode automatic skip. */
object AutoSkip {
    /** Seconds shown in "Going to the next channel in N…": rounded up, never below 0. */
    fun secondsLeft(autoSkipAt: Long, now: Long): Int = ((autoSkipAt - now + 999) / 1000).toInt().coerceAtLeast(0)
}

/**
 * Failure over the video: plain-language reason, the Simple Mode countdown ("Going to the next channel in 5…",
 * "Tap to stay" — any touch cancels it, see MobileApp), and Try again / Next channel / Channel list.
 * Fullscreen: a centred panel with stacked full-width buttons. Inline (small video): a compact, scrollable version.
 */
@Composable
fun PlaybackErrorOverlay(
    kind: FailureKind,
    fullscreen: Boolean,
    autoSkipAt: Long?,
    onRetry: () -> Unit,
    onNext: () -> Unit,
    onChannelList: () -> Unit,
) {
    val c = Telly.colors
    // Large text on the small inline video: only the short message and the countdown fit; the actions are then in
    // the channel card under the video (Try again, Channel list, and its Next button).
    val compactInline = !fullscreen && isLargeText()
    val title = stringResource(if (compactInline) UiR.string.channel_failed_short else Labels.failureMessage(kind))
    val icon = if (kind == FailureKind.NO_NETWORK) TellyIcons.WifiOff else TellyIcons.Warning
    val seconds = rememberSecondsUntil(autoSkipAt)
    val countdown = seconds?.let { latinStringResource(UiR.string.auto_skip_countdown, it.coerceAtLeast(1)) }
    val retry = stringResource(UiR.string.action_retry)
    val next = stringResource(UiR.string.action_next_channel)
    val list = stringResource(R.string.mobile_channel_list_button)
    Box(
        Modifier
            .fillMaxSize()
            .fullScrim(c.scrimStrong),
        contentAlignment = Alignment.Center,
    ) {
        if (fullscreen) {
            // A phone held sideways is short: with large text the icon goes next to the title and the three buttons
            // share rows, so all of them are on screen without scrolling (stacked, the last one was cut at 2.0).
            BoxWithConstraints(Modifier.windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.Center) {
                val short = maxHeight < SHORT_ERROR_PANEL_HEIGHT && isLargeText()
                val retryButton = @Composable { m: Modifier ->
                    MobileButton(text = retry, icon = TellyIcons.Refresh, onClick = onRetry, size = TellyButtonSize.Large, modifier = m)
                }
                val nextButton = @Composable { m: Modifier ->
                    MobileButton(
                        text = next,
                        icon = TellyIcons.NextChannel,
                        onClick = onNext,
                        style = TellyButtonStyle.Secondary,
                        size = TellyButtonSize.Large,
                        modifier = m,
                    )
                }
                val listButton = @Composable { m: Modifier ->
                    MobileButton(
                        text = list,
                        icon = TellyIcons.ChannelList,
                        onClick = onChannelList,
                        style = TellyButtonStyle.Secondary,
                        size = TellyButtonSize.Large,
                        modifier = m,
                    )
                }
                val titleText = @Composable {
                    Text(
                        text = title,
                        style = Telly.type.headline,
                        color = c.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics {
                            heading()
                            liveRegion = LiveRegionMode.Polite
                        },
                    )
                }
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .widthIn(max = if (short) SHORT_ERROR_PANEL_WIDTH else 480.dp)
                        .padding(if (short) Telly.spacing.lg else Telly.spacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
                ) {
                    if (short) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                        ) {
                            Icon(icon, contentDescription = null, tint = c.warning, modifier = Modifier.size(36.dp))
                            titleText()
                        }
                    } else {
                        Box(
                            Modifier
                                .size(72.dp)
                                .background(c.surfaceRaised, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(icon, contentDescription = null, tint = c.warning, modifier = Modifier.size(36.dp))
                        }
                        titleText()
                    }
                    Text(
                        stringResource(UiR.string.playback_error_hint),
                        style = Telly.type.body,
                        color = c.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                    if (countdown != null) AutoSkipNotice(countdown, large = true)
                    if (short) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
                        ) {
                            retryButton(Modifier)
                            nextButton(Modifier)
                            listButton(Modifier)
                        }
                    } else {
                        retryButton(Modifier.fillMaxWidth())
                        nextButton(Modifier.fillMaxWidth())
                        listButton(Modifier.fillMaxWidth())
                    }
                }
            }
        } else {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm)) {
                    Icon(icon, contentDescription = null, tint = c.warning, modifier = Modifier.size(28.dp))
                    Text(
                        text = title,
                        style = Telly.type.bodyStrong,
                        color = c.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (countdown != null) AutoSkipNotice(countdown, large = false)
                if (!compactInline) FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                ) {
                    MobileButton(text = retry, onClick = onRetry, size = TellyButtonSize.Regular)
                    MobileButton(text = next, onClick = onNext, style = TellyButtonStyle.Secondary, size = TellyButtonSize.Regular)
                    MobileButton(text = list, onClick = onChannelList, style = TellyButtonStyle.Secondary, size = TellyButtonSize.Regular)
                }
            }
        }
    }
}

/** "Going to the next channel in 5…" + "Tap to stay" (announced politely; any touch cancels the skip). */
@Composable
private fun AutoSkipNotice(countdown: String, large: Boolean) {
    val c = Telly.colors
    Column(
        Modifier
            .background(c.surfaceHigh, RoundedCornerShape(Telly.radius.md))
            .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.sm)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = countdown,
            style = if (large) Telly.type.title else Telly.type.bodyStrong,
            color = c.accentBright,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.mobile_tap_to_stay),
            style = if (large) Telly.type.body else Telly.type.caption,
            color = c.textPrimary,
            textAlign = TextAlign.Center,
        )
    }
}

/** Level pill while dragging for brightness or volume. */
@Composable
fun AdjustIndicator(zone: GestureZone, level: Float, modifier: Modifier = Modifier) {
    val c = Telly.colors
    val percent = (level * 100).roundToInt()
    val text = when (zone) {
        GestureZone.BRIGHTNESS -> latinStringResource(R.string.mobile_brightness, percent)
        else -> latinStringResource(R.string.mobile_volume, percent)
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
        Text(latinStringResource(UiR.string.sleep_remaining, minutes), style = Telly.type.caption, color = Telly.colors.textPrimary)
    }
}

/** Fullscreen windows lower than this (a phone held sideways) get the compact error panel at large text. */
private val SHORT_ERROR_PANEL_HEIGHT = 480.dp

/** Width of the compact error panel: room for its three buttons in one or two rows. */
private val SHORT_ERROR_PANEL_WIDTH = 760.dp
