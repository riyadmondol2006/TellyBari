package com.riyadm.tellybari.feature.mobile.player

import com.riyadm.tellybari.core.model.SwipeAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureMathTest {

    private val all = GestureConfig(
        enabled = true,
        upDown = SwipeAction.CHANGE_CHANNEL,
        leftRight = SwipeAction.CHANGE_CHANNEL,
        brightnessVolume = true,
        doubleTapToFavorite = true,
        edgePanel = true,
    )
    private val zapOnly = all.copy(brightnessVolume = false)
    private val adjustOnly = all.copy(upDown = SwipeAction.OFF)
    private val leftRightOff = all.copy(leftRight = SwipeAction.OFF)

    // Slop 20, slip 50, distance 150 (a fling needs 50), velocity 2000.
    private val t = SwipeThresholds.of(slop = 20f, distance = 150f, velocity = 2000f)

    // --- where a drag starts ----------------------------------------------------------------------------------------

    @Test
    fun zones_bothOn_edgesAdjustMiddleSwipes() {
        assertEquals(GestureZone.BRIGHTNESS, GestureMath.zoneFor(10f, 1000f, all))
        assertEquals(GestureZone.BRIGHTNESS, GestureMath.zoneFor(299f, 1000f, all))
        assertEquals(GestureZone.SWIPE, GestureMath.zoneFor(500f, 1000f, all))
        assertEquals(GestureZone.VOLUME, GestureMath.zoneFor(701f, 1000f, all))
        // The same split when up/down opens the list and the guide.
        val list = all.copy(upDown = SwipeAction.LIST_AND_GUIDE)
        assertEquals(GestureZone.BRIGHTNESS, GestureMath.zoneFor(299f, 1000f, list))
        assertEquals(GestureZone.SWIPE, GestureMath.zoneFor(500f, 1000f, list))
    }

    @Test
    fun zones_singleFeature() {
        assertEquals(GestureZone.SWIPE, GestureMath.zoneFor(10f, 1000f, zapOnly))
        assertEquals(GestureZone.SWIPE, GestureMath.zoneFor(990f, 1000f, zapOnly))
        assertEquals(GestureZone.BRIGHTNESS, GestureMath.zoneFor(400f, 1000f, adjustOnly))
        assertEquals(GestureZone.VOLUME, GestureMath.zoneFor(600f, 1000f, adjustOnly))
    }

    @Test
    fun zones_disabled() {
        assertNull(GestureMath.zoneFor(500f, 1000f, GestureConfig.Disabled))
        assertNull(GestureMath.zoneFor(500f, 1000f, all.copy(upDown = SwipeAction.OFF, brightnessVolume = false)))
        assertNull(GestureMath.zoneFor(500f, 0f, all))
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
        val strips = EdgeStrips(left = 40f, top = 30f, right = 40f, bottom = 60f)
        fun inside(x: Float, y: Float) = GestureMath.inSystemGestureArea(x, y, width = 1000f, height = 500f, strips = strips)
        assertTrue("Back from the left", inside(10f, 200f))
        assertTrue("Back from the right", inside(980f, 200f))
        assertTrue("home handle", inside(500f, 470f))
        assertTrue("status bar", inside(500f, 10f))
        assertFalse(inside(500f, 200f))
        assertFalse(inside(41f, 31f))
    }

    @Test
    fun systemStrips_countOnlyWhereThePictureReachesTheWindowEdge() {
        val system = EdgeStrips(left = 40f, top = 60f, right = 40f, bottom = 80f)
        // Full screen: all of them.
        assertEquals(system, GestureMath.stripsOver(system, 0f, 0f, 2000f, 1000f, 2000f, 1000f))
        // Portrait, picture under the status bar: the Back edges only, not a strip at its own bottom.
        assertEquals(EdgeStrips(40f, 0f, 40f, 0f), GestureMath.stripsOver(system, 0f, 60f, 1000f, 560f, 1000f, 2000f))
        // Tablet, picture beside the navigation rail and the channel list: none.
        assertEquals(EdgeStrips(0f, 0f, 0f, 0f), GestureMath.stripsOver(system, 200f, 60f, 1000f, 560f, 2000f, 1200f))
        // Partly under a strip.
        assertEquals(EdgeStrips(30f, 0f, 0f, 0f), GestureMath.stripsOver(system, 10f, 60f, 1000f, 560f, 2000f, 1200f))
    }

    // --- what a drag is ---------------------------------------------------------------------------------------------

    private fun drag(
        dx: Float,
        dy: Float,
        zone: GestureZone? = GestureZone.SWIPE,
        edge: Boolean = false,
        config: GestureConfig = all,
    ) = GestureMath.classifyDrag(dx, dy, zone, edge, config, t)

    @Test
    fun drag_picksTheAxisOnceTheFingerHasClearlyMoved() {
        assertEquals(DragKind.UNDECIDED, drag(0f, 0f))
        assertEquals(DragKind.UNDECIDED, drag(20f, 5f))
        assertEquals(DragKind.VERTICAL, drag(3f, -21f))
        assertEquals(DragKind.VERTICAL, drag(-3f, 21f))
        assertEquals(DragKind.HORIZONTAL, drag(-21f, 3f))
        assertEquals(DragKind.HORIZONTAL, drag(21f, -3f))
    }

    @Test
    fun drag_diagonalWaitsForAClearDirection_thenDoesNothing() {
        assertEquals(DragKind.UNDECIDED, drag(30f, -30f))
        assertEquals("a clear direction may still follow", DragKind.VERTICAL, drag(30f, -45f))
        assertEquals(DragKind.NOTHING, drag(60f, -60f))
        assertEquals(DragKind.NOTHING, drag(-60f, 55f))
    }

    @Test
    fun drag_withoutAJob_isASlipFirst_thenNothing() {
        assertEquals(DragKind.UNDECIDED, drag(45f, 0f, config = leftRightOff))
        assertEquals(DragKind.NOTHING, drag(51f, 0f, config = leftRightOff))
        assertEquals(DragKind.UNDECIDED, drag(0f, 45f, zone = null))
        assertEquals(DragKind.NOTHING, drag(0f, 51f, zone = null))
        assertEquals(DragKind.NOTHING, drag(200f, 0f, zone = null, config = GestureConfig.Disabled))
    }

    @Test
    fun drag_brightnessAndVolumeEdges_stayVertical_sidewaysChangesChannel() {
        for (zone in listOf(GestureZone.BRIGHTNESS, GestureZone.VOLUME)) {
            assertEquals(DragKind.VERTICAL, drag(0f, -60f, zone))
            assertEquals(DragKind.HORIZONTAL, drag(-60f, 0f, zone))
            assertEquals(DragKind.HORIZONTAL, drag(60f, 0f, zone))
        }
    }

    @Test
    fun drag_fromTheLeftEdge_opensThePanel_alsoWithLeftRightOn() {
        assertEquals(DragKind.EDGE_PANEL, drag(30f, 0f, edge = true))
        assertEquals(DragKind.EDGE_PANEL, drag(30f, 0f, edge = true, config = leftRightOff))
        assertEquals(DragKind.EDGE_PANEL, drag(30f, 0f, zone = GestureZone.BRIGHTNESS, edge = true))
        // Only inwards; up and down keep their job there.
        assertEquals(DragKind.HORIZONTAL, drag(-30f, 0f, edge = true))
        assertEquals(DragKind.NOTHING, drag(-60f, 0f, edge = true, config = leftRightOff))
        assertEquals(DragKind.VERTICAL, drag(0f, -30f, edge = true))
    }

    @Test
    fun edgeSwipe_opensOnlyAfterMovingFarEnoughInward() {
        assertTrue(GestureMath.opensEdgePanel(70f, 10f, distance = 56f))
        assertFalse(GestureMath.opensEdgePanel(50f, 0f, distance = 56f))
        assertFalse(GestureMath.opensEdgePanel(-70f, 0f, distance = 56f))
        assertFalse(GestureMath.opensEdgePanel(70f, 65f, distance = 56f))
    }

    // --- what a finished swipe is -----------------------------------------------------------------------------------

    private fun finished(kind: DragKind, dx: Float, dy: Float, vx: Float = 0f, vy: Float = 0f) =
        GestureMath.finishedSwipe(kind, dx, dy, vx, vy, t)

    @Test
    fun finishedSwipe_directions() {
        assertEquals(Swipe.UP, finished(DragKind.VERTICAL, 5f, -200f))
        assertEquals(Swipe.DOWN, finished(DragKind.VERTICAL, -5f, 200f))
        assertEquals(Swipe.LEFT, finished(DragKind.HORIZONTAL, -200f, 5f))
        assertEquals(Swipe.RIGHT, finished(DragKind.HORIZONTAL, 200f, -5f))
    }

    @Test
    fun finishedSwipe_shortAndSlow_doesNothing() {
        assertNull(finished(DragKind.VERTICAL, 0f, -149f, vy = -300f))
        assertNull(finished(DragKind.HORIZONTAL, 149f, 0f, vx = 300f))
        assertEquals(Swipe.UP, finished(DragKind.VERTICAL, 0f, -150f))
    }

    @Test
    fun finishedSwipe_shortFastFling_counts_butNotAgainstItsDirection() {
        assertEquals(Swipe.UP, finished(DragKind.VERTICAL, 0f, -60f, vy = -3000f))
        assertEquals(Swipe.LEFT, finished(DragKind.HORIZONTAL, -60f, 0f, vx = -3000f))
        assertNull(finished(DragKind.VERTICAL, 0f, -60f, vy = 3000f))
        assertNull(finished(DragKind.HORIZONTAL, -60f, 0f, vx = 3000f))
        // Speed across the swipe does not count, and a tiny flick below a third of the distance is ignored.
        assertNull(finished(DragKind.HORIZONTAL, -60f, 0f, vy = -3000f))
        assertNull(finished(DragKind.VERTICAL, 0f, -40f, vy = -5000f))
    }

    @Test
    fun finishedSwipe_thatTurnedDiagonalOrToTheOtherAxis_doesNothing() {
        assertNull(finished(DragKind.VERTICAL, 190f, -200f))
        assertNull(finished(DragKind.VERTICAL, 300f, -200f))
        assertNull(finished(DragKind.HORIZONTAL, -200f, 190f))
        assertNull(finished(DragKind.HORIZONTAL, -200f, 300f))
    }

    @Test
    fun finishedSwipe_onlyForSwipes() {
        for (kind in listOf(DragKind.UNDECIDED, DragKind.NOTHING, DragKind.EDGE_PANEL)) {
            assertNull(finished(kind, 500f, 0f, vx = 5000f))
            assertNull(finished(kind, 0f, -500f, vy = -5000f))
        }
    }

    @Test
    fun aSwipeIsNeverShortEnoughToBeATap() {
        // Whatever the device's touch slop, everything finishedSwipe can accept lies beyond the slip distance.
        for (slop in listOf(4f, 8f, 16f, 24f)) {
            val s = SwipeThresholds.of(slop = slop, distance = 64f, velocity = 800f)
            assertTrue("slop $slop", s.slip >= s.slop)
            if (slop <= 64f * GestureMath.FLING_DISTANCE_FRACTION) {
                assertTrue("slop $slop", s.slip <= 64f * GestureMath.FLING_DISTANCE_FRACTION)
            }
        }
    }

    // --- what it does -----------------------------------------------------------------------------------------------

    @Test
    fun actions_changeChannel() {
        assertEquals(PictureAction.NEXT_CHANNEL, GestureMath.actionFor(Swipe.UP, all))
        assertEquals(PictureAction.PREVIOUS_CHANNEL, GestureMath.actionFor(Swipe.DOWN, all))
        assertEquals(PictureAction.NEXT_CHANNEL, GestureMath.actionFor(Swipe.LEFT, all))
        assertEquals(PictureAction.PREVIOUS_CHANNEL, GestureMath.actionFor(Swipe.RIGHT, all))
    }

    @Test
    fun actions_listAndGuide_onlyForUpAndDown() {
        val c = all.copy(upDown = SwipeAction.LIST_AND_GUIDE, leftRight = SwipeAction.LIST_AND_GUIDE)
        assertEquals(PictureAction.CHANNEL_LIST, GestureMath.actionFor(Swipe.UP, c))
        assertEquals(PictureAction.GUIDE, GestureMath.actionFor(Swipe.DOWN, c))
        assertNull(GestureMath.actionFor(Swipe.LEFT, c))
        assertNull(GestureMath.actionFor(Swipe.RIGHT, c))
        assertEquals(DragKind.NOTHING, drag(-60f, 0f, config = c))
    }

    @Test
    fun actions_off() {
        for (config in listOf(all.copy(upDown = SwipeAction.OFF, leftRight = SwipeAction.OFF), all.copy(enabled = false))) {
            for (swipe in Swipe.entries) assertNull(GestureMath.actionFor(swipe, config))
        }
    }

    // --- levels -----------------------------------------------------------------------------------------------------

    @Test
    fun adjustLevel_upIncreases_downDecreases_clamped() {
        assertEquals(0.75f, GestureMath.adjustLevel(0.5f, dragDy = -200f, height = 1000f), 0.001f)
        assertEquals(0.25f, GestureMath.adjustLevel(0.5f, dragDy = 200f, height = 1000f), 0.001f)
        assertEquals(1f, GestureMath.adjustLevel(0.9f, dragDy = -5000f, height = 1000f), 0f)
        assertEquals(0f, GestureMath.adjustLevel(0.1f, dragDy = 5000f, height = 1000f), 0f)
        assertEquals(0.4f, GestureMath.adjustLevel(0.4f, dragDy = 100f, height = 0f), 0f)
    }

    @Test
    fun volumeIndex_roundsToNearestStep() {
        assertEquals(0, GestureMath.volumeIndex(0f, 15))
        assertEquals(8, GestureMath.volumeIndex(0.5f, 15))
        assertEquals(15, GestureMath.volumeIndex(1f, 15))
        assertEquals(15, GestureMath.volumeIndex(2f, 15))
        assertEquals(0, GestureMath.volumeIndex(-1f, 15))
    }

    /** Touches that start in the system's strips are handled with [GestureConfig.Disabled]. */
    @Test
    fun `in the system strips a tap stays a tap and a swipe does nothing`() {
        val t = SwipeThresholds.of(slop = 20f, distance = 160f, velocity = 2000f)
        val off = GestureConfig.Disabled
        assertNull(GestureMath.zoneFor(5f, 1000f, off))
        assertEquals(false, GestureMath.isEdgeSwipeStart(5f, 0f, 80f, off))
        assertEquals(DragKind.UNDECIDED, GestureMath.classifyDrag(6f, 10f, null, false, off, t))
        assertEquals(DragKind.NOTHING, GestureMath.classifyDrag(200f, 0f, null, false, off, t))
        assertEquals(DragKind.NOTHING, GestureMath.classifyDrag(0f, -200f, null, false, off, t))
    }
}
