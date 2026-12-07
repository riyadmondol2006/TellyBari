package com.riyadm.tellybari.feature.mobile.common

import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class LatinDigitsTest {
    private val saved = Locale.getDefault()

    @Before
    fun bengaliDefault() {
        // Even with Bengali as the default locale the numbers stay 0–9.
        Locale.setDefault(Locale.forLanguageTag("bn-BD"))
    }

    @After
    fun restore() {
        Locale.setDefault(saved)
    }

    @Test
    fun latinFormat_writesNumbersWithLatinDigitsAndKeepsTheLocalizedWords() {
        assertEquals("আর 36 মিনিট", latinFormat("আর %1\$d মিনিট", 36))
        assertEquals("10টির মধ্যে 3 নম্বর", latinFormat("%2\$dটির মধ্যে %1\$d নম্বর", 3, 10))
        assertEquals("শব্দ 60%", latinFormat("শব্দ %1\$d%%", 60))
        assertEquals("11423টি চ্যানেল", latinFormat("%1\$dটি চ্যানেল", 11_423))
    }

    @Test
    fun latinFormat_insertsTextArgumentsUnchanged() {
        // A name may contain Bengali digits of its own; only formatted numbers are written 0–9.
        assertEquals("\"চ্যানেল ২৪\" নামে", latinFormat("\"%1\$s\" নামে", "চ্যানেল ২৪"))
    }

    @Test
    fun latinDigits_convertsEveryDecimalDigit() {
        assertEquals("5 মিনিট আগে", latinDigits("৫ মিনিট আগে"))
        assertEquals("12:30 45", latinDigits("১২:৩০ ٤٥")) // Arabic-Indic digits too
        assertEquals("No digits", latinDigits("No digits"))
    }
}
