package com.riyadm.tellybari.feature.tv.guide

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.TellyButton
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyFocusVariant
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.component.rememberTellyFocusIndication
import com.riyadm.tellybari.core.designsystem.component.tellyFocusIndicator
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.guide.GuideUiState
import com.riyadm.tellybari.core.ui.guide.GuideViewModel
import com.riyadm.tellybari.core.ui.text.filterLabel
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.tv.components.TvDialog
import com.riyadm.tellybari.feature.tv.components.TvScreen
import com.riyadm.tellybari.feature.tv.components.TvTimeFormat
import com.riyadm.tellybari.feature.tv.components.rememberTimeFormat
import com.riyadm.tellybari.feature.tv.components.tryRequestFocus
import com.riyadm.tellybari.feature.tv.input.TvKeys
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import com.riyadm.tellybari.feature.tv.R as TvR

private val ChannelColumnWidth = 260.dp
private val RowHeight = 72.dp
private val MinSlotWidth = 170.dp

/**
 * Classic programme guide: a channel column, a time header in 30-minute slots, programme cells sized by duration and
 * a "now" line. The grid is one focus target with a logical cursor, so D-pad moves are exact: Left/Right go to the
 * previous/next programme (shifting the time window at the edges), Up/Down keep the time position. Only the rows
 * on screen (plus a margin) load programmes, so thousands of channels stay smooth.
 */
@Composable
fun TvGuide(
    guideVm: GuideViewModel,
    watchVm: WatchViewModel,
    onTune: (Channel, ChannelFilter) -> Unit,
    onBack: () -> Unit,
) {
    val state by guideVm.state.collectAsStateWithLifecycle()
    val watch by watchVm.state.collectAsStateWithLifecycle()
    val times = rememberTimeFormat(state.zone)
    var initialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialized) {
            guideVm.setFilter(watch.lineupFilter)
            guideVm.jumpToNow()
            initialized = true
        }
    }
    val dayLabel = dayLabel(state, times)
    val context = LocalContext.current
    var details by remember { mutableStateOf<Pair<Channel, Program>?>(null) }
    val gridFocus = remember { FocusRequester() }
    Box(Modifier.fillMaxSize()) {
    TvScreen(
        title = stringResource(R.string.guide_title),
        subtitle = filterLabel(state.filter) + " · " + dayLabel,
        onBack = onBack,
        actions = {
            if (state.refreshing) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm)) {
                    if (!Telly.motion.reduced) TellyLoadingIndicator(size = 24.dp)
                    Text(text = stringResource(R.string.guide_loading), style = Telly.type.caption, color = Telly.colors.textSecondary)
                }
            }
            Text(text = times.time(state.nowMillis), style = Telly.type.headline, color = Telly.colors.textPrimary)
        },
    ) {
        GuideBody(
            state = state,
            times = times,
            playingChannelId = watch.channel?.id,
            guideVm = guideVm,
            onTune = { onTune(it, state.filter) },
            detailsOpen = details != null,
            onShowDetails = { details = it },
            gridFocus = gridFocus,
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

@Composable
private fun dayLabel(state: GuideUiState, times: TvTimeFormat): String {
    val delta = times.dayDelta(state.nowMillis, state.windowStart)
    return when (delta) {
        0L -> stringResource(R.string.guide_today)
        1L -> stringResource(R.string.guide_tomorrow)
        else -> times.weekday(state.windowStart) + ", " + times.date(state.windowStart)
    }
}

@Composable
private fun GuideBody(
    state: GuideUiState,
    times: TvTimeFormat,
    playingChannelId: Long?,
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
    var okDown by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val current by rememberUpdatedState(state)

    // Start on the playing channel (or the first row) at the current time.
    LaunchedEffect(state.channels.isNotEmpty()) {
        if (state.channels.isEmpty() || cursorRow >= 0) return@LaunchedEffect
        cursorRow = state.channels.indexOfFirst { it.id == playingChannelId }.coerceAtLeast(0)
        anchor = state.nowMillis
        listState.scrollToItem((cursorRow - 2).coerceAtLeast(0))
    }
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

    fun ensureVisible(target: Int) {
        val info = listState.layoutInfo.visibleItemsInfo
        val first = info.firstOrNull()?.index ?: 0
        val last = info.lastOrNull()?.index ?: 0
        if (target <= first || target >= last) {
            scope.launch { listState.scrollToItem((if (target <= first) target - 1 else target - (info.size - 3)).coerceAtLeast(0)) }
        }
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
                    val page = (listState.layoutInfo.visibleItemsInfo.size - 1).coerceAtLeast(1)
                    cursorRow = (row + if (code in TvKeys.CHANNEL_UP) -page else page).coerceIn(0, s.channels.lastIndex)
                    scope.launch { listState.scrollToItem((cursorRow - 2).coerceAtLeast(0)) }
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

    Column(Modifier.fillMaxSize()) {
        DayButtons(guideVm, state, times, nowButton)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val areaWidth = maxWidth - ChannelColumnWidth
            LaunchedEffect(areaWidth) {
                val slots = GuideLayout.slotsThatFit(areaWidth.value, MinSlotWidth.value)
                guideVm.setWindowSpan(slots * SLOT_MS)
            }
            Column(Modifier.fillMaxSize()) {
                TimeHeader(state, times, areaWidth)
                Box(
                    Modifier
                        .fillMaxSize()
                        .semantics {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = cursorChannel?.let { ch ->
                                val p = cursorCell?.program
                                ch.number.toString() + " " + ch.name + ": " +
                                    (p?.let { it.title + ", " + times.time(it.startMillis) + " – " + times.time(it.endMillis) } ?: "")
                            }.orEmpty()
                        }
                        .onKeyEvent(::onKey)
                        // Up from the first row goes to "Now", the most useful of the day buttons.
                        .focusProperties { up = nowButton }
                        .focusRequester(gridFocus)
                        .onFocusChanged { gridFocused = it.isFocused }
                        .focusable(),
                ) {
                    if (state.channels.isEmpty()) {
                        Text(
                            text = stringResource(R.string.list_empty),
                            style = Telly.type.body,
                            color = Telly.colors.textSecondary,
                            modifier = Modifier.padding(Telly.spacing.lg),
                        )
                    } else {
                        GuideRows(
                            state = state,
                            listState = listState,
                            areaWidth = areaWidth,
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

@Composable
private fun DayButtons(guideVm: GuideViewModel, state: GuideUiState, times: TvTimeFormat, nowButton: FocusRequester) {
    val day = 24 * 60 * 60_000L
    Row(
        Modifier.padding(bottom = Telly.spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TellyButton(stringResource(R.string.guide_earlier), onClick = { guideVm.shiftWindow(-(state.windowSpanMillis / SLOT_MS).toInt()) }, style = TellyButtonStyle.Quiet, icon = TellyIcons.ChevronLeft)
        TellyButton(
            stringResource(R.string.guide_now),
            onClick = guideVm::jumpToNow,
            style = TellyButtonStyle.Secondary,
            icon = TellyIcons.Clock,
            modifier = Modifier.focusRequester(nowButton),
        )
        TellyButton(stringResource(R.string.guide_tomorrow), onClick = { guideVm.jumpToDay(1) }, style = TellyButtonStyle.Secondary)
        for (offset in 2..3) {
            TellyButton(times.weekday(state.nowMillis + offset * day), onClick = { guideVm.jumpToDay(offset) }, style = TellyButtonStyle.Secondary)
        }
        TellyButton(stringResource(R.string.guide_later), onClick = { guideVm.shiftWindow((state.windowSpanMillis / SLOT_MS).toInt()) }, style = TellyButtonStyle.Quiet, icon = TellyIcons.ChevronRight)
    }
}

@Composable
private fun TimeHeader(state: GuideUiState, times: TvTimeFormat, areaWidth: Dp) {
    val c = Telly.colors
    val slots = (state.windowSpanMillis / SLOT_MS).toInt()
    Box(Modifier.fillMaxWidth().height(36.dp)) {
        for (i in 0 until slots) {
            val t = state.windowStart + i * SLOT_MS
            Text(
                text = times.time(t),
                style = Telly.type.caption,
                color = c.textSecondary,
                modifier = Modifier.offset(x = ChannelColumnWidth + areaWidth * (i.toFloat() / slots) + Telly.spacing.sm),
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

@Composable
private fun GuideRows(
    state: GuideUiState,
    listState: LazyListState,
    areaWidth: Dp,
    cursorRow: Int,
    cursorCell: GuideCell?,
    gridFocused: Boolean,
    playingChannelId: Long?,
    times: TvTimeFormat,
) {
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), userScrollEnabled = false) {
        itemsIndexed(state.channels, key = { _, ch -> ch.id }, contentType = { _, _ -> 0 }) { index, ch ->
            GuideRow(
                channel = ch,
                programs = state.programs[ch.id],
                loaded = ch.id in state.loadedChannelIds,
                state = state,
                areaWidth = areaWidth,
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
    cursorCell: GuideCell?,
    gridFocused: Boolean,
    isPlaying: Boolean,
    times: TvTimeFormat,
) {
    val c = Telly.colors
    val span = state.windowSpanMillis
    val cells = remember(programs, state.windowStart, span) { GuideLayout.cells(programs, state.windowStart, state.windowStart + span) }
    Row(Modifier.fillMaxWidth().height(RowHeight).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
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
    val source = remember { MutableInteractionSource() }
    val focusInteraction = remember { FocusInteraction.Focus() }
    val focused = isCursor && gridFocused
    // The grid is a single focus target; the cursor cell shows the standard Telly focus treatment.
    LaunchedEffect(focused) {
        source.emit(if (focused) focusInteraction else FocusInteraction.Unfocus(focusInteraction))
    }
    val indication = rememberTellyFocusIndication(source, TellyFocusVariant.Row, scaleOnFocus = false)
    val shape = RoundedCornerShape(Telly.radius.sm)
    val container = when {
        focused -> c.surfaceFocused
        isCursor -> c.selected
        live -> c.surfaceHigh
        else -> c.surfaceRaised
    }
    val content = when {
        focused -> c.onSurfaceFocused
        isCursor -> c.onSelected
        else -> c.textPrimary
    }
    Box(
        modifier
            .tellyFocusIndicator(indication, shape)
            .background(container, shape)
            .padding(horizontal = Telly.spacing.sm, vertical = Telly.spacing.xs),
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
                Text(
                    text = times.time(p.startMillis) + " – " + times.time(p.endMillis),
                    style = Telly.type.caption,
                    color = content.copy(alpha = 0.74f),
                    maxLines = 1,
                )
            }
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
        Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md), modifier = Modifier.padding(top = Telly.spacing.sm)) {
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
