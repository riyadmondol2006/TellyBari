package com.riyadm.tellybari.feature.tv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.LiveBadge
import com.riyadm.tellybari.core.designsystem.component.ProgramProgressBar
import com.riyadm.tellybari.core.designsystem.component.QualityBadge
import com.riyadm.tellybari.core.designsystem.component.ScrimEdge
import com.riyadm.tellybari.core.designsystem.component.TellyBadge
import com.riyadm.tellybari.core.designsystem.component.TellyBadgeTone
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.component.VideoScrim
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.NowNext
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.text.latinStringResource
import com.riyadm.tellybari.feature.tv.components.KeyHint
import com.riyadm.tellybari.feature.tv.components.KeyHintRow
import com.riyadm.tellybari.feature.tv.components.Keycap
import com.riyadm.tellybari.feature.tv.components.TvTimeFormat
import com.riyadm.tellybari.feature.tv.R as TvR

/** Quality to show: what the decoder actually reports while playing, otherwise what the playlist declares. */
fun displayQuality(channel: Channel, playback: PlaybackState): String? {
    val decoded = (playback as? PlaybackState.Playing)
        ?.takeIf { it.channel.id == channel.id }
        ?.video?.qualityLabel?.takeIf { it.isNotEmpty() }
    return decoded ?: channel.qualityLabel?.takeIf { it.isNotBlank() }
}

/**
 * The channel banner shown after every channel change: number, logo, name, LIVE (only while playing), quality, what is on now and next,
 * notes the playlist declares, and on first launch the remote hint ([remoteHints]). Bottom-aligned inside the TV safe
 * area over a video scrim; never takes focus. In Simple Mode the text sits on a solid strong scrim, so the larger
 * now / next lines stay readable over bright video.
 *
 * [lineupLabel] ("Showing: News") is set while Up/Down follow a filtered list, so channels outside it never seem to
 * have vanished. [simpleModeTipKey] adds the one-line pointer to Simple Mode ("Bigger and simpler: [▶] Options › Simple
 * Mode") as the last line.
 */
@Composable
fun ChannelBannerView(
    channel: Channel,
    nowNext: NowNext,
    playback: PlaybackState,
    showHint: Boolean,
    nowMillis: Long,
    times: TvTimeFormat,
    modifier: Modifier = Modifier,
    lineupLabel: String? = null,
    remoteHints: List<KeyHint> = emptyList(),
    simpleModeTipKey: String? = null,
) {
    val c = Telly.colors
    // Simple Mode: a solid strong scrim behind all of the banner's text (with a short soft top edge), not only the gradient.
    val band = if (Telly.simpleMode) {
        Modifier.background(Brush.verticalGradient(0f to Color.Transparent, BAND_SOFT_EDGE to c.scrimStrong, 1f to c.scrimStrong))
    } else {
        Modifier
    }
    Box(modifier.fillMaxSize()) {
        VideoScrim(ScrimEdge.Bottom, Modifier.fillMaxWidth().fillMaxHeight(0.85f).align(Alignment.BottomCenter))
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .then(band)
                .padding(horizontal = Telly.spacing.tvSafeHorizontal, vertical = Telly.spacing.tvSafeVertical)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg)) {
                val numberDescription = latinStringResource(R.string.channel_number, channel.number)
                Text(
                    text = channel.number.toString(),
                    style = Telly.type.channelNumberHero,
                    color = c.textPrimary,
                    modifier = Modifier.clearAndSetSemantics { contentDescription = numberDescription },
                )
                ChannelLogo(url = channel.logoUrl, name = channel.name, size = 72.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs)) {
                    Text(
                        text = channel.name,
                        style = Telly.type.display,
                        color = c.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        // The big number on the left already says which channel this is. LIVE only while it really
                        // plays (as on the controls bar), never while it connects or after it failed.
                        if (playback is PlaybackState.Playing && playback.channel.id == channel.id) LiveBadge()
                        // Technical detail ("1080p", "432p"): left out in Simple Mode (TV review 5, L5); Channel info has it.
                        if (!Telly.simpleMode) displayQuality(channel, playback)?.let { QualityBadge(it) }
                        ChannelNotes(channel)
                        if (lineupLabel != null) TellyBadge(lineupLabel, icon = TellyIcons.ChannelList, tone = TellyBadgeTone.Accent)
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs)) {
                    Text(text = times.time(nowMillis), style = Telly.type.headline, color = c.textPrimary)
                    PlaybackStatusPill(playback, channel)
                }
            }
            NowNextBlock(nowNext, nowMillis, times)
            if (showHint && remoteHints.isNotEmpty()) KeyHintRow(remoteHints)
            if (simpleModeTipKey != null) SimpleModeTip(simpleModeTipKey)
        }
    }
}

/** Share of the banner's height over which the Simple Mode band fades in at its top. */
private const val BAND_SOFT_EDGE = 0.12f

/**
 * "Bigger and simpler: [▶] Options › Simple Mode" — one plain, non-focusable line on a solid panel (so it reads the same
 * inside the banner and alone after the banner has gone). [key] is the key that opens Options with the viewer's mapping.
 */
@Composable
fun SimpleModeTip(key: String, modifier: Modifier = Modifier) {
    val c = Telly.colors
    val style = Telly.type.bodyStrong
    val prefix = stringResource(TvR.string.tv_simple_mode_tip)
    val path = stringResource(TvR.string.tv_simple_mode_tip_path)
    Row(
        modifier
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .background(c.surface, RoundedCornerShape(Telly.radius.lg))
            .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
    ) {
        Icon(TellyIcons.Accessibility, contentDescription = null, tint = c.accentBright, modifier = Modifier.size(24.dp))
        Text(text = prefix, style = style, color = c.textPrimary)
        Keycap(key, style)
        Text(text = path, style = style, color = c.textPrimary)
    }
}

@Composable
fun ChannelNotes(channel: Channel) {
    if (channel.isGeoBlocked) TellyBadge(stringResource(R.string.geo_blocked_note), icon = TellyIcons.Globe, tone = TellyBadgeTone.Warning)
    if (channel.isNot24x7) TellyBadge(stringResource(R.string.not_24_7_note), icon = TellyIcons.Clock)
}

@Composable
private fun NowNextBlock(nowNext: NowNext, nowMillis: Long, times: TvTimeFormat) {
    val c = Telly.colors
    val now = nowNext.now?.takeIf { nowMillis < it.endMillis }
    val next = nowNext.next
    if (now == null && next == null) {
        Text(text = stringResource(R.string.program_unavailable), style = Telly.type.body, color = c.textSecondary)
        return
    }
    Column(Modifier.widthIn(max = 760.dp), verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs)) {
        if (now != null) {
            ProgramLine(label = stringResource(R.string.program_now), program = now, times = times, emphasized = true)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
                ProgramProgressBar(now.progressAt(nowMillis), Modifier.weight(1f))
                val left = ((now.endMillis - nowMillis) / 60_000L).toInt().coerceAtLeast(0)
                Text(text = latinStringResource(R.string.program_minutes_left, left), style = Telly.type.caption, color = c.textSecondary)
            }
        }
        if (next != null) ProgramLine(label = stringResource(R.string.program_next), program = next, times = times, emphasized = false)
    }
}

@Composable
private fun ProgramLine(label: String, program: Program, times: TvTimeFormat, emphasized: Boolean) {
    val c = Telly.colors
    Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md), verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, style = Telly.type.label, color = c.accentBright)
        Text(
            text = stringResource(R.string.program_time_range, times.time(program.startMillis), times.time(program.endMillis)),
            style = Telly.type.caption,
            color = c.textSecondary,
        )
        Text(
            text = program.title,
            style = if (emphasized) Telly.type.bodyStrong else Telly.type.body,
            color = if (emphasized) c.textPrimary else c.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** "Connecting…", "Loading…", "Trying another source…" or "Paused"; nothing while playing normally. */
@Composable
fun PlaybackStatusPill(playback: PlaybackState, channel: Channel?, modifier: Modifier = Modifier) {
    if (channel == null || playback.channel?.id != channel.id) {
        // A new channel was tuned but the engine has not reported it yet (rapid zapping): it is connecting.
        if (channel != null) StatusPill(stringResource(R.string.playback_connecting), loading = true, modifier = modifier)
        return
    }
    when (playback) {
        is PlaybackState.Connecting -> StatusPill(
            stringResource(if (playback.streamIndex > 0) R.string.playback_trying_alternative else R.string.playback_connecting),
            loading = true,
            modifier = modifier,
        )
        is PlaybackState.Buffering -> StatusPill(stringResource(R.string.playback_buffering), loading = true, modifier = modifier)
        is PlaybackState.Playing -> if (playback.isPaused) StatusPill(stringResource(R.string.playback_paused), loading = false, modifier = modifier)
        else -> Unit
    }
}

@Composable
private fun StatusPill(text: String, loading: Boolean, modifier: Modifier = Modifier) {
    val c = Telly.colors
    Row(
        modifier
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .background(c.surfaceHigh, RoundedCornerShape(Telly.radius.pill))
            .padding(horizontal = Telly.spacing.md, vertical = Telly.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
    ) {
        if (loading && !Telly.motion.reduced) {
            TellyLoadingIndicator(size = 20.dp)
        } else if (loading) {
            // The loading indicator adds a text label under reduced motion; the pill already has one.
            Icon(TellyIcons.Clock, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(20.dp))
        } else {
            Icon(TellyIcons.Pause, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(20.dp))
        }
        Text(text = text, style = Telly.type.caption, color = c.textPrimary)
    }
}

/**
 * Digits typed on the remote, shown large in the top-right corner until committed, with "Press OK to go" under them.
 * Drawn above everything on the player (including the error panel's scrim).
 */
@Composable
fun NumberEntryView(digits: String, modifier: Modifier = Modifier) {
    val c = Telly.colors
    Box(modifier.fillMaxSize().padding(horizontal = Telly.spacing.tvSafeHorizontal, vertical = Telly.spacing.tvSafeVertical)) {
        Column(
            Modifier
                .align(Alignment.TopEnd)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .background(c.surface, RoundedCornerShape(Telly.radius.lg))
                .border(1.dp, c.outlineStrong, RoundedCornerShape(Telly.radius.lg))
                .padding(horizontal = Telly.spacing.xxl, vertical = Telly.spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = digits,
                style = Telly.type.channelNumberHero.copy(fontSize = Telly.type.channelNumberHero.fontSize * 1.3f),
                color = c.textPrimary,
            )
            Text(text = stringResource(R.string.number_entry_hint), style = Telly.type.bodyStrong, color = c.textPrimary)
        }
    }
}
