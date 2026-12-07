package com.riyadm.tellybari.feature.mobile.guide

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

    /** Where the viewport starts after picking a day: now for today, 06:00 local otherwise (as the ViewModel). */
    fun dayStart(dayOffset: Int, now: Long, zone: ZoneId): Long {
        if (dayOffset == 0) return GuideViewModel.alignToSlot(now)
        val day = Instant.ofEpochMilli(now).atZone(zone).truncatedTo(ChronoUnit.DAYS).plusDays(dayOffset.toLong())
        return minOf(day.withHour(6).toInstant().toEpochMilli(), GuideViewModel.alignToSlot(now) + GuideViewModel.MAX_FUTURE_MS)
    }
}
