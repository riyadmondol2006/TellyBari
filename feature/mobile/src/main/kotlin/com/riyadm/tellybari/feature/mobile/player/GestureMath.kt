package com.riyadm.tellybari.feature.mobile.player

import com.riyadm.tellybari.core.model.SwipeAction
import kotlin.math.abs
import kotlin.math.max

/** Which job a vertical drag on the video does, decided by where it starts. */
enum class GestureZone { BRIGHTNESS, SWIPE, VOLUME }

/** What one drag on the video is. Decided once, when its direction is clear, and kept until the finger lifts. */
enum class DragKind {
    /** Hardly moved, or no clear direction yet: may still become any of the others, or be a tap. */
    UNDECIDED,

    /** Diagonal, or a direction without a job: does nothing, and is no tap either. */
    NOTHING,

    /** Up or down: the job of the [GestureZone] it started in. */
    VERTICAL,

    /** Left or right: changes the channel. */
    HORIZONTAL,

    /** From the left edge into the picture: opens the channel panel. */
    EDGE_PANEL,
}

/** The way a finished swipe went on the screen. */
enum class Swipe { UP, DOWN, LEFT, RIGHT }

/** What a finished swipe does. */
enum class PictureAction { NEXT_CHANNEL, PREVIOUS_CHANNEL, CHANNEL_LIST, GUIDE }

/** Gesture settings as the video surface sees them (derived from AppSettings + screen mode). */
data class GestureConfig(
    val enabled: Boolean,
    /** What swiping up/down does (`AppSettings.upDownSwipe()`). */
    val upDown: SwipeAction,
    /** What swiping left/right does: only changing the channel is offered, anything else is off. */
    val leftRight: SwipeAction,
    val brightnessVolume: Boolean,
    val doubleTapToFavorite: Boolean,
    /** Edge swipe from the left opens the channel panel (fullscreen only). */
    val edgePanel: Boolean,
) {
    val swipesUpDown: Boolean get() = enabled && upDown != SwipeAction.OFF
    val swipesLeftRight: Boolean get() = enabled && leftRight == SwipeAction.CHANGE_CHANNEL

    companion object {
        val Disabled = GestureConfig(
            enabled = false,
            upDown = SwipeAction.OFF,
            leftRight = SwipeAction.OFF,
            brightnessVolume = false,
            doubleTapToFavorite = false,
            edgePanel = false,
        )
    }
}

/** Distances (px) and speed (px/s) that separate taps, slips of the finger and swipes. */
data class SwipeThresholds(
    /** Below this the finger counts as still. */
    val slop: Float,
    /** Up to here a movement without a job (or without a clear direction) is a slip: a tap stays a tap. */
    val slip: Float,
    /** A slow swipe must travel this far. */
    val distance: Float,
    /** A fling this fast needs only [GestureMath.FLING_DISTANCE_FRACTION] of [distance]. */
    val velocity: Float,
) {
    companion object {
        /** [slip] always ends before the shortest fling, so nothing that is a swipe can also be a tap. */
        fun of(slop: Float, distance: Float, velocity: Float) = SwipeThresholds(
            slop = slop,
            slip = max(slop, minOf(slop * SLIP_SLOPS, distance * GestureMath.FLING_DISTANCE_FRACTION)),
            distance = distance,
            velocity = velocity,
        )

        private const val SLIP_SLOPS = 2.5f
    }
}

/** Strips along the edges of an area (px) in which a touch belongs to the system. */
data class EdgeStrips(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * Pure gesture classification for the video surface. Kept free of Compose/Android so it is unit-tested.
 *
 * Up/down swipes and brightness/volume share the vertical direction. With both on: left 30 % = brightness, right 30 % =
 * volume, middle 40 % = the up/down swipe. With only brightness/volume on, the left/right halves are used; with only the
 * up/down swipe on, the whole width swipes. Left/right swipes work across the whole picture, also where a vertical drag
 * sets brightness or volume, except that a swipe from the left edge opens the channel panel in full screen.
 *
 * Directions are the ones on the screen and are **not** mirrored for right-to-left languages: left is always the next
 * channel and right the previous one, and the channel panel always comes from the left. The picture is not text, and a
 * swipe that changed its meaning with the app language would be hard to learn.
 */
object GestureMath {
    const val EDGE_FRACTION = 0.30f

    /** Fraction of the video height a drag must travel to change a level from 0 to 100 %. */
    const val ADJUST_TRAVEL_FRACTION = 0.8f

    /** A swipe must go at least this much more along its direction than across it; anything else is diagonal. */
    const val AXIS_RATIO = 1.2f

    /** A fling needs this part of the distance of a slow swipe. */
    const val FLING_DISTANCE_FRACTION = 1f / 3f

    fun zoneFor(x: Float, width: Float, config: GestureConfig): GestureZone? {
        if (!config.enabled || width <= 0f) return null
        val f = (x / width).coerceIn(0f, 1f)
        return when {
            config.brightnessVolume && config.swipesUpDown -> when {
                f < EDGE_FRACTION -> GestureZone.BRIGHTNESS
                f > 1f - EDGE_FRACTION -> GestureZone.VOLUME
                else -> GestureZone.SWIPE
            }
            config.brightnessVolume -> if (f < 0.5f) GestureZone.BRIGHTNESS else GestureZone.VOLUME
            config.swipesUpDown -> GestureZone.SWIPE
            else -> null
        }
    }

    /**
     * What a drag that has moved by ([dx], [dy]) so far is. [zone] is the vertical job where it started, [edge] whether it
     * started at the left edge ([isEdgeSwipeStart]). Stays [DragKind.UNDECIDED] until the direction is clear; a movement
     * that has no job by the end of the slip distance is [DragKind.NOTHING] for good.
     */
    fun classifyDrag(
        dx: Float,
        dy: Float,
        zone: GestureZone?,
        edge: Boolean,
        config: GestureConfig,
        thresholds: SwipeThresholds,
    ): DragKind {
        val moved = max(abs(dx), abs(dy))
        return when {
            moved <= thresholds.slop -> DragKind.UNDECIDED
            isAlong(dy, dx) && zone != null -> DragKind.VERTICAL
            isAlong(dx, dy) && edge && dx > 0f -> DragKind.EDGE_PANEL
            isAlong(dx, dy) && config.swipesLeftRight -> DragKind.HORIZONTAL
            moved <= thresholds.slip -> DragKind.UNDECIDED
            else -> DragKind.NOTHING
        }
    }

    /**
     * The swipe a finished drag was, or null when it was too short, turned diagonal or came back. Only [DragKind.VERTICAL]
     * and [DragKind.HORIZONTAL] drags are swipes, and only along the direction they started in, so one drag is never two.
     */
    fun finishedSwipe(
        kind: DragKind,
        dx: Float,
        dy: Float,
        velocityX: Float,
        velocityY: Float,
        thresholds: SwipeThresholds,
    ): Swipe? = when (kind) {
        DragKind.VERTICAL -> if (travelled(dy, dx, velocityY, thresholds)) (if (dy < 0f) Swipe.UP else Swipe.DOWN) else null
        DragKind.HORIZONTAL -> if (travelled(dx, dy, velocityX, thresholds)) (if (dx < 0f) Swipe.LEFT else Swipe.RIGHT) else null
        DragKind.UNDECIDED, DragKind.NOTHING, DragKind.EDGE_PANEL -> null
    }

    /**
     * What a swipe does with the viewer's choices. Changing channel: **up** = next, **down** = previous (like pushing the
     * picture away), **left** = next, **right** = previous (like turning a page). Channel list and guide: up = channel
     * list, down = program guide.
     */
    fun actionFor(swipe: Swipe, config: GestureConfig): PictureAction? = when (swipe) {
        Swipe.UP, Swipe.DOWN -> if (!config.swipesUpDown) {
            null
        } else if (config.upDown == SwipeAction.LIST_AND_GUIDE) {
            if (swipe == Swipe.UP) PictureAction.CHANNEL_LIST else PictureAction.GUIDE
        } else {
            if (swipe == Swipe.UP) PictureAction.NEXT_CHANNEL else PictureAction.PREVIOUS_CHANNEL
        }
        Swipe.LEFT -> if (config.swipesLeftRight) PictureAction.NEXT_CHANNEL else null
        Swipe.RIGHT -> if (config.swipesLeftRight) PictureAction.PREVIOUS_CHANNEL else null
    }

    fun opensEdgePanel(dx: Float, dy: Float, distance: Float): Boolean = dx > distance && isAlong(dx, dy)

    private fun isAlong(along: Float, across: Float): Boolean = abs(along) >= abs(across) * AXIS_RATIO

    /** Far enough, or a fling faster than the threshold in the direction of travel with a third of the distance. */
    private fun travelled(along: Float, across: Float, velocity: Float, t: SwipeThresholds): Boolean {
        if (!isAlong(along, across)) return false
        if (abs(along) >= t.distance) return true
        return abs(along) >= t.distance * FLING_DISTANCE_FRACTION && abs(velocity) >= t.velocity && (velocity < 0f) == (along < 0f)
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

    /**
     * The part of the window's [system] gesture strips that lies over the picture, measured from the picture's own edges:
     * in full screen all of it, for the small picture only at the edges it shares with the window.
     */
    fun stripsOver(
        system: EdgeStrips,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        windowWidth: Float,
        windowHeight: Float,
    ): EdgeStrips = EdgeStrips(
        left = max(0f, system.left - left),
        top = max(0f, system.top - top),
        right = max(0f, system.right - (windowWidth - left - width)),
        bottom = max(0f, system.bottom - (windowHeight - top - height)),
    )

    /** True when the touch starts inside a system gesture area (Back edges, home handle, status bar): left to the system. */
    fun inSystemGestureArea(x: Float, y: Float, width: Float, height: Float, strips: EdgeStrips): Boolean =
        x < strips.left || x > width - strips.right || y < strips.top || y > height - strips.bottom

    /** Maps a 0..1 level to a stream volume index (0..max), rounding to the nearest step. */
    fun volumeIndex(level: Float, max: Int): Int = (level.coerceIn(0f, 1f) * max + 0.5f).toInt().coerceIn(0, max)
}
