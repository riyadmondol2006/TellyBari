package com.riyadm.tellybari.core.parsing

import org.junit.Assert.assertEquals
import org.junit.Test

class StableNumberingTest {

    @Test
    fun firstImportNumbersInPlaylistOrder() {
        val assigned = StableNumbering.assignNew(emptyMap(), listOf("a", "b", "c"))
        assertEquals(mapOf("a" to 1, "b" to 2, "c" to 3), assigned)
    }

    @Test
    fun numbersSurviveRefreshesDisappearanceAndReturn() {
        val map = HashMap<String, Int>()
        // Refresh 1
        map += StableNumbering.assignNew(map, listOf("a", "b", "c"))
        // Refresh 2: b disappears, d is new and listed first.
        map += StableNumbering.assignNew(map, listOf("d", "a", "c"))
        assertEquals(4, map["d"])
        // Refresh 3: b comes back, e is new.
        val third = StableNumbering.assignNew(map, listOf("b", "e", "a"))
        assertEquals(mapOf("e" to 5), third)
        map += third
        assertEquals(mapOf("a" to 1, "b" to 2, "c" to 3, "d" to 4, "e" to 5), map)
    }

    @Test
    fun reorderedPlaylistKeepsNumbers() {
        val map = StableNumbering.assignNew(emptyMap(), listOf("a", "b", "c"))
        assertEquals(emptyMap<String, Int>(), StableNumbering.assignNew(map, listOf("c", "b", "a")))
    }

    @Test
    fun customNumbersAreReservedAndOverride() {
        val existing = mapOf("a" to 1, "b" to 2)
        val assigned = StableNumbering.assignNew(existing, listOf("c", "d", "e"), reserved = setOf(3, 5, 900))
        // New numbers continue after the highest automatic number and skip custom (reserved) numbers.
        assertEquals(mapOf("c" to 4, "d" to 6, "e" to 7), assigned)
        assertEquals(42, StableNumbering.effectiveNumber(1, 42))
        assertEquals(1, StableNumbering.effectiveNumber(1, null))
    }

    @Test
    fun duplicateKeysInInputGetOneNumber() {
        assertEquals(mapOf("a" to 1, "b" to 2), StableNumbering.assignNew(emptyMap(), listOf("a", "a", "b")))
    }
}
