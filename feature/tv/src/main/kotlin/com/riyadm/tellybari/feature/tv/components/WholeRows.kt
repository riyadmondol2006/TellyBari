package com.riyadm.tellybari.feature.tv.components

import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.riyadm.tellybari.core.designsystem.component.rowEdgeFade
import com.riyadm.tellybari.core.designsystem.theme.Telly

/**
 * Lists inside [content] that use [state] scroll by whole rows: moving focus brings the focused row into view by the
 * least distance that keeps it whole and clear of the bottom edge's fade, then a little further when that would leave
 * the top row cut. So a list always starts with a whole row under its title or search bar (TV review 4, L11), instead
 * of TV's default of keeping the focused row near the middle, which slices whatever row is at the top.
 */
@Composable
fun WholeRows(state: LazyListState, content: @Composable () -> Unit) {
    val bottomMargin = with(LocalDensity.current) { Telly.spacing.listEdgeFade.toPx() }
    val spec = remember(state, bottomMargin) { WholeRowsBringIntoViewSpec(state, bottomMargin) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** See [WholeRows]. [bottomMarginPx] keeps the focused row out of the bottom fade while more rows follow. */
class WholeRowsBringIntoViewSpec(private val state: LazyListState, private val bottomMarginPx: Float = 0f) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        if (size >= containerSize) return offset // taller than the list: show its start
        val margin = if (state.canScrollForward) bottomMarginPx.coerceAtMost(containerSize - size) else 0f
        val end = containerSize - margin
        val least = when {
            offset < 0f -> offset
            offset + size > end -> offset + size - end
            else -> 0f
        }
        if (least < 0f) return least // moving up puts the focused row's top at the edge: the top row is whole
        // Also when no scrolling is needed for the focused row itself (and on every frame of the scroll animation, which
        // asks again): finish aligning the top row, or the scroll would stop as soon as the focused row is in view.
        val info = state.layoutInfo
        // Item offsets are measured from the end of the top content padding; the container starts at viewportStartOffset.
        val shift = -info.viewportStartOffset
        val cut = info.visibleItemsInfo.firstOrNull {
            (it.offset + shift) - least < -CUT_TOLERANCE_PX && (it.offset + it.size + shift) - least > CUT_TOLERANCE_PX
        } ?: return least
        // Scroll on until the cut row has gone — if the list can scroll that far and the focused row stays in view …
        val forward = (cut.offset + cut.size + shift).toFloat()
        if (offset - forward >= 0f && forward <= remainingScroll(info, shift) + CUT_TOLERANCE_PX) return forward
        // … else (at the end of the list) show the cut row in full, if the focused row still ends above the list's bottom
        // padding (the screen's safe area); otherwise the cut row stays, faded.
        val back = (cut.offset + shift).toFloat()
        if (offset + size - back <= containerSize - info.afterContentPadding + CUT_TOLERANCE_PX) return back
        return least
    }

    /** How far the list can still scroll forward from where it is (unbounded while its last row is not laid out). */
    private fun remainingScroll(info: LazyListLayoutInfo, shift: Int): Float {
        val last = info.visibleItemsInfo.lastOrNull() ?: return 0f
        if (last.index < info.totalItemsCount - 1) return Float.MAX_VALUE / 4
        val contentEnd = last.offset + last.size + shift + info.afterContentPadding
        val viewportEnd = info.viewportEndOffset + shift
        return (contentEnd - viewportEnd).coerceAtLeast(0).toFloat()
    }
}

/** Less than this hidden is rounding, not a cut row. */
private const val CUT_TOLERANCE_PX = 1f

/**
 * Edges for a [WholeRows] list: the bottom fades while rows are hidden below; at the top a whole first row is never
 * dimmed (it would look disabled), and a row still cut by the top edge — possible only at the very end of a list, where
 * the list cannot scroll further — is not drawn at all, so no sliced row sits under a title (TV review 5, L3).
 */
fun Modifier.wholeRowsEdgeFade(state: LazyListState, color: Color, length: Dp): Modifier =
    rowEdgeFade(state, color, length, top = false)
        .rowEdgeFade(state, color, length, bottom = false, onlyCutRows = true, hideCutTopRow = true)
