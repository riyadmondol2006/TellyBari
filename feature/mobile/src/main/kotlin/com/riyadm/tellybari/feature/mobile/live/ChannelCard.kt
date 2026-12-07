package com.riyadm.tellybari.feature.mobile.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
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
import com.riyadm.tellybari.feature.mobile.channels.FavoriteToggleWidth
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.common.fadeScrollEnd
import com.riyadm.tellybari.feature.mobile.common.guideZone
import com.riyadm.tellybari.feature.mobile.common.isLargeText
import com.riyadm.tellybari.feature.mobile.common.latinStringResource
import com.riyadm.tellybari.feature.mobile.common.minutesLeft
import com.riyadm.tellybari.feature.mobile.common.mobileButtonLabelFits
import com.riyadm.tellybari.feature.mobile.common.rememberTimeFormatter
import com.riyadm.tellybari.feature.mobile.common.simpleModeLarger
import com.riyadm.tellybari.feature.mobile.player.rememberNow
import java.time.LocalDate
import kotlin.math.max

/**
 * True while [channel] is really playing (also when paused). LIVE is shown only then — not while the stream is still
 * connecting, loading again or has failed, where it would contradict "Connecting…" or "Not working right now"
 * (the TV interface does the same).
 */
fun isPlaying(channel: Channel, playback: PlaybackState): Boolean =
    playback is PlaybackState.Playing && playback.channel.id == channel.id

/** Picture quality to show: the real decoded size while playing, otherwise what the playlist declares. */
fun qualityOf(channel: Channel, playback: PlaybackState): String? {
    val measured = (playback as? PlaybackState.Playing)?.takeIf { it.channel.id == channel.id }?.video?.qualityLabel
    return measured?.takeIf { it.isNotEmpty() } ?: channel.qualityLabel
}

/**
 * Text styles of the channel card. [larger] (Simple Mode, see [cardTextFor]) is one step larger than the theme's Simple
 * Mode size (review 5: "hardly bigger"): the name in the display size instead of the headline, the time lines in the
 * body size instead of the caption, the programme title in the title size instead of bold body.
 */
@Immutable
data class CardText(val name: TextStyle, val nowLine: TextStyle, val title: TextStyle, val nextLine: TextStyle)

@Composable
fun cardText(larger: Boolean = false): CardText {
    val t = Telly.type
    return if (larger) {
        CardText(name = t.display, nowLine = t.body, title = t.title, nextLine = t.body)
    } else {
        CardText(name = t.headline, nowLine = t.caption, title = t.bodyStrong, nextLine = t.caption)
    }
}

/**
 * The card's text and whether it is stacked ([CardFit]) for a card [width] wide over [availableHeight] dp: in Simple Mode
 * ([simpleModeLarger]) the larger text, as long as the card still fits pinned with it; otherwise the usual text (the
 * card is never stacked because of Simple Mode's larger text — that pushed the channel list out of view at 1.5).
 */
@Composable
fun cardTextFor(
    width: Dp,
    settings: AppSettings,
    availableHeight: Float,
    fraction: Float = CardFit.MAX_FRACTION,
): Pair<CardText, Boolean> {
    val regular = cardText()
    val stacked = CardFit.stacked(rememberCardFitMetrics(width, settings, regular), availableHeight, fraction)
    if (!simpleModeLarger() || stacked) return regular to stacked
    val larger = cardText(larger = true)
    val largerStacked = CardFit.stacked(rememberCardFitMetrics(width, settings, larger), availableHeight, fraction)
    return if (largerStacked) regular to false else larger to false
}

/**
 * The tuned channel under the portrait player, **pinned** (used when it fits, see [CardFit]): [ChannelCardInfo]
 * above [ChannelCardButtons] (what the lineup is filtered to, large labelled Previous / Next).
 *
 * The buttons are always visible: when a channel's information is taller than the space the card is given (a long
 * name, notes), it scrolls inside the card, its bottom edge fading out, instead of pushing the buttons away. They
 * also stay in the same place from channel to channel: the card never gets shorter while it is shown (a channel
 * without guide data would otherwise move the buttons up, and a second tap on "Next" would land on the list below).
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
    text: CardText = cardText(),
) {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    // Forgotten when the window, the text size or the card's text styles change (Simple Mode switched off).
    var stableHeight by remember(window, density, text) { mutableIntStateOf(0) }
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = with(density) { stableHeight.toDp() })
            .onSizeChanged { if (it.height > stableHeight) stableHeight = it.height },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        val scroll = rememberScrollState()
        ChannelCardInfo(
            channel = channel,
            nowNext = nowNext,
            playback = playback,
            settings = settings,
            onToggleFavorite = onToggleFavorite,
            text = text,
            modifier = Modifier
                .weight(1f, fill = false)
                .fadeScrollEnd(scroll, vertical = true)
                .verticalScroll(scroll),
        )
        ChannelCardButtons(
            channel = channel,
            playback = playback,
            onPrevious = onPrevious,
            onNext = onNext,
            filterLabel = filterLabel,
            onRetry = onRetry,
            onChannelList = onChannelList,
        )
    }
}

/**
 * Number, logo, name, LIVE, quality, favorite, now/next with time range, minutes left and progress (or "Program
 * information unavailable"), playlist notes and, when given, "Showing: <filter>". Used inside the pinned card and,
 * when the card does not fit (large text, small windows), as the first item of the Live TV list.
 */
@Composable
fun ChannelCardInfo(
    channel: Channel,
    nowNext: NowNext,
    playback: PlaybackState,
    settings: AppSettings,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    filterLabel: String? = null,
    text: CardText = cardText(),
) {
    val c = Telly.colors
    val fmt = rememberTimeFormatter(settings.guideZone())
    val now = rememberNow()
    val program = nowNext.now?.takeIf { it.isLiveAt(now) }
    val next = nowNext.next
    val failedNow = (playback as? PlaybackState.Failed)?.channel?.id == channel.id
    BoxWithConstraints(modifier) {
        val inner = maxWidth - Telly.spacing.lg * 2
        Column(
            Modifier.padding(start = Telly.spacing.lg, end = Telly.spacing.lg, top = Telly.spacing.md, bottom = Telly.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
                if (cardShowsLogo(inner, text.name)) ChannelLogo(url = channel.logoUrl, name = channel.name, size = CardFit.LOGO.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Telly.spacing.xxs)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Telly.spacing.xxs),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        ChannelNumberBadge(channel.number, emphasized = true)
                        if (isPlaying(channel, playback)) LiveBadge()
                        // No technical badges in Simple Mode ("1080p"); Channel info still says the quality.
                        if (!Telly.simpleMode) qualityOf(channel, playback)?.let { QualityBadge(it) }
                    }
                    Text(
                        text = channel.name,
                        style = text.name,
                        color = c.textPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        // Announced on every channel change: the banner on the video is left out while this card shows.
                        modifier = Modifier.semantics {
                            heading()
                            liveRegion = LiveRegionMode.Polite
                        },
                    )
                }
                FavoriteToggle(isFavorite = channel.isFavorite, onToggle = onToggleFavorite)
            }
            if (program != null) {
                val minutes = minutesLeft(program.endMillis, now)
                Text(
                    text = nowLine(fmt.time(program.startMillis), fmt.time(program.endMillis), minutes, inner, text.nowLine),
                    style = text.nowLine,
                    color = c.textSecondary,
                )
                Text(
                    text = program.title,
                    style = text.title,
                    color = c.textPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                ProgramProgressBar(progress = program.progressAt(now))
                if (next != null) {
                    Text(
                        text = stringResource(UiR.string.program_next) + " · " + fmt.time(next.startMillis) + "  " + next.title,
                        style = text.nextLine,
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
                        Text(" ", style = text.nowLine)
                        Text(" ", style = text.title)
                        ProgramProgressBar(progress = 0f)
                        Text(" ", style = text.nextLine)
                    }
                    Text(text = stringResource(UiR.string.program_unavailable), style = Telly.type.body, color = c.textSecondary)
                }
            }
            ChannelNotes(channel, failedNow = failedNow)
            if (filterLabel != null) FilterLine(filterLabel)
        }
    }
}

/**
 * "Now · 11:30 – 12:30 · 25 min left", with the minutes left on their own line when the whole does not fit a card
 * [width] wide ([NowLine]).
 */
@Composable
private fun nowLine(start: String, end: String, minutes: Int, width: Dp, style: TextStyle): String {
    val lead = stringResource(UiR.string.program_now) + " · " + stringResource(UiR.string.program_time_range, start, end)
    val left = latinStringResource(UiR.string.program_minutes_left, minutes)
    val measurer = rememberTextMeasurer()
    val maxPx = with(LocalDensity.current) { width.roundToPx() }.coerceAtLeast(1)
    return remember(lead, left, style, maxPx) {
        NowLine.text(lead, left) { measurer.measure(it, style, constraints = Constraints(maxWidth = maxPx)).lineCount == 1 }
    }
}

/**
 * Whether the card shows the channel logo beside the name (in [style]) in a card whose content is [inner] wide: not
 * when the name would keep less room than a long word needs (very large text on a small phone), so the name and the badges are not
 * squeezed onto extra lines next to a decoration; the number and the name identify the channel.
 */
@Composable
fun cardShowsLogo(inner: Dp, style: TextStyle): Boolean {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val wordPx = remember(style, density) { measurer.measure(LONG_WORD_SAMPLE, style).size.width }
    val nameRoom = inner - CardFit.LOGO.dp - Telly.spacing.md * 2 - FavoriteToggleWidth
    return with(density) { wordPx.toDp() } <= nameRoom
}

/** A long word of a channel name (not shown), as for the channel rows. */
private const val LONG_WORD_SAMPLE = "Documentary"

/** "Showing: Favorites": which list Previous / Next go through, when it is not All channels. */
@Composable
private fun FilterLine(filterLabel: String, modifier: Modifier = Modifier) {
    val c = Telly.colors
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
    ) {
        Icon(TellyIcons.Filter, contentDescription = null, tint = c.accentBright, modifier = Modifier.size(FILTER_ICON_DP.dp))
        Text(
            text = stringResource(UiR.string.lineup_chip_label, filterLabel),
            style = Telly.type.bodyStrong,
            color = c.accentBright,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The card's actions: "Showing: <filter>" (when given), Try again / Channel list when the channel failed and the
 * text is too large for them on the small video, and Previous / Next.
 */
@Composable
fun ChannelCardButtons(
    channel: Channel,
    playback: PlaybackState,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    filterLabel: String? = null,
    onRetry: () -> Unit = {},
    onChannelList: () -> Unit = {},
) {
    val failedNow = (playback as? PlaybackState.Failed)?.channel?.id == channel.id
    Column(modifier.fillMaxWidth()) {
        if (filterLabel != null) FilterLine(filterLabel, Modifier.padding(horizontal = Telly.spacing.lg))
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

/** How Previous / Next are arranged at the current text size and width. */
enum class PreviousNextLayout {
    /** Side by side with chevrons (the usual case). */
    SIDE_BY_SIDE,

    /** Side by side without the chevrons: the words would not fit next to them. */
    NO_ICONS,

    /** One above the other, full width: even the words alone would not fit side by side. */
    STACKED,
}

/** The [PreviousNextLayout] for buttons [width] wide in total: never a word cut ("Previo…") or broken. */
@Composable
fun previousNextLayout(width: Dp): PreviousNextLayout {
    val half = (width - Telly.spacing.md) / 2
    val previous = stringResource(R.string.mobile_previous_short)
    val next = stringResource(R.string.mobile_next_short)
    val size = TellyButtonSize.Large
    val withIcons = mobileButtonLabelFits(previous, half, size, withIcon = true) && mobileButtonLabelFits(next, half, size, withIcon = true)
    val withoutIcons = mobileButtonLabelFits(previous, half, size, withIcon = false) &&
        mobileButtonLabelFits(next, half, size, withIcon = false)
    return when {
        withIcons -> PreviousNextLayout.SIDE_BY_SIDE
        withoutIcons -> PreviousNextLayout.NO_ICONS
        else -> PreviousNextLayout.STACKED
    }
}

/**
 * "◀ Previous" and "Next ▶": large and labelled, side by side; without the chevrons, or one above the other, when
 * the words would not fit otherwise (very large text on a narrow phone) — see [previousNextLayout].
 */
@Composable
fun PreviousNextButtons(onPrevious: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier) {
    val previousDescription = stringResource(UiR.string.action_previous_channel)
    val nextDescription = stringResource(UiR.string.action_next_channel)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val layout = previousNextLayout(maxWidth)
        val icons = layout != PreviousNextLayout.NO_ICONS
        val previous = @Composable { m: Modifier ->
            MobileButton(
                text = stringResource(R.string.mobile_previous_short),
                icon = if (icons) TellyIcons.ChevronLeft else null,
                style = TellyButtonStyle.Secondary,
                size = TellyButtonSize.Large,
                onClick = onPrevious,
                contentDescription = previousDescription,
                modifier = m,
            )
        }
        val next = @Composable { m: Modifier ->
            MobileButton(
                text = stringResource(R.string.mobile_next_short),
                icon = if (icons) TellyIcons.ChevronRight else null,
                trailingIcon = true,
                style = TellyButtonStyle.Secondary,
                size = TellyButtonSize.Large,
                onClick = onNext,
                contentDescription = nextDescription,
                modifier = m,
            )
        }
        if (layout == PreviousNextLayout.STACKED) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
                previous(Modifier.fillMaxWidth())
                next(Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
                previous(Modifier.weight(1f))
                next(Modifier.weight(1f))
            }
        }
    }
}

/**
 * [CardFit.Metrics] of a card [width] wide at the current text size and language, measured as the card draws its text
 * (a one-line text is shorter than its line height): badge row, name, a typical "Now · time – time · N min left" line
 * as the card breaks it ([NowLine]), title, "Next", "Showing: …", whether the logo is shown and whether Previous / Next
 * have to be stacked.
 */
@Composable
fun rememberCardFitMetrics(width: Dp, settings: AppSettings, text: CardText = cardText()): CardFit.Metrics {
    val t = Telly.type
    val density = LocalDensity.current
    val inner = width - Telly.spacing.lg * 2
    val zone = settings.guideZone()
    val fmt = rememberTimeFormatter(zone)
    val sampleStart = remember(zone) { LocalDate.now(zone).atTime(SAMPLE_HOUR, SAMPLE_MINUTE).atZone(zone).toInstant().toEpochMilli() }
    val nowSample = nowLine(fmt.time(sampleStart), fmt.time(sampleStart + SAMPLE_LENGTH_MS), SAMPLE_MINUTES_LEFT, inner, text.nowLine)
    val nextSample = stringResource(UiR.string.program_next) + " · " + fmt.time(sampleStart)
    val filterSample = stringResource(UiR.string.lineup_chip_label, stringResource(UiR.string.nav_favorites))
    val measurer = rememberTextMeasurer()
    val maxWidthPx = with(density) { inner.roundToPx() }.coerceAtLeast(1)
    fun height(text: String, style: TextStyle): Float = with(density) {
        measurer.measure(text, style, constraints = Constraints(maxWidth = maxWidthPx)).size.height.toDp().value
    }
    val buttonRows = if (previousNextLayout(inner) == PreviousNextLayout.STACKED) 2 else 1
    val spacing = Telly.spacing
    val logo = if (cardShowsLogo(inner, text.name)) CardFit.LOGO else 0f
    return remember(t, text, density, maxWidthPx, nowSample, nextSample, filterSample, buttonRows, spacing, logo) {
        CardFit.Metrics(
            badgeRow = max(height(LINE_SAMPLE, t.number), height(LINE_SAMPLE, t.label) + spacing.xxs.value * 2),
            name = height(LINE_SAMPLE, text.name),
            nowLine = height(nowSample, text.nowLine),
            title = height(LINE_SAMPLE, text.title),
            nextLine = height(nextSample, text.nextLine),
            filterLine = max(FILTER_ICON_DP, height(filterSample, t.bodyStrong)),
            button = max(LARGE_BUTTON_MIN_HEIGHT, height(LINE_SAMPLE, t.title) + spacing.xs.value * 2),
            buttonRows = buttonRows,
            gap = spacing.sm.value,
            edge = spacing.md.value,
            logo = logo,
        )
    }
}

/** Measures one line of a style, Latin and Bengali (not shown; Bengali lines are taller). */
private const val LINE_SAMPLE = "Agবাংলা"

/** The filter icon in front of "Showing: …" (dp). */
private const val FILTER_ICON_DP = 18f

/** A typical programme for the fit estimate: 11:30–12:30, "60 min left". */
private const val SAMPLE_HOUR = 11
private const val SAMPLE_MINUTE = 30
private const val SAMPLE_LENGTH_MS = 60 * 60_000L
private const val SAMPLE_MINUTES_LEFT = 60

/** [MobileButton] in the large size is at least this tall (dp). */
private const val LARGE_BUTTON_MIN_HEIGHT = 56f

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
