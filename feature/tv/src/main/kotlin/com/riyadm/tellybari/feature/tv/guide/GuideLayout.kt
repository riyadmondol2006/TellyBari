package com.riyadm.tellybari.feature.tv.guide

import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.Program

/*
 * Pure guide-grid geometry and D-pad navigation (no Compose), unit-tested on the JVM.
 *
 * The grid shows [windowStart, windowEnd). A row is a list of cells covering the window without gaps: real programs
 * (clipped to the window) and "no information" cells for time nobody described. The focus "cursor" is a row plus an
 * anchor time: Up/Down keep the anchor (so focus stays at the same time position), Left/Right move to the previous
 * or next cell and shift the window when the target is outside it.
 */

const val SLOT_MS: Long = 30 * 60_000L

/** One cell in a row. [program] null = no programme information for that time. */
data class GuideCell(val program: Program?, val start: Long, val end: Long) {
    /** Real programme times (unclipped) when known. */
    val programStart: Long get() = program?.startMillis ?: start
    val programEnd: Long get() = program?.endMillis ?: end
}

data class GuideCursor(val row: Int, val anchor: Long)

/** Result of a horizontal move: the new anchor and how many 30-minute slots to shift the window (0 = none). */
data class GuideMove(val anchor: Long, val shiftSlots: Int)

object GuideLayout {
    fun alignToSlot(millis: Long): Long = millis - Math.floorMod(millis, SLOT_MS)

    /** Cells covering [from, to) for one row; [programs] may be unsorted and overlapping (overlaps are trimmed). */
    fun cells(programs: List<Program>?, from: Long, to: Long): List<GuideCell> {
        if (to <= from) return emptyList()
        val sorted = programs.orEmpty()
            .filter { it.endMillis > from && it.startMillis < to && it.endMillis > it.startMillis }
            .sortedBy { it.startMillis }
        val out = ArrayList<GuideCell>(sorted.size + 2)
        var t = from
        for (p in sorted) {
            val s = maxOf(p.startMillis, t)
            val e = minOf(p.endMillis, to)
            if (e <= s) continue
            if (s > t) out += GuideCell(null, t, s)
            out += GuideCell(p, s, e)
            t = e
        }
        if (t < to) out += GuideCell(null, t, to)
        return out
    }

    /** The cell under [time], or the nearest one. */
    fun cellAt(cells: List<GuideCell>, time: Long): GuideCell? {
        if (cells.isEmpty()) return null
        return cells.firstOrNull { time >= it.start && time < it.end }
            ?: if (time < cells.first().start) cells.first() else cells.last()
    }

    /**
     * Right: to the start of the next cell. If it starts at or after the window end, shift the window just enough to
     * show it (at least one slot). For a row without data the whole window is one cell, so Right pages by one slot.
     */
    fun moveRight(programs: List<Program>?, cursorAnchor: Long, windowStart: Long, span: Long): GuideMove {
        val windowEnd = windowStart + span
        val cells = cells(programs, windowStart, windowEnd)
        val current = cellAt(cells, cursorAnchor) ?: return GuideMove(cursorAnchor, 0)
        val nextTime = current.programEnd
        if (nextTime < windowEnd) return GuideMove(nextTime, 0)
        val desiredStart = maxOf(windowStart + SLOT_MS, alignToSlot(nextTime) - span + SLOT_MS)
        val slots = ((desiredStart - windowStart) / SLOT_MS).toInt().coerceAtLeast(1)
        val anchor = if (current.program == null) windowStart + slots * SLOT_MS else nextTime
        return GuideMove(anchor, slots)
    }

    /**
     * Left: to the previous cell. If the current cell is cut off at the window start (it began earlier), shift the
     * window back to show the previous programme's start (at least one slot).
     */
    fun moveLeft(programs: List<Program>?, cursorAnchor: Long, windowStart: Long, span: Long): GuideMove {
        val windowEnd = windowStart + span
        val cells = cells(programs, windowStart, windowEnd)
        val current = cellAt(cells, cursorAnchor) ?: return GuideMove(cursorAnchor, 0)
        val index = cells.indexOf(current)
        if (current.start > windowStart && index > 0) {
            val prev = cells[index - 1]
            return GuideMove(maxOf(prev.start, windowStart), 0)
        }
        // Clipped at the left edge: find what comes before it (in the full programme list) and bring it into view.
        val before = current.programStart - 1
        val prevProgram = programs.orEmpty().filter { it.startMillis <= before && it.endMillis > before }.maxByOrNull { it.startMillis }
        val prevStart = prevProgram?.startMillis ?: (windowStart - SLOT_MS)
        val desiredStart = minOf(windowStart - SLOT_MS, alignToSlot(prevStart))
        val slots = ((desiredStart - windowStart) / SLOT_MS).toInt().coerceAtMost(-1)
        val newStart = windowStart + slots * SLOT_MS
        val anchor = if (prevProgram != null) maxOf(prevProgram.startMillis, newStart) else newStart
        return GuideMove(anchor, slots)
    }

    /** Up/Down keep the anchor time; the anchor is clamped into the visible window. */
    fun clampAnchor(anchor: Long, windowStart: Long, span: Long): Long = anchor.coerceIn(windowStart, windowStart + span - 1)

    /** Horizontal position (0..1) of [time] within the window. */
    fun fraction(time: Long, windowStart: Long, span: Long): Float =
        ((time - windowStart).toFloat() / span).coerceIn(0f, 1f)

    /** How many 30-minute slots fit [availableDp] with at least [minSlotDp] per slot, between 2 and 6. */
    fun slotsThatFit(availableDp: Float, minSlotDp: Float): Int = (availableDp / minSlotDp).toInt().coerceIn(2, 6)

    /**
     * The first row to show so the cursor row [cursor] stays in view among [visibleRows] whole rows, with a row to spare
     * below it (it is never the last row on screen while more rows follow, which kept it near the screen's edge) and, when
     * moving up, one above it (TV review 5 H). Scrolls as little as possible from [first]; [total] rows in all.
     */
    fun firstVisibleRow(cursor: Int, first: Int, visibleRows: Int, total: Int): Int {
        if (total <= 0) return 0
        val rows = visibleRows.coerceAtLeast(1)
        val margin = if (rows >= 3) 1 else 0
        var f = first
        if (cursor > f + rows - 1 - margin) f = cursor - (rows - 1 - margin)
        if (cursor < f + margin) f = cursor - margin
        return f.coerceIn(0, (total - rows).coerceAtLeast(0))
    }

    /** The first row to show when the guide opens on [cursor]: the cursor a row below the top, where there is room. */
    fun openingFirstRow(cursor: Int, visibleRows: Int, total: Int): Int =
        firstVisibleRow(cursor, cursor - (visibleRows - 1) / 2, visibleRows, total)

    /**
     * The row the guide starts on: the playing channel; when [channels] does not contain it, the first channel numbered
     * at or above it (else the last row); the first row when nothing is playing.
     */
    fun startRow(channels: List<Channel>, playingId: Long?, playingNumber: Int?): Int {
        if (channels.isEmpty()) return 0
        val exact = channels.indexOfFirst { it.id == playingId }
        if (exact >= 0) return exact
        if (playingNumber == null) return 0
        val above = channels.withIndex().filter { it.value.number >= playingNumber }.minByOrNull { it.value.number }?.index
        return above ?: channels.withIndex().maxBy { it.value.number }.index
    }
}
