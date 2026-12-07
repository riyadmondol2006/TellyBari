package com.riyadm.tellybari.feature.tv.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.riyadm.tellybari.core.ui.text.latinPluralResource
import com.riyadm.tellybari.core.ui.text.latinStringResource
import com.riyadm.tellybari.feature.tv.components.FocusOnShow
import com.riyadm.tellybari.feature.tv.components.WholeRows
import com.riyadm.tellybari.feature.tv.components.wholeRowsEdgeFade
import com.riyadm.tellybari.feature.tv.components.containFocus
import com.riyadm.tellybari.feature.tv.components.tryRequestFocus
import java.util.Locale

/** Sleep timer choices in minutes (0 = off). */
val SleepTimerChoices = listOf(0, 15, 30, 45, 60, 90, 120)

data class QuickActionsData(
    val channel: Channel?,
    val tracks: TrackOptions,
    val aspect: AspectMode,
    val sleepEndsAt: Long?,
    val nowMillis: Long,
    val simpleMode: Boolean,
    /** The channel is playing, so its audio / subtitle tracks are known (otherwise those rows are left out). */
    val tracksKnown: Boolean = true,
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
    val onSettings: () -> Unit,
    /** Turns Simple Mode on or off right away. */
    val onSimpleMode: (Boolean) -> Unit,
)

private enum class QuickPage { ROOT, AUDIO, SUBTITLES, ASPECT, SLEEP }

/**
 * Quick actions ("Options", Right / Menu by default): a compact panel on the right with the things viewers change
 * while watching. Sub-choices (audio, subtitles, picture size, sleep timer) open inside the panel; Back returns to the
 * list with focus on the row that opened them, then closes the panel. Technical playback details live in
 * Settings › Advanced.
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
    // Null = the first row.
    var rootFocusKey by remember { mutableStateOf(initialItem) }
    BackHandler(enabled = page != QuickPage.ROOT) { page = QuickPage.ROOT }

    // Extra large text gets a wider panel, so row names keep to one or two lines (TV review 4, M3).
    val width = (screenWidth * if (Telly.textScale >= XL_SCALE) 0.45f else 0.4f).coerceIn(360.dp, 480.dp)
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
                            if (m == 0) stringResource(R.string.sleep_off) else latinPluralResource(R.plurals.sleep_minutes, m, m),
                            m == 0 && data.sleepEndsAt == null,
                        )
                    },
                    onChoose = { id ->
                        callbacks.onSleep(id?.toIntOrNull()?.takeIf { it > 0 })
                        page = QuickPage.ROOT
                    },
                )
            }
        }
    }
}

const val ITEM_FAVORITE = "favorite"
const val ITEM_SIMPLE = "simple"
const val ITEM_LAST = "last"
const val ITEM_GUIDE = "guide"
const val ITEM_AUDIO = "audio"
const val ITEM_SUBTITLES = "subtitles"
const val ITEM_ASPECT = "aspect"
const val ITEM_SLEEP = "sleep"
const val ITEM_INFO = "info"
const val ITEM_SETTINGS = "settings"

private data class QuickItem(
    val key: String,
    val icon: ImageVector,
    val label: String,
    val value: String? = null,
    val enabled: Boolean = true,
    val opensPage: Boolean = false,
    /** A status line with nothing to choose ("One audio track"): shown, but never takes focus. */
    val inert: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
private fun sleepSummary(data: QuickActionsData): String {
    val ends = data.sleepEndsAt ?: return stringResource(R.string.sleep_off)
    // Rounded to the nearest minute: the clock ticks every few seconds, so ceil() would over-count by one.
    val minutes = ((ends - data.nowMillis).coerceAtLeast(0) + 30_000L) / 60_000L
    return latinStringResource(R.string.sleep_remaining, minutes.toInt())
}

@Composable
private fun trackLabel(t: TrackOption, index: Int): String {
    val base = t.label.ifBlank { t.language?.let { languageLabel(it) }.orEmpty() }
    return base.ifBlank { latinStringResource(R.string.track_unknown, index + 1) }
}

@Composable
private fun RootPage(
    data: QuickActionsData,
    focusKey: String?,
    cb: QuickActionsCallbacks,
    refocusToken: Any?,
    rootGroup: FocusRequester,
    onOpen: (String, QuickPage) -> Unit,
    onFocused: (String) -> Unit,
) {
    val ch = data.channel
    val audioSelected = data.tracks.audio.firstOrNull { it.isSelected }
    val subtitleSelected = data.tracks.subtitles.firstOrNull { it.isSelected }?.takeUnless { data.tracks.subtitlesOff }
    val favorite = ch?.let {
        QuickItem(
            ITEM_FAVORITE,
            if (it.isFavorite) TellyIcons.Star else TellyIcons.StarOutline,
            stringResource(if (it.isFavorite) R.string.action_remove_favorite else R.string.action_add_favorite),
            onClick = cb.onFavorite,
        )
    }
    val simple = QuickItem(
        ITEM_SIMPLE,
        TellyIcons.Accessibility,
        stringResource(R.string.simple_mode_quick_toggle),
        // The state is written out ("On — bigger text, fewer menus"), never shown by colour alone.
        value = stringResource(if (data.simpleMode) R.string.simple_mode_quick_on else R.string.simple_mode_quick_off),
    ) { cb.onSimpleMode(!data.simpleMode) }
    val settings = QuickItem(ITEM_SETTINGS, TellyIcons.Settings, stringResource(R.string.quick_settings), onClick = cb.onSettings)
    val last = QuickItem(ITEM_LAST, TellyIcons.PreviousChannel, stringResource(R.string.quick_previous_channel), onClick = cb.onLastChannel)
    val guide = QuickItem(ITEM_GUIDE, TellyIcons.Guide, stringResource(R.string.quick_guide), onClick = cb.onGuide)
    val sleep = QuickItem(ITEM_SLEEP, TellyIcons.SleepTimer, stringResource(R.string.quick_sleep), value = sleepSummary(data), opensPage = true) {
        onOpen(ITEM_SLEEP, QuickPage.SLEEP)
    }
    val all = buildList {
        // Options always opens on its first row (D33), so that row is a harmless one to press OK on: Program guide.
        // Simple Mode stays second (the Simple Mode tip points there); the favourite toggle sits lower (TV review 5 F).
        if (data.simpleMode) {
            // Simple Mode: six rows, the everyday ones.
            add(guide)
            add(simple)
            add(last)
            favorite?.let(::add)
            add(sleep)
            add(settings)
            return@buildList
        }
        add(guide)
        add(simple)
        add(settings)
        add(last)
        favorite?.let(::add)
        if (ch != null && data.tracksKnown) {
            val audio = data.tracks.audio
            add(
                if (audio.size <= 1) {
                    // Nothing to choose: one plain status line ("One audio track"), never cut short and never focused, so
                    // no press of OK ever does nothing.
                    QuickItem(ITEM_AUDIO, TellyIcons.AudioTrack, stringResource(R.string.track_single_audio), inert = true) {}
                } else {
                    QuickItem(
                        ITEM_AUDIO, TellyIcons.AudioTrack, stringResource(R.string.quick_audio),
                        value = audioSelected?.let { trackLabel(it, audio.indexOf(it)) } ?: stringResource(R.string.track_auto),
                        opensPage = true,
                    ) { onOpen(ITEM_AUDIO, QuickPage.AUDIO) }
                },
            )
            val subs = data.tracks.subtitles
            add(
                if (subs.isEmpty()) {
                    QuickItem(ITEM_SUBTITLES, TellyIcons.Subtitles, stringResource(R.string.track_no_subtitles), inert = true) {}
                } else {
                    QuickItem(
                        ITEM_SUBTITLES, TellyIcons.Subtitles, stringResource(R.string.quick_subtitles),
                        value = subtitleSelected?.let { trackLabel(it, subs.indexOf(it)) } ?: stringResource(R.string.track_off),
                        opensPage = true,
                    ) { onOpen(ITEM_SUBTITLES, QuickPage.SUBTITLES) }
                },
            )
        }
        if (ch != null) {
            add(
                QuickItem(ITEM_ASPECT, TellyIcons.AspectRatio, stringResource(R.string.quick_aspect), value = stringResource(Labels.aspectRes(data.aspect)), opensPage = true) {
                    onOpen(ITEM_ASPECT, QuickPage.ASPECT)
                },
            )
        }
        add(sleep)
        if (ch != null) add(QuickItem(ITEM_INFO, TellyIcons.Info, stringResource(R.string.quick_channel_info), onClick = cb.onInfo))
    }
    val firstFocusable = all.indexOfFirst { !it.inert }.coerceAtLeast(0)
    val targetIndex = all.indexOfFirst { it.key == focusKey && !it.inert }.takeIf { it >= 0 } ?: firstFocusable
    val target = all[targetIndex].key
    val requester = remember { FocusRequester() }
    val firstRow = remember { FocusRequester() }
    // Start scrolled so the remembered row is composed (a lazy row that is not on screen cannot take focus), but show
    // the top of the list whenever the row fits on the first screen.
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = if (targetIndex <= TOP_ROWS) 0 else targetIndex - 2)
    PanelTitle(stringResource(R.string.quick_actions_title), data.channel?.name)
    // The panel only has a top safe inset: the last row (and its focus ring) must end above the overscan area. Rows scroll
    // whole, so no half row hangs under the title (TV review 4).
    WholeRows(listState) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(
            start = Telly.spacing.xs,
            end = Telly.spacing.xs,
            top = Telly.spacing.sm,
            bottom = Telly.spacing.sm + Telly.spacing.tvSafeVertical,
        ),
        modifier = Modifier
            .fillMaxSize()
            .wholeRowsEdgeFade(listState, Telly.colors.scrimStrong, Telly.spacing.listEdgeFade)
            .focusRequester(rootGroup)
            .focusRestorer(),
    ) {
        items(all, key = { it.key }) { item ->
            if (item.inert) {
                StatusLine(item.icon, item.label)
                return@items
            }
            TellyListItem(
                headline = item.label,
                supporting = item.value,
                supportingMaxLines = 2,
                onClick = item.onClick,
                enabled = item.enabled,
                leading = { Icon(item.icon, contentDescription = null, modifier = Modifier.size(26.dp)) },
                trailing = if (item.opensPage) {
                    { Icon(TellyIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(22.dp)) }
                } else {
                    null
                },
                modifier = Modifier
                    .then(if (item.key == target) Modifier.focusRequester(requester) else Modifier)
                    .then(if (item.key == all[firstFocusable].key) Modifier.focusRequester(firstRow) else Modifier)
                    .onFocusChanged { if (it.isFocused) onFocused(item.key) },
            )
        }
    }
    }
    // The rows changed while Options is open (Simple Mode switched on or off here): start again from whole rows with
    // the focused row in view, instead of keeping a half row under the title.
    val keys = all.map { it.key }
    var shownKeys by remember { mutableStateOf(keys) }
    LaunchedEffect(keys) {
        if (keys == shownKeys) return@LaunchedEffect
        shownKeys = keys
        val i = keys.indexOf(focusKey).coerceAtLeast(0)
        listState.scrollToItem(if (i <= TOP_ROWS) 0 else i - 2)
    }
    // Focus the remembered row (also after Settings or a dialog closes); if that fails, the first row. The panel must
    // never be open without a focused row.
    LaunchedEffect(refocusToken) {
        if (refocusToken == false) return@LaunchedEffect // a dialog opened from here owns focus
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == targetIndex }) listState.scrollToItem((targetIndex - 2).coerceAtLeast(0))
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos { }
            if (requester.tryRequestFocus()) return@LaunchedEffect
        }
        listState.scrollToItem(0)
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos { }
            if (firstRow.tryRequestFocus()) return@LaunchedEffect
        }
    }
}

/**
 * A line with nothing to choose ("One audio track"): information, not a row. Smaller, dimmer text and icon, no row
 * height or container, indented to the rows' text, never focusable (TV review 4, L9).
 */
@Composable
private fun StatusLine(icon: ImageVector, text: String) {
    val c = Telly.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = Telly.spacing.lg, end = Telly.spacing.lg, top = Telly.spacing.xs, bottom = Telly.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
    ) {
        Icon(icon, contentDescription = null, tint = c.textTertiary, modifier = Modifier.size(20.dp))
        Text(text = text, style = Telly.type.caption, color = c.textTertiary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private const val FOCUS_ATTEMPTS = 6
/** Text scale from which a layout treats the type as Extra large. */
private const val XL_SCALE = 1.25f
private const val TOP_ROWS = 3

private data class Choice(val id: String?, val label: String, val selected: Boolean)

@Composable
private fun ChoicePage(title: String, options: List<Choice>, onChoose: (String?) -> Unit, subtitle: String? = null) {
    val requester = remember { FocusRequester() }
    val initial = options.indexOfFirst { it.selected }.coerceAtLeast(0)
    PanelTitle(title, subtitle)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (initial - 3).coerceAtLeast(0))
    WholeRows(listState) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(
            start = Telly.spacing.xs,
            end = Telly.spacing.xs,
            top = Telly.spacing.sm,
            bottom = Telly.spacing.sm + Telly.spacing.tvSafeVertical,
        ),
        modifier = Modifier.fillMaxSize().wholeRowsEdgeFade(listState, Telly.colors.scrimStrong, Telly.spacing.listEdgeFade),
    ) {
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
    }
    FocusOnShow(requester)
}

@Composable
private fun PanelTitle(title: String, subtitle: String?) {
    val c = Telly.colors
    Column(Modifier.fillMaxWidth().padding(start = Telly.spacing.md, bottom = Telly.spacing.sm)) {
        Text(text = title, style = Telly.type.headline, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        if (subtitle != null) {
            Text(text = subtitle, style = Telly.type.caption, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun diagnosticsRows(d: PlaybackDiagnostics, none: String): List<Pair<String, String>> = listOf(
    stringResource(R.string.diag_source) to (d.streamUrl?.let { stripQuery(it) } ?: none),
    stringResource(R.string.diag_attempt) to if (d.streamCount > 0) "${d.streamIndex + 1}/${d.streamCount} · ${d.attempt + 1}" else none,
    stringResource(R.string.diag_startup) to (d.lastStartupLatencyMs?.let { "$it ms" } ?: none),
    stringResource(R.string.diag_resolution) to (d.resolution ?: none),
    stringResource(R.string.diag_codecs) to listOfNotNull(d.videoCodec, d.audioCodec).joinToString(" / ").ifEmpty { none },
    stringResource(R.string.diag_bitrate) to (d.bitrateEstimate?.let { String.format(Locale.ROOT, "%.1f Mbit/s", it / 1_000_000.0) } ?: none),
    stringResource(R.string.diag_buffer) to String.format(Locale.ROOT, "%.1f s", d.bufferedMs / 1000.0),
    stringResource(R.string.diag_dropped) to d.droppedFrames.toString(),
    stringResource(R.string.diag_last_error) to (listOfNotNull(d.lastErrorKind?.name, d.lastErrorDetail).joinToString(" · ").ifEmpty { none }),
    stringResource(R.string.diag_log) to d.log.takeLast(8).joinToString("\n").ifEmpty { none },
)

/** Never show query strings (they can carry tokens) even to advanced users. */
fun stripQuery(url: String): String = url.substringBefore('?').substringBefore('#')
