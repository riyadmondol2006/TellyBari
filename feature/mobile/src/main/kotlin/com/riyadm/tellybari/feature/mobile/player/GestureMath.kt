package com.riyadm.tellybari.feature.mobile.player

import kotlin.math.abs

/** Which job a vertical drag on the video does, decided by where it starts. */
enum class GestureZone { BRIGHTNESS, ZAP, VOLUME }

/** Result of a finished vertical swipe in the [GestureZone.ZAP] zone. */
enum class ZapSwipe { NONE, NEXT, PREVIOUS }

/** Gesture settings as the video surface sees them (derived from AppSettings + screen mode). */
data class GestureConfig(
    val enabled: Boolean,
    val swipeToZap: Boolean,
    val brightnessVolume: Boolean,
    val doubleTapToFavorite: Boolean,
    /** Edge swipe from the left opens the channel panel (fullscreen only). */
    val edgePanel: Boolean,
) {
    companion object {
        val Disabled = GestureConfig(
            enabled = false,
            swipeToZap = false,
            brightnessVolume = false,
            doubleTapToFavorite = false,
            edgePanel = false,
        )
    }
}

/**
 * Pure gesture classification for the video surface. Kept free of Compose/Android so it is unit-tested.
 *
 * Layout when both swipe-to-zap and brightness/volume are on: left 30 % = brightness, right 30 % = volume,
 * middle 40 % = change channel ("swipe on the edges for brightness and volume"). With only brightness/volume on,
 * the left/right halves are used; with only swipe-to-zap on, the whole width zaps.
 */
object GestureMath {
    const val EDGE_FRACTION = 0.30f

    /** Fraction of the video height a drag must travel to change a level from 0 to 100 %. */
    const val ADJUST_TRAVEL_FRACTION = 0.8f

    /** A vertical swipe must be at least this much more vertical than horizontal. */
    const val AXIS_RATIO = 1.2f

    fun zoneFor(x: Float, width: Float, config: GestureConfig): GestureZone? {
        if (!config.enabled || width <= 0f) return null
        val f = (x / width).coerceIn(0f, 1f)
        return when {
            config.brightnessVolume && config.swipeToZap -> when {
                f < EDGE_FRACTION -> GestureZone.BRIGHTNESS
                f > 1f - EDGE_FRACTION -> GestureZone.VOLUME
                else -> GestureZone.ZAP
            }
            config.brightnessVolume -> if (f < 0.5f) GestureZone.BRIGHTNESS else GestureZone.VOLUME
            config.swipeToZap -> GestureZone.ZAP
            else -> null
        }
    }

    /**
     * A finished swipe. Swipe **up** (negative dy) = next channel, swipe **down** = previous channel (like
     * pushing the picture away). Needs [distanceThreshold] travel, or a fling faster than [velocityThreshold]
     * with at least a third of the distance, and must be clearly vertical.
     */
    fun classifySwipe(
        dx: Float,
        dy: Float,
        velocityY: Float,
        distanceThreshold: Float,
        velocityThreshold: Float,
    ): ZapSwipe {
        if (abs(dy) < abs(dx) * AXIS_RATIO) return ZapSwipe.NONE
        val far = abs(dy) >= distanceThreshold
        val fling = abs(velocityY) >= velocityThreshold && abs(dy) >= distanceThreshold / 3f &&
            (velocityY < 0f) == (dy < 0f)
        if (!far && !fling) return ZapSwipe.NONE
        return if (dy < 0f) ZapSwipe.NEXT else ZapSwipe.PREVIOUS
    }

    /** New level (0..1) after dragging [dragDy] px (negative = up = more) on a surface [height] px tall. */
    fun adjustLevel(start: Float, dragDy: Float, height: Float): Float {
        if (height <= 0f) return start.coerceIn(0f, 1f)
        return (start - dragDy / (height * ADJUST_TRAVEL_FRACTION)).coerceIn(0f, 1f)
    }

    /**
     * True when a touch at [x] starts an edge swipe for the channel panel: just inside the system back-gesture
     * area ([systemGestureLeft]), never inside it, so the system Back gesture always wins.
     */
    fun isEdgeSwipeStart(x: Float, systemGestureLeft: Float, edgeWidth: Float, config: GestureConfig): Boolean =
        config.enabled && config.edgePanel && x >= systemGestureLeft && x <= systemGestureLeft + edgeWidth

    /** True when the touch starts inside a system gesture area (edges / bottom), which we leave to the system. */
    fun inSystemGestureArea(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        left: Float,
        right: Float,
        bottom: Float,
    ): Boolean = x < left || x > width - right || y > height - bottom

    /** Maps a 0..1 level to a stream volume index (0..max), rounding to the nearest step. */
    fun volumeIndex(level: Float, max: Int): Int = (level.coerceIn(0f, 1f) * max + 0.5f).toInt().coerceIn(0, max)
}
