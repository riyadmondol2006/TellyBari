package com.riyadm.tellybari.feature.mobile.live

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellyMobileSurface
import com.riyadm.tellybari.core.designsystem.component.contentAwareAccent
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.AspectMode
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.NowNext
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.playback.TrackOption
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.text.Labels
import com.riyadm.tellybari.core.ui.text.categoryLabel
import com.riyadm.tellybari.core.ui.text.currentLocale
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.app.QuickSheet
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.common.MobileListItem
import com.riyadm.tellybari.feature.mobile.common.RowPeek
import com.riyadm.tellybari.feature.mobile.common.TellySheet
import com.riyadm.tellybari.feature.mobile.common.fadeHorizontalEdges
import com.riyadm.tellybari.feature.mobile.common.guideZone
import com.riyadm.tellybari.feature.mobile.common.latinQuantityString
import com.riyadm.tellybari.feature.mobile.common.latinStringResource
import com.riyadm.tellybari.feature.mobile.common.rememberTimeFormatter
import com.riyadm.tellybari.feature.mobile.common.sheetListMaxHeight
import com.riyadm.tellybari.feature.mobile.common.textScale
import com.riyadm.tellybari.feature.mobile.player.diagnosticsLines
import com.riyadm.tellybari.feature.mobile.player.sleepMinutesLeft

/** Sleep timer choices in minutes (0 = off). */
val SleepChoices = listOf(0, 15, 30, 45, 60, 90, 120)

/** Natural width (dp) of a quick-action tile: wider with the text size, so labels wrap between words. */
@Composable
fun quickActionTileWidth(): Float = QUICK_TILE_DP * textScale().coerceIn(1f, 2f)

private const val QUICK_TILE_DP = 96f

/**
 * From this text scale (system font size × the app's text size) the quick actions are compact: icon beside a
 * one-line label instead of above a wrapped one, about half as tall, so Live TV keeps room for the channel list
 * (review 4: at 2.0 the tiles were 130 dp tall and the list showed about one channel).
 */
const val COMPACT_TILES_SCALE = 1.75f

/**
 * One quick action: icon over a label (and an optional state line such as "On"), [width] wide (from the row:
 * [quickActionTileWidth], adjusted by [RowPeek] so the last tile on screen is visibly cut). [compact]: icon, label and
 * state on one line, as wide as they need (very large text).
 */
@Composable
fun QuickActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    state: String? = null,
    stateText: String? = null,
    width: Dp = quickActionTileWidth().dp,
    compact: Boolean = false,
) {
    TellyMobileSurface(
        onClick = onClick,
        variant = TellyFocusVariant.Card,
        selected = selected,
        modifier = modifier
            .then(if (compact) Modifier else Modifier.width(width))
            .then(if (state != null) Modifier.semantics { stateDescription = state } else Modifier),
    ) {
        val iconView = @Composable {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected == true && icon == TellyIcons.Star) {
                    contentAwareAccent(Telly.colors.favorite)
                } else {
                    LocalContentColor.current
                },
                modifier = Modifier.size(26.dp),
            )
        }
        val stateView = @Composable {
            if (stateText != null) {
                Text(
                    text = stateText,
                    style = Telly.type.label,
                    color = LocalContentColor.current,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
        if (compact) {
            Row(
                Modifier
                    .heightIn(min = COMPACT_TILE_MIN_HEIGHT)
                    .padding(horizontal = Telly.spacing.md, vertical = Telly.spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
            ) {
                iconView()
                Text(text = label, style = Telly.type.caption, color = LocalContentColor.current, maxLines = 2)
                stateView()
            }
        } else {
            Column(
                Modifier
                    .heightIn(min = 80.dp)
                    .padding(horizontal = Telly.spacing.xs, vertical = Telly.spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs, Alignment.CenterVertically),
            ) {
                iconView()
                Text(
                    text = label,
                    style = Telly.type.caption,
                    color = LocalContentColor.current,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                stateView()
            }
        }
    }
}

/** A compact tile is never lower than this (above the 48 dp touch minimum). */
private val COMPACT_TILE_MIN_HEIGHT = 56.dp

/**
 * Favorite, guide, audio, subtitles, picture size, sleep timer, channel info, last channel and the Simple Mode
 * switch (so it can be found without opening Settings). Fewer in Simple Mode. Compact from [COMPACT_TILES_SCALE].
 */
@Composable
fun QuickActionsRow(
    channel: Channel,
    sleepEndsAt: Long?,
    onToggleFavorite: () -> Unit,
    onOpen: (QuickSheet) -> Unit,
    onPreviousChannel: () -> Unit,
    modifier: Modifier = Modifier,
    simpleMode: Boolean = Telly.simpleMode,
    onToggleSimpleMode: (() -> Unit)? = null,
) {
    val simple = Telly.simpleMode
    val sleepLeft = sleepMinutesLeft(sleepEndsAt)
    val scroll = rememberScrollState()
    val pad = Telly.spacing.lg
    val gap = Telly.spacing.sm
    // Favorite, guide, subtitles, sleep, info, last channel (+ audio and picture size outside Simple Mode, + the switch).
    val count = 6 + (if (simple) 0 else 2) + (if (onToggleSimpleMode != null) 1 else 0)
    val base = quickActionTileWidth()
    val compact = textScale() >= COMPACT_TILES_SCALE
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // The last tile on screen is cut through its middle, so the row never looks finished when it is not.
        val tileWidth = RowPeek.tileWidth(maxWidth.value, pad.value, pad.value, gap.value, base, count).dp
        Row(
            Modifier
                .fillMaxWidth()
                .fadeHorizontalEdges(scroll)
                .horizontalScroll(scroll)
                // Tiles of one row are equally tall (a two-line label no longer makes its tile stick out).
                .height(IntrinsicSize.Max)
                .padding(horizontal = pad, vertical = Telly.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            val tile = Modifier.fillMaxHeight()
            val action = @Composable { icon: ImageVector, label: String, onClick: () -> Unit ->
                QuickActionTile(icon, label, onClick, tile, width = tileWidth, compact = compact)
            }
            QuickActionTile(
                icon = if (channel.isFavorite) TellyIcons.Star else TellyIcons.StarOutline,
                label = stringResource(if (channel.isFavorite) UiR.string.action_remove_favorite else UiR.string.action_add_favorite),
                selected = channel.isFavorite,
                onClick = onToggleFavorite,
                width = tileWidth,
                compact = compact,
                modifier = tile,
            )
            action(TellyIcons.Guide, stringResource(UiR.string.quick_guide)) { onOpen(QuickSheet.GUIDE) }
            if (!simple) action(TellyIcons.AudioTrack, stringResource(UiR.string.quick_audio)) { onOpen(QuickSheet.AUDIO) }
            action(TellyIcons.Subtitles, stringResource(UiR.string.quick_subtitles)) { onOpen(QuickSheet.SUBTITLES) }
            if (!simple) action(TellyIcons.AspectRatio, stringResource(UiR.string.quick_aspect)) { onOpen(QuickSheet.PICTURE) }
            action(
                TellyIcons.SleepTimer,
                if (sleepLeft != null) latinStringResource(UiR.string.sleep_remaining, sleepLeft) else stringResource(UiR.string.quick_sleep),
            ) { onOpen(QuickSheet.SLEEP) }
            action(TellyIcons.Info, stringResource(UiR.string.quick_channel_info)) { onOpen(QuickSheet.INFO) }
            action(TellyIcons.History, stringResource(UiR.string.quick_previous_channel), onPreviousChannel)
            if (onToggleSimpleMode != null) {
                val on = stringResource(UiR.string.settings_on)
                val off = stringResource(UiR.string.settings_off)
                QuickActionTile(
                    icon = TellyIcons.Accessibility,
                    label = stringResource(UiR.string.simple_mode_quick_toggle),
                    selected = simpleMode,
                    state = if (simpleMode) on else off,
                    stateText = if (simpleMode) on else off,
                    onClick = onToggleSimpleMode,
                    width = tileWidth,
                    compact = compact,
                    modifier = tile.semantics { role = Role.Switch },
                )
            }
        }
    }
}

/** Shows the open quick-action sheet, if any. */
@Composable
fun QuickSheetHost(
    sheet: QuickSheet?,
    vm: WatchViewModel,
    onDismiss: () -> Unit,
    onOpen: (QuickSheet) -> Unit,
    onOpenGuideTab: () -> Unit,
    onOpenDiagnosticsPage: () -> Unit,
) {
    if (sheet == null) return
    val state by vm.state.collectAsStateWithLifecycle()
    val channel = state.channel
    when (sheet) {
        QuickSheet.OPTIONS -> OptionsSheet(vm, onDismiss, onOpen)
        QuickSheet.GUIDE -> GuideNowSheet(vm, onDismiss, onOpenGuideTab)
        QuickSheet.AUDIO -> TracksSheet(vm, audio = true, onDismiss = onDismiss)
        QuickSheet.SUBTITLES -> TracksSheet(vm, audio = false, onDismiss = onDismiss)
        QuickSheet.PICTURE -> PictureSheet(vm, onDismiss)
        QuickSheet.SLEEP -> SleepSheet(vm, onDismiss)
        QuickSheet.INFO -> if (channel != null) ChannelInfoSheet(channel, vm, onDismiss) else onDismiss()
        QuickSheet.DIAGNOSTICS -> DiagnosticsSheet(vm, onDismiss, onOpenDiagnosticsPage)
    }
}

@Composable
private fun OptionsSheet(vm: WatchViewModel, onDismiss: () -> Unit, onOpen: (QuickSheet) -> Unit) {
    val simple = Telly.simpleMode
    TellySheet(onDismiss = onDismiss, title = stringResource(UiR.string.quick_actions_title)) {
        Column(
            Modifier
                .heightIn(max = sheetListMaxHeight())
                .verticalScroll(rememberScrollState())
                .padding(start = Telly.spacing.sm, end = Telly.spacing.sm, bottom = Telly.spacing.lg),
        ) {
            OptionRow(TellyIcons.Guide, stringResource(UiR.string.quick_guide)) { onOpen(QuickSheet.GUIDE) }
            if (!simple) OptionRow(TellyIcons.AudioTrack, stringResource(UiR.string.quick_audio)) { onOpen(QuickSheet.AUDIO) }
            OptionRow(TellyIcons.Subtitles, stringResource(UiR.string.quick_subtitles)) { onOpen(QuickSheet.SUBTITLES) }
            if (!simple) OptionRow(TellyIcons.AspectRatio, stringResource(UiR.string.quick_aspect)) { onOpen(QuickSheet.PICTURE) }
            OptionRow(TellyIcons.SleepTimer, stringResource(UiR.string.quick_sleep)) { onOpen(QuickSheet.SLEEP) }
            OptionRow(TellyIcons.Info, stringResource(UiR.string.quick_channel_info)) { onOpen(QuickSheet.INFO) }
            OptionRow(TellyIcons.History, stringResource(UiR.string.quick_previous_channel)) {
                vm.previousChannel()
                onDismiss()
            }
            if (!simple) OptionRow(TellyIcons.Tune, stringResource(UiR.string.quick_diagnostics)) { onOpen(QuickSheet.DIAGNOSTICS) }
        }
    }
}

@Composable
fun OptionRow(icon: ImageVector, label: String, supporting: String? = null, onClick: () -> Unit) {
    MobileListItem(
        headline = label,
        supporting = supporting,
        onClick = onClick,
        leading = { Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp)) },
        trailing = { Icon(TellyIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp)) },
    )
}

@Composable
private fun GuideNowSheet(vm: WatchViewModel, onDismiss: () -> Unit, onOpenGuideTab: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val nowNext by vm.nowNext.collectAsStateWithLifecycle()
    TellySheet(onDismiss = onDismiss, title = state.channel?.name ?: stringResource(UiR.string.quick_guide)) {
        Column(
            Modifier
                .heightIn(max = sheetListMaxHeight())
                .verticalScroll(rememberScrollState())
                .padding(start = Telly.spacing.xl, end = Telly.spacing.xl, bottom = Telly.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        ) {
            NowNextDetails(nowNext, settings.guideZone(), settings.epgEnabled)
            MobileButton(
                text = stringResource(R.string.mobile_full_guide),
                icon = TellyIcons.Guide,
                onClick = onOpenGuideTab,
                style = TellyButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun NowNextDetails(nowNext: NowNext, zone: java.time.ZoneId, epgEnabled: Boolean) {
    val c = Telly.colors
    if (nowNext.now == null && nowNext.next == null) {
        Text(
            stringResource(if (epgEnabled) UiR.string.program_unavailable else R.string.mobile_guide_off),
            style = Telly.type.body,
            color = c.textSecondary,
        )
        return
    }
    val fmt = rememberTimeFormatter(zone)
    @Composable
    fun block(label: String, p: Program) {
        Column(verticalArrangement = Arrangement.spacedBy(Telly.spacing.xxs)) {
            Text(
                label + " · " + stringResource(UiR.string.program_time_range, fmt.time(p.startMillis), fmt.time(p.endMillis)),
                style = Telly.type.caption,
                color = c.accentBright,
            )
            Text(p.title, style = Telly.type.title, color = c.textPrimary)
            p.subtitle?.let { Text(it, style = Telly.type.bodyStrong, color = c.textSecondary) }
            p.description?.let { Text(it, style = Telly.type.body, color = c.textSecondary) }
        }
    }
    nowNext.now?.let { block(stringResource(UiR.string.program_now), it) }
    nowNext.next?.let { block(stringResource(UiR.string.program_next), it) }
}

@Composable
private fun TracksSheet(vm: WatchViewModel, audio: Boolean, onDismiss: () -> Unit) {
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val locale = currentLocale()
    val list = if (audio) tracks.audio else tracks.subtitles
    TellySheet(onDismiss = onDismiss, title = stringResource(if (audio) UiR.string.quick_audio else UiR.string.quick_subtitles)) {
        Column(
            Modifier
                .heightIn(max = sheetListMaxHeight())
                .verticalScroll(rememberScrollState())
                .padding(start = Telly.spacing.sm, end = Telly.spacing.sm, bottom = Telly.spacing.lg),
        ) {
            val empty = if (audio) list.size <= 1 else list.isEmpty()
            if (empty) {
                // Nothing to choose: say so in two words ("One audio track" / "No subtitles"), plus the track's name.
                val only = if (audio) list.firstOrNull() else null
                Row(
                    Modifier.padding(Telly.spacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
                ) {
                    Icon(
                        if (audio) TellyIcons.AudioTrack else TellyIcons.Subtitles,
                        contentDescription = null,
                        tint = Telly.colors.textSecondary,
                        modifier = Modifier.size(28.dp),
                    )
                    Column {
                        Text(
                            stringResource(if (audio) UiR.string.track_single_audio else UiR.string.track_no_subtitles),
                            style = Telly.type.title,
                            color = Telly.colors.textPrimary,
                        )
                        if (only != null) {
                            Text(trackLabel(only, 0, locale), style = Telly.type.body, color = Telly.colors.textSecondary)
                        }
                    }
                }
            }
            if (audio && list.size > 1) {
                MobileListItem(
                    headline = stringResource(UiR.string.track_auto),
                    selected = list.none { it.isSelected },
                    onClick = {
                        vm.selectAudioTrack(null)
                        onDismiss()
                    },
                )
            }
            if (!audio && list.isNotEmpty()) {
                MobileListItem(
                    headline = stringResource(UiR.string.track_off),
                    selected = tracks.subtitlesOff,
                    onClick = {
                        vm.selectSubtitleTrack(null)
                        onDismiss()
                    },
                )
            }
            if (!empty) {
                list.forEachIndexed { i, t ->
                    MobileListItem(
                        headline = trackLabel(t, i, locale),
                        selected = t.isSelected && !(!audio && tracks.subtitlesOff),
                        onClick = {
                            if (audio) vm.selectAudioTrack(t.id) else vm.selectSubtitleTrack(t.id)
                            onDismiss()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun trackLabel(t: TrackOption, index: Int, locale: java.util.Locale): String {
    val language = t.language?.let { Labels.languageName(it, locale) }
    return when {
        t.label.isNotBlank() && language != null && !t.label.contains(language, ignoreCase = true) -> "${t.label} ($language)"
        t.label.isNotBlank() -> t.label
        language != null -> language
        else -> latinStringResource(UiR.string.track_unknown, index + 1)
    }
}

@Composable
private fun PictureSheet(vm: WatchViewModel, onDismiss: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    TellySheet(onDismiss = onDismiss, title = stringResource(UiR.string.quick_aspect)) {
        Column(Modifier.padding(start = Telly.spacing.sm, end = Telly.spacing.sm, bottom = Telly.spacing.lg)) {
            for (mode in AspectMode.entries) {
                MobileListItem(
                    headline = stringResource(Labels.aspectRes(mode)),
                    supporting = stringResource(aspectHint(mode)),
                    selected = settings.aspectMode == mode,
                    onClick = {
                        vm.setAspectMode(mode)
                        onDismiss()
                    },
                )
            }
        }
    }
}

fun aspectHint(mode: AspectMode): Int = when (mode) {
    AspectMode.FIT -> R.string.mobile_aspect_fit_hint
    AspectMode.FILL -> R.string.mobile_aspect_fill_hint
    AspectMode.STRETCH -> R.string.mobile_aspect_stretch_hint
    AspectMode.ZOOM -> R.string.mobile_aspect_zoom_hint
}

@Composable
private fun SleepSheet(vm: WatchViewModel, onDismiss: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val left = sleepMinutesLeft(state.sleepTimerEndsAt)
    val resources = LocalResources.current
    TellySheet(
        onDismiss = onDismiss,
        title = if (left != null) latinStringResource(UiR.string.sleep_remaining, left) else stringResource(UiR.string.quick_sleep),
    ) {
        Column(
            Modifier
                .heightIn(max = sheetListMaxHeight())
                .verticalScroll(rememberScrollState())
                .padding(start = Telly.spacing.sm, end = Telly.spacing.sm, bottom = Telly.spacing.lg),
        ) {
            for (minutes in SleepChoices) {
                MobileListItem(
                    headline = if (minutes == 0) {
                        stringResource(UiR.string.sleep_off)
                    } else {
                        resources.latinQuantityString(UiR.plurals.sleep_minutes, minutes, minutes)
                    },
                    selected = if (minutes == 0) state.sleepTimerEndsAt == null else null,
                    onClick = {
                        vm.setSleepTimer(minutes)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
fun ChannelInfoSheet(channel: Channel, vm: WatchViewModel, onDismiss: () -> Unit) {
    val playback by vm.playbackState.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val locale = currentLocale()
    val unknown = stringResource(R.string.mobile_info_unknown)
    val c = Telly.colors
    TellySheet(onDismiss = onDismiss, title = null) {
        Column(
            Modifier
                .heightIn(max = sheetListMaxHeight())
                .verticalScroll(rememberScrollState())
                .padding(start = Telly.spacing.xl, end = Telly.spacing.xl, bottom = Telly.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg)) {
                ChannelLogo(url = channel.logoUrl, name = channel.name, size = 64.dp)
                Text(channel.name, style = Telly.type.headline, color = c.textPrimary, modifier = Modifier.weight(1f))
            }
            InfoLine(stringResource(UiR.string.info_number), channel.number.toString())
            InfoLine(
                stringResource(UiR.string.info_country),
                channel.countryCode?.let { code ->
                    val flag = Labels.flagEmoji(code)
                    (if (flag.isEmpty()) "" else "$flag ") + Labels.countryName(code, locale)
                } ?: unknown,
            )
            InfoLine(
                stringResource(UiR.string.info_languages),
                channel.languages.joinToString(", ") { Labels.languageName(it, locale) }.ifEmpty { unknown },
            )
            // Only while "Channel categories" is on (D42).
            if (settings.showCategories) {
                val categories = channel.categories.map { categoryLabel(it) }
                InfoLine(stringResource(UiR.string.info_categories), categories.joinToString(", ").ifEmpty { unknown })
            }
            InfoLine(stringResource(UiR.string.info_quality), qualityOf(channel, playback) ?: unknown)
            InfoLine(stringResource(UiR.string.info_sources), channel.streamCount.toString())
            ChannelNotes(channel)
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column {
        Text(label, style = Telly.type.caption, color = Telly.colors.textSecondary)
        Text(value, style = Telly.type.bodyStrong, color = Telly.colors.textPrimary)
    }
}

@Composable
private fun DiagnosticsSheet(vm: WatchViewModel, onDismiss: () -> Unit, onOpenPage: () -> Unit) {
    val d by vm.diagnostics.collectAsStateWithLifecycle()
    TellySheet(onDismiss = onDismiss, title = stringResource(UiR.string.diag_title)) {
        Column(
            Modifier
                .heightIn(max = sheetListMaxHeight())
                .verticalScroll(rememberScrollState())
                .padding(start = Telly.spacing.xl, end = Telly.spacing.xl, bottom = Telly.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        ) {
            for ((label, value) in diagnosticsLines(d)) InfoLine(label, value)
            MobileButton(
                text = stringResource(UiR.string.diag_log),
                onClick = onOpenPage,
                style = TellyButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
