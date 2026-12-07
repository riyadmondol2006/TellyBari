package com.riyadm.tellybari.core.designsystem.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonogramTest {
    @Test
    fun latinNamesUseTwoUpperCaseInitials() {
        assertEquals("RN", monogramInitials("Riverside News"))
        assertEquals("RN", monogramInitials("  riverside   news  "))
        assertEquals("R", monogramInitials("Riverside"))
        assertEquals("SK", monogramInitials("Sunrise-Kids"))
    }

    @Test
    fun digitsCountAsInitials() {
        assertEquals("2H", monogramInitials("24 Hours Weather"))
    }

    @Test
    fun bengaliKeepsTheWholeFirstGraphemeCluster() {
        // Vowel sign stays with its consonant.
        assertEquals("টি", monogramInitials("টিভি"))
        // Conjunct (consonant + virama + consonant) is not split.
        assertEquals("ক্ষ", monogramInitials("ক্ষণিকা বাংলা"))
        // Caseless scripts use one cluster only.
        assertEquals("ন", monogramInitials("নদী টিভি"))
        assertEquals("স", monogramInitials("সপ্তক সংগীত"))
    }

    @Test
    fun leadingPunctuationIsSkippedAndEmptyNamesGiveNothing() {
        assertEquals("HS", monogramInitials("(HD) Sports"))
        assertEquals("", monogramInitials(""))
        assertEquals("", monogramInitials(" - "))
    }

    @Test
    fun clusterCountDrivesSizing() {
        assertEquals(2, monogram("Riverside News").clusters)
        assertEquals(1, monogram("ক্ষণিকা বাংলা").clusters)
        assertEquals(0, monogram("").clusters)
    }

    @Test
    fun tintIsDeterministicAndIgnoresCaseAndSpacing() {
        assertEquals(monogramTint("Riverside News"), monogramTint("  riverside news "))
        assertEquals(monogramTint("নদী টিভি"), monogramTint("নদী টিভি"))
    }

    @Test
    fun onlyRemoteHttpLogosAreLoaded() {
        assertTrue(isAllowedLogoUrl("https://example.org/logo.png"))
        assertTrue(isAllowedLogoUrl("HTTP://example.org/logo.png"))
        assertFalse(isAllowedLogoUrl("file:///sdcard/logo.png"))
        assertFalse(isAllowedLogoUrl("content://media/logo"))
        assertFalse(isAllowedLogoUrl("data:image/png;base64,AAAA"))
        assertFalse(isAllowedLogoUrl("javascript:alert(1)"))
    }
}
