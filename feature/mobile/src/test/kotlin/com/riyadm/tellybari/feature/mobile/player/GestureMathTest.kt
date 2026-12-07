package com.riyadm.tellybari.feature.mobile.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureMathTest {

    private val all = GestureConfig(enabled = true, swipeToZap = true, brightnessVolume = true, doubleTapToFavorite = true, edgePanel = true)
    private val zapOnly = all.copy(brightnessVolume = false)
    private val adjustOnly = all.copy(swipeToZap = false)

    @Test
    fun zones_bothOn_edgesAdjustMiddleZaps() {
        assertEquals(GestureZone.BRIGHTNESS, GestureMath.zoneFor(10f, 1000f, all))
        assertEquals(GestureZone.BRIGHTNESS, GestureMath.zoneFor(299f, 1000f, all))
        assertEquals(GestureZone.ZAP, GestureMath.zoneFor(500f, 1000f, all))
        assertEquals(GestureZone.VOLUME, GestureMath.zoneFor(701f, 1000f, all))
    }

    @Test
    fun zones_singleFeature() {
        assertEquals(GestureZone.ZAP, GestureMath.zoneFor(10f, 1000f, zapOnly))
        assertEquals(GestureZone.ZAP, GestureMath.zoneFor(990f, 1000f, zapOnly))
        assertEquals(GestureZone.BRIGHTNESS, GestureMath.zoneFor(400f, 1000f, adjustOnly))
        assertEquals(GestureZone.VOLUME, GestureMath.zoneFor(600f, 1000f, adjustOnly))
    }

    @Test
    fun zones_disabled() {
        assertNull(GestureMath.zoneFor(500f, 1000f, GestureConfig.Disabled))
        assertNull(GestureMath.zoneFor(500f, 1000f, all.copy(swipeToZap = false, brightnessVolume = false)))
        assertNull(GestureMath.zoneFor(500f, 0f, all))
    }

    @Test
    fun swipeUp_isNextChannel_swipeDown_isPrevious() {
        assertEquals(ZapSwipe.NEXT, GestureMath.classifySwipe(dx = 5f, dy = -200f, velocityY = -100f, distanceThreshold = 150f, velocityThreshold = 2000f))
        assertEquals(ZapSwipe.PREVIOUS, GestureMath.classifySwipe(dx = -5f, dy = 200f, velocityY = 100f, distanceThreshold = 150f, velocityThreshold = 2000f))
    }

    @Test
    fun shortSlowSwipe_doesNothing() {
        assertEquals(ZapSwipe.NONE, GestureMath.classifySwipe(0f, -60f, -300f, 150f, 2000f))
    }

    @Test
    fun shortFastFling_counts_butNotAgainstItsDirection() {
        assertEquals(ZapSwipe.NEXT, GestureMath.classifySwipe(0f, -60f, -3000f, 150f, 2000f))
        assertEquals(ZapSwipe.NONE, GestureMath.classifySwipe(0f, -60f, 3000f, 150f, 2000f))
        // A tiny flick below a third of the distance is ignored.
        assertEquals(ZapSwipe.NONE, GestureMath.classifySwipe(0f, -30f, -5000f, 150f, 2000f))
    }

    @Test
    fun diagonalOrHorizontalSwipe_doesNothing() {
        assertEquals(ZapSwipe.NONE, GestureMath.classifySwipe(dx = 300f, dy = -200f, velocityY = -100f, distanceThreshold = 150f, velocityThreshold = 2000f))
        assertEquals(ZapSwipe.NONE, GestureMath.classifySwipe(dx = 190f, dy = -200f, velocityY = -100f, distanceThreshold = 150f, velocityThreshold = 2000f))
    }

    @Test
    fun adjustLevel_upIncreases_downDecreases_clamped() {
        assertEquals(0.75f, GestureMath.adjustLevel(0.5f, dragDy = -200f, height = 1000f), 0.001f)
        assertEquals(0.25f, GestureMath.adjustLevel(0.5f, dragDy = 200f, height = 1000f), 0.001f)
        assertEquals(1f, GestureMath.adjustLevel(0.9f, dragDy = -5000f, height = 1000f), 0f)
        assertEquals(0f, GestureMath.adjustLevel(0.1f, dragDy = 5000f, height = 1000f), 0f)
        assertEquals(0.4f, GestureMath.adjustLevel(0.4f, dragDy = 100f, height = 0f), 0f)
    }

    @Test
    fun edgeSwipe_startsJustInsideTheBackGestureArea() {
        assertFalse(GestureMath.isEdgeSwipeStart(x = 20f, systemGestureLeft = 30f, edgeWidth = 80f, config = all))
        assertTrue(GestureMath.isEdgeSwipeStart(x = 31f, systemGestureLeft = 30f, edgeWidth = 80f, config = all))
        assertTrue(GestureMath.isEdgeSwipeStart(x = 110f, systemGestureLeft = 30f, edgeWidth = 80f, config = all))
        assertFalse(GestureMath.isEdgeSwipeStart(x = 111f, systemGestureLeft = 30f, edgeWidth = 80f, config = all))
        assertFalse(GestureMath.isEdgeSwipeStart(x = 40f, systemGestureLeft = 30f, edgeWidth = 80f, config = all.copy(edgePanel = false)))
        assertFalse(GestureMath.isEdgeSwipeStart(x = 40f, systemGestureLeft = 30f, edgeWidth = 80f, config = GestureConfig.Disabled))
    }

    @Test
    fun systemGestureAreas_areLeftToTheSystem() {
        val w = 1000f
        val h = 500f
        assertTrue(GestureMath.inSystemGestureArea(10f, 200f, w, h, left = 40f, right = 40f, bottom = 60f))
        assertTrue(GestureMath.inSystemGestureArea(980f, 200f, w, h, 40f, 40f, 60f))
        assertTrue(GestureMath.inSystemGestureArea(500f, 470f, w, h, 40f, 40f, 60f))
        assertFalse(GestureMath.inSystemGestureArea(500f, 200f, w, h, 40f, 40f, 60f))
    }

    @Test
    fun volumeIndex_roundsToNearestStep() {
        assertEquals(0, GestureMath.volumeIndex(0f, 15))
        assertEquals(8, GestureMath.volumeIndex(0.5f, 15))
        assertEquals(15, GestureMath.volumeIndex(1f, 15))
        assertEquals(15, GestureMath.volumeIndex(2f, 15))
        assertEquals(0, GestureMath.volumeIndex(-1f, 15))
    }
}
