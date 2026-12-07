package com.riyadm.tellybari.feature.mobile.common

import com.riyadm.tellybari.feature.mobile.common.ListScroll.Action
import com.riyadm.tellybari.feature.mobile.common.ListScroll.Span
import org.junit.Assert.assertEquals
import org.junit.Test

class ListScrollTest {
    // Viewport 0..1000 px; rows 100 px tall; items 3..12 laid out (item 3 starts at 0).
    private val visible = (3..12).map { i -> Span(i, (i - 3) * 100, (i - 2) * 100) }

    @Test
    fun fullyVisibleRow_staysWhereTheViewerPutIt() {
        assertEquals(Action.None, ListScroll.keepVisible(5, visible, 0, 1000))
        assertEquals(Action.None, ListScroll.keepVisible(3, visible, 0, 1000))
        assertEquals(Action.None, ListScroll.keepVisible(12, visible, 0, 1000))
    }

    @Test
    fun rowCutAtTheBottom_scrollsJustEnough() {
        // Item 12 ends at 1000; with a 950 px viewport its last 50 px are hidden.
        assertEquals(Action.By(50), ListScroll.keepVisible(12, visible, 0, 950))
    }

    @Test
    fun rowCutAtTheTop_scrollsBackJustEnough() {
        val shifted = visible.map { it.copy(start = it.start - 40, end = it.end - 40) }
        assertEquals(Action.By(-40), ListScroll.keepVisible(3, shifted, 0, 1000))
    }

    @Test
    fun rowTallerThanTheViewport_neverPushesItsTopOut() {
        val tall = listOf(Span(7, 100, 1300))
        assertEquals(Action.By(100), ListScroll.keepVisible(7, tall, 0, 1000))
    }

    @Test
    fun rowNotLaidOut_jumpsWithOneRowOfContextAbove() {
        assertEquals(Action.To(56), ListScroll.keepVisible(57, visible, 0, 1000))
        assertEquals(Action.To(1), ListScroll.keepVisible(2, visible, 0, 1000, context = 1))
        assertEquals(Action.To(0), ListScroll.keepVisible(0, visible, 0, 1000))
        assertEquals(Action.To(40), ListScroll.keepVisible(42, emptyList(), 0, 1000, context = 2))
    }

    @Test
    fun snap_partlyVisibleRowStartsTheListAtAWholeRow() {
        // Item 12 is cut at the bottom of a 950 px viewport: jump so the row above it is the first one.
        assertEquals(Action.To(11), ListScroll.keepVisible(12, visible, 0, 950, snap = true))
        val shifted = visible.map { it.copy(start = it.start - 40, end = it.end - 40) }
        assertEquals(Action.To(2), ListScroll.keepVisible(3, shifted, 0, 1000, snap = true))
    }

    @Test
    fun snap_fullyVisibleRowStillStaysWhereItIs() {
        assertEquals(Action.None, ListScroll.keepVisible(5, visible, 0, 1000, snap = true))
    }
}
