package com.riyadm.tellybari.feature.mobile.app

import org.junit.Assert.assertEquals
import org.junit.Test

class MiniBarTest {
    @Test
    fun aNameThatFitsKeepsTheLineUnderIt() {
        assertEquals(1, miniBarNameLines(nameFitsOneLine = true, channelFailed = false))
    }

    @Test
    fun aLongNameTakesTwoLinesInsteadOfTheProgramme() {
        assertEquals(2, miniBarNameLines(nameFitsOneLine = false, channelFailed = false))
    }

    @Test
    fun aFailedChannelKeepsItsStatusLine() {
        assertEquals(1, miniBarNameLines(nameFitsOneLine = false, channelFailed = true))
    }

    @Test
    fun theBarIsSizedForTheTallerOfNamePlusStatusAndATwoLineName() {
        // Default text size: 28 + 22 + 22 = 72 (as before: 28 + 22 + 18 = 68 → 72 minimum).
        assertEquals(72f, miniBarHeightDp(rowTitleLine = 22f, captionLine = 18f), 0.01f)
        // Large text: two name lines (2 × 38) instead of name + status (38 + 32).
        assertEquals(28f + 76f, miniBarHeightDp(rowTitleLine = 38f, captionLine = 32f), 0.01f)
        // Never below 72 dp.
        assertEquals(72f, miniBarHeightDp(rowTitleLine = 10f, captionLine = 10f), 0.01f)
    }
}
