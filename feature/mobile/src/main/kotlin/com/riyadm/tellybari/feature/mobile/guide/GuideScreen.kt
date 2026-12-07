package com.riyadm.tellybari.feature.mobile.guide

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.LiveBadge
import com.riyadm.tellybari.core.designsystem.component.TellyButton
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyFilterChip
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.guide.GuideViewModel
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.app.MobileNav
import com.riyadm.tellybari.feature.mobile.channels.COMPACT_HEIGHT_DP
import com.riyadm.tellybari.feature.mobile.channels.FilterFacets
import com.riyadm.tellybari.feature.mobile.channels.LineupFilterRow
import com.riyadm.tellybari.feature.mobile.common.Choice
import com.riyadm.tellybari.feature.mobile.common.ChoiceSheet
import com.riyadm.tellybari.feature.mobile.common.TellySheet
import com.riyadm.tellybari.feature.mobile.common.TimeFormatter
import com.riyadm.tellybari.feature.mobile.common.rememberTimeFormatter
import com.riyadm.tellybari.feature.mobile.common.windowHeightDp
import com.riyadm.tellybari.feature.mobile.layout.EdgesDp
import com.riyadm.tellybari.feature.mobile.player.rememberNow
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged

private const val HOUR_MS = 60 * 60_000L

/**
 * Touch program guide: channel column + horizontally scrolling timeline (30-minute slots), program blocks sized by
 * duration, a now line, day picker and Earlier / Now / Later buttons (accessible alternatives to dragging).
 * Only the rows on screen load programs, so it stays smooth with thousands of channels.
 */
@Composable
fun GuideScreen(
    vm: WatchViewModel,
    guideVm: GuideViewModel,
    settingsVm: SettingsViewModel,
    padding: EdgesDp,
    nav: MobileNav,
) {
    val g by guideVm.state.collectAsStateWithLifecycle()
    val watch by vm.state.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val countries by vm.countries.collectAsStateWithLifecycle()
    val languages by vm.languages.collectAsStateWithLifecycle()
    val groups by vm.favoriteGroups.collectAsStateWithLifecycle()
    val c = Telly.colors
    val simple = Telly.simpleMode
    val fmt = rememberTimeFormatter(g.zone)
    var details by remember { mutableStateOf<Pair<Program, Channel>?>(null) }

    // Start in the same list as Live TV the first time the guide opens.
    var synced by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        guideVm.setWindowSpan(GuideMath.WINDOW_SPAN_MS)
        if (!synced) {
            synced = true
            guideVm.setFilter(watch.lineupFilter)
            guideVm.jumpToNow()
        }
    }

    if (!g.epgEnabled) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(start = padding.left.dp, top = padding.top.dp, end = padding.right.dp)
                .padding(Telly.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
        ) {
            Text(
                stringResource(UiR.string.guide_title),
                style = Telly.type.headline,
                color = c.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.mobile_guide_off), style = Telly.type.body, color = c.textSecondary)
            TellyButton(text = stringResource(R.string.mobile_turn_on), onClick = { settingsVm.update { it.copy(epgEnabled = true) } })
        }
        return
    }

    val density = LocalDensity.current
    val slotWidth = if (simple) 190.dp else 150.dp
    val pxPerMs = with(density) { slotWidth.toPx() } / GuideMath.SLOT_MS.toDouble()
    val rowHeight = if (simple) 88.dp else 72.dp
    val channelColumn = if (simple) 120.dp else 104.dp
    val now = rememberNow(30_000L)

    // Absolute time at the left edge of the timeline viewport.
    var viewStart by rememberSaveable { mutableDoubleStateOf(GuideMath.dayStart(0, System.currentTimeMillis(), g.zone).toDouble()) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(start = padding.left.dp, top = padding.top.dp, end = padding.right.dp),
    ) {
        // --- header ---------------------------------------------------------------------------------------------
        val currentDay by remember(g.zone) {
            derivedStateOf { GuideMath.dayOffset(viewStart.toLong() + HOUR_MS / 2, System.currentTimeMillis(), g.zone) }
        }
        val dayLabel: @Composable (Int) -> String = { day ->
            when (day) {
                0 -> stringResource(UiR.string.guide_today)
                1 -> stringResource(UiR.string.guide_tomorrow)
                else -> fmt.weekday(GuideMath.dayStart(day, now, g.zone))
            }
        }
        val pickDay: (Int) -> Unit = { day ->
            guideVm.jumpToDay(day, g.zone)
            viewStart = GuideMath.dayStart(day, System.currentTimeMillis(), g.zone).toDouble()
        }
        val timeButtons: @Composable () -> Unit = {
            IconButton(onClick = { viewStart = (viewStart - HOUR_MS) }) {
                Icon(TellyIcons.ChevronLeft, contentDescription = stringResource(UiR.string.guide_earlier))
            }
            TellyButton(
                text = stringResource(UiR.string.guide_now),
                style = TellyButtonStyle.Quiet,
                onClick = {
                    guideVm.jumpToNow()
                    viewStart = GuideMath.dayStart(0, System.currentTimeMillis(), g.zone).toDouble()
                },
            )
            IconButton(onClick = { viewStart = (viewStart + HOUR_MS) }) {
                Icon(TellyIcons.ChevronRight, contentDescription = stringResource(UiR.string.guide_later))
            }
        }
        val filters: @Composable (Modifier) -> Unit = { m ->
            LineupFilterRow(
                filter = g.filter,
                facets = FilterFacets(categories, countries, languages, groups),
                onFilter = guideVm::setFilter,
                modifier = m,
            )
        }
        // Phone held sideways: day, filters and time buttons share one row so more channels fit.
        val compact = windowHeightDp() < COMPACT_HEIGHT_DP
        if (compact) {
            var dayPicker by rememberSaveable { mutableStateOf(false) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = Telly.spacing.lg, end = Telly.spacing.xs, top = Telly.spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TellyFilterChip(
                    label = dayLabel(currentDay),
                    selected = false,
                    leadingIcon = TellyIcons.Calendar,
                    onClick = { dayPicker = true },
                )
                filters(Modifier.weight(1f))
                timeButtons()
            }
            if (dayPicker) {
                ChoiceSheet(
                    title = stringResource(UiR.string.guide_title),
                    choices = (0..3).map { Choice(it, dayLabel(it)) },
                    selected = currentDay,
                    onSelect = pickDay,
                    onDismiss = { dayPicker = false },
                )
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = Telly.spacing.lg, end = Telly.spacing.xs, top = Telly.spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(UiR.string.guide_title),
                    style = Telly.type.headline,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                if (g.refreshing) TellyLoadingIndicator(size = 24.dp, modifier = Modifier.padding(end = Telly.spacing.sm))
                timeButtons()
            }
            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
            ) {
                for (day in 0..3) {
                    TellyFilterChip(
                        label = dayLabel(day),
                        selected = currentDay == day,
                        leadingIcon = TellyIcons.Calendar,
                        onClick = { pickDay(day) },
                    )
                }
            }
            filters(Modifier.padding(vertical = Telly.spacing.xs))
        }

        val loadedEmpty = g.loadedChannelIds.isNotEmpty() && g.loadedChannelIds.all { g.programs[it].isNullOrEmpty() }
        if (loadedEmpty) {
            Text(
                stringResource(UiR.string.guide_empty_all),
                style = Telly.type.caption,
                color = c.textSecondary,
                modifier = Modifier.padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.xs),
            )
        }
        if (g.channels.isEmpty()) {
            Text(
                stringResource(if (g.filter is ChannelFilter.Favorites) UiR.string.favorites_empty else UiR.string.list_empty),
                style = Telly.type.body,
                color = c.textSecondary,
                modifier = Modifier.padding(Telly.spacing.xl),
            )
            return@Column
        }

        // --- grid ------------------------------------------------------------------------------------------------
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val laneWidthPx = with(density) { (maxWidth - channelColumn).toPx() }.coerceAtLeast(1f)
            val viewSpan = (laneWidthPx / pxPerMs).toLong()
            val viewStartState = rememberUpdatedState(viewStart)

            // Keep the ViewModel's loaded window around the viewport.
            LaunchedEffect(viewSpan) {
                snapshotFlow { viewStart.toLong() }
                    .distinctUntilChanged()
                    .collect { vs ->
                        val clamped = GuideMath.clampViewStart(vs.toDouble(), System.currentTimeMillis(), viewSpan)
                        if (clamped.toLong() != vs) viewStart = clamped
                        val st = guideVm.state.value
                        val shift = GuideMath.windowShiftSlots(st.windowStart, st.windowSpanMillis, clamped.toLong(), viewSpan)
                        if (shift != 0) guideVm.shiftWindow(shift)
                    }
            }
            val scrollState = rememberScrollableState { delta ->
                val before = viewStartState.value
                val target = GuideMath.clampViewStart(before - delta / pxPerMs, System.currentTimeMillis(), viewSpan)
                viewStart = target
                ((before - target) * pxPerMs).toFloat()
            }
            val listState = rememberLazyListState()
            LaunchedEffect(listState) {
                snapshotFlow {
                    val info = listState.layoutInfo.visibleItemsInfo
                    (info.firstOrNull()?.index ?: 0) to (info.lastOrNull()?.index ?: 0)
                }.distinctUntilChanged().collect { (first, last) -> guideVm.setVisibleRows(first, last) }
            }
            val accent = c.accentBright
            val channelColumnPx = with(density) { channelColumn.toPx() }
            val lineWidth = with(density) { 2.dp.toPx() }

            Column(
                Modifier
                    .fillMaxSize()
                    .scrollable(scrollState, Orientation.Horizontal, reverseDirection = false)
                    .drawWithContent {
                        drawContent()
                        val x = channelColumnPx + GuideMath.x(System.currentTimeMillis(), viewStartState.value, pxPerMs)
                        if (x >= channelColumnPx && x <= size.width) {
                            drawLine(accent, Offset(x, 0f), Offset(x, size.height), strokeWidth = lineWidth)
                        }
                    },
            ) {
                TimeRuler(
                    windowStart = g.windowStart,
                    windowEnd = g.windowEnd,
                    viewStart = { viewStartState.value },
                    pxPerMs = pxPerMs,
                    channelColumn = channelColumn,
                    fmt = fmt,
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = padding.bottom.dp + Telly.spacing.lg),
                ) {
                    items(g.channels, key = { it.id }, contentType = { "row" }) { channel ->
                        GuideRow(
                            channel = channel,
                            programs = g.programs[channel.id],
                            loaded = channel.id in g.loadedChannelIds,
                            reminders = g.reminderProgramIds,
                            playing = channel.id == watch.channel?.id,
                            now = now,
                            viewStart = { viewStartState.value },
                            pxPerMs = pxPerMs,
                            rowHeight = rowHeight,
                            channelColumn = channelColumn,
                            fmt = fmt,
                            onChannel = { nav.watch(channel, g.filter) },
                            onChannelLong = { nav.openChannelActions(channel) },
                            onProgram = { p ->
                                if (p.isLiveAt(System.currentTimeMillis())) nav.watch(channel, g.filter) else details = p to channel
                            },
                            onProgramLong = { p -> details = p to channel },
                        )
                    }
                }
            }
        }
    }

    details?.let { (program, channel) ->
        ProgramSheet(
            program = program,
            channel = channel,
            hasReminder = program.id in g.reminderProgramIds,
            fmt = fmt,
            zone = g.zone,
            onWatch = {
                details = null
                nav.watch(channel, g.filter)
            },
            onToggleReminder = { guideVm.toggleReminder(program, channel) },
            onDismiss = { details = null },
        )
    }
}

@Composable
private fun TimeRuler(
    windowStart: Long,
    windowEnd: Long,
    viewStart: () -> Double,
    pxPerMs: Double,
    channelColumn: androidx.compose.ui.unit.Dp,
    fmt: TimeFormatter,
) {
    val c = Telly.colors
    val slots = remember(windowStart, windowEnd) {
        GuideMath.slotStarts(windowStart - GuideViewModel.PREFETCH_TIME_MS, windowEnd + GuideViewModel.PREFETCH_TIME_MS)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(32.dp)
            .background(c.surface),
    ) {
        Box(Modifier.width(channelColumn))
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clipToBounds(),
        ) {
            for (slot in slots) {
                Text(
                    text = fmt.time(slot),
                    style = Telly.type.label,
                    color = c.textSecondary,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(GuideMath.x(slot, viewStart(), pxPerMs).roundToInt() + 8, 0) },
                )
            }
        }
    }
}

@Composable
private fun GuideRow(
    channel: Channel,
    programs: List<Program>?,
    loaded: Boolean,
    reminders: Set<Long>,
    playing: Boolean,
    now: Long,
    viewStart: () -> Double,
    pxPerMs: Double,
    rowHeight: androidx.compose.ui.unit.Dp,
    channelColumn: androidx.compose.ui.unit.Dp,
    fmt: TimeFormatter,
    onChannel: () -> Unit,
    onChannelLong: () -> Unit,
    onProgram: (Program) -> Unit,
    onProgramLong: (Program) -> Unit,
) {
    val c = Telly.colors
    val density = LocalDensity.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(rowHeight)
            .border(width = 0.5.dp, color = c.outline),
    ) {
        Row(
            Modifier
                .width(channelColumn)
                .fillMaxHeight()
                .background(if (playing) c.selected else c.surface)
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = stringResource(UiR.string.action_watch),
                    onLongClick = onChannelLong,
                    onClick = onChannel,
                )
                .padding(horizontal = Telly.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                ChannelLogo(url = channel.logoUrl, name = channel.name, size = 36.dp)
                Text(
                    "${channel.number} ${channel.name}",
                    style = Telly.type.label,
                    color = if (playing) c.onSelected else c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clipToBounds(),
        ) {
            if (programs.isNullOrEmpty()) {
                if (loaded) {
                    Text(
                        stringResource(UiR.string.program_unavailable),
                        style = Telly.type.caption,
                        color = c.textTertiary,
                        maxLines = 2,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(horizontal = Telly.spacing.md),
                    )
                }
            } else {
                val minVisiblePx = with(density) { 56.dp.toPx() }
                for (p in programs) {
                    val widthPx = ((p.endMillis - p.startMillis) * pxPerMs).toFloat()
                    val widthDp = with(density) { widthPx.toDp() }
                    ProgramBlock(
                        program = p,
                        live = p.isLiveAt(now),
                        past = p.endMillis <= now,
                        reminder = p.id in reminders,
                        fmt = fmt,
                        modifier = Modifier
                            .offset { IntOffset(GuideMath.x(p.startMillis, viewStart(), pxPerMs).roundToInt(), 0) }
                            .width(widthDp)
                            .fillMaxHeight(),
                        textShift = { GuideMath.stickyShift(GuideMath.x(p.startMillis, viewStart(), pxPerMs), widthPx, minVisiblePx) },
                        onClick = { onProgram(p) },
                        onLongClick = { onProgramLong(p) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgramBlock(
    program: Program,
    live: Boolean,
    past: Boolean,
    reminder: Boolean,
    fmt: TimeFormatter,
    modifier: Modifier,
    textShift: () -> Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val c = Telly.colors
    val container = when {
        live -> c.accentMuted
        else -> c.surfaceRaised
    }
    val content = if (past) c.textTertiary else c.textPrimary
    val description = program.title + ", " + fmt.time(program.startMillis) + " – " + fmt.time(program.endMillis)
    Box(
        modifier
            .padding(1.dp)
            .clipToBounds()
            .background(container, RoundedCornerShape(Telly.radius.xs))
            .combinedClickable(
                role = Role.Button,
                onClickLabel = if (live) stringResource(UiR.string.action_watch) else null,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) { }
            .padding(horizontal = Telly.spacing.sm, vertical = Telly.spacing.xs),
    ) {
        Column(Modifier.offset { IntOffset(textShift(), 0) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xs)) {
                if (live) LiveBadge()
                if (reminder) {
                    Icon(
                        TellyIcons.Bell,
                        contentDescription = stringResource(UiR.string.reminder_set),
                        tint = c.accentBright,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    fmt.time(program.startMillis),
                    style = Telly.type.label,
                    color = if (past) c.textTertiary else c.textSecondary,
                    maxLines = 1,
                )
            }
            Text(
                program.title,
                style = Telly.type.caption,
                color = content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { contentDescription = description },
            )
        }
    }
}

@Composable
private fun ProgramSheet(
    program: Program,
    channel: Channel,
    hasReminder: Boolean,
    fmt: TimeFormatter,
    zone: java.time.ZoneId,
    onWatch: () -> Unit,
    onToggleReminder: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Telly.colors
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val live = program.isLiveAt(now)
    val future = program.startMillis > now
    val needsPermission = stringResource(R.string.mobile_reminder_needs_permission)
    var permissionNote by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onToggleReminder() else permissionNote = needsPermission
    }
    val day = when (GuideMath.dayOffset(program.startMillis, now, zone)) {
        0 -> stringResource(UiR.string.guide_today)
        1 -> stringResource(UiR.string.guide_tomorrow)
        else -> fmt.day(program.startMillis)
    }
    TellySheet(onDismiss = onDismiss, title = program.title) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = Telly.spacing.xl, end = Telly.spacing.xl, bottom = Telly.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
                ChannelLogo(url = channel.logoUrl, name = channel.name, size = 40.dp)
                ChannelNumberBadge(channel.number, emphasized = true)
                Text(channel.name, style = Telly.type.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm)) {
                if (live) LiveBadge()
                Text(
                    day + "  " + stringResource(UiR.string.program_time_range, fmt.time(program.startMillis), fmt.time(program.endMillis)),
                    style = Telly.type.body,
                    color = c.textSecondary,
                )
            }
            program.subtitle?.let { Text(it, style = Telly.type.bodyStrong, color = c.textPrimary) }
            program.category?.let { Text(it, style = Telly.type.caption, color = c.textSecondary) }
            program.description?.let { Text(it, style = Telly.type.body, color = c.textSecondary) }
            if (!live && !future) Text(stringResource(R.string.mobile_program_ended), style = Telly.type.body, color = c.textSecondary)
            permissionNote?.let { Text(it, style = Telly.type.bodyStrong, color = c.warning) }
            if (future) {
                TellyButton(
                    text = stringResource(if (hasReminder) UiR.string.action_cancel_reminder else UiR.string.action_set_reminder),
                    icon = TellyIcons.Bell,
                    style = TellyButtonStyle.Primary,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                            PackageManager.PERMISSION_GRANTED
                        when {
                            hasReminder -> onToggleReminder()
                            // Only reachable on Android 13+ (granted is always true below).
                            !granted -> launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            !NotificationManagerCompat.from(context).areNotificationsEnabled() -> {
                                onToggleReminder()
                                permissionNote = needsPermission
                            }
                            else -> onToggleReminder()
                        }
                    },
                )
            }
            TellyButton(
                text = stringResource(UiR.string.action_watch) + " · " + channel.name,
                icon = TellyIcons.Play,
                style = if (live) TellyButtonStyle.Primary else TellyButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth(),
                onClick = onWatch,
            )
        }
    }
}
