package com.riyadm.tellybari.feature.mobile.live

import org.junit.Assert.assertEquals
import org.junit.Test

class NowLineTest {
    private val lead = "Now · 5:30 PM – 6:30 PM"

    @Test
    fun oneLineWhenItFits() {
        assertEquals("$lead · 58 min left", NowLine.text(lead, "58 min left") { true })
    }

    @Test
    fun minutesLeftOnTheirOwnLineWhenTheWholeDoesNotFit() {
        assertEquals("$lead\n58 min left", NowLine.text(lead, "58 min left") { false })
    }

    @Test
    fun theMinutesLeftAreNeverSplitInAnyLanguage() {
        val text = NowLine.text("এখন · 5:30 PM – 6:30 PM", "আর 58 মিনিট") { false }
        assertEquals("আর 58 মিনিট", text.substringAfter('\n'))
    }

    @Test
    fun theOneLineCandidateIsWhatIsMeasured() {
        var measured = ""
        NowLine.text(lead, "5 min left") { measured = it; true }
        assertEquals("$lead · 5 min left", measured)
    }
}
