package com.riyadm.tellybari.core.designsystem.component

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.riyadm.tellybari.core.designsystem.theme.Telly

/** Edge of the screen a scrim is anchored to (where it is darkest). */
enum class ScrimEdge { Top, Bottom, Start, End }

/**
 * Gradient stops of the video scrim: an eased falloff (not linear) so there is no visible band where it ends.
 * Text must sit within the first 40 % of the scrim's extent from its edge, where opacity is still >= 0.88 x the
 * scrim colour's alpha: with [com.riyadm.tellybari.core.designsystem.theme.TellyColors.scrimStrong] that keeps
 * secondary text >= 4.5:1 over a pure-white video frame.
 */
private val ScrimStops = floatArrayOf(0f, 0.2f, 0.4f, 0.6f, 0.8f, 1f)
private val ScrimAlphas = floatArrayOf(1f, 0.96f, 0.88f, 0.62f, 0.26f, 0f)

/**
 * Darkens this element's area from [edge] towards the opposite side, so overlays drawn on top of live video
 * (zap banner, controls, side panels) stay readable over any frame. Pure gradient: no blur (cheap TV boxes).
 */
fun Modifier.videoScrim(edge: ScrimEdge, color: Color): Modifier = drawBehind {
    val ltr = layoutDirection == LayoutDirection.Ltr
    val (start, end) = when (edge) {
        ScrimEdge.Top -> Offset(0f, 0f) to Offset(0f, size.height)
        ScrimEdge.Bottom -> Offset(0f, size.height) to Offset(0f, 0f)
        ScrimEdge.Start -> if (ltr) Offset(0f, 0f) to Offset(size.width, 0f) else Offset(size.width, 0f) to Offset(0f, 0f)
        ScrimEdge.End -> if (ltr) Offset(size.width, 0f) to Offset(0f, 0f) else Offset(0f, 0f) to Offset(size.width, 0f)
    }
    val stops = Array(ScrimStops.size) { i -> ScrimStops[i] to color.copy(alpha = color.alpha * ScrimAlphas[i]) }
    drawRect(Brush.linearGradient(colorStops = stops, start = start, end = end))
}

/**
 * A box that only draws a [videoScrim]. Size it to the overlay region, e.g. the bottom third behind the zap
 * banner: `VideoScrim(ScrimEdge.Bottom, Modifier.fillMaxWidth().fillMaxHeight(0.4f).align(BottomCenter))`.
 */
@Composable
fun VideoScrim(edge: ScrimEdge, modifier: Modifier = Modifier, strong: Boolean = true) {
    val c = Telly.colors
    Box(modifier.videoScrim(edge, if (strong) c.scrimStrong else c.scrim))
}

/** Uniform scrim behind dialogs and full-screen panels over video. */
fun Modifier.fullScrim(color: Color): Modifier = drawBehind { drawRect(color) }

/**
 * Fades a scrolling list into [color] (the colour behind it) at the top and bottom edges, but only on an edge where
 * the list can scroll further: rows that run under a header, a footer or the screen edge fade out instead of being cut
 * mid-glyph, and the first / last row are never dimmed. A plain gradient drawn over the content (no offscreen layer,
 * no blur), so it costs next to nothing on a cheap TV box.
 */
fun Modifier.scrollEdgeFade(state: ScrollableState, color: Color, length: Dp, top: Boolean = true, bottom: Boolean = true): Modifier =
    drawWithContent {
        drawContent()
        val h = length.toPx().coerceAtMost(size.height / 3f)
        if (h <= 0f) return@drawWithContent
        if (top && state.canScrollBackward) {
            drawRect(
                Brush.verticalGradient(0f to color, 1f to color.copy(alpha = 0f), startY = 0f, endY = h),
                size = Size(size.width, h),
            )
        }
        if (bottom && state.canScrollForward) {
            drawRect(
                Brush.verticalGradient(0f to color.copy(alpha = 0f), 1f to color, startY = size.height - h, endY = size.height),
                topLeft = Offset(0f, size.height - h),
                size = Size(size.width, h),
            )
        }
    }

/**
 * [scrollEdgeFade] for a lazy list, but an edge fades only while a row (or part of one) is really hidden beyond it —
 * not when only the list's padding is left to scroll. A fully visible first or last row is therefore never greyed out
 * (it looked disabled), while a row cut by the edge still fades instead of being sliced, and "there is more" stays
 * visible.
 */
fun Modifier.rowEdgeFade(
    state: LazyListState,
    color: Color,
    length: Dp,
    top: Boolean = true,
    bottom: Boolean = true,
    /** Fade an edge only while a row is cut by it, not while whole rows are hidden beyond it (lists that scroll by whole rows). */
    onlyCutRows: Boolean = false,
    /**
     * Do not draw a row cut by the top edge at all (instead of fading it): lists that scroll by whole rows can still end
     * with one at the very end of the list, under a title (TV review 5, L3). What is behind the list shows there.
     */
    hideCutTopRow: Boolean = false,
): Modifier =
    drawWithContent {
        val info = state.layoutInfo
        val visible = info.visibleItemsInfo
        if (visible.isEmpty()) {
            drawContent()
            return@drawWithContent
        }
        val first = visible.first()
        val last = visible.last()
        val cutAbove = first.offset < info.viewportStartOffset
        val cutBelow = last.offset + last.size > info.viewportEndOffset
        val hideTop = top && hideCutTopRow && cutAbove
        if (hideTop) {
            // Item offsets are measured from the viewport start (which includes the top content padding).
            val cutBottom = (first.offset + first.size - info.viewportStartOffset).toFloat().coerceIn(0f, size.height)
            clipRect(top = cutBottom) { this@drawWithContent.drawContent() }
        } else {
            drawContent()
        }
        val h = length.toPx().coerceAtMost(size.height / 3f)
        if (h <= 0f) return@drawWithContent
        val hiddenAbove = cutAbove || (!onlyCutRows && first.index > 0)
        val hiddenBelow = cutBelow || (!onlyCutRows && last.index < info.totalItemsCount - 1)
        if (top && hiddenAbove && !hideTop) {
            drawRect(
                Brush.verticalGradient(0f to color, 1f to color.copy(alpha = 0f), startY = 0f, endY = h),
                size = Size(size.width, h),
            )
        }
        if (bottom && hiddenBelow) {
            drawRect(
                Brush.verticalGradient(0f to color.copy(alpha = 0f), 1f to color, startY = size.height - h, endY = size.height),
                topLeft = Offset(0f, size.height - h),
                size = Size(size.width, h),
            )
        }
    }
