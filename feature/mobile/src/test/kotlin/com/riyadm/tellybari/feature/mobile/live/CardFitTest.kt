package com.riyadm.tellybari.feature.mobile.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardFitTest {
    /** Heights as a phone draws them at the default text size (one-line texts are shorter than their line height). */
    private val default = CardFit.Metrics(
        badgeRow = 20f,
        name = 26f,
        nowLine = 15f,
        title = 18f,
        nextLine = 15f,
        filterLine = 18f,
        button = 56f,
        buttonRows = 1,
        gap = 8f,
        edge = 12f,
    )

    @Test
    fun typicalHeightAddsUpTheBlocks() {
        // info: 12 + logo 56 + 8 + (15 + 8 + 18 + 8 + 4 + 8 + 15) + 8 = 160; buttons: "Showing" 18 + 8 + 56 + 12 = 94
        assertEquals(254f, CardFit.typicalHeight(default), 0.01f)
    }

    @Test
    fun aTallerNameOrAWrappedTimeLineMakeItTaller() {
        val large = default.copy(name = 40f, nowLine = 2 * 15f + 5f)
        // header: badges 20 + 2 + 40 = 62 instead of the 56 dp logo; the time line takes two lines.
        assertEquals(254f + 6f + 20f, CardFit.typicalHeight(large), 0.01f)
    }

    @Test
    fun stackedPreviousNextAddARowAndAGap() {
        assertEquals(254f + 56f + 12f, CardFit.typicalHeight(default.copy(buttonRows = 2)), 0.01f)
    }

    @Test
    fun pinnedOnALargePhoneAtTheDefaultSize() {
        // Pixel 6 class portrait: 914 dp − 231 dp video − 80 dp navigation.
        assertFalse(CardFit.stacked(default, availableHeight = 603f))
    }

    @Test
    fun stackedOnASmallPhoneEvenAtTheDefaultSize() {
        // 360 × 640 dp: 640 − 202.5 dp video − 80 dp navigation = 357 dp; the card may take 55 % = 196 dp.
        assertTrue(CardFit.stacked(default, availableHeight = 357f))
    }

    @Test
    fun wideWindowsGiveTheCardALargerShare() {
        // Tablet landscape: 800 dp − 389 dp video = 411 dp under the player, only the quick actions below the card.
        assertTrue(CardFit.stacked(default, availableHeight = 411f))
        assertFalse(CardFit.stacked(default, availableHeight = 411f, fraction = CardFit.SIDE_MAX_FRACTION))
    }

    @Test
    fun withoutTheLogoTheHeaderIsTheBadgesAndTheName() {
        // Very large text on a small phone: no logo, so the header is badges 20 + 2 + name 26 = 48 instead of 56.
        assertEquals(254f - 8f, CardFit.typicalHeight(default.copy(logo = 0f)), 0.01f)
    }

    @Test
    fun theBoundaryIsTheMaximumShare() {
        val needed = CardFit.typicalHeight(default)
        assertFalse(CardFit.stacked(default, availableHeight = needed / CardFit.MAX_FRACTION))
        assertTrue(CardFit.stacked(default, availableHeight = needed / CardFit.MAX_FRACTION - 1f))
    }
}
