package com.riyadm.tellybari.feature.mobile.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.LiveBadge
import com.riyadm.tellybari.core.designsystem.component.ProgramProgressBar
import com.riyadm.tellybari.core.designsystem.component.QualityBadge
import com.riyadm.tellybari.core.designsystem.component.TellyBadge
import com.riyadm.tellybari.core.designsystem.component.TellyBadgeTone
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.NowNext
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.feature.mobile.channels.FavoriteToggle
import com.riyadm.tellybari.feature.mobile.common.guideZone
import com.riyadm.tellybari.feature.mobile.common.minutesLeft
import com.riyadm.tellybari.feature.mobile.common.rememberTimeFormatter
import com.riyadm.tellybari.feature.mobile.player.rememberNow

/** Picture quality to show: the real decoded size while playing, otherwise what the playlist declares. */
fun qualityOf(channel: Channel, playback: PlaybackState): String? {
    val measured = (playback as? PlaybackState.Playing)?.takeIf { it.channel.id == channel.id }?.video?.qualityLabel
    return measured?.takeIf { it.isNotEmpty() } ?: channel.qualityLabel
}

/** The tuned channel under the portrait player: number, logo, name, LIVE, quality, now/next with progress. */
@Composable
fun CurrentChannelCard(
    channel: Channel,
    nowNext: NowNext,
    playback: PlaybackState,
    settings: AppSettings,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Telly.colors
    val fmt = rememberTimeFormatter(settings.guideZone())
    val now = rememberNow()
    val program = nowNext.now?.takeIf { it.isLiveAt(now) }
    val next = nowNext.next
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.md),
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
            ChannelLogo(url = channel.logoUrl, name = channel.name, size = 56.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Telly.spacing.xxs)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm)) {
                    ChannelNumberBadge(channel.number, emphasized = true)
                    LiveBadge()
                    qualityOf(channel, playback)?.let { QualityBadge(it) }
                }
                Text(
                    text = channel.name,
                    style = Telly.type.headline,
                    color = c.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
            }
            FavoriteToggle(isFavorite = channel.isFavorite, onToggle = onToggleFavorite)
        }
        if (program != null) {
            Text(
                text = stringResource(UiR.string.program_now) + " · " +
                    stringResource(UiR.string.program_time_range, fmt.time(program.startMillis), fmt.time(program.endMillis)) +
                    " · " + stringResource(UiR.string.program_minutes_left, minutesLeft(program.endMillis, now)),
                style = Telly.type.caption,
                color = c.textSecondary,
            )
            Text(text = program.title, style = Telly.type.bodyStrong, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            ProgramProgressBar(progress = program.progressAt(now))
            if (next != null) {
                Text(
                    text = stringResource(UiR.string.program_next) + " · " + fmt.time(next.startMillis) + "  " + next.title,
                    style = Telly.type.caption,
                    color = c.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else if (settings.epgEnabled) {
            Text(text = stringResource(UiR.string.program_unavailable), style = Telly.type.body, color = c.textSecondary)
        }
        ChannelNotes(channel)
    }
}

/** Informational playlist notes as badges with text (never colour alone). */
@Composable
fun ChannelNotes(channel: Channel, modifier: Modifier = Modifier) {
    val notes = buildList {
        if (channel.isGeoBlocked) add(stringResource(UiR.string.geo_blocked_note) to TellyIcons.Globe)
        if (channel.isNot24x7) add(stringResource(UiR.string.not_24_7_note) to TellyIcons.Clock)
        if (!channel.isInPlaylist) add(stringResource(UiR.string.channel_not_in_playlist) to TellyIcons.Info)
        if (channel.isTemporarilyUnavailable) add(stringResource(UiR.string.channel_temporarily_unavailable) to TellyIcons.Warning)
    }
    if (notes.isEmpty()) return
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
    ) {
        for ((text, icon) in notes) TellyBadge(text = text, icon = icon, tone = TellyBadgeTone.Warning)
    }
}
