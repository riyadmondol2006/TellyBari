package com.riyadm.tellybari.feature.mobile.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormatTest {

    @Test
    fun redactUrl_removesCredentialsQueryAndFragment() {
        assertEquals("https://host.example/live/index.m3u8", redactUrl("https://user:secret@host.example/live/index.m3u8?token=abc#x"))
        assertEquals("http://host.example", redactUrl("http://host.example?x=1"))
        assertEquals("host.example/a", redactUrl("host.example/a?b"))
        assertNull(redactUrl(null))
        assertNull(redactUrl("  "))
    }

    @Test
    fun minutesLeft_roundsUpAndNeverNegative() {
        assertEquals(1, minutesLeft(endMillis = 1_000L, nowMillis = 0L))
        assertEquals(30, minutesLeft(endMillis = 30 * 60_000L, nowMillis = 0L))
        assertEquals(0, minutesLeft(endMillis = 0L, nowMillis = 60_000L))
    }
}
