package com.riyadm.tellybari.feature.mobile.favorites

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ReorderTest {

    @Test
    fun move_downUpAndClamped() {
        val list = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "a", "c", "d"), Reorder.move(list, 0, 1))
        assertEquals(listOf("a", "d", "b", "c"), Reorder.move(list, 3, 1))
        assertEquals(listOf("b", "c", "d", "a"), Reorder.move(list, 0, 99))
        assertSame(list, Reorder.move(list, 2, 2))
        assertSame(list, Reorder.move(list, 7, 0))
    }

    private data class Item(val id: Long)

    @Test
    fun applyOrder_usesPendingOrderForSameItems() {
        val list = listOf(Item(1), Item(2), Item(3))
        assertEquals(listOf(Item(3), Item(1), Item(2)), Reorder.applyOrder(list, listOf(3L, 1L, 2L)) { it.id })
    }

    @Test
    fun applyOrder_ignoresStaleOrNullOrder() {
        val list = listOf(Item(1), Item(2), Item(3))
        assertSame(list, Reorder.applyOrder(list, null) { it.id })
        assertSame(list, Reorder.applyOrder(list, listOf(1L, 2L)) { it.id })
        assertSame(list, Reorder.applyOrder(list, listOf(1L, 2L, 9L)) { it.id })
    }

    @Test
    fun dragTarget_swapsWhenLeadingEdgePassesNeighbourCentre() {
        // Three 100 px rows at 0, 100, 200.
        val tops = mapOf(0 to 0, 1 to 100, 2 to 200)
        val sizes = mapOf(0 to 100, 1 to 100, 2 to 100)
        assertEquals(1, Reorder.dragTarget(1, 0f, tops, sizes))
        assertEquals(1, Reorder.dragTarget(1, 49f, tops, sizes))
        assertEquals(2, Reorder.dragTarget(1, 51f, tops, sizes))
        assertEquals(0, Reorder.dragTarget(1, -51f, tops, sizes))
        assertEquals(1, Reorder.dragTarget(1, -49f, tops, sizes))
        // No neighbour on screen: stay.
        assertEquals(2, Reorder.dragTarget(2, 80f, tops, sizes))
        assertEquals(0, Reorder.dragTarget(0, -80f, tops, sizes))
        assertEquals(5, Reorder.dragTarget(5, 80f, tops, sizes))
    }
}
