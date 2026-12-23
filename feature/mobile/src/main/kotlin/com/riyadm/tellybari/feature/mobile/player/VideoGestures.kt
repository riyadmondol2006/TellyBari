package com.riyadm.tellybari.feature.mobile.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** What the video gestures do; every one also has a visible button. */
class VideoGestureCallbacks(
    val onTap: () -> Unit,
    val onDoubleTap: () -> Unit,
    /** A finished swipe: change channel, or open the channel list or the guide. */
    val onSwipe: (PictureAction) -> Unit,
    /** Returns the current level (0..1) of the brightness or volume zone. */
    val onAdjustStart: (GestureZone) -> Float,
    val onAdjust: (GestureZone, Float) -> Unit,
    val onAdjustEnd: () -> Unit,
    val onEdgeSwipe: () -> Unit,
)

/** Where the picture is in the window; written by layout, read when a finger comes down (no recomposition). */
private class PicturePlace(var topLeft: Offset = Offset.Zero)

/**
 * Tap / double-tap / swipe handling on the video ([GestureMath] decides what a movement is). Touches that start inside
 * the system gesture areas (Back edges, home handle, status bar) have no job here, so system navigation always wins, and
 * a touch the system takes over halfway does nothing. One touch does one thing: a swipe is never a tap as well.
 */
@Composable
fun Modifier.videoGestures(config: GestureConfig, callbacks: VideoGestureCallbacks): Modifier {
    val cb by rememberUpdatedState(callbacks)
    val systemGestures = WindowInsets.systemGestures
    val density = LocalDensity.current
    val windowInfo = LocalWindowInfo.current
    val place = remember { PicturePlace() }
    val doubleTap = config.enabled && config.doubleTapToFavorite
    val taps = Modifier.pointerInput(doubleTap) {
        detectTapGestures(
            onTap = { cb.onTap() },
            onDoubleTap = if (doubleTap) {
                { cb.onDoubleTap() }
            } else {
                null
            },
        )
    }
    // Also with every gesture off: a swipe that does nothing must not show the controls as a tap would.
    val drags = Modifier.pointerInput(config, density, windowInfo) {
        val thresholds = SwipeThresholds.of(
            slop = viewConfiguration.touchSlop,
            distance = 64.dp.toPx(),
            velocity = 800.dp.toPx(),
        )
        val edgeWidth = 32.dp.toPx()
        val edgeOpen = 56.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = down.position
            val w = size.width.toFloat()
            val h = size.height.toFloat()
            val strips = GestureMath.stripsOver(
                system = EdgeStrips(
                    left = systemGestures.getLeft(density, LayoutDirection.Ltr).toFloat(),
                    top = systemGestures.getTop(density).toFloat(),
                    right = systemGestures.getRight(density, LayoutDirection.Ltr).toFloat(),
                    bottom = systemGestures.getBottom(density).toFloat(),
                ),
                left = place.topLeft.x,
                top = place.topLeft.y,
                width = w,
                height = h,
                windowWidth = windowInfo.containerSize.width.toFloat(),
                windowHeight = windowInfo.containerSize.height.toFloat(),
            )
            // Swipes that start in the system's strips are the system's: no job here. A plain tap there still shows the
            // controls (the strips are invisible, a tap that does nothing looks broken).
            val inSystemStrip = GestureMath.inSystemGestureArea(start.x, start.y, w, h, strips)
            val active = if (inSystemStrip) GestureConfig.Disabled else config
            val edge = GestureMath.isEdgeSwipeStart(start.x, strips.left, edgeWidth, active)
            val zone = GestureMath.zoneFor(start.x, w, active)

            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, start)
            var kind = DragKind.UNDECIDED
            var adjusting: GestureZone? = null
            var startLevel = 0f
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    // Somebody else has this touch: a list or button on the picture, or the system (a cancelled touch, such
                    // as a Back gesture, arrives as a finger that lifts with the change already consumed).
                    if (change.isConsumed) return@awaitEachGesture
                    val dx = change.position.x - start.x
                    val dy = change.position.y - start.y
                    tracker.addPosition(change.uptimeMillis, change.position)
                    if (event.changes.size > 1) {
                        change.consume()
                        return@awaitEachGesture
                    }
                    if (kind == DragKind.UNDECIDED) {
                        kind = GestureMath.classifyDrag(dx, dy, zone, edge, active, thresholds)
                        if (kind == DragKind.VERTICAL && zone != null && zone != GestureZone.SWIPE) {
                            adjusting = zone
                            startLevel = cb.onAdjustStart(zone)
                        }
                    }
                    // Consuming is what cancels a tap, including on a panel's scrim.
                    if (kind != DragKind.UNDECIDED) change.consume()
                    adjusting?.let { cb.onAdjust(it, GestureMath.adjustLevel(startLevel, dy, h)) }
                    if (change.changedToUpIgnoreConsumed()) {
                        if (kind == DragKind.EDGE_PANEL && GestureMath.opensEdgePanel(dx, dy, edgeOpen)) {
                            cb.onEdgeSwipe()
                        } else if (adjusting == null) {
                            val v = tracker.calculateVelocity()
                            GestureMath.finishedSwipe(kind, dx, dy, v.x, v.y, thresholds)
                                ?.let { GestureMath.actionFor(it, active) }
                                ?.let { cb.onSwipe(it) }
                        }
                        return@awaitEachGesture
                    }
                }
            } finally {
                // Also when the gestures are switched off under the finger (a panel or dialog opened).
                if (adjusting != null) cb.onAdjustEnd()
            }
        }
    }
    // Drags are the inner modifier: they see events first in the main pass and consume them, which cancels taps.
    return this
        .onGloballyPositioned { place.topLeft = it.positionInWindow() }
        .then(taps)
        .then(drags)
}
