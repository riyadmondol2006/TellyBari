package com.riyadm.tellybari.feature.tv.sidebar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeldKeyStepTest {
    @Test
    fun aPressMovesExactlyOneRow_evenIfItsKeyUpComesLate() {
        assertEquals(1, HeldKeyStep.rows(heldMs = 0, repeatCount = 0))
        assertEquals(1, HeldKeyStep.rows(heldMs = 5_000, repeatCount = 0))
    }

    @Test
    fun aShortHoldStillMovesOneRowPerRepeat() {
        assertEquals(1, HeldKeyStep.rows(heldMs = 450, repeatCount = 1))
        assertEquals(1, HeldKeyStep.rows(heldMs = HeldKeyStep.FIRST_STEP_MS - 1, repeatCount = 5))
    }

    @Test
    fun holdingSpeedsUpInBoundedSteps() {
        val steps = listOf(800L, 2_500L, 4_500L, 60_000L).map { HeldKeyStep.rows(it, repeatCount = 10) }
        assertEquals(listOf(4, 12, HeldKeyStep.MAX_ROWS, HeldKeyStep.MAX_ROWS), steps)
        assertTrue(steps.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun targetStaysInsideTheList() {
        assertEquals(34, HeldKeyStep.target(from = 4, direction = 1, rows = 30, size = 11_423))
        assertEquals(0, HeldKeyStep.target(from = 4, direction = -1, rows = 30, size = 11_423))
        assertEquals(11_422, HeldKeyStep.target(from = 11_410, direction = 1, rows = 30, size = 11_423))
        assertEquals(0, HeldKeyStep.target(from = 0, direction = 1, rows = 4, size = 0))
    }
}
