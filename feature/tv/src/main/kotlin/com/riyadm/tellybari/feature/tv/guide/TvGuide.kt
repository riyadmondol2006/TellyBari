package com.riyadm.tellybari.feature.tv.guide

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.TellyButton
import com.riyadm.tellybari.core.designsystem.component.TellyButtonSize
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellyListItem
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.component.rememberTellyFocusIndication
import com.riyadm.tellybari.core.designsystem.component.tellyFocusIndicator
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.guide.GuideUiState
import com.riyadm.tellybari.core.ui.guide.GuideViewModel
import com.riyadm.tellybari.core.ui.text.filterLabel
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.tv.TvBrowseViewModel
import com.riyadm.tellybari.feature.tv.components.KeyHint
import com.riyadm.tellybari.feature.tv.components.KeyHintItem
import com.riyadm.tellybari.feature.tv.components.TvDialog
import com.riyadm.tellybari.feature.tv.components.backCloseHint
import com.riyadm.tellybari.feature.tv.components.TvScreen
import com.riyadm.tellybari.feature.tv.components.TvTimeFormat
import com.riyadm.tellybari.feature.tv.components.rememberNowMillis
import com.riyadm.tellybari.feature.tv.components.rememberTimeFormat
import com.riyadm.tellybari.feature.tv.components.tryRequestFocus
import com.riyadm.tellybari.feature.tv.input.TvKeys
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.riyadm.tellybari.feature.tv.R as TvR

private val ChannelColumnWidth = 260.dp
private val COMPACT_GUIDE_HEIGHT = 300.dp
private val CLOCK_MIN_WIDTH = 800.dp
/** Rows never get lower than this, whatever the type. */
private val MinRowHeight = 56.dp
/** Above and below a programme's two lines inside its cell. */
private val CellPaddingV = 2.dp
private val MinSlotWidth = 170.dp

/**
 * Classic programme guide: a channel column, a time header in 30-minute slots, programme cells sized by duration and
 * a "now" line. The grid is one focus target with a logical cursor, so D-pad moves are exact: Left/Right go to the
 * previous/next programme (shifting the time window at the edges), Up/Down keep the time position. Only the rows
 * on screen (plus a margin) load programmes, so thousands of channels stay smooth.
 *
 * It opens on the viewer's own channels — Favorites when there are any, else Recently watched, else the current
 * list — scrolled to the playing channel; the first button of the day row switches the list. A summary above the
 * grid spells out the focused programme (full title, time, description), so a cut-off cell can always be read.
 */
@Composable
fun TvGuide(
    guideVm: GuideViewModel,
    watchVm: WatchViewModel,
    browseVm: TvBrowseViewModel,
    onTune: (Channel, ChannelFilter) -> Unit,
    onBack: () -> Unit,
) {
    val state by guideVm.state.collectAsStateWithLifecycle()
    val watch by watchVm.state.collectAsStateWithLifecycle()
    val times = rememberTimeFormat(state.zone)
    var initialized by rememberSaveable { mutableStateOf(false) }
    val favorites by remember { browseVm.favoritesIn(FavoriteGroup.DEFAULT_ID) }.collectAsStateWithLifecycle(null)
    val recent by remember { browseVm.recent() }.collectAsStateWithLifecycle(null)
    LaunchedEffect(Unit) {
        if (!initialized) {
            val lineup = watch.lineupFilter
            val start = when {
                lineup is ChannelFilter.Favorites -> lineup
                browseVm.favoritesIn(FavoriteGroup.DEFAULT_ID).first().any { !it.isBlocked } -> ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID)
                browseVm.recent().first().any { !it.isBlocked } -> ChannelFilter.Recent
                else -> lineup
            }
            guideVm.setFilter(start)
            guideVm.jumpToNow()
            initialized = true
        }
    }
    // The lists the guide can show: the viewer's own first, then the zapping list, then everything.
    val filterChoices = buildList {
        if (favorites.orEmpty().isNotEmpty()) add(ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID))
        if (recent.orEmpty().isNotEmpty()) add(ChannelFilter.Recent)
        add(watch.lineupFilter)
        add(ChannelFilter.All)
        add(state.filter)
    }.distinct()
    var choosingFilter by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var details by remember { mutableStateOf<Pair<Channel, Program>?>(null) }
    val gridFocus = remember { FocusRequester() }
    val filterButton = remember { FocusRequester() }
    // The header clock ticks on its own: the guide's state may still be loading when the screen opens.
    val clock by rememberNowMillis()
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // On a 640 dp canvas the title, the list button and a clock do not fit in one header row: the clock goes (the
    // time row and the "now" line still say what time it is) so the title is never cut short.
    val showClock = maxWidth >= CLOCK_MIN_WIDTH
    // No subtitle: the list button names the list and the summary names the day when it is not today, so four whole
    // channel rows fit (TV review 4 M3 for Simple Mode, TV review 5 H at Normal text).
    TvScreen(
        title = stringResource(R.string.guide_title),
        onBack = onBack,
        actions = {
            if (state.refreshing) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm)) {
                    if (!Telly.motion.reduced) TellyLoadingIndicator(size = 24.dp)
                    Text(text = stringResource(R.string.guide_loading), style = Telly.type.caption, color = Telly.colors.textSecondary)
                }
            }
            // Which channels the guide lists; OK opens the choice. Up from the day buttons reaches it; Down returns to the
            // programme that was focused in the grid.
            TellyButton(
                filterLabel(state.filter),
                onClick = { choosingFilter = true },
                style = TellyButtonStyle.Secondary,
                size = TellyButtonSize.Regular,
                icon = if (state.filter is ChannelFilter.Favorites) TellyIcons.Star else TellyIcons.ChannelList,
                modifier = Modifier
                    .focusRequester(filterButton)
                    .focusProperties { down = gridFocus },
            )
            // Room between the list button's focus ring (scaled) and the clock.
            if (showClock) {
                Text(
                    text = times.time(clock),
                    style = Telly.type.headline,
                    color = Telly.colors.textPrimary,
                    modifier = Modifier.padding(start = Telly.spacing.md),
                )
            }
        },
    ) {
        GuideBody(
            state = state,
            times = times,
            ready = initialized,
            playingChannelId = watch.channel?.id,
            playingChannelNumber = watch.channel?.number,
            guideVm = guideVm,
            onTune = { onTune(it, state.filter) },
            detailsOpen = details != null,
            onShowDetails = { details = it },
            gridFocus = gridFocus,
        )
    }
    if (choosingFilter) {
        FilterChoiceDialog(
            choices = filterChoices,
            current = state.filter,
            onChoose = {
                guideVm.setFilter(it)
                // Focus returns to the button that opened the choice (Down goes on to the grid).
                filterButton.tryRequestFocus()
                choosingFilter = false
            },
            onDismiss = {
                filterButton.tryRequestFocus()
                choosingFilter = false
            },
        )
    }
    // Drawn over the whole screen (not inside the screen's column, where it would have no room).
    details?.let { (ch, p) ->
        ProgramDetailsDialog(
            channel = ch,
            program = p,
            times = times,
            nowMillis = state.nowMillis,
            hasReminder = p.id in state.reminderProgramIds,
            onToggleReminder = { guideVm.toggleReminder(p, ch) },
            onWatch = {
                details = null
                onTune(ch, state.filter)
            },
            onDismiss = {
                gridFocus.tryRequestFocus()
                details = null
            },
            context = context,
        )
    }
    }
}

/** "Tomorrow" or the weekday for a programme that does not start today; null for today. */
@Composable
private fun programDay(startMillis: Long, nowMillis: Long, times: TvTimeFormat): String? = when (times.dayDelta(nowMillis, startMillis)) {
    0L -> null
    1L -> stringResource(R.string.guide_tomorrow)
    else -> times.weekday(startMillis)
}

@Composable
private fun GuideBody(
    state: GuideUiState,
    times: TvTimeFormat,
    ready: Boolean,
    playingChannelId: Long?,
    playingChannelNumber: Int?,
    guideVm: GuideViewModel,
    onTune: (Channel) -> Unit,
    detailsOpen: Boolean,
    onShowDetails: (Pair<Channel, Program>) -> Unit,
    gridFocus: FocusRequester,
) {
    val scope = rememberCoroutineScope()
    val nowButton = remember { FocusRequester() }
    var gridFocused by remember { mutableStateOf(false) }
    var cursorRow by rememberSaveable { mutableIntStateOf(-1) }
    var anchor by rememberSaveable { mutableLongStateOf(state.nowMillis) }
    var positionedFor by rememberSaveable { mutableStateOf<String?>(null) }
    var okDown by remember { mutableStateOf(false) }
    // How many whole rows fit (measured below); the grid shows exactly that many, never a sliced one (TV review 5 H).
    var visibleRows by remember { mutableIntStateOf(4) }
    val listState = rememberLazyListState()
    val current by rememberUpdatedState(state)

    // Back in the grid goes to the day and list buttons, keeping the grid's position (Down comes back to the same
    // programme); Back there closes the guide (TvScreen). The same model as the channel list's search bar (D30, D43).
    BackHandler(enabled = gridFocused) { nowButton.tryRequestFocus() }

    LaunchedEffect(Unit) {
        repeat(8) {
            awaitFrame()
            if (gridFocus.tryRequestFocus()) return@LaunchedEffect
        }
    }
    // Report visible rows so only those load programmes.
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.let { (it.firstOrNull()?.index ?: 0) to (it.lastOrNull()?.index ?: 0) } }
            .distinctUntilChanged()
            .collect { (first, last) -> guideVm.setVisibleRows(first, last) }
    }

    val span = state.windowSpanMillis
    val row = cursorRow.coerceIn(0, (state.channels.size - 1).coerceAtLeast(0))
    val cursorChannel = state.channels.getOrNull(row)
    val cursorAnchor = GuideLayout.clampAnchor(anchor, state.windowStart, span)
    val cursorCell = cursorChannel?.let { GuideLayout.cellAt(GuideLayout.cells(state.programs[it.id], state.windowStart, state.windowStart + span), cursorAnchor) }

    /** Scrolls by whole rows so [target] is in view with a row to spare below it (and above it when moving up). */
    fun ensureVisible(target: Int) {
        val first = listState.firstVisibleItemIndex
        val wanted = GuideLayout.firstVisibleRow(target, first, visibleRows, current.channels.size)
        if (wanted != first || listState.firstVisibleItemScrollOffset != 0) scope.launch { listState.scrollToItem(wanted) }
    }

    fun activate() {
        val ch = current.channels.getOrNull(row) ?: return
        val cell = cursorCell
        val p = cell?.program
        val now = current.nowMillis
        when {
            p == null -> onTune(ch)
            p.isLiveAt(now) -> onTune(ch)
            else -> onShowDetails(ch to p)
        }
    }

    fun onKey(e: androidx.compose.ui.input.key.KeyEvent): Boolean {
        val code = e.key.nativeKeyCode
        val down = e.type == KeyEventType.KeyDown
        val s = current
        if (s.channels.isEmpty()) return false
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (!down) return true
                if (row == 0) return false // let focus move up to the day buttons
                cursorRow = row - 1
                ensureVisible(cursorRow)
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (down && row < s.channels.lastIndex) {
                    cursorRow = row + 1
                    ensureVisible(cursorRow)
                }
            }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (!down) return true
                val programs = s.channels.getOrNull(row)?.let { s.programs[it.id] }
                val move = if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    GuideLayout.moveRight(programs, cursorAnchor, s.windowStart, s.windowSpanMillis)
                } else {
                    GuideLayout.moveLeft(programs, cursorAnchor, s.windowStart, s.windowSpanMillis)
                }
                if (move.shiftSlots != 0) guideVm.shiftWindow(move.shiftSlots)
                anchor = move.anchor
            }
            in TvKeys.CHANNEL_UP, in TvKeys.CHANNEL_DOWN -> {
                if (down) {
                    val page = (visibleRows - 1).coerceAtLeast(1)
                    cursorRow = (row + if (code in TvKeys.CHANNEL_UP) -page else page).coerceIn(0, s.channels.lastIndex)
                    ensureVisible(cursorRow)
                }
            }
            in TvKeys.OK -> {
                if (down) {
                    if (e.nativeKeyEvent.repeatCount == 0) okDown = true
                } else if (okDown) {
                    okDown = false
                    activate()
                }
            }
            else -> return false
        }
        return true
    }

    // What OK does on the focused programme, also offered to accessibility services as the grid's click action (D).
    val p = cursorCell?.program
    val activateLabel = stringResource(if (p == null || p.isLiveAt(state.nowMillis)) R.string.action_watch else TvR.string.tv_guide_program_details)
    val gridDescription = cursorChannel?.let { ch ->
        guideCursorDescription(ch, p, loaded = ch.id in state.loadedChannelIds, times = times, nowMillis = state.nowMillis)
    }.orEmpty()

    val simple = compactGuide()
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // On a 640 x 360 dp canvas (1280 x 720 at xhdpi), and always in Simple Mode or with Extra large text (larger type),
    // the summary is the compact form and the day buttons keep to one row, so more channel rows stay visible.
    val compactSummary = maxHeight < COMPACT_GUIDE_HEIGHT || simple
    // Descriptions take a line only when the guide has any (TV review 5 H: an empty line cost a channel row).
    val hasDescriptions = remember(state.programs) { state.programs.values.any { list -> list.any { !it.description.isNullOrBlank() } } }
    Column(Modifier.fillMaxSize()) {
        DayButtons(guideVm, state, times, nowButton, gridFocus, fewer = simple)
        FocusedProgramSummary(
            channel = cursorChannel,
            program = p,
            loaded = cursorChannel?.id?.let { it in state.loadedChannelIds } == true,
            times = times,
            compact = compactSummary,
            descriptionLine = hasDescriptions,
            nowMillis = state.nowMillis,
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val areaWidth = maxWidth - ChannelColumnWidth
            LaunchedEffect(areaWidth) {
                val slots = GuideLayout.slotsThatFit(areaWidth.value, MinSlotWidth.value)
                guideVm.setWindowSpan(slots * SLOT_MS)
            }
            val geometry = guideRowGeometry()
            Column(Modifier.fillMaxSize()) {
                TimeHeader(state, times, areaWidth, backHint = if (gridFocused) GuideBackHint.DAYS_AND_LISTS else GuideBackHint.CLOSE)
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    // Whole rows only, ending above the screen's safe area: the last row is never in the overscan band.
                    val rowsFit = ((maxHeight - Telly.spacing.tvSafeVertical - geometry.topInset) / geometry.rowHeight).toInt().coerceAtLeast(1)
                    LaunchedEffect(rowsFit) { visibleRows = rowsFit }
                    // Start on the playing channel at the current time, once per list: when the guide opens and whenever the
                    // viewer picks another list. A list without the playing channel (a channel hidden while it does not
                    // work) starts at the nearest number, never simply at the top. Waits for the rows of the chosen list.
                    LaunchedEffect(ready, state.filter, state.channelsFilter, state.channels) {
                        if (!ready || state.channels.isEmpty() || state.channelsFilter != state.filter) return@LaunchedEffect
                        val key = state.filter.toString()
                        if (positionedFor == key) return@LaunchedEffect
                        positionedFor = key
                        cursorRow = GuideLayout.startRow(state.channels, playingChannelId, playingChannelNumber)
                        anchor = state.nowMillis
                        listState.scrollToItem(GuideLayout.openingFirstRow(cursorRow, rowsFit, state.channels.size))
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(geometry.topInset + geometry.rowHeight * rowsFit)
                            .semantics {
                                liveRegion = LiveRegionMode.Polite
                                contentDescription = gridDescription
                                onClick(label = activateLabel) {
                                    activate()
                                    true
                                }
                            }
                            .onKeyEvent(::onKey)
                            // Up from the first row goes to "Now", the most useful of the day buttons.
                            .focusProperties { up = nowButton }
                            .focusRequester(gridFocus)
                            .onFocusChanged { gridFocused = it.isFocused }
                            .focusable(),
                    ) {
                        if (state.channels.isEmpty()) {
                            // Until the chosen list has arrived, say so: "No channels here yet" would be untrue.
                            val loading = !ready || state.channelsFilter != state.filter
                            Text(
                                text = stringResource(if (loading) R.string.guide_loading else R.string.list_empty),
                                style = Telly.type.body,
                                color = Telly.colors.textSecondary,
                                modifier = Modifier.padding(Telly.spacing.lg),
                            )
                        } else {
                            GuideRows(
                                state = state,
                                listState = listState,
                                areaWidth = areaWidth,
                                geometry = geometry,
                                cursorRow = row,
                                cursorCell = cursorCell,
                                gridFocused = gridFocused,
                                playingChannelId = playingChannelId,
                                times = times,
                            )
                            NowLine(state, areaWidth)
                        }
                    }
                }
            }
        }
    }
    }

    // Back from the details dialog: the grid takes focus again (after the dialog has left composition).
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(detailsOpen) {
        if (detailsOpen) {
            wasOpen = true
            return@LaunchedEffect
        }
        if (!wasOpen) return@LaunchedEffect
        wasOpen = false
        repeat(8) {
            awaitFrame()
            if (gridFocus.tryRequestFocus()) return@LaunchedEffect
        }
    }
}

/**
 * What a screen reader says for the focused place in the grid: channel, programme and time, or why there is nothing to
 * say ("Program information unavailable", "Loading…"), and when the channel is not working right now (TV review 5 D).
 */
@Composable
private fun guideCursorDescription(channel: Channel, program: Program?, loaded: Boolean, times: TvTimeFormat, nowMillis: Long): String {
    val programPart = when {
        program != null -> listOfNotNull(
            program.title,
            programDay(program.startMillis, nowMillis, times),
            times.time(program.startMillis) + " – " + times.time(program.endMillis),
        ).joinToString(", ")
        loaded -> stringResource(R.string.program_unavailable)
        else -> stringResource(R.string.guide_loading)
    }
    val notWorking = if (channel.isTemporarilyUnavailable) ", " + stringResource(R.string.channel_not_working_now) else ""
    return channel.number.toString() + " " + channel.name + ": " + programPart + notWorking
}

/**
 * [◀ Earlier] [Now] [Tomorrow] [weekday] [weekday] [Later ▶] — [fewer] (Simple Mode) leaves out the two weekdays. A flow
 * row: when the buttons do not fit (640 dp canvases) they wrap onto a second line instead of being cut short ("Th…") or
 * pushing Earlier / Later off the screen. Down from any of them returns to the programme focused in the grid.
 */
@Composable
private fun DayButtons(
    guideVm: GuideViewModel,
    state: GuideUiState,
    times: TvTimeFormat,
    nowButton: FocusRequester,
    gridFocus: FocusRequester,
    fewer: Boolean,
) {
    val day = 24 * 60 * 60_000L
    val size = TellyButtonSize.Regular
    val toGrid = Modifier.focusProperties { down = gridFocus }
    FlowRow(
        Modifier.fillMaxWidth().padding(bottom = Telly.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        TellyButton(
            stringResource(R.string.guide_earlier),
            onClick = { guideVm.shiftWindow(-(state.windowSpanMillis / SLOT_MS).toInt()) },
            style = TellyButtonStyle.Quiet,
            size = size,
            icon = TellyIcons.ChevronLeft,
            modifier = toGrid,
        )
        TellyButton(
            stringResource(R.string.guide_now),
            onClick = guideVm::jumpToNow,
            style = TellyButtonStyle.Secondary,
            size = size,
            icon = TellyIcons.Clock,
            modifier = Modifier.focusRequester(nowButton).then(toGrid),
        )
        TellyButton(stringResource(R.string.guide_tomorrow), onClick = { guideVm.jumpToDay(1) }, style = TellyButtonStyle.Secondary, size = size, modifier = toGrid)
        // Simple Mode: Earlier / Now / Tomorrow / Later only, so the row never wraps and leaves "Later" alone on a line.
        if (!fewer) {
            for (offset in 2..3) {
                TellyButton(
                    times.weekday(state.nowMillis + offset * day),
                    onClick = { guideVm.jumpToDay(offset) },
                    style = TellyButtonStyle.Secondary,
                    size = size,
                    modifier = toGrid,
                )
            }
        }
        TellyButton(
            stringResource(R.string.guide_later),
            onClick = { guideVm.shiftWindow((state.windowSpanMillis / SLOT_MS).toInt()) },
            style = TellyButtonStyle.Quiet,
            size = size,
            icon = TellyIcons.ChevronRight,
            modifier = toGrid,
        )
    }
}

/**
 * The focused programme written out in full, so a cut-off cell can always be read (TV review 5 I). Fixed height for a
 * given screen, so the grid never jumps.
 * - Full form: the title (scrolling when it is longer than the line; under reduced motion it may take a second line),
 *   "day time – time · channel", and one line of description when the guide has descriptions ([descriptionLine]).
 * - Compact form (Simple Mode, Extra large text, 640 x 360 dp): "time · title · channel" — the time first, so it is
 *   never cut — on one scrolling line, or on up to two lines under reduced motion (Simple Mode), naming the day when it
 *   is not today ("Tomorrow 6:00 AM – 6:24 AM").
 */
@Composable
private fun FocusedProgramSummary(
    channel: Channel?,
    program: Program?,
    loaded: Boolean,
    times: TvTimeFormat,
    compact: Boolean,
    descriptionLine: Boolean,
    nowMillis: Long,
) {
    val c = Telly.colors
    val reduced = Telly.motion.reduced
    val density = LocalDensity.current
    val titleStyle = if (compact) Telly.type.bodyStrong else Telly.type.title
    val extraLine = descriptionLine || reduced
    val height = with(density) {
        when {
            compact -> titleStyle.lineHeight.toDp() * (if (reduced) 2 else 1)
            else -> titleStyle.lineHeight.toDp() + Telly.type.caption.lineHeight.toDp() + (if (extraLine) Telly.type.body.lineHeight.toDp() else 0.dp)
        }
    } + Telly.spacing.xs
    Column(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clipToBounds()
            .padding(start = Telly.spacing.sm, end = Telly.spacing.sm, bottom = Telly.spacing.xs)
            .semantics(mergeDescendants = true) {},
    ) {
        if (channel == null) return@Column
        val title = program?.title ?: if (loaded) stringResource(R.string.program_unavailable) else ""
        // Name the day when it is not today ("Tomorrow 9:00 PM"): the screen has no other place that says it.
        val day = program?.let { programDay(it.startMillis, nowMillis, times) }
        val time = program?.let { listOfNotNull(day, times.time(it.startMillis) + " – " + times.time(it.endMillis)).joinToString(" ") }
        val where = channel.number.toString() + "  " + channel.name
        if (compact) {
            Text(
                text = listOfNotNull(time, title.takeIf { it.isNotEmpty() }, where).joinToString("  ·  "),
                style = titleStyle,
                color = c.textPrimary,
                maxLines = if (reduced) 2 else 1,
                softWrap = reduced,
                overflow = if (reduced) TextOverflow.Ellipsis else TextOverflow.Clip,
                modifier = if (reduced) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1_200),
            )
            return@Column
        }
        var titleLines by remember(title) { mutableIntStateOf(1) }
        Text(
            text = title,
            style = titleStyle,
            color = c.textPrimary,
            maxLines = if (reduced) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = reduced,
            onTextLayout = { titleLines = it.lineCount },
            modifier = if (reduced) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1_200),
        )
        val line = time?.let { stringResource(R.string.guide_focused_time, it, where) } ?: where
        Text(text = line, style = Telly.type.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (descriptionLine && titleLines < 2) {
            program?.description?.takeIf { it.isNotBlank() }?.let {
                Text(text = it, style = Telly.type.body, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Which channels the guide lists. The chosen one is marked; Cancel is Back. */
@Composable
private fun FilterChoiceDialog(choices: List<ChannelFilter>, current: ChannelFilter, onChoose: (ChannelFilter) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val initial = choices.indexOf(current).coerceAtLeast(0)
    TvDialog(title = stringResource(TvR.string.tv_guide_choose_list), onDismiss = onDismiss, initialFocus = first, maxWidth = 640.dp) {
        // listFocusPadding: the focused row's ring and scale stay inside the list (Simple Mode's ring is wider).
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), contentPadding = PaddingValues(Telly.spacing.listFocusPadding)) {
            itemsIndexed(choices, key = { _, f -> f.toString() }) { i, f ->
                TellyListItem(
                    headline = filterLabel(f),
                    selected = f == current,
                    onClick = { onChoose(f) },
                    leading = {
                        Icon(
                            when (f) {
                                is ChannelFilter.Favorites -> TellyIcons.Star
                                ChannelFilter.Recent -> TellyIcons.History
                                else -> TellyIcons.ChannelList
                            },
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    modifier = if (i == initial) Modifier.focusRequester(first) else Modifier,
                )
            }
        }
    }
}

/** Which key hint the time header's corner shows: what Back does where focus is (D43). */
private enum class GuideBackHint { DAYS_AND_LISTS, CLOSE }

/**
 * The 30-minute times above the grid. The corner above the channel column says what Back does: "[Back] Days and lists"
 * while the grid has focus, "[Back] Close" on the day and list buttons (D43).
 */
@Composable
private fun TimeHeader(state: GuideUiState, times: TvTimeFormat, areaWidth: Dp, backHint: GuideBackHint) {
    val c = Telly.colors
    val slots = (state.windowSpanMillis / SLOT_MS).toInt()
    val hint = when (backHint) {
        GuideBackHint.DAYS_AND_LISTS -> KeyHint(listOf(stringResource(TvR.string.tv_key_back)), stringResource(TvR.string.tv_guide_hint_days_and_lists))
        GuideBackHint.CLOSE -> backCloseHint()
    }
    Box(Modifier.fillMaxWidth().heightIn(min = with(LocalDensity.current) { Telly.type.caption.lineHeight.toDp() } + Telly.spacing.xs)) {
        KeyHintItem(
            hint,
            style = Telly.type.label,
            modifier = Modifier.width(ChannelColumnWidth - Telly.spacing.sm).align(Alignment.CenterStart),
        )
        for (i in 0 until slots) {
            val t = state.windowStart + i * SLOT_MS
            Text(
                text = times.time(t),
                style = Telly.type.caption,
                color = c.textSecondary,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = ChannelColumnWidth + areaWidth * (i.toFloat() / slots) + Telly.spacing.sm),
            )
        }
    }
}

@Composable
private fun NowLine(state: GuideUiState, areaWidth: Dp) {
    val now = state.nowMillis
    if (now < state.windowStart || now >= state.windowEnd) return
    val x = ChannelColumnWidth + areaWidth * GuideLayout.fraction(now, state.windowStart, state.windowSpanMillis)
    // Thin and slightly translucent so programme titles under it stay readable.
    Box(Modifier.offset(x = x - 1.dp).width(2.dp).fillMaxHeight().background(Telly.colors.live.copy(alpha = 0.7f)))
}

/**
 * Row geometry: tall enough for a programme title and its time in the current type, with room inside the row for the
 * focused cell's ring, so a ring on the top row is never clipped and nothing of the row above shows under the time
 * header (TV review 5 H). [topInset] is the part of the ring that reaches above a row.
 */
private class GuideRowGeometry(val rowHeight: Dp, val rowPadding: Dp, val topInset: Dp)

@Composable
private fun guideRowGeometry(): GuideRowGeometry {
    val density = LocalDensity.current
    val outset = Telly.focus.outset
    val rowPadding = outset / 2
    val content = with(density) { Telly.type.bodyStrong.lineHeight.toDp() + Telly.type.caption.lineHeight.toDp() }
    val height = (content + CellPaddingV * 2 + rowPadding * 2).coerceAtLeast(MinRowHeight)
    return GuideRowGeometry(rowHeight = height, rowPadding = rowPadding, topInset = outset - rowPadding)
}

@Composable
private fun GuideRows(
    state: GuideUiState,
    listState: LazyListState,
    areaWidth: Dp,
    geometry: GuideRowGeometry,
    cursorRow: Int,
    cursorCell: GuideCell?,
    gridFocused: Boolean,
    playingChannelId: Long?,
    times: TvTimeFormat,
) {
    // Exactly the rows that fit (the box around it is that tall); scrolling is by whole rows (GuideLayout.firstVisibleRow).
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = geometry.topInset),
        modifier = Modifier.fillMaxSize(),
        userScrollEnabled = false,
    ) {
        itemsIndexed(state.channels, key = { _, ch -> ch.id }, contentType = { _, _ -> 0 }) { index, ch ->
            GuideRow(
                channel = ch,
                programs = state.programs[ch.id],
                loaded = ch.id in state.loadedChannelIds,
                state = state,
                areaWidth = areaWidth,
                geometry = geometry,
                cursorCell = if (index == cursorRow) cursorCell else null,
                gridFocused = gridFocused,
                isPlaying = ch.id == playingChannelId,
                times = times,
            )
        }
    }
}

@Composable
private fun GuideRow(
    channel: Channel,
    programs: List<Program>?,
    loaded: Boolean,
    state: GuideUiState,
    areaWidth: Dp,
    geometry: GuideRowGeometry,
    cursorCell: GuideCell?,
    gridFocused: Boolean,
    isPlaying: Boolean,
    times: TvTimeFormat,
) {
    val c = Telly.colors
    val span = state.windowSpanMillis
    val cells = remember(programs, state.windowStart, span) { GuideLayout.cells(programs, state.windowStart, state.windowStart + span) }
    Row(
        Modifier.fillMaxWidth().height(geometry.rowHeight).padding(vertical = geometry.rowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.width(ChannelColumnWidth).fillMaxHeight().padding(end = Telly.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
        ) {
            ChannelNumberBadge(channel.number, emphasized = isPlaying)
            ChannelLogo(url = channel.logoUrl, name = channel.name, size = 40.dp)
            Text(
                text = channel.name,
                style = Telly.type.bodyStrong,
                color = if (cursorCell != null) c.textPrimary else c.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.width(areaWidth).fillMaxHeight()) {
            for (cell in cells) {
                val x = areaWidth * GuideLayout.fraction(cell.start, state.windowStart, span)
                val w = areaWidth * GuideLayout.fraction(cell.end, state.windowStart, span) - x
                GuideCellView(
                    cell = cell,
                    loaded = loaded,
                    isCursor = cursorCell == cell,
                    gridFocused = gridFocused,
                    live = cell.program?.isLiveAt(state.nowMillis) == true,
                    reminder = cell.program?.id?.let { it in state.reminderProgramIds } == true,
                    times = times,
                    modifier = Modifier.offset(x = x).width(w).fillMaxHeight().padding(horizontal = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun GuideCellView(
    cell: GuideCell,
    loaded: Boolean,
    isCursor: Boolean,
    gridFocused: Boolean,
    live: Boolean,
    reminder: Boolean,
    times: TvTimeFormat,
    modifier: Modifier = Modifier,
) {
    val c = Telly.colors
    val focused = isCursor && gridFocused
    // The grid is a single focus target; the cursor cell shows the standard Telly focus treatment from its very first
    // frame (an interaction emitted before the indication collects it would be lost: the ring appeared only after a key).
    val indication = rememberTellyFocusIndication(focused = focused, variant = TellyFocusVariant.Row, scaleOnFocus = false)
    val shape = RoundedCornerShape(Telly.radius.sm)
    val empty = cell.program == null
    // An empty row ("Program information unavailable") is as wide as the screen: when focused it keeps the ring but
    // not the bright focused fill, which would be a glaring full-width bar (especially in high contrast).
    val container = when {
        empty -> if (isCursor) c.surfaceHigh else c.surfaceRaised
        focused -> c.surfaceFocused
        isCursor -> c.selected
        live -> c.surfaceHigh
        else -> c.surfaceRaised
    }
    val content = when {
        empty -> c.textPrimary
        focused -> c.onSurfaceFocused
        isCursor -> c.onSelected
        else -> c.textPrimary
    }
    Box(
        modifier
            .tellyFocusIndicator(indication, shape)
            .background(container, shape)
            // Focus on an empty row is drawn as a ring inside the cell (never only by the fill, never clipped).
            .then(if (empty && focused) Modifier.border(Telly.focus.ringWidth, c.focus, shape) else Modifier)
            .padding(horizontal = Telly.spacing.sm, vertical = CellPaddingV),
        contentAlignment = Alignment.CenterStart,
    ) {
        val p = cell.program
        if (p == null) {
            Text(
                text = if (loaded) stringResource(R.string.program_unavailable) else "",
                style = Telly.type.caption,
                color = content.copy(alpha = 0.74f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xs)) {
                    if (reminder) Icon(TellyIcons.Bell, contentDescription = stringResource(R.string.reminder_set), tint = content, modifier = Modifier.size(16.dp))
                    Text(text = p.title, style = Telly.type.bodyStrong, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // A cell too narrow for its whole time range leaves it out instead of showing "2:07 AM –" or "1:"; the
                // summary above the grid always gives the full time (TV review 5 I).
                WholeOrNothing {
                    Text(
                        text = times.time(p.startMillis) + " – " + times.time(p.endMillis),
                        style = Telly.type.caption,
                        color = content.copy(alpha = 0.74f),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** Shows its single child only when it fits the available width in full; otherwise nothing (no half text). */
@Composable
private fun WholeOrNothing(content: @Composable () -> Unit) {
    Layout(content) { measurables, constraints ->
        val placeable = measurables.firstOrNull()?.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        if (placeable == null || placeable.width > constraints.maxWidth) {
            layout(0, 0) {}
        } else {
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
    }
}

@Composable
private fun ProgramDetailsDialog(
    channel: Channel,
    program: Program,
    times: TvTimeFormat,
    nowMillis: Long,
    hasReminder: Boolean,
    onToggleReminder: () -> Unit,
    onWatch: () -> Unit,
    onDismiss: () -> Unit,
    context: android.content.Context,
) {
    val future = program.startMillis > nowMillis
    val needsNotifications = stringResource(TvR.string.tv_reminder_needs_notifications)
    var notice by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onToggleReminder() else notice = needsNotifications
    }
    val first = remember { FocusRequester() }
    TvDialog(
        title = program.title,
        message = channel.name + " · " + times.weekday(program.startMillis) + " " +
            times.time(program.startMillis) + " – " + times.time(program.endMillis),
        onDismiss = onDismiss,
        initialFocus = first,
        maxWidth = 760.dp,
    ) {
        program.subtitle?.takeIf { it.isNotBlank() }?.let {
            Text(text = it, style = Telly.type.bodyStrong, color = Telly.colors.textPrimary)
        }
        program.description?.takeIf { it.isNotBlank() }?.let {
            Text(text = it, style = Telly.type.body, color = Telly.colors.textSecondary, maxLines = 6, overflow = TextOverflow.Ellipsis)
        }
        notice?.let { Text(text = it, style = Telly.type.bodyStrong, color = Telly.colors.warning) }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
            modifier = Modifier.padding(top = Telly.spacing.sm),
        ) {
            if (future) {
                TellyButton(
                    text = stringResource(if (hasReminder) R.string.action_cancel_reminder else R.string.action_set_reminder),
                    icon = TellyIcons.Bell,
                    onClick = {
                        if (hasReminder) {
                            onToggleReminder()
                        } else if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            // Asked only now, when the viewer actually wants a reminder.
                            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                            notice = needsNotifications
                        } else {
                            onToggleReminder()
                        }
                    },
                    modifier = Modifier.focusRequester(first),
                )
            }
            TellyButton(
                text = stringResource(R.string.action_watch),
                onClick = onWatch,
                style = if (future) TellyButtonStyle.Secondary else TellyButtonStyle.Primary,
                icon = TellyIcons.Play,
                modifier = if (future) Modifier else Modifier.focusRequester(first),
            )
            TellyButton(text = stringResource(R.string.action_close), onClick = onDismiss, style = TellyButtonStyle.Quiet)
        }
    }
}

/** Simple Mode's guide layout (fewer day buttons, one summary line, no subtitle), also used with Extra large text. */
@Composable
private fun compactGuide(): Boolean = Telly.simpleMode || Telly.textScale >= XL_TEXT_SCALE

private const val XL_TEXT_SCALE = 1.25f
