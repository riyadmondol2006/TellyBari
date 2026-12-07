package com.riyadm.tellybari.feature.tv.settings

import com.riyadm.tellybari.core.designsystem.theme.TellyTypeScales
import com.riyadm.tellybari.core.designsystem.theme.buildTheme
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.TextSize
import com.riyadm.tellybari.core.model.effectiveTextSize
import org.junit.Assert.assertEquals
import org.junit.Test

/** TV text size (TV review 4, M3): Normal / Large / Extra large; Simple Mode uses at least Large; the larger wins. */
class TextSizeChoiceTest {

    @Test
    fun options_threeSizes_simpleModeLeavesOutNormal() {
        assertEquals(listOf(TextSize.DEFAULT, TextSize.LARGE, TextSize.EXTRA_LARGE), TextSizeChoice.options(simpleMode = false))
        assertEquals(listOf(TextSize.LARGE, TextSize.EXTRA_LARGE), TextSizeChoice.options(simpleMode = true))
    }

    @Test
    fun effectiveSize_simpleModeAtLeastLarge_largerWins() {
        assertEquals(TextSize.DEFAULT, AppSettings(textSize = TextSize.DEFAULT).effectiveTextSize())
        assertEquals(TextSize.EXTRA_LARGE, AppSettings(textSize = TextSize.EXTRA_LARGE).effectiveTextSize())
        assertEquals(TextSize.LARGE, AppSettings(textSize = TextSize.DEFAULT, simpleMode = true).effectiveTextSize())
        assertEquals(TextSize.LARGE, AppSettings(textSize = TextSize.LARGE, simpleMode = true).effectiveTextSize())
        assertEquals(TextSize.EXTRA_LARGE, AppSettings(textSize = TextSize.EXTRA_LARGE, simpleMode = true).effectiveTextSize())
    }

    @Test
    fun theme_scalesTypeByTheSizeInUse_neverMultiplied() {
        fun rowTitleSp(s: AppSettings) = buildTheme(s, isTv = true, systemReducedMotion = false).type.rowTitle.fontSize.value
        val base = TellyTypeScales.Tv.rowTitle.fontSize.value
        assertEquals(base, rowTitleSp(AppSettings()), 0.01f)
        assertEquals(base * 1.15f, rowTitleSp(AppSettings(simpleMode = true)), 0.01f)
        assertEquals(base * 1.3f, rowTitleSp(AppSettings(textSize = TextSize.EXTRA_LARGE)), 0.01f)
        assertEquals("Simple Mode + Extra large = Extra large, not 1.15 x 1.3", base * 1.3f,
            rowTitleSp(AppSettings(textSize = TextSize.EXTRA_LARGE, simpleMode = true)), 0.01f)
    }
}
