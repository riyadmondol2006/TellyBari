package com.riyadm.tellybari.feature.mobile.guide

import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.ui.guide.GuideViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class GuideMathTest {

    private val min = 60_000L
    private val hour = 60 * min
    private val zone: ZoneId = ZoneId.of("Asia/Dhaka")

    // 2026-12-07 10:44 in Dhaka.
    private val now = LocalDateTime.of(2026, 12, 7, 10, 44).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun windowShift_zeroWhileViewportInsideWindow() {
        val ws = GuideViewModel.alignToSlot(now)
        assertEquals(0, GuideMath.windowShiftSlots(ws, 6 * hour, ws + hour, 2 * hour))
        assertEquals(0, GuideMath.windowShiftSlots(ws, 6 * hour, ws, 6 * hour))
    }

    @Test
    fun windowShift_recentresWhenViewportLeavesWindow() {
        val ws = GuideViewModel.alignToSlot(now)
        // Viewport 5..7 h after window start: window should move so the viewport sits in the middle.
        val shiftRight = GuideMath.windowShiftSlots(ws, 6 * hour, ws + 5 * hour, 2 * hour)
        assertEquals(6, shiftRight)
        val shiftLeft = GuideMath.windowShiftSlots(ws, 6 * hour, ws - hour, 2 * hour)
        assertEquals(-6, shiftLeft)
        val newStart = ws + shiftRight * GuideMath.SLOT_MS
        assertTrue(ws + 5 * hour >= newStart && ws + 7 * hour <= newStart + 6 * hour)
    }

    @Test
    fun stickyShift_keepsTitleInsideItsBlock() {
        assertEquals(0, GuideMath.stickyShift(blockX = 20f, blockWidth = 300f, minVisible = 56f))
        assertEquals(100, GuideMath.stickyShift(blockX = -100f, blockWidth = 300f, minVisible = 56f))
        // Still inside the block with at least minVisible left.
        assertEquals(240, GuideMath.stickyShift(blockX = -240f, blockWidth = 300f, minVisible = 56f))
        // Almost scrolled away: do not show a fragment.
        assertEquals(0, GuideMath.stickyShift(blockX = -260f, blockWidth = 300f, minVisible = 56f))
        // Far off screen (a past programme): stays at its own start.
        assertEquals(0, GuideMath.stickyShift(blockX = -9000f, blockWidth = 300f, minVisible = 56f))
    }

    @Test
    fun slotStarts_everyHalfHour() {
        val start = GuideViewModel.alignToSlot(now)
        val slots = GuideMath.slotStarts(now, now + 2 * hour)
        assertEquals(start, slots.first())
        assertEquals(5, slots.size)
        assertTrue(slots.zipWithNext().all { (a, b) -> b - a == 30 * min })
        assertTrue(GuideMath.slotStarts(now, now - 1).isEmpty())
    }

    @Test
    fun overlapping_filtersAndSorts() {
        fun p(id: Long, s: Long, e: Long) = Program(id, 1, "p$id", startMillis = s, endMillis = e)
        val list = listOf(p(2, now + hour, now + 2 * hour), p(1, now - hour, now + 10 * min), p(3, now - 3 * hour, now - 2 * hour))
        assertEquals(listOf(1L, 2L), GuideMath.overlapping(list, now, now + 3 * hour).map { it.id })
    }

    @Test
    fun days_relativeToToday() {
        assertEquals(0, GuideMath.dayOffset(now, now, zone))
        assertEquals(1, GuideMath.dayOffset(now + 14 * hour, now, zone))
        assertEquals(GuideViewModel.alignToSlot(now), GuideMath.dayStart(0, now, zone))
        val tomorrowSix = LocalDateTime.of(2026, 12, 8, 6, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(tomorrowSix, GuideMath.dayStart(1, now, zone))
    }

    @Test
    fun viewStart_clampedToGuideRetention() {
        val span = 2 * hour
        assertEquals(GuideMath.minViewStart(now).toDouble(), GuideMath.clampViewStart(0.0, now, span), 0.0)
        assertEquals(GuideMath.maxViewStart(now, span).toDouble(), GuideMath.clampViewStart(Double.MAX_VALUE, now, span), 0.0)
        assertEquals(now.toDouble(), GuideMath.clampViewStart(now.toDouble(), now, span), 0.0)
    }

    @Test
    fun x_isLinearInTime() {
        assertEquals(0f, GuideMath.x(now, now.toDouble(), 0.01), 0f)
        assertEquals(600f, GuideMath.x(now + min, now.toDouble(), 0.01), 0.001f)
        assertEquals(-600f, GuideMath.x(now - min, now.toDouble(), 0.01), 0.001f)
    }
}
