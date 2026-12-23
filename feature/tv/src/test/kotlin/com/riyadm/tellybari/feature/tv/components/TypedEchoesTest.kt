package com.riyadm.tellybari.feature.tv.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TypedEchoesTest {
    private val echoes = TypedEchoes()

    private fun type(vararg texts: String) = texts.forEach(echoes::typed)

    /** Seen on a busy emulator: "10.0.2.2:8765" arrived as "1010.0.2.2:8", and passwords lost a character. */
    @Test
    fun `an older keystroke coming back late never overwrites newer typing`() {
        type("1", "10", "10.")
        assertFalse(echoes.isNew("1", shown = "10."))
        type("10.0")
        assertFalse(echoes.isNew("10", shown = "10.0"))
        assertFalse(echoes.isNew("10.", shown = "10.0"))
        assertFalse(echoes.isNew("10.0", shown = "10.0"))
    }

    @Test
    fun `values skipped on the way back do not matter`() {
        type("a", "ab", "abc", "abcd")
        assertFalse(echoes.isNew("abc", shown = "abcd"))
        assertFalse(echoes.isNew("abcd", shown = "abcd"))
    }

    @Test
    fun `deleting and typing the same again is still typing`() {
        type("a", "ab", "a", "ac")
        for (value in listOf("a", "ab", "a", "ac")) assertFalse(value, echoes.isNew(value, shown = "ac"))
    }

    @Test
    fun `a quick deletion does not bring the deleted character back`() {
        type("a", "ab", "a")
        for (value in listOf("a", "ab", "a")) assertFalse(value, echoes.isNew(value, shown = "a"))
    }

    @Test
    fun `skipped values are forgotten once field and owner agree`() {
        type("a", "ab", "a")
        assertFalse(echoes.isNew("a", shown = "a"))
        echoes.settled()
        assertTrue(echoes.isNew("ab", shown = "a"))
    }

    @Test
    fun `what the owner changes is written into the field`() {
        type("a", "ab")
        assertFalse(echoes.isNew("ab", shown = "ab"))
        assertTrue("cleared", echoes.isNew("", shown = "ab"))
        type("x ")
        assertTrue("trimmed", echoes.isNew("x", shown = "x "))
        assertTrue("set to something typed long ago", echoes.isNew("ab", shown = "x"))
    }

    @Test
    fun `an owner that never answers does not pile up text`() {
        repeat(10_000) { echoes.typed("t$it") }
        assertTrue("long forgotten", echoes.isNew("t1", shown = "t9999"))
    }
}
