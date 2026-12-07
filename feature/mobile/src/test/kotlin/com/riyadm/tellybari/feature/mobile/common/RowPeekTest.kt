package com.riyadm.tellybari.feature.mobile.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RowPeekTest {
    /** Share of the first tile that is cut by the viewport end (0 = none cut, the row looks finished). */
    private fun cutShare(viewport: Float, startPad: Float, gap: Float, width: Float): Float {
        var x = startPad
        while (x + width <= viewport) x += width + gap
        return ((viewport - x) / width).coerceIn(0f, 1f)
    }

    @Test
    fun allTilesFit_keepTheirWidth() {
        assertEquals(96f, RowPeek.tileWidth(viewport = 800f, startPad = 16f, endPad = 16f, gap = 8f, base = 96f, count = 5), 0.01f)
    }

    @Test
    fun phoneAtDefaultSize_fourthTileIsCutThroughItsMiddle() {
        val w = RowPeek.tileWidth(viewport = 411f, startPad = 16f, endPad = 16f, gap = 8f, base = 96f, count = 9)
        val cut = cutShare(411f, 16f, 8f, w)
        assertTrue("width $w", w >= 96f * RowPeek.MIN_FACTOR)
        assertTrue("cut $cut", cut >= RowPeek.MIN_PEEK - 0.001f && cut <= RowPeek.MAX_PEEK + 0.001f)
    }

    @Test
    fun phoneAt13_thirdTileNoLongerEndsAtTheEdge() {
        // 124.8 dp tiles: the third ended 4 dp before the screen edge, so the row looked complete.
        val base = 124.8f
        assertEquals(0f, cutShare(411f, 16f, 8f, base), 0f)
        val w = RowPeek.tileWidth(411f, 16f, 16f, 8f, base, 9)
        val cut = cutShare(411f, 16f, 8f, w)
        assertTrue("cut $cut", cut in (RowPeek.MIN_PEEK - 0.001f)..(RowPeek.MAX_PEEK + 0.001f))
    }

    @Test
    fun smallPhone_neverNarrowerThanAllowed() {
        for (base in listOf(96f, 124.8f, 144f, 192f)) {
            val w = RowPeek.tileWidth(360f, 16f, 16f, 8f, base, 7)
            assertTrue("base $base width $w", w >= base * RowPeek.MIN_FACTOR)
        }
    }

    @Test
    fun unboundedOrSingleTile_keepsBase() {
        assertEquals(96f, RowPeek.tileWidth(Float.POSITIVE_INFINITY, 16f, 16f, 8f, 96f, 9), 0f)
        assertEquals(96f, RowPeek.tileWidth(200f, 16f, 16f, 8f, 96f, 1), 0f)
    }

    @Test
    fun cutScore_sliverWholeAndClearCuts() {
        // 16 + 100 + 8 + 100 + 8 = 232: the third chip starts there.
        assertEquals(1f, RowPeek.cutScore(300f, 16f, 8f, listOf(100f, 100f)), 0f) // everything fits
        assertEquals(1f, RowPeek.cutScore(300f, 16f, 8f, listOf(100f, 100f, 150f)), 0f) // 68 visible, 82 hidden
        assertTrue(RowPeek.cutScore(250f, 16f, 8f, listOf(100f, 100f, 150f)) < 0.5f) // an 18 dp sliver
        assertTrue(RowPeek.cutScore(375f, 16f, 8f, listOf(100f, 100f, 150f)) < 0.5f) // 7 dp hidden: looks whole
        assertEquals(0f, RowPeek.cutScore(228f, 16f, 8f, listOf(100f, 100f, 150f)), 0f) // ends at the edge
    }

    @Test
    fun shortFirstLabel_onlyWhenItCutsMoreClearly() {
        // Live TV at font size 2.0 (411 dp): "All channels" 198, Favorites 161, Recently watched 260 → an 18 dp sliver.
        val large = listOf(198f, 161f, 260f, 190f)
        assertTrue(RowPeek.preferShortFirst(411f, 16f, 8f, large, shorterBy = 100f))
        // Default size: "All channels" already cuts "Recently watched" through its middle → keep the long label.
        val normal = listOf(137f, 114f, 167f, 124f)
        assertTrue(!RowPeek.preferShortFirst(411f, 16f, 8f, normal, shorterBy = 63f))
    }
}
