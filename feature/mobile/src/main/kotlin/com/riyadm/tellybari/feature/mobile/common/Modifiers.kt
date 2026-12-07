package com.riyadm.tellybari.feature.mobile.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
