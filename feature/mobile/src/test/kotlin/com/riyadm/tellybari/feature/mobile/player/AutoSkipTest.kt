package com.riyadm.tellybari.feature.mobile.player

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoSkipTest {
    @Test
    fun countdown_roundsUpAndNeverGoesNegative() {
        assertEquals(6, AutoSkip.secondsLeft(autoSkipAt = 10_000, now = 4_000))
        assertEquals(6, AutoSkip.secondsLeft(autoSkipAt = 10_000, now = 4_001))
        assertEquals(5, AutoSkip.secondsLeft(autoSkipAt = 10_000, now = 5_000))
        assertEquals(1, AutoSkip.secondsLeft(autoSkipAt = 10_000, now = 9_999))
        assertEquals(0, AutoSkip.secondsLeft(autoSkipAt = 10_000, now = 10_000))
        assertEquals(0, AutoSkip.secondsLeft(autoSkipAt = 10_000, now = 12_000))
    }
}
