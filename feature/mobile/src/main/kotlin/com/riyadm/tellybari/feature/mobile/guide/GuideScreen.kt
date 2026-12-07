package com.riyadm.tellybari.feature.mobile.guide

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
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.LiveBadge
import com.riyadm.tellybari.core.designsystem.component.TellyButtonSize
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyFilterChip
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.appGraph
import com.riyadm.tellybari.core.ui.guide.GuideViewModel
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.R
import com.riyadm.tellybari.feature.mobile.app.MobileNav
import com.riyadm.tellybari.feature.mobile.channels.COMPACT_HEIGHT_DP
import com.riyadm.tellybari.feature.mobile.channels.FilterFacets
import com.riyadm.tellybari.feature.mobile.channels.LineupChoice
import com.riyadm.tellybari.feature.mobile.channels.LineupFilterRow
import com.riyadm.tellybari.feature.mobile.common.Choice
import com.riyadm.tellybari.feature.mobile.common.ChoiceSheet
import com.riyadm.tellybari.feature.mobile.common.KeepItemVisible
import com.riyadm.tellybari.feature.mobile.common.MobileButton
import com.riyadm.tellybari.feature.mobile.common.fadeHorizontalEdges
import com.riyadm.tellybari.feature.mobile.common.TimeFormatter
import com.riyadm.tellybari.feature.mobile.common.rememberTimeFormatter
import com.riyadm.tellybari.feature.mobile.common.simpleModeLarger
import com.riyadm.tellybari.feature.mobile.common.textScale
import com.riyadm.tellybari.feature.mobile.common.windowHeightDp
import com.riyadm.tellybari.feature.mobile.layout.EdgesDp
import com.riyadm.tellybari.feature.mobile.player.rememberNow
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

private const val HOUR_MS = 60 * 60_000L

/** At most this share of the guide's height may be a fixed header above the agenda (otherwise it scrolls with it). */
private const val FIXED_HEADER_MAX_SHARE = 0.4f

/**
 * Touch program guide, two layouts (toggle in the header, choice kept for the session):
 * - **Grid**: channel column + horizontally scrolling timeline (30-minute slots), program blocks sized by duration,
 *   a now line, day picker and Earlier / Now / Later buttons (accessible alternatives to dragging). Rows and the
 *   channel column grow with the text size. Only the rows on screen load programs.
 * - **Agenda** ([GuideAgenda]): one channel's programs for one day, top to bottom, with wrapping titles. Default in
 *   Simple Mode and with large text.
 * The guide opens on the viewer's favorites (else recently watched, else the Live TV list) and scrolled to the
 * playing channel.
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
    val scale = textScale()
    val fmt = rememberTimeFormatter(g.zone)
    var details by remember { mutableStateOf<Pair<Program, Channel>?>(null) }
    val graph = LocalContext.current.appGraph

    // The viewer's own choice of layout wins; until then it follows Simple Mode and the text size.
    var layoutChoice by rememberSaveable { mutableStateOf<GuideLayout?>(null) }
    val layout = layoutChoice ?: GuideDefaults.defaultLayout(simple, scale)
    var agendaDay by rememberSaveable { mutableIntStateOf(0) }
    var agendaChannelId by rememberSaveable { mutableStateOf<Long?>(null) }

    // First open in this session: favorites, else recently watched, else the Live TV list; timeline at now.
    var synced by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        guideVm.setWindowSpan(GuideMath.WINDOW_SPAN_MS)
        if (!synced) {
            val hasFavorites = graph.favorites.observeFavorites(FavoriteGroup.DEFAULT_ID).first().isNotEmpty()
            val hasRecent = graph.history.observeRecent(1).first().isNotEmpty()
            guideVm.setFilter(GuideDefaults.initialFilter(hasFavorites, hasRecent, watch.lineupFilter))
            guideVm.jumpToNow()
            synced = true
        }
    }

    if (!g.epgEnabled) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(start = padding.left.dp, top = padding.top.dp, end = padding.right.dp)
                .verticalScroll(rememberScrollState())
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
            MobileButton(text = stringResource(R.string.mobile_turn_on), onClick = { settingsVm.update { it.copy(epgEnabled = true) } })
        }
        return
    }

    val density = LocalDensity.current
    // Grid sizes grow with the text (system font size × app text size), so names and titles are not clipped.
    val gridScale = scale.coerceIn(1f, 1.6f)
    val slotWidth = (if (simple) 190.dp else 150.dp) * scale.coerceIn(1f, 1.4f)
    val pxPerMs = with(density) { slotWidth.toPx() } / GuideMath.SLOT_MS.toDouble()
    val gridText = gridText(scale)
    val rowHeight = maxOf(if (simple) 88.dp else 72.dp, gridText.rowHeight())
    val channelColumn = (if (simple) 132.dp else 112.dp) * gridScale
    val now = rememberNow(30_000L)

    // Absolute time at the left edge of the timeline viewport.
    var viewStart by rememberSaveable { mutableDoubleStateOf(GuideMath.dayStart(0, System.currentTimeMillis(), g.zone).toDouble()) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Whether the guide header scrolls with the agenda (decided once per height and text size).
        var headerInList by remember(maxHeight, scale) { mutableStateOf(false) }
        val fixedHeaderMaxPx = with(density) { maxHeight.toPx() } * FIXED_HEADER_MAX_SHARE
        Column(
            Modifier
                .fillMaxSize()
                .padding(start = padding.left.dp, top = padding.top.dp, end = padding.right.dp),
        ) {
            // --- header ---------------------------------------------------------------------------------------------
            val gridDay by remember(g.zone) {
                derivedStateOf { GuideMath.dayOffset(viewStart.toLong() + HOUR_MS / 2, System.currentTimeMillis(), g.zone) }
            }
            val currentDay = if (layout == GuideLayout.AGENDA) agendaDay else gridDay
            val dayLabel: @Composable (Int) -> String = { day ->
                when (day) {
                    0 -> stringResource(UiR.string.guide_today)
                    1 -> stringResource(UiR.string.guide_tomorrow)
                    else -> fmt.weekday(GuideMath.dayStart(day, now, g.zone))
                }
            }
            val pickDay: (Int) -> Unit = { day ->
                if (layout == GuideLayout.AGENDA) {
                    agendaDay = day
                } else {
                    guideVm.jumpToDay(day, g.zone)
                    viewStart = GuideMath.dayStart(day, System.currentTimeMillis(), g.zone).toDouble()
                }
            }
            val timeButtons: @Composable () -> Unit = {
                IconButton(onClick = { viewStart = (viewStart - HOUR_MS) }) {
                    Icon(TellyIcons.ChevronLeft, contentDescription = stringResource(UiR.string.guide_earlier))
                }
                MobileButton(
                    text = stringResource(UiR.string.guide_now),
                    style = TellyButtonStyle.Quiet,
                    size = TellyButtonSize.Regular,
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
                LineupChoice(
                    filter = g.filter,
                    facets = FilterFacets(categories, countries, languages, groups),
                    onFilter = guideVm::setFilter,
                    modifier = m,
                )
            }
            val layoutToggle: @Composable () -> Unit = {
                GuideLayoutToggle(layout = layout, onLayout = { layoutChoice = it })
            }
            // Title, layout toggle, days and filters (windows that are not sideways phones).
            val fullHeader: @Composable () -> Unit = {
                val title: @Composable (Modifier) -> Unit = { m ->
                    Text(
                        stringResource(UiR.string.guide_title),
                        style = Telly.type.headline,
                        color = c.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = m.semantics { heading() },
                    )
                }
                if (scale >= GuideDefaults.LARGE_TEXT_SCALE) {
                    // Large text: the title gets its own line (never broken inside a word), the toggle the next one.
                    Row(
                        Modifier.padding(start = Telly.spacing.lg, end = Telly.spacing.md, top = Telly.spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                    ) {
                        title(Modifier.weight(1f))
                        if (g.refreshing) TellyLoadingIndicator(size = 24.dp)
                    }
                    val toggleScroll = rememberScrollState()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .fadeHorizontalEdges(toggleScroll)
                            .horizontalScroll(toggleScroll)
                            .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.xs),
                    ) {
                        layoutToggle()
                    }
                } else {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = Telly.spacing.lg, end = Telly.spacing.md, top = Telly.spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                    ) {
                        title(Modifier.weight(1f))
                        if (g.refreshing) TellyLoadingIndicator(size = 24.dp)
                        layoutToggle()
                    }
                }
                // Days wrap onto a second line instead of scrolling off the screen (review 4: "Wec" for Wednesday at
                // 2.0, "Tomor" next to the time buttons at 1.0). No calendar icon: "Today", "Tomorrow", "Wed" say it.
                FlowRow(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Telly.spacing.lg, vertical = Telly.spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(Telly.spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (layout == GuideLayout.GRID) Row(verticalAlignment = Alignment.CenterVertically) { timeButtons() }
                    for (day in 0..3) {
                        TellyFilterChip(
                            label = dayLabel(day),
                            selected = currentDay == day,
                            onClick = { pickDay(day) },
                        )
                    }
                }
                filters(Modifier.padding(vertical = Telly.spacing.xs))
            }
            // Phone held sideways: day, filters, time buttons and the layout toggle share one row so more rows fit.
            val compact = windowHeightDp() < COMPACT_HEIGHT_DP
            val headerScrolls = !compact && layout == GuideLayout.AGENDA && headerInList && g.channels.isNotEmpty()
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
                    // The chips scroll under a fade and stop short of the buttons, so a cut chip never touches them.
                    LineupFilterRow(
                        filter = g.filter,
                        facets = FilterFacets(categories, countries, languages, groups),
                        onFilter = guideVm::setFilter,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = Telly.spacing.sm),
                    )
                    if (layout == GuideLayout.GRID) timeButtons()
                    layoutToggle()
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
            } else if (!headerScrolls) {
                Column(
                    Modifier.onSizeChanged {
                        // Large text in a short window: a fixed header would leave the agenda only a sliver.
                        if (layout == GuideLayout.AGENDA && scale >= GuideDefaults.LARGE_TEXT_SCALE && it.height > fixedHeaderMaxPx) {
                            headerInList = true
                        }
                    },
                ) { fullHeader() }
            }

            if (g.channels.isEmpty()) {
                Text(
                    stringResource(
                        when (g.filter) {
                            is ChannelFilter.Favorites -> UiR.string.favorites_empty
                            ChannelFilter.Recent -> UiR.string.recent_empty
                            else -> UiR.string.list_empty
                        },
                    ),
                    style = Telly.type.body,
                    color = c.textSecondary,
                    modifier = Modifier.padding(Telly.spacing.xl),
                )
                return@Column
            }

            if (layout == GuideLayout.AGENDA) {
                GuideAgenda(
                    channels = g.channels,
                    selectedChannelId = agendaChannelId,
                    playingChannelId = watch.channel?.id,
                    day = agendaDay,
                    zone = g.zone,
                    reminders = g.reminderProgramIds,
                    fmt = fmt,
                    bottomPadding = padding.bottom.dp + Telly.spacing.lg,
                    onSelectChannel = { agendaChannelId = it.id },
                    onDetails = { p, ch -> details = p to ch },
                    header = if (headerScrolls) fullHeader else null,
                )
                return@Column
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
                // Open on (and keep showing) the playing channel's row.
                KeepItemVisible(listState, trigger = g.filter to watch.channel?.id) {
                    g.channels.indexOfFirst { it.id == watch.channel?.id }.takeIf { it >= 0 }
                }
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
                        style = gridText.time,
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
                                text = gridText,
                                fmt = fmt,
                                onChannel = { nav.watchFromGuide(channel, g.filter) },
                                onChannelLong = { nav.openChannelActions(channel) },
                                onProgram = { p ->
                                    if (p.isLiveAt(System.currentTimeMillis())) nav.watchFromGuide(channel, g.filter) else details = p to channel
                                },
                                onProgramLong = { p -> details = p to channel },
                            )
                        }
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
                nav.watchFromGuide(channel, g.filter)
            },
            onToggleReminder = { guideVm.toggleReminder(program, channel) },
            onDismiss = { details = null },
        )
    }
}

/**
 * Text of the guide grid (review 5: titles in 13 sp and times in 12 sp were too small to read at the default size):
 * programme titles in the list-row size (16 sp at the default text size), times and "Program information
 * unavailable" in the body size (15 sp), channel names in the bold body size. With very large text
 * ([GRID_LOGO_MAX_SCALE] and up) the channel column leaves out the logo and gives the name three lines instead.
 */
@Immutable
private class GridText(val title: TextStyle, val time: TextStyle, val name: TextStyle, val badge: TextStyle, val showLogo: Boolean) {
    val nameLines: Int get() = if (showLogo) 2 else 3

    /** A row tall enough for the time line and two title lines, and for the channel column (logo and name). */
    @Composable
    fun rowHeight(): Dp {
        val density = LocalDensity.current
        val s = Telly.spacing
        return with(density) {
            val firstLine = maxOf(time.lineHeight.toDp(), badge.lineHeight.toDp() + s.xxs * 2)
            val lane = firstLine + title.lineHeight.toDp() * 2 + s.xs * 2 + BLOCK_INSET * 2
            val channel = (if (showLogo) GRID_LOGO + s.xxs else 0.dp) + name.lineHeight.toDp() * nameLines + s.xs * 2
            maxOf(lane, channel) + s.xs
        }
    }
}

/** Simple Mode ([simpleModeLarger]): titles one step larger still (the title size). */
@Composable
private fun gridText(scale: Float): GridText {
    val t = Telly.type
    val title = if (simpleModeLarger()) t.title else t.rowTitle
    return GridText(title = title, time = t.body, name = t.bodyStrong, badge = t.label, showLogo = scale < GRID_LOGO_MAX_SCALE)
}

/** From this text scale the guide grid's channel column shows the name without the logo. */
private const val GRID_LOGO_MAX_SCALE = 1.5f

private val GRID_LOGO = 32.dp

/** The gap around each programme block. */
private val BLOCK_INSET = 1.dp

@Composable
private fun TimeRuler(
    style: TextStyle,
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
            .height(maxOf(32.dp, with(LocalDensity.current) { style.lineHeight.toDp() } + Telly.spacing.sm))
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
                    style = style,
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
    rowHeight: Dp,
    channelColumn: Dp,
    text: GridText,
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
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Telly.spacing.xxs),
                modifier = Modifier.weight(1f),
            ) {
                if (text.showLogo) ChannelLogo(url = channel.logoUrl, name = channel.name, size = GRID_LOGO)
                Text(
                    "${channel.number} ${channel.name}",
                    style = text.name,
                    color = if (playing) c.onSelected else c.textPrimary,
                    maxLines = text.nameLines,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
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
                        style = text.time,
                        color = c.textTertiary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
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
                        text = text,
                        live = p.isLiveAt(now),
                        past = p.endMillis <= now,
                        reminder = p.id in reminders,
                        fmt = fmt,
                        modifier = Modifier
                            .offset { IntOffset(GuideMath.x(p.startMillis, viewStart(), pxPerMs).roundToInt(), 0) }
                            // A long program can be wider than the lane: keep its real width (start-aligned) instead of
                            // letting the lane squeeze it, or one that started before the viewport would vanish.
                            .wrapContentWidth(Alignment.Start, unbounded = true)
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
    text: GridText,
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
            .padding(BLOCK_INSET)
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
                    style = text.time,
                    color = if (past) c.textTertiary else c.textSecondary,
                    maxLines = 1,
                )
            }
            Text(
                program.title,
                style = text.title,
                color = content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { contentDescription = description },
            )
        }
    }
}
