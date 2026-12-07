package com.riyadm.tellybari.feature.mobile.guide

import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.ui.guide.GuideUiState
import com.riyadm.tellybari.core.ui.guide.GuideViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Pure timeline maths for the touch guide. The UI keeps an absolute "time at the left edge of the viewport"
 * ([viewStart]); the GuideViewModel's loaded window is recentred around it whenever the viewport gets close to
 * the window's edges.
 */
object GuideMath {
    const val SLOT_MS = GuideUiState.SLOT_MS

    /** Width of the loaded window the mobile guide asks for (the ViewModel's maximum). */
    const val WINDOW_SPAN_MS = 6 * 60 * 60_000L

    fun x(millis: Long, viewStart: Double, pxPerMs: Double): Float = ((millis - viewStart) * pxPerMs).toFloat()

    /** Earliest/latest allowed left edge, matching the ViewModel's bounds (6 h back, 3 days ahead). */
    fun minViewStart(now: Long): Long = GuideViewModel.alignToSlot(now) - GuideViewModel.MAX_PAST_MS

    fun maxViewStart(now: Long, viewSpan: Long): Long =
        GuideViewModel.alignToSlot(now) + GuideViewModel.MAX_FUTURE_MS + WINDOW_SPAN_MS - viewSpan

    fun clampViewStart(viewStart: Double, now: Long, viewSpan: Long): Double =
        viewStart.coerceIn(minViewStart(now).toDouble(), maxOf(minViewStart(now), maxViewStart(now, viewSpan)).toDouble())

    /**
     * Whole slots the ViewModel window must move so the viewport [viewStart, viewStart + viewSpan) sits in the middle
     * of it. 0 while the viewport is still inside the window.
     */
    fun windowShiftSlots(windowStart: Long, windowSpan: Long, viewStart: Long, viewSpan: Long): Int {
        val inside = viewStart >= windowStart && viewStart + viewSpan <= windowStart + windowSpan
        if (inside) return 0
        val desired = GuideViewModel.alignToSlot(viewStart - (windowSpan - viewSpan).coerceAtLeast(0) / 2)
        return ((desired - windowStart) / SLOT_MS).toInt()
    }

    /**
     * How far a program block's title moves right so it stays readable when the block starts left of the viewport
     * ([blockX] < 0). Never moves the title out of its own block: at most [blockWidth] - [minVisible], and not at all
     * when less than [minVisible] of the block is still visible.
     */
    fun stickyShift(blockX: Float, blockWidth: Float, minVisible: Float): Int {
        if (blockX >= 0f) return 0
        // Almost scrolled away: leave the title at the block start (off screen) rather than show a fragment.
        if (blockX + blockWidth < minVisible) return 0
        val limit = (blockWidth - minVisible).coerceAtLeast(0f)
        return (-blockX).coerceAtMost(limit).toInt()
    }

    /** Slot boundaries (every 30 min) covering [from, to]. */
    fun slotStarts(from: Long, to: Long): List<Long> {
        if (to < from) return emptyList()
        val first = GuideViewModel.alignToSlot(from)
        return generateSequence(first) { it + SLOT_MS }.takeWhile { it <= to }.toList()
    }

    /** Programs overlapping [from, to), sorted by start. */
    fun overlapping(programs: List<Program>, from: Long, to: Long): List<Program> =
        programs.filter { it.endMillis > from && it.startMillis < to }.sortedBy { it.startMillis }

    /** Days from today (in [zone]) of the instant [millis]; 0 = today. */
    fun dayOffset(millis: Long, now: Long, zone: ZoneId): Int {
        val today = Instant.ofEpochMilli(now).atZone(zone).truncatedTo(ChronoUnit.DAYS)
        val day = Instant.ofEpochMilli(millis).atZone(zone).truncatedTo(ChronoUnit.DAYS)
        return ChronoUnit.DAYS.between(today, day).toInt()
    }

    /** Local midnight to the next local midnight of the day [dayOffset] days from today (the Agenda view's day). */
    fun dayBounds(dayOffset: Int, now: Long, zone: ZoneId): Pair<Long, Long> {
        val day = Instant.ofEpochMilli(now).atZone(zone).truncatedTo(ChronoUnit.DAYS).plusDays(dayOffset.toLong())
        return day.toInstant().toEpochMilli() to day.plusDays(1).toInstant().toEpochMilli()
    }

    /**
     * The Agenda row to bring into view: the program on air at [now], else the next one to start, else the last
     * one (a past day). -1 when there are no programs.
     */
    fun agendaFocusIndex(programs: List<Program>, now: Long): Int {
        if (programs.isEmpty()) return -1
        val live = programs.indexOfFirst { it.isLiveAt(now) }
        if (live >= 0) return live
        val next = programs.indexOfFirst { it.startMillis > now }
        return if (next >= 0) next else programs.lastIndex
    }

    /** Where the viewport starts after picking a day: now for today, 06:00 local otherwise (as the ViewModel). */
    fun dayStart(dayOffset: Int, now: Long, zone: ZoneId): Long {
        if (dayOffset == 0) return GuideViewModel.alignToSlot(now)
        val day = Instant.ofEpochMilli(now).atZone(zone).truncatedTo(ChronoUnit.DAYS).plusDays(dayOffset.toLong())
        return minOf(day.withHour(6).toInstant().toEpochMilli(), GuideViewModel.alignToSlot(now) + GuideViewModel.MAX_FUTURE_MS)
    }
}

/** How the guide opens. Pure, so the rules are unit-tested. */
object GuideDefaults {
    /**
     * The list the guide starts in: the viewer's favorites when there are any, else recently watched channels when
     * there are any, else the same list as Live TV. A Live TV list that is already a favorite group is kept.
     */
    fun initialFilter(hasFavorites: Boolean, hasRecent: Boolean, lineupFilter: ChannelFilter): ChannelFilter = when {
        hasFavorites -> lineupFilter as? ChannelFilter.Favorites ?: ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID)
        hasRecent -> ChannelFilter.Recent
        else -> lineupFilter
    }

    /** The Agenda (one channel, one day, wrapping text) is the default in Simple Mode and with large text. */
    fun defaultLayout(simpleMode: Boolean, textScale: Float): GuideLayout =
        if (simpleMode || textScale >= LARGE_TEXT_SCALE) GuideLayout.AGENDA else GuideLayout.GRID

    const val LARGE_TEXT_SCALE = 1.3f
}

/** Grid = channels × timeline. Agenda = one channel's programs for one day, top to bottom. */
enum class GuideLayout { GRID, AGENDA }
