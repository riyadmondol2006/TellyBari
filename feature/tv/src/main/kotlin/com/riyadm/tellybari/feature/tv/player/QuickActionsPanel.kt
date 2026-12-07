package com.riyadm.tellybari.feature.tv.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.component.ScrimEdge
import com.riyadm.tellybari.core.designsystem.component.TellyListItem
import com.riyadm.tellybari.core.designsystem.component.VideoScrim
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.AspectMode
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.playback.PlaybackDiagnostics
import com.riyadm.tellybari.core.playback.TrackOption
import com.riyadm.tellybari.core.playback.TrackOptions
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.text.Labels
import com.riyadm.tellybari.core.ui.text.languageLabel
import com.riyadm.tellybari.feature.tv.components.FocusOnShow
import com.riyadm.tellybari.feature.tv.components.containFocus

/** Sleep timer choices in minutes (0 = off). */
val SleepTimerChoices = listOf(0, 15, 30, 45, 60, 90, 120)

data class QuickActionsData(
    val channel: Channel?,
    val tracks: TrackOptions,
    val aspect: AspectMode,
    val sleepEndsAt: Long?,
    val nowMillis: Long,
    val simpleMode: Boolean,
    /** Playback details row (not in Simple Mode unless the diagnostics overlay setting is on). */
    val showDiagnostics: Boolean,
    val diagnostics: PlaybackDiagnostics,
)

class QuickActionsCallbacks(
    val onFavorite: () -> Unit,
    val onLastChannel: () -> Unit,
    val onGuide: () -> Unit,
    val onAudio: (String?) -> Unit,
    val onSubtitle: (String?) -> Unit,
    val onAspect: (AspectMode) -> Unit,
    val onSleep: (Int?) -> Unit,
    val onInfo: () -> Unit,
    val onHome: () -> Unit,
    val onSettings: () -> Unit,
)

private enum class QuickPage { ROOT, AUDIO, SUBTITLES, ASPECT, SLEEP, DIAGNOSTICS }

/**
 * Quick actions (Right / Menu by default): a compact panel on the right with the things viewers change while
 * watching. Sub-choices (audio, subtitles, picture size, sleep timer, playback details) open inside the panel; Back
 * returns to the list with focus on the row that opened them, then closes the panel.
 */
@Composable
fun QuickActionsPanel(
    data: QuickActionsData,
    screenWidth: Dp,
    initialItem: String?,
    onFocusedItem: (String) -> Unit,
    callbacks: QuickActionsCallbacks,
    modifier: Modifier = Modifier,
    /** Changes when focus must be put back on the remembered row (e.g. a dialog opened from here closed). */
    refocusToken: Any? = Unit,
    /** Requesting focus on it puts focus back on the last focused row (used before a dialog closes). */
    rootGroup: FocusRequester = remember { FocusRequester() },
) {
    val c = Telly.colors
    var page by remember { mutableStateOf(QuickPage.ROOT) }
    var rootFocusKey by remember { mutableStateOf(initialItem ?: ITEM_FAVORITE) }
    BackHandler(enabled = page != QuickPage.ROOT) { page = QuickPage.ROOT }

    val width = (screenWidth * 0.4f).coerceIn(360.dp, 480.dp)
    val title = stringResource(R.string.quick_actions_title)
    Row(modifier.fillMaxHeight()) {
        VideoScrim(ScrimEdge.End, Modifier.width(48.dp).fillMaxHeight())
        Column(
            Modifier
                .width(width)
                .fillMaxHeight()
                .background(c.scrimStrong)
                .semantics { paneTitle = title }
                .padding(start = Telly.spacing.lg, end = Telly.spacing.xxl, top = Telly.spacing.tvSafeVertical)
                .containFocus(),
        ) {
            when (page) {
                QuickPage.ROOT -> RootPage(data, rootFocusKey, callbacks, refocusToken, rootGroup, onOpen = { key, p ->
                    rootFocusKey = key
                    page = p
                }, onFocused = {
                    rootFocusKey = it
                    onFocusedItem(it)
                })
                QuickPage.AUDIO -> ChoicePage(
                    title = stringResource(R.string.quick_audio),
                    options = listOf(Choice(null, stringResource(R.string.track_auto), data.tracks.audio.none { it.isSelected })) +
                        data.tracks.audio.mapIndexed { i, t -> Choice(t.id, trackLabel(t, i), t.isSelected) },
                    onChoose = {
                        callbacks.onAudio(it)
                        page = QuickPage.ROOT
                    },
                )
                QuickPage.SUBTITLES -> ChoicePage(
                    title = stringResource(R.string.quick_subtitles),
                    options = listOf(Choice(null, stringResource(R.string.track_off), data.tracks.subtitlesOff)) +
                        data.tracks.subtitles.mapIndexed { i, t -> Choice(t.id, trackLabel(t, i), t.isSelected && !data.tracks.subtitlesOff) },
                    onChoose = {
                        callbacks.onSubtitle(it)
                        page = QuickPage.ROOT
                    },
                )
                QuickPage.ASPECT -> ChoicePage(
                    title = stringResource(R.string.quick_aspect),
                    options = AspectMode.entries.map { Choice(it.name, stringResource(Labels.aspectRes(it)), it == data.aspect) },
                    // Stays open so the viewer sees the picture change behind the panel.
                    onChoose = { id -> callbacks.onAspect(AspectMode.valueOf(id!!)) },
                )
                QuickPage.SLEEP -> ChoicePage(
                    title = stringResource(R.string.quick_sleep),
                    subtitle = sleepSummary(data),
                    options = SleepTimerChoices.map { m ->
                        Choice(
                            m.toString(),
                            if (m == 0) stringResource(R.string.sleep_off) else pluralStringResource(R.plurals.sleep_minutes, m, m),
                            m == 0 && data.sleepEndsAt == null,
                        )
                    },
                    onChoose = { id ->
                        callbacks.onSleep(id?.toIntOrNull()?.takeIf { it > 0 })
                        page = QuickPage.ROOT
                    },
                )
                QuickPage.DIAGNOSTICS -> DiagnosticsPage(data.diagnostics)
            }
        }
    }
}

const val ITEM_FAVORITE = "favorite"
const val ITEM_LAST = "last"
const val ITEM_GUIDE = "guide"
const val ITEM_AUDIO = "audio"
const val ITEM_SUBTITLES = "subtitles"
const val ITEM_ASPECT = "aspect"
const val ITEM_SLEEP = "sleep"
const val ITEM_INFO = "info"
const val ITEM_HOME = "home"
const val ITEM_SETTINGS = "settings"
const val ITEM_DIAGNOSTICS = "diagnostics"

private data class QuickItem(
    val key: String,
    val icon: ImageVector,
    val label: String,
    val value: String? = null,
    val enabled: Boolean = true,
    val opensPage: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
private fun sleepSummary(data: QuickActionsData): String {
    val ends = data.sleepEndsAt ?: return stringResource(R.string.sleep_off)
    // Rounded to the nearest minute: the clock ticks every few seconds, so ceil() would over-count by one.
    val minutes = ((ends - data.nowMillis).coerceAtLeast(0) + 30_000L) / 60_000L
    return stringResource(R.string.sleep_remaining, minutes.toInt())
}

@Composable
private fun trackLabel(t: TrackOption, index: Int): String {
    val base = t.label.ifBlank { t.language?.let { languageLabel(it) }.orEmpty() }
    return base.ifBlank { stringResource(R.string.track_unknown, index + 1) }
}

@Composable
private fun RootPage(
    data: QuickActionsData,
    focusKey: String,
    cb: QuickActionsCallbacks,
    refocusToken: Any?,
    rootGroup: FocusRequester,
    onOpen: (String, QuickPage) -> Unit,
    onFocused: (String) -> Unit,
) {
    val ch = data.channel
    val audioSelected = data.tracks.audio.firstOrNull { it.isSelected }
    val subtitleSelected = data.tracks.subtitles.firstOrNull { it.isSelected }?.takeUnless { data.tracks.subtitlesOff }
    val all = buildList {
        if (ch != null) {
            add(
                QuickItem(
                    ITEM_FAVORITE,
                    if (ch.isFavorite) TellyIcons.Star else TellyIcons.StarOutline,
                    stringResource(if (ch.isFavorite) R.string.action_remove_favorite else R.string.action_add_favorite),
                    onClick = cb.onFavorite,
                ),
            )
        }
        add(QuickItem(ITEM_LAST, TellyIcons.PreviousChannel, stringResource(R.string.quick_previous_channel), onClick = cb.onLastChannel))
        add(QuickItem(ITEM_GUIDE, TellyIcons.Guide, stringResource(R.string.quick_guide), onClick = cb.onGuide))
        if (!data.simpleMode && ch != null) {
            val audioCount = data.tracks.audio.size
            add(
                QuickItem(
                    ITEM_AUDIO, TellyIcons.AudioTrack, stringResource(R.string.quick_audio),
                    value = if (audioCount <= 1) stringResource(R.string.no_audio_options) else audioSelected?.let { trackLabel(it, data.tracks.audio.indexOf(it)) } ?: stringResource(R.string.track_auto),
                    enabled = audioCount > 1,
                    opensPage = audioCount > 1,
                ) { onOpen(ITEM_AUDIO, QuickPage.AUDIO) },
            )
            val subs = data.tracks.subtitles
            add(
                QuickItem(
                    ITEM_SUBTITLES, TellyIcons.Subtitles, stringResource(R.string.quick_subtitles),
                    value = if (subs.isEmpty()) stringResource(R.string.no_subtitle_options) else subtitleSelected?.let { trackLabel(it, subs.indexOf(it)) } ?: stringResource(R.string.track_off),
                    enabled = subs.isNotEmpty(),
                    opensPage = subs.isNotEmpty(),
                ) { onOpen(ITEM_SUBTITLES, QuickPage.SUBTITLES) },
            )
            add(
                QuickItem(ITEM_ASPECT, TellyIcons.AspectRatio, stringResource(R.string.quick_aspect), value = stringResource(Labels.aspectRes(data.aspect)), opensPage = true) {
                    onOpen(ITEM_ASPECT, QuickPage.ASPECT)
                },
            )
        }
        add(QuickItem(ITEM_SLEEP, TellyIcons.SleepTimer, stringResource(R.string.quick_sleep), value = sleepSummary(data), opensPage = true) { onOpen(ITEM_SLEEP, QuickPage.SLEEP) })
        if (!data.simpleMode) {
            if (ch != null) add(QuickItem(ITEM_INFO, TellyIcons.Info, stringResource(R.string.quick_channel_info), onClick = cb.onInfo))
            add(QuickItem(ITEM_HOME, TellyIcons.Home, stringResource(R.string.home_title), onClick = cb.onHome))
        }
        add(QuickItem(ITEM_SETTINGS, TellyIcons.Settings, stringResource(R.string.quick_settings), onClick = cb.onSettings))
        if (data.showDiagnostics && ch != null) {
            add(QuickItem(ITEM_DIAGNOSTICS, TellyIcons.Tune, stringResource(R.string.quick_diagnostics), opensPage = true) { onOpen(ITEM_DIAGNOSTICS, QuickPage.DIAGNOSTICS) })
        }
    }
    val requester = remember { FocusRequester() }
    val target = all.firstOrNull { it.key == focusKey }?.key ?: all.first().key
    PanelTitle(stringResource(R.string.quick_actions_title), data.channel?.name)
    LazyColumn(
        contentPadding = PaddingValues(vertical = Telly.spacing.sm, horizontal = Telly.spacing.xs),
        modifier = Modifier.fillMaxSize().focusRequester(rootGroup).focusRestorer(),
    ) {
        items(all, key = { it.key }) { item ->
            TellyListItem(
                headline = item.label,
                supporting = item.value,
                onClick = item.onClick,
                enabled = item.enabled,
                leading = { Icon(item.icon, contentDescription = null, modifier = Modifier.size(26.dp)) },
                trailing = if (item.opensPage) {
                    { Icon(TellyIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(22.dp)) }
                } else {
                    null
                },
                modifier = (if (item.key == target) Modifier.focusRequester(requester) else Modifier)
                    .onFocusChanged { if (it.isFocused) onFocused(item.key) },
            )
        }
    }
    FocusOnShow(requester, refocusToken)
}

private data class Choice(val id: String?, val label: String, val selected: Boolean)

@Composable
private fun ChoicePage(title: String, options: List<Choice>, onChoose: (String?) -> Unit, subtitle: String? = null) {
    val requester = remember { FocusRequester() }
    val initial = options.indexOfFirst { it.selected }.coerceAtLeast(0)
    PanelTitle(title, subtitle)
    LazyColumn(contentPadding = PaddingValues(vertical = Telly.spacing.sm, horizontal = Telly.spacing.xs), modifier = Modifier.fillMaxSize()) {
        items(options.size) { i ->
            val o = options[i]
            TellyListItem(
                headline = o.label,
                selected = o.selected,
                onClick = { onChoose(o.id) },
                modifier = if (i == initial) Modifier.focusRequester(requester) else Modifier,
            )
        }
    }
    FocusOnShow(requester)
}

@Composable
private fun PanelTitle(title: String, subtitle: String?) {
    val c = Telly.colors
    Column(Modifier.fillMaxWidth().padding(start = Telly.spacing.md, bottom = Telly.spacing.sm)) {
        Text(text = title, style = Telly.type.headline, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        if (subtitle != null) {
            Text(text = subtitle, style = Telly.type.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Technical playback details for advanced viewers. Read-only; holds focus so Back returns to the list. */
@Composable
private fun DiagnosticsPage(d: PlaybackDiagnostics) {
    val c = Telly.colors
    val focus = remember { FocusRequester() }
    val none = stringResource(R.string.diag_none)
    PanelTitle(stringResource(R.string.diag_title), null)
    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .focusable()
            .verticalScroll(rememberScrollState()),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm), modifier = Modifier.padding(Telly.spacing.md)) {
            for ((label, value) in diagnosticsRows(d, none)) {
                Column {
                    Text(text = label, style = Telly.type.label, color = c.textSecondary)
                    Text(text = value, style = Telly.type.body, color = c.textPrimary)
                }
            }
        }
    }
    FocusOnShow(focus)
}

@Composable
fun diagnosticsRows(d: PlaybackDiagnostics, none: String): List<Pair<String, String>> = listOf(
    stringResource(R.string.diag_source) to (d.streamUrl?.let { stripQuery(it) } ?: none),
    stringResource(R.string.diag_attempt) to if (d.streamCount > 0) "${d.streamIndex + 1}/${d.streamCount} · ${d.attempt + 1}" else none,
    stringResource(R.string.diag_startup) to (d.lastStartupLatencyMs?.let { "$it ms" } ?: none),
    stringResource(R.string.diag_resolution) to (d.resolution ?: none),
    stringResource(R.string.diag_codecs) to listOfNotNull(d.videoCodec, d.audioCodec).joinToString(" / ").ifEmpty { none },
    stringResource(R.string.diag_bitrate) to (d.bitrateEstimate?.let { "%.1f Mbit/s".format(it / 1_000_000.0) } ?: none),
    stringResource(R.string.diag_buffer) to "%.1f s".format(d.bufferedMs / 1000.0),
    stringResource(R.string.diag_dropped) to d.droppedFrames.toString(),
    stringResource(R.string.diag_last_error) to (listOfNotNull(d.lastErrorKind?.name, d.lastErrorDetail).joinToString(" · ").ifEmpty { none }),
    stringResource(R.string.diag_log) to d.log.takeLast(8).joinToString("\n").ifEmpty { none },
)

/** Never show query strings (they can carry tokens) even to advanced users. */
fun stripQuery(url: String): String = url.substringBefore('?').substringBefore('#')
