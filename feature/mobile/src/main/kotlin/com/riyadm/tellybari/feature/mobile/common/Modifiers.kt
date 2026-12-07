package com.riyadm.tellybari.feature.mobile.common

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.feature.mobile.layout.EdgesDp
import com.riyadm.tellybari.feature.mobile.layout.RectDp

/** Places an element at an absolute [rect] (window coordinates, dp) inside a full-window Box. */
fun Modifier.place(rect: RectDp): Modifier =
    this.absoluteOffset(rect.x.dp, rect.y.dp).size(rect.width.coerceAtLeast(0f).dp, rect.height.coerceAtLeast(0f).dp)

fun EdgesDp.toPaddingValues(extraBottom: Dp = 0.dp): PaddingValues =
    PaddingValues(start = left.dp, top = top.dp, end = right.dp, bottom = bottom.dp + extraBottom)

/**
 * Bottom padding equal to the part of the on-screen keyboard that overlaps this element, given that [below] of
 * navigation chrome sits between the element and the window bottom. Read in the layout phase only, so the
 * keyboard animation never recomposes the screen.
 */
@Composable
fun Modifier.imeOverlapPadding(below: Dp): Modifier {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    return this.layout { measurable, constraints ->
        val pad = (ime.getBottom(density) - below.roundToPx()).coerceAtLeast(0)
        val maxH = if (constraints.hasBoundedHeight) (constraints.maxHeight - pad).coerceAtLeast(0) else Constraints.Infinity
        val placeable = measurable.measure(constraints.copy(minHeight = constraints.minHeight.coerceAtMost(maxH), maxHeight = maxH))
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else placeable.height + pad
        layout(placeable.width, height) { placeable.place(0, 0) }
    }
}

/**
 * Fades the end of a scrolling area (the bottom when [vertical], else the end side) into the screen background
 * while more content lies beyond it, so an item cut by the edge reads as "scroll for more" rather than as content
 * running into whatever follows.
 */
@Composable
fun Modifier.fadeScrollEnd(scroll: ScrollableState, vertical: Boolean): Modifier {
    val background = Telly.colors.background
    val fade = Telly.spacing.xl
    return drawWithContent {
        drawContent()
        if (!scroll.canScrollForward) return@drawWithContent
        val clear = background.copy(alpha = 0f)
        if (vertical) {
            val h = fade.toPx().coerceAtMost(size.height)
            drawRect(
                brush = Brush.verticalGradient(listOf(clear, background), startY = size.height - h, endY = size.height),
                topLeft = Offset(0f, size.height - h),
                size = Size(size.width, h),
            )
        } else {
            val w = fade.toPx().coerceAtMost(size.width)
            val rtl = layoutDirection == LayoutDirection.Rtl
            val left = if (rtl) 0f else size.width - w
            val colors = if (rtl) listOf(background, clear) else listOf(clear, background)
            drawRect(
                brush = Brush.horizontalGradient(colors, startX = left, endX = left + w),
                topLeft = Offset(left, 0f),
                size = Size(w, size.height),
            )
        }
    }
}

/**
 * Fades the ends of a horizontally scrolling row (chips, tiles) while more lies beyond them: the end side while it can
 * scroll forward, the start side once it has been scrolled. The content itself fades (an alpha mask), so it works on
 * any background. Rows also keep part of the next item in view (tile widths from [RowPeek], the short "All" chip),
 * since a fade over a sliver shows nothing (review 4: chips and tiles ran off the screen with no cue).
 */
@Composable
fun Modifier.fadeHorizontalEdges(scroll: ScrollableState): Modifier {
    // About one finger wide.
    val fade = Telly.spacing.xxl + Telly.spacing.lg
    val opaque = Telly.colors.background.copy(alpha = 1f)
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val w = fade.toPx().coerceAtMost(size.width / 2)
            val endOnLeft = layoutDirection == LayoutDirection.Rtl
            if (scroll.canScrollForward) maskEdge(left = endOnLeft, width = w, opaque = opaque)
            if (scroll.canScrollBackward) maskEdge(left = !endOnLeft, width = w, opaque = opaque)
        }
}

/** Makes [width] at the left or right edge fade from [opaque] content to transparent towards the edge. */
private fun DrawScope.maskEdge(left: Boolean, width: Float, opaque: Color) {
    val clear = opaque.copy(alpha = 0f)
    val x = if (left) 0f else size.width - width
    val colors = if (left) listOf(clear, opaque) else listOf(opaque, clear)
    drawRect(
        brush = Brush.horizontalGradient(colors, startX = x, endX = x + width),
        topLeft = Offset(x, 0f),
        size = Size(width, size.height),
        blendMode = BlendMode.DstIn,
    )
}
