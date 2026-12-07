package com.riyadm.tellybari.feature.mobile.common

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import com.riyadm.tellybari.core.designsystem.theme.Telly
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pure maths for "keep the playing channel visible" in lazy lists (Live TV lineup, fullscreen channel panel,
 * guide). Offsets are in pixels along the list axis.
 */
object ListScroll {
    /** One laid-out item: its index and where it starts/ends. */
    data class Span(val index: Int, val start: Int, val end: Int)

    sealed interface Action {
        /** Already fully visible: leave the list where the viewer put it. */
        data object None : Action

        /** Partly visible: scroll by this many pixels (positive = towards the end) so it is fully visible. */
        data class By(val px: Int) : Action

        /** Off screen: jump so the list starts at this item (the row then sits [context] rows below the top). */
        data class To(val index: Int) : Action
    }

    /**
     * What to do so item [index] is fully inside [viewportStart, viewportEnd]. A partly visible row is brought in
     * with the smallest scroll (a row at the bottom edge moves up just enough); a row that is not laid out at all
     * is jumped to with [context] rows of the list above it, so the viewer sees where it is. With [snap] a partly
     * visible row is also jumped to that way, so the list starts at a row boundary (no row cut at the top).
     */
    fun keepVisible(
        index: Int,
        visible: List<Span>,
        viewportStart: Int,
        viewportEnd: Int,
        context: Int = 1,
        snap: Boolean = false,
    ): Action {
        val item = visible.firstOrNull { it.index == index } ?: return Action.To((index - context).coerceAtLeast(0))
        return when {
            item.start >= viewportStart && item.end <= viewportEnd -> Action.None
            // Snap: start the list at a whole row (the one [context] rows above), never in the middle of one.
            snap -> Action.To((index - context).coerceAtLeast(0))
            // Below (or taller than the viewport): bring its bottom in, but never push its top out.
            item.end > viewportEnd && item.start > viewportStart -> Action.By(minOf(item.end - viewportEnd, item.start - viewportStart))
            item.start < viewportStart -> Action.By(item.start - viewportStart)
            else -> Action.None
        }
    }
}

/**
 * Keeps the row [index] of [listState] visible: runs once for every new [trigger] (e.g. the tuned channel id and
 * the filter), waiting until the row exists and has been laid out. [index] returns null/-1 while the row is not
 * in the list (then nothing happens). Short moves animate (instant under reduced motion); far jumps do not.
 * Nothing moves while [hold] returns true (e.g. the list shows the channel information at its top).
 */
@Composable
fun KeepItemVisible(
    listState: LazyListState,
    trigger: Any?,
    context: Int = 1,
    hold: () -> Boolean = { false },
    snap: Boolean = false,
    index: () -> Int?,
) {
    val reduced = Telly.motion.reduced
    val currentIndex by rememberUpdatedState(index)
    val currentHold by rememberUpdatedState(hold)
    LaunchedEffect(listState, trigger) {
        val first = snapshotFlow {
            currentIndex()?.takeIf { it >= 0 && listState.layoutInfo.totalItemsCount > it }
        }.filterNotNull().first()
        fun action(i: Int, context: Int): ListScroll.Action {
            val info = listState.layoutInfo
            return ListScroll.keepVisible(
                index = i,
                visible = info.visibleItemsInfo.map { ListScroll.Span(it.index, it.offset, it.offset + it.size) },
                viewportStart = 0,
                viewportEnd = info.viewportEndOffset - info.afterContentPadding,
                context = context,
                snap = snap,
            )
        }
        suspend fun ensure(i: Int) {
            if (currentHold()) return
            when (val action = action(i, context)) {
                ListScroll.Action.None -> Unit
                is ListScroll.Action.By -> {
                    if (reduced) listState.scrollBy(action.px.toFloat()) else listState.animateScrollBy(action.px.toFloat())
                }
                is ListScroll.Action.To -> {
                    listState.scrollToItem(action.index)
                    if (snap && action.index < i) {
                        // The rows above and the row itself do not fit together (large text): the row goes to the top.
                        withFrameNanos { }
                        if (action(i, context = 0) != ListScroll.Action.None) listState.scrollToItem(i)
                    }
                }
            }
        }
        ensure(first)
        // Right after a change the list itself can still change size (e.g. the card above it fills in the program
        // information): follow that for a moment. Scrolling by the viewer does not change the size, so it is not undone.
        withTimeoutOrNull(FOLLOW_RESIZE_MS) {
            snapshotFlow { listState.layoutInfo.viewportSize }.drop(1).collect { ensure(currentIndex()?.takeIf { it >= 0 } ?: first) }
        }
    }
}

private const val FOLLOW_RESIZE_MS = 1_500L
