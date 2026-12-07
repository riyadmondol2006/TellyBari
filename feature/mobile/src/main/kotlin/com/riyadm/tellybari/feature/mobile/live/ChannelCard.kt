package com.riyadm.tellybari.feature.mobile.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import com.riyadm.tellybari.core.designsystem.component.TellyButtonSize
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.NowNext
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.channels.FavoriteToggle
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.common.guideZone
import com.riyadm.tellybari.feature.mobile.common.isLargeText
import com.riyadm.tellybari.feature.mobile.common.minutesLeft
import com.riyadm.tellybari.feature.mobile.common.rememberTimeFormatter
import com.riyadm.tellybari.feature.mobile.player.rememberNow

/** Picture quality to show: the real decoded size while playing, otherwise what the playlist declares. */
fun qualityOf(channel: Channel, playback: PlaybackState): String? {
    val measured = (playback as? PlaybackState.Playing)?.takeIf { it.channel.id == channel.id }?.video?.qualityLabel
    return measured?.takeIf { it.isNotEmpty() } ?: channel.qualityLabel
}

/**
 * The tuned channel under the portrait player: number, logo, name, LIVE, quality, now/next with progress, what the
 * lineup is filtered to ("Showing: Favorites") and large labelled Previous / Next buttons.
 *
 * The buttons are always visible: when the text is too tall for the space the card is given (large fonts), the
 * information above them scrolls inside the card instead of pushing the buttons away. They also stay in the same
 * place from channel to channel: the card never gets shorter while it is shown (a channel without guide data
 * would otherwise move the buttons up, and a second tap on "Next" would land on the list below).
 */
@Composable
fun CurrentChannelCard(
    channel: Channel,
    nowNext: NowNext,
    playback: PlaybackState,
    settings: AppSettings,
    onToggleFavorite: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    filterLabel: String? = null,
    onRetry: () -> Unit = {},
    onChannelList: () -> Unit = {},
) {
    val c = Telly.colors
    val fmt = rememberTimeFormatter(settings.guideZone())
    val now = rememberNow()
    val program = nowNext.now?.takeIf { it.isLiveAt(now) }
    val next = nowNext.next
    val failedNow = (playback as? PlaybackState.Failed)?.channel?.id == channel.id
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    var stableHeight by remember(window, density) { mutableIntStateOf(0) }
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = with(density) { stableHeight.toDp() })
            .onSizeChanged { if (it.height > stableHeight) stableHeight = it.height },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(start = Telly.spacing.lg, end = Telly.spacing.lg, top = Telly.spacing.md, bottom = Telly.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
                ChannelLogo(url = channel.logoUrl, name = channel.name, size = 56.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Telly.spacing.xxs)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Telly.spacing.xxs),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        ChannelNumberBadge(channel.number, emphasized = true)
                        LiveBadge()
                        qualityOf(channel, playback)?.let { QualityBadge(it) }
                    }
                    Text(
                        text = channel.name,
                        style = Telly.type.headline,
                        color = c.textPrimary,
                        maxLines = 3,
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
                Text(
                    text = program.title,
                    style = Telly.type.bodyStrong,
                    color = c.textPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                ProgramProgressBar(progress = program.progressAt(now))
                if (next != null) {
                    Text(
                        text = stringResource(UiR.string.program_next) + " · " + fmt.time(next.startMillis) + "  " + next.title,
                        style = Telly.type.caption,
                        color = c.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else if (settings.epgEnabled) {
                Box {
                    // Invisible stand-in with the shape of the program block (now line, title, progress, next), so
                    // a channel without guide data has the same card height and the buttons do not move.
                    Column(
                        Modifier
                            .alpha(0f)
                            .clearAndSetSemantics { },
                        verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                    ) {
                        Text(" ", style = Telly.type.caption)
                        Text(" ", style = Telly.type.bodyStrong)
                        ProgramProgressBar(progress = 0f)
                        Text(" ", style = Telly.type.caption)
                    }
                    Text(text = stringResource(UiR.string.program_unavailable), style = Telly.type.body, color = c.textSecondary)
                }
            }
            ChannelNotes(channel, failedNow = failedNow)
        }
        Column {
            if (filterLabel != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Telly.spacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
                ) {
                    Icon(TellyIcons.Filter, contentDescription = null, tint = c.accentBright, modifier = Modifier.size(18.dp))
                    Text(
                        text = stringResource(UiR.string.lineup_chip_label, filterLabel),
                        style = Telly.type.bodyStrong,
                        color = c.accentBright,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (failedNow && isLargeText()) {
                // The video above is too small for these at this text size (see PlaybackErrorOverlay).
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = Telly.spacing.lg, end = Telly.spacing.lg, top = Telly.spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
                ) {
                    MobileButton(
                        text = stringResource(UiR.string.action_retry),
                        onClick = onRetry,
                        size = TellyButtonSize.Large,
                        modifier = Modifier.weight(1f),
                    )
                    MobileButton(
                        text = stringResource(R.string.mobile_channel_list_button),
                        onClick = onChannelList,
                        style = TellyButtonStyle.Secondary,
                        size = TellyButtonSize.Large,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            PreviousNextButtons(
                onPrevious = onPrevious,
                onNext = onNext,
                modifier = Modifier.padding(
                    start = Telly.spacing.lg,
                    end = Telly.spacing.lg,
                    top = Telly.spacing.sm,
                    bottom = Telly.spacing.md,
                ),
            )
        }
    }
}

/** "◀ Previous" and "Next ▶": large, labelled, side by side (stacked only if they cannot both fit). */
@Composable
fun PreviousNextButtons(onPrevious: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier) {
    val previous = stringResource(UiR.string.action_previous_channel)
    val next = stringResource(UiR.string.action_next_channel)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
        MobileButton(
            text = stringResource(R.string.mobile_previous_short),
            icon = TellyIcons.ChevronLeft,
            style = TellyButtonStyle.Secondary,
            size = TellyButtonSize.Large,
            onClick = onPrevious,
            contentDescription = previous,
            modifier = Modifier.weight(1f),
        )
        MobileButton(
            text = stringResource(R.string.mobile_next_short),
            icon = TellyIcons.ChevronRight,
            trailingIcon = true,
            style = TellyButtonStyle.Secondary,
            size = TellyButtonSize.Large,
            onClick = onNext,
            contentDescription = next,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Informational playlist notes as badges with text (never colour alone). */
@Composable
fun ChannelNotes(channel: Channel, modifier: Modifier = Modifier, failedNow: Boolean = false) {
    val notes = buildList {
        if (channel.isGeoBlocked) add(stringResource(UiR.string.geo_blocked_note) to TellyIcons.Globe)
        if (channel.isNot24x7) add(stringResource(UiR.string.not_24_7_note) to TellyIcons.Clock)
        if (!channel.isInPlaylist) add(stringResource(UiR.string.channel_not_in_playlist) to TellyIcons.Info)
        if (channel.isTemporarilyUnavailable || failedNow) add(stringResource(UiR.string.channel_not_working_now) to TellyIcons.Warning)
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
