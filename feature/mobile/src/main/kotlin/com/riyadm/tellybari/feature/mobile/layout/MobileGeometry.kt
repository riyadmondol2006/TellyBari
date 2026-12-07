package com.riyadm.tellybari.feature.mobile.layout

import kotlin.math.max
import kotlin.math.min

/** The five top-level destinations of the phone/tablet UI. Order = bottom bar / rail order. */
enum class MobileTab { LIVE, CHANNELS, FAVORITES, GUIDE, MORE }

/** How the top-level navigation is shown. */
enum class NavStyle { BOTTOM_BAR, RAIL, NONE }

/** Where and how big the one video surface is. */
enum class PlayerMode {
    /** Nothing tuned: zero-size surface (it stays composed, so it is never recreated). */
    HIDDEN,

    /** Live TV tab, portrait: 16:9 at the top of the content. */
    INLINE,

    /** Live TV tab, wide windows: 16:9 at the top of the left pane, the lineup in the right pane. */
    SIDE,

    /** Other tabs: small 16:9 thumbnail inside the mini player bar above the navigation bar. */
    MINI,

    /** Immersive full-window video (also used for picture-in-picture). */
    FULLSCREEN,
}

/** A rectangle in dp, window coordinates. */
data class RectDp(val x: Float, val y: Float, val width: Float, val height: Float) {
    val right: Float get() = x + width
    val bottom: Float get() = y + height

    companion object {
        val Zero = RectDp(0f, 0f, 0f, 0f)
    }
}

/** Edge distances in dp. */
data class EdgesDp(val left: Float = 0f, val top: Float = 0f, val right: Float = 0f, val bottom: Float = 0f)

/**
 * Inputs of the layout. [insets] are the safe-drawing insets (system bars + display cutout) in dp.
 * Chrome sizes are inputs because they grow with the font scale (labels must never clip).
 */
data class GeometryInput(
    val width: Float,
    val height: Float,
    val insets: EdgesDp,
    val tab: MobileTab,
    val fullscreen: Boolean,
    val hasChannel: Boolean,
    val bottomBarHeight: Float = DEFAULT_BOTTOM_BAR_HEIGHT,
    val railWidth: Float = DEFAULT_RAIL_WIDTH,
    val miniBarHeight: Float = DEFAULT_MINI_BAR_HEIGHT,
) {
    companion object {
        const val DEFAULT_BOTTOM_BAR_HEIGHT = 80f
        const val DEFAULT_RAIL_WIDTH = 88f
        const val DEFAULT_MINI_BAR_HEIGHT = 72f
    }
}

/**
 * The complete placement of every top-level region. Computed by one pure function so the video surface, the
 * navigation chrome and the tab content can never disagree (and so it can be unit-tested).
 */
data class MobileGeometry(
    val nav: NavStyle,
    val player: PlayerMode,
    val playerRect: RectDp,
    val railRect: RectDp?,
    val bottomBarRect: RectDp?,
    val miniBarRect: RectDp?,
    val contentRect: RectDp,
    /** Padding the tab content applies inside [contentRect] (status bar, cutouts, gesture area). */
    val contentPadding: EdgesDp,
    /** Padding inside [railRect] / [bottomBarRect] so their items avoid system bars and cutouts. */
    val chromePadding: EdgesDp,
) {
    /** The player rectangle relative to [contentRect] (for Live TV content that lays out around it). */
    val playerInContent: RectDp
        get() = RectDp(playerRect.x - contentRect.x, playerRect.y - contentRect.y, playerRect.width, playerRect.height)

    /** Thumbnail inset from the start of the mini bar (the bar's own content starts after it). */
    val miniThumbEnd: Float
        get() = if (miniBarRect == null) 0f else playerRect.right - miniBarRect.x

    companion object {
        /** Windows at least this wide use a navigation rail. */
        const val RAIL_MIN_WIDTH = 600f

        /** Landscape windows lower than this are "phone landscape". */
        const val COMPACT_HEIGHT = 480f

        /** Content at least this wide shows the Live TV player and lineup side by side. */
        const val SIDE_BY_SIDE_MIN_WIDTH = 600f

        const val SIDE_PLAYER_FRACTION = 0.58f
        const val MINI_THUMB_HEIGHT = 56f
        private const val ASPECT = 16f / 9f

        fun isPhoneLandscape(width: Float, height: Float): Boolean = width > height && height < COMPACT_HEIGHT

        fun isTablet(width: Float, height: Float): Boolean = min(width, height) >= RAIL_MIN_WIDTH

        fun compute(input: GeometryInput): MobileGeometry {
            val w = input.width
            val h = input.height
            val ins = input.insets
            val fullscreen = input.fullscreen && input.hasChannel

            val nav = when {
                fullscreen -> NavStyle.NONE
                w >= RAIL_MIN_WIDTH || isPhoneLandscape(w, h) -> NavStyle.RAIL
                else -> NavStyle.BOTTOM_BAR
            }

            // --- navigation chrome ---------------------------------------------------------------------------
            val railRect = if (nav == NavStyle.RAIL) RectDp(0f, 0f, ins.left + input.railWidth, h) else null
            val bottomBarRect = if (nav == NavStyle.BOTTOM_BAR) {
                val bh = input.bottomBarHeight + ins.bottom
                RectDp(0f, h - bh, w, bh)
            } else {
                null
            }
            val chromePadding = when (nav) {
                NavStyle.RAIL -> EdgesDp(left = ins.left, top = ins.top, bottom = ins.bottom)
                NavStyle.BOTTOM_BAR -> EdgesDp(left = ins.left, right = ins.right, bottom = ins.bottom)
                NavStyle.NONE -> EdgesDp()
            }

            // --- player mode ------------------------------------------------------------------------------------
            val contentLeft = railRect?.right ?: 0f
            val contentWidth = w - contentLeft
            val padLeft = if (railRect != null) 0f else ins.left
            val padRight = ins.right
            val usableWidth = max(0f, contentWidth - padLeft - padRight)
            val player = when {
                fullscreen -> PlayerMode.FULLSCREEN
                !input.hasChannel -> PlayerMode.HIDDEN
                input.tab == MobileTab.LIVE -> if (w > h && usableWidth >= SIDE_BY_SIDE_MIN_WIDTH) PlayerMode.SIDE else PlayerMode.INLINE
                else -> PlayerMode.MINI
            }

            // --- mini bar and content ---------------------------------------------------------------------------
            val bottomChrome = bottomBarRect?.height ?: 0f
            val miniBarRect = if (player == PlayerMode.MINI) {
                // Rail layouts keep the bar above the gesture/navigation area.
                val above = if (nav == NavStyle.RAIL) ins.bottom else 0f
                RectDp(contentLeft, h - bottomChrome - above - input.miniBarHeight, contentWidth, input.miniBarHeight + above)
            } else {
                null
            }
            val contentBottom = when {
                nav == NavStyle.NONE -> h
                miniBarRect != null -> miniBarRect.y
                bottomBarRect != null -> bottomBarRect.y
                else -> h
            }
            val contentRect = if (nav == NavStyle.NONE) RectDp(0f, 0f, w, h) else RectDp(contentLeft, 0f, contentWidth, contentBottom)
            val contentPadding = when {
                nav == NavStyle.NONE -> ins
                else -> EdgesDp(
                    left = padLeft,
                    top = ins.top,
                    right = padRight,
                    // Rail layouts without a mini bar let lists scroll under the gesture handle.
                    bottom = if (nav == NavStyle.RAIL && miniBarRect == null) ins.bottom else 0f,
                )
            }

            // --- player rectangle -------------------------------------------------------------------------------
            val playerRect = when (player) {
                PlayerMode.FULLSCREEN -> RectDp(0f, 0f, w, h)
                PlayerMode.HIDDEN -> RectDp(contentLeft, 0f, 0f, 0f)
                PlayerMode.INLINE -> {
                    val pw = usableWidth
                    // Never taller than half the content height (very wide portrait tablets, large fonts).
                    val ph = min(pw / ASPECT, max(0f, (contentRect.height - ins.top) * 0.5f))
                    val actualW = if (ph < pw / ASPECT) ph * ASPECT else pw
                    RectDp(contentLeft + padLeft + (pw - actualW) / 2f, ins.top, actualW, ph)
                }
                PlayerMode.SIDE -> {
                    var pw = usableWidth * SIDE_PLAYER_FRACTION
                    var ph = pw / ASPECT
                    val maxH = max(0f, (contentRect.height - ins.top - contentPadding.bottom) * 0.72f)
                    if (ph > maxH) {
                        ph = maxH
                        pw = ph * ASPECT
                    }
                    RectDp(contentLeft + padLeft, ins.top, pw, ph)
                }
                PlayerMode.MINI -> {
                    val bar = miniBarRect!!
                    val th = min(MINI_THUMB_HEIGHT, input.miniBarHeight - 16f)
                    val tw = th * ASPECT
                    val startPad = (if (nav == NavStyle.BOTTOM_BAR) ins.left else 0f) + 8f
                    RectDp(bar.x + startPad, bar.y + (input.miniBarHeight - th) / 2f, tw, th)
                }
            }

            return MobileGeometry(
                nav = nav,
                player = player,
                playerRect = playerRect,
                railRect = railRect,
                bottomBarRect = bottomBarRect,
                miniBarRect = miniBarRect,
                contentRect = contentRect,
                contentPadding = contentPadding,
                chromePadding = chromePadding,
            )
        }
    }
}
