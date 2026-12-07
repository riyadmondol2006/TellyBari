package com.riyadm.tellybari.core.ui.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Locale

class LatinDigitsTest {
    private val bengali = Locale.forLanguageTag("bn")
    private val bengaliDigits = Regex("[০-৯]")

    @Test
    fun bengali_formatsNumbersWithLatinDigits_keepingTheText() {
        assertEquals("আর 36 মিনিট", LatinDigits.format(bengali, "আর %1\$d মিনিট", 36))
        assertEquals("11423টি চ্যানেল", LatinDigits.format(bengali, "%1\$dটি চ্যানেল", 11423))
        assertEquals("চ্যানেল 3 / 6", LatinDigits.format(bengali, "চ্যানেল %1\$d / %2\$d", 3, 6))
    }

    @Test
    fun plainFormatWouldUseBengaliDigits_soTheHelperIsNeeded() {
        // Guards the test itself: if the JVM stopped using Bengali digits here, the test above would prove nothing.
        val plain = String.format(bengali, "%d", 36)
        assertFalse("the JVM formats bn with Latin digits; nothing to compare", plain == "36" && !bengaliDigits.containsMatchIn(plain))
    }

    @Test
    fun stringsAndPercentSignsAreUntouched() {
        assertEquals("ডাউনলোড… 42%", LatinDigits.format(bengali, "ডাউনলোড… %1\$d%%", 42))
        assertEquals("BBC News · 7", LatinDigits.format(bengali, "%1\$s · %2\$d", "BBC News", 7))
    }

    @Test
    fun latinLanguagesAreUnchanged() {
        assertEquals(Locale.US, LatinDigits.locale(Locale.US))
        assertEquals("Channel 1182", LatinDigits.format(Locale.US, "Channel %1\$d", 1182))
    }

    @Test
    fun arabicAlsoGetsLatinDigits() {
        assertEquals("12", LatinDigits.format(Locale.forLanguageTag("ar-EG"), "%d", 12))
    }
}
