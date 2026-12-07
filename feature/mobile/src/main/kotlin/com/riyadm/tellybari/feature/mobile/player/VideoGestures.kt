package com.riyadm.tellybari.feature.mobile.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** What the video gestures do; every one also has a visible button. */
class VideoGestureCallbacks(
    val onTap: () -> Unit,
    val onDoubleTap: () -> Unit,
    /** +1 next channel, -1 previous channel. */
    val onZap: (Int) -> Unit,
    /** Returns the current level (0..1) of the brightness or volume zone. */
    val onAdjustStart: (GestureZone) -> Float,
    val onAdjust: (GestureZone, Float) -> Unit,
    val onAdjustEnd: () -> Unit,
    val onEdgeSwipe: () -> Unit,
)

/**
 * Tap / double-tap / swipe handling on the video. Touches that start inside the system gesture areas (Back edges,
 * home handle) are ignored when [atWindowEdges], so system navigation always wins.
 */
@Composable
fun Modifier.videoGestures(config: GestureConfig, atWindowEdges: Boolean, callbacks: VideoGestureCallbacks): Modifier {
    val cb by rememberUpdatedState(callbacks)
    val systemGestures = WindowInsets.systemGestures
    val density = LocalDensity.current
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
    if (!config.enabled) return this.then(taps)
    val drags = Modifier.pointerInput(config, atWindowEdges) {
        val distanceThreshold = 64.dp.toPx()
        val velocityThreshold = 800.dp.toPx()
        val edgeWidth = 32.dp.toPx()
        val edgeOpen = 56.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val w = size.width.toFloat()
            val h = size.height.toFloat()
            val gl = if (atWindowEdges) systemGestures.getLeft(density, LayoutDirection.Ltr).toFloat() else 0f
            val gr = if (atWindowEdges) systemGestures.getRight(density, LayoutDirection.Ltr).toFloat() else 0f
            val gb = if (atWindowEdges) systemGestures.getBottom(density).toFloat() else 0f
            val x = down.position.x
            if (GestureMath.inSystemGestureArea(x, down.position.y, w, h, gl, gr, gb)) return@awaitEachGesture
            val edge = GestureMath.isEdgeSwipeStart(x, gl, edgeWidth, config)
            val zone = GestureMath.zoneFor(x, w, config)
            if (zone == null && !edge) return@awaitEachGesture

            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            var dx = 0f
            var dy = 0f
            // 0 = undecided, 1 = vertical (zone), 2 = horizontal edge swipe
            var axis = 0
            var startLevel = 0f
            val slop = viewConfiguration.touchSlop
            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.size > 1) {
                    if (axis == 1 && zone != GestureZone.ZAP) cb.onAdjustEnd()
                    return@awaitEachGesture
                }
                val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (change.changedToUpIgnoreConsumed()) break
                val delta = change.positionChange()
                dx += delta.x
                dy += delta.y
                tracker.addPosition(change.uptimeMillis, change.position)
                if (axis == 0) {
                    if (abs(dy) > slop && abs(dy) > abs(dx)) {
                        if (zone == null) return@awaitEachGesture
                        axis = 1
                        if (zone != GestureZone.ZAP) startLevel = cb.onAdjustStart(zone)
                    } else if (abs(dx) > slop && abs(dx) > abs(dy)) {
                        if (!edge || dx < 0f) return@awaitEachGesture
                        axis = 2
                    }
                }
                if (axis != 0) {
                    change.consume()
                    if (axis == 1 && zone != null && zone != GestureZone.ZAP) {
                        cb.onAdjust(zone, GestureMath.adjustLevel(startLevel, dy, h))
                    }
                    if (axis == 2 && dx > edgeOpen) {
                        cb.onEdgeSwipe()
                        return@awaitEachGesture
                    }
                }
            }
            if (axis == 1 && zone != null) {
                if (zone == GestureZone.ZAP) {
                    val v = tracker.calculateVelocity()
                    when (GestureMath.classifySwipe(dx, dy, v.y, distanceThreshold, velocityThreshold)) {
                        ZapSwipe.NEXT -> cb.onZap(+1)
                        ZapSwipe.PREVIOUS -> cb.onZap(-1)
                        ZapSwipe.NONE -> Unit
                    }
                } else {
                    cb.onAdjustEnd()
                }
            }
        }
    }
    // Drags are the inner modifier: they see events first in the main pass and consume them, which cancels taps.
    return this.then(taps).then(drags)
}
