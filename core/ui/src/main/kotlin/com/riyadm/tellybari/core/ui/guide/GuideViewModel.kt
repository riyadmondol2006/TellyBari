package com.riyadm.tellybari.core.ui.guide

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.ChannelRepository
import com.riyadm.tellybari.core.model.EpgRepository
import com.riyadm.tellybari.core.model.FavoritesRepository
import com.riyadm.tellybari.core.model.HistoryRepository
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.model.ReminderRepository
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.ui.AppGraph
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.browse.CategoryLists
import kotlinx.coroutines.channels.Channel as EventChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class GuideUiState(
    val filter: ChannelFilter = ChannelFilter.All,
    /** Guide rows, in lineup order. */
    val channels: List<Channel> = emptyList(),
    /** Left edge of the visible time window (epoch millis, aligned to 30 minutes). */
    val windowStart: Long = 0L,
    val windowSpanMillis: Long = DEFAULT_SPAN_MS,
    /** Programs for the rows currently near the viewport, by channel id. Rows absent here are not loaded yet. */
    val programs: Map<Long, List<Program>> = emptyMap(),
    val loadedChannelIds: Set<Long> = emptySet(),
    val zone: ZoneId = ZoneId.systemDefault(),
    val nowMillis: Long = System.currentTimeMillis(),
    val reminderProgramIds: Set<Long> = emptySet(),
    val epgEnabled: Boolean = true,
    val refreshing: Boolean = false,
    /**
     * The filter [channels] were loaded for. [filter] changes as soon as it is set; this one only once the matching
     * rows have arrived, so a UI can position itself (e.g. on the playing channel) on the right list.
     */
    val channelsFilter: ChannelFilter = filter,
) {
    val windowEnd: Long get() = windowStart + windowSpanMillis

    companion object {
        const val SLOT_MS = 30 * 60_000L
        const val DEFAULT_SPAN_MS = 3 * 60 * 60_000L
    }
}

sealed interface GuideEvent {
    data class Message(val text: Int) : GuideEvent
}

/**
 * Program guide grid state. Loads programs lazily for the visible rows and time window only, so it stays
 * fast with thousands of channels.
 */
class GuideViewModel(
    private val channels: ChannelRepository,
    private val favorites: FavoritesRepository,
    private val history: HistoryRepository,
    private val epg: EpgRepository,
    private val reminders: ReminderRepository,
    private val settings: SettingsRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val filter = MutableStateFlow<ChannelFilter>(ChannelFilter.All)
    private val windowStart = MutableStateFlow(alignToSlot(clock()))
    private val windowSpan = MutableStateFlow(GuideUiState.DEFAULT_SPAN_MS)
    private val visibleRows = MutableStateFlow(0..PREFETCH_ROWS)

    private val _events = EventChannel<GuideEvent>(EventChannel.BUFFERED)
    val events: Flow<GuideEvent> = _events.receiveAsFlow()

    private val ticker: Flow<Long> = flow {
        while (true) {
            emit(clock())
            delay(30_000)
        }
    }

    private val taggedRows: StateFlow<Pair<ChannelFilter, List<Channel>>> =
        combine(filter, settings.settings.map { it.sortMode }.distinctUntilChanged()) { f, s -> f to s }
            .flatMapLatest { (f, sort) ->
                when (f) {
                    is ChannelFilter.Favorites -> favorites.observeFavorites(f.groupId)
                    ChannelFilter.Recent -> history.observeRecent(50)
                    else -> channels.observeLineup(f, sort)
                }.map { f to it }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChannelFilter.All to emptyList())

    private val rows: Flow<List<Channel>> = taggedRows.map { it.second }

    private data class LoadKey(val ids: List<Long>, val from: Long, val to: Long)

    private val programs: Flow<Pair<Set<Long>, Map<Long, List<Program>>>> =
        combine(rows, visibleRows, windowStart, windowSpan) { list, range, start, span ->
            val first = (range.first - PREFETCH_ROWS).coerceAtLeast(0)
            val last = (range.last + PREFETCH_ROWS).coerceAtMost(list.lastIndex)
            val ids = if (list.isEmpty() || first > last) emptyList() else list.subList(first, last + 1).map { it.id }
            LoadKey(ids, start - PREFETCH_TIME_MS, start + span + PREFETCH_TIME_MS)
        }
            .distinctUntilChanged()
            .debounce(80)
            .flatMapLatest { key ->
                if (key.ids.isEmpty()) flowOf(emptySet<Long>() to emptyMap())
                else epg.observePrograms(key.ids, key.from, key.to).map { key.ids.toSet() to it }
            }

    val state: StateFlow<GuideUiState> = combine(
        combine(filter, taggedRows, windowStart, windowSpan) { f, r, s, span -> listOf(f, r, s, span) },
        programs,
        ticker,
        reminders.observeReminders(),
        combine(settings.settings, epg.refreshState) { s, rs -> s to rs },
    ) { base, (loaded, progs), now, rems, (s, rs) ->
        @Suppress("UNCHECKED_CAST")
        val tagged = base[1] as Pair<ChannelFilter, List<Channel>>
        GuideUiState(
            filter = base[0] as ChannelFilter,
            channels = tagged.second,
            channelsFilter = tagged.first,
            windowStart = base[2] as Long,
            windowSpanMillis = base[3] as Long,
            programs = progs,
            loadedChannelIds = loaded,
            zone = s.guideTimeZoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault(),
            nowMillis = now,
            reminderProgramIds = rems.map { it.programId }.toSet(),
            epgEnabled = s.epgEnabled,
            refreshing = rs is RefreshState.Running,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GuideUiState(windowStart = windowStart.value))

    init {
        // Categories turned off while the guide shows a category list: all channels instead (D42).
        viewModelScope.launch {
            settings.settings.map { it.showCategories }.distinctUntilChanged().collect { on ->
                filter.value = CategoryLists.usable(filter.value, on)
            }
        }
    }

    fun setFilter(f: ChannelFilter) {
        filter.value = CategoryLists.usable(f, settings.settings.value.showCategories)
    }

    /** The UI reports which row indices are on screen; programs are loaded around them. */
    fun setVisibleRows(first: Int, last: Int) {
        if (last >= first) visibleRows.value = first..last
    }

    /** How much time the grid shows at once (depends on screen width). */
    fun setWindowSpan(millis: Long) {
        windowSpan.value = millis.coerceIn(GuideUiState.SLOT_MS * 2, 6 * 60 * 60_000L)
    }

    /** Move the window by whole 30-minute slots (negative = earlier). Bounded to the EPG retention window. */
    fun shiftWindow(slots: Int) {
        val target = windowStart.value + slots * GuideUiState.SLOT_MS
        val min = alignToSlot(clock()) - MAX_PAST_MS
        val max = alignToSlot(clock()) + MAX_FUTURE_MS
        windowStart.value = target.coerceIn(min, max)
    }

    fun jumpToNow() {
        windowStart.value = alignToSlot(clock())
    }

    /** Jump to 06:00 local time on [dayOffset] days from today, or to now for today. */
    fun jumpToDay(dayOffset: Int, zone: ZoneId = state.value.zone) {
        if (dayOffset == 0) return jumpToNow()
        val day = Instant.ofEpochMilli(clock()).atZone(zone).truncatedTo(ChronoUnit.DAYS).plusDays(dayOffset.toLong())
        windowStart.value = day.withHour(6).toInstant().toEpochMilli()
            .coerceAtMost(alignToSlot(clock()) + MAX_FUTURE_MS)
    }

    fun toggleReminder(program: Program, channel: Channel) {
        viewModelScope.launch {
            if (program.id in state.value.reminderProgramIds) {
                reminders.cancelReminder(program.id)
                _events.send(GuideEvent.Message(R.string.reminder_cancelled))
            } else if (program.startMillis > clock()) {
                reminders.setReminder(program, channel)
                _events.send(GuideEvent.Message(R.string.reminder_set))
            }
        }
    }

    fun refresh() {
        viewModelScope.launch { epg.refresh(force = false) }
    }

    companion object {
        const val PREFETCH_ROWS = 12
        const val PREFETCH_TIME_MS = 60 * 60_000L
        const val MAX_PAST_MS = 6 * 60 * 60_000L
        const val MAX_FUTURE_MS = 3 * 24 * 60 * 60_000L

        fun alignToSlot(millis: Long): Long = millis - Math.floorMod(millis, GuideUiState.SLOT_MS)

        fun factory(graph: AppGraph): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                GuideViewModel(graph.channels, graph.favorites, graph.history, graph.epg, graph.reminders, graph.settings)
            }
        }
    }
}
