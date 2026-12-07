package com.riyadm.tellybari.feature.tv.guide

import com.riyadm.tellybari.core.model.Program
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuideLayoutTest {
    private val h = 60 * 60_000L
    private val m = 60_000L
    private val t0 = 1_800_000_000_000L - Math.floorMod(1_800_000_000_000L, SLOT_MS) // slot-aligned
    private val span = 2 * h

    private fun p(id: Long, start: Long, end: Long) = Program(id = id, channelId = 1, title = "P$id", startMillis = start, endMillis = end)

    @Test
    fun cellsFillGapsAndClipToWindow() {
        val programs = listOf(p(1, t0 - h, t0 + 30 * m), p(2, t0 + 45 * m, t0 + h), p(3, t0 + 90 * m, t0 + 3 * h))
        val cells = GuideLayout.cells(programs, t0, t0 + span)
        assertEquals(5, cells.size)
        assertEquals(GuideCell(programs[0], t0, t0 + 30 * m), cells[0])
        assertNull(cells[1].program)
        assertEquals(t0 + 30 * m, cells[1].start)
        assertEquals(t0 + 45 * m, cells[1].end)
        assertEquals(programs[1], cells[2].program)
        assertNull(cells[3].program)
        assertEquals(GuideCell(programs[2], t0 + 90 * m, t0 + span), cells[4])
        // Clipped cells still know the real programme times.
        assertEquals(t0 - h, cells[0].programStart)
        assertEquals(t0 + 3 * h, cells[4].programEnd)
    }

    @Test
    fun rowWithoutDataIsOneCell() {
        val cells = GuideLayout.cells(null, t0, t0 + span)
        assertEquals(listOf(GuideCell(null, t0, t0 + span)), cells)
    }

    @Test
    fun overlappingProgrammesAreTrimmed() {
        val cells = GuideLayout.cells(listOf(p(1, t0, t0 + h), p(2, t0 + 30 * m, t0 + 90 * m)), t0, t0 + span)
        assertEquals(t0 + h, cells[1].start)
        assertEquals(p(2, t0 + 30 * m, t0 + 90 * m), cells[1].program)
    }

    @Test
    fun rightMovesToNextProgrammeInsideWindow() {
        val programs = listOf(p(1, t0, t0 + 30 * m), p(2, t0 + 30 * m, t0 + h))
        assertEquals(GuideMove(t0 + 30 * m, 0), GuideLayout.moveRight(programs, t0 + 5 * m, t0, span))
    }

    @Test
    fun rightAtEdgeShiftsWindowToShowNextProgramme() {
        val programs = listOf(p(1, t0 + h, t0 + 2 * h), p(2, t0 + 2 * h, t0 + 3 * h))
        val move = GuideLayout.moveRight(programs, t0 + h, t0, span)
        assertEquals(t0 + 2 * h, move.anchor)
        assertEquals(1, move.shiftSlots) // window now ends 30 min into programme 2
    }

    @Test
    fun rightOnLongProgrammeShiftsUntilItsEndIsVisible() {
        val programs = listOf(p(1, t0, t0 + 5 * h), p(2, t0 + 5 * h, t0 + 6 * h))
        val move = GuideLayout.moveRight(programs, t0, t0, span)
        assertEquals(t0 + 5 * h, move.anchor)
        assertEquals(7, move.shiftSlots) // new window: t0 + 3.5h .. t0 + 5.5h
    }

    @Test
    fun rightOnEmptyRowPagesOneSlot() {
        val move = GuideLayout.moveRight(emptyList(), t0 + 10 * m, t0, span)
        assertEquals(GuideMove(t0 + SLOT_MS, 1), move)
    }

    @Test
    fun leftMovesToPreviousCellInsideWindow() {
        val programs = listOf(p(1, t0, t0 + 30 * m), p(2, t0 + 30 * m, t0 + h))
        assertEquals(GuideMove(t0, 0), GuideLayout.moveLeft(programs, t0 + 40 * m, t0, span))
    }

    @Test
    fun leftAtWindowStartShiftsBackToPreviousProgrammeStart() {
        val programs = listOf(p(1, t0 - 90 * m, t0 - 10 * m), p(2, t0 - 10 * m, t0 + h))
        val move = GuideLayout.moveLeft(programs, t0 + 5 * m, t0, span)
        assertEquals(t0 - 90 * m, move.anchor)
        assertEquals(-3, move.shiftSlots)
    }

    @Test
    fun leftOnEmptyRowPagesBackOneSlot() {
        assertEquals(GuideMove(t0 - SLOT_MS, -1), GuideLayout.moveLeft(null, t0 + 20 * m, t0, span))
    }

    @Test
    fun cellAtKeepsTimePositionAcrossRows() {
        val rowA = GuideLayout.cells(listOf(p(1, t0, t0 + h), p(2, t0 + h, t0 + 2 * h)), t0, t0 + span)
        val rowB = GuideLayout.cells(listOf(p(3, t0 - h, t0 + 75 * m), p(4, t0 + 75 * m, t0 + 2 * h)), t0, t0 + span)
        val anchor = t0 + h // focused on programme 2 in row A
        assertEquals(2L, GuideLayout.cellAt(rowA, anchor)?.program?.id)
        assertEquals(3L, GuideLayout.cellAt(rowB, anchor)?.program?.id)
    }

    @Test
    fun slotsThatFitScreen() {
        assertEquals(4, GuideLayout.slotsThatFit(640f, 160f))
        assertEquals(2, GuideLayout.slotsThatFit(200f, 160f))
        assertEquals(6, GuideLayout.slotsThatFit(2000f, 160f))
    }

    // --- TV review 3, M1: every list opens on the playing channel ---------------------------------------------------

    private fun ch(id: Long, number: Int) = com.riyadm.tellybari.core.model.Channel(id = id, key = "k$id", number = number, name = "C$id")

    @Test
    fun startRow_isThePlayingChannel_orTheNearestNumberWhenTheListLacksIt() {
        val list = listOf(ch(1, 1), ch(2, 5), ch(3, 1180), ch(4, 1185))
        assertEquals(2, GuideLayout.startRow(list, playingId = 3, playingNumber = 1180))
        assertEquals("not in the list: next number up", 3, GuideLayout.startRow(list, playingId = 99, playingNumber = 1182))
        assertEquals("above every number: the last", 3, GuideLayout.startRow(list, playingId = 99, playingNumber = 9000))
        assertEquals("nothing playing", 0, GuideLayout.startRow(list, playingId = null, playingNumber = null))
        assertEquals(0, GuideLayout.startRow(emptyList(), playingId = 3, playingNumber = 1180))
    }
}
