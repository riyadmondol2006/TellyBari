package com.riyadm.tellybari.feature.mobile.common

import kotlin.math.abs
import kotlin.math.min

/**
 * Horizontally scrolling rows that never *look* finished when they are not: the last item on screen is cut through
 * its middle, never exactly at the screen edge and never down to a sliver (an edge fade over a sliver shows nothing).
 * Equal tiles get a width ([tileWidth]); chip rows, whose widths come from their labels, are scored ([cutScore]) so
 * the row can pick the label variant that cuts clearly. Pure, so it is unit-tested.
 */
object RowPeek {
    /** Least share of the cut tile that is visible. */
    const val MIN_PEEK = 0.3f

    /** Largest share of the cut tile that is visible (more would look like a whole tile). */
    const val MAX_PEEK = 0.65f

    /** Tiles may get at most this much narrower than their natural width. */
    const val MIN_FACTOR = 0.95f

    /**
     * The width (dp) of each of [count] tiles whose natural width is [base], in a row [viewport] wide with [startPad]
     * before the first tile, [endPad] after the last and [gap] between them. [base] when they all fit (the row does not
     * scroll) or when no width close enough to [base] gives a clear cut; otherwise the width nearest to [base] that
     * leaves the next tile partly visible.
     */
    fun tileWidth(viewport: Float, startPad: Float, endPad: Float, gap: Float, base: Float, count: Int): Float {
        if (count < 2 || viewport <= 0f || viewport.isInfinite()) return base
        if (startPad + count * base + (count - 1) * gap + endPad <= viewport) return base
        var best = base
        var bestDistance = Float.MAX_VALUE
        // n whole tiles, then part of tile n + 1: viewport = startPad + n × (width + gap) + peek × width.
        for (n in 1 until count) {
            val room = viewport - startPad - n * gap
            if (room <= 0f) break
            val narrowest = room / (n + MAX_PEEK)
            val widest = room / (n + MIN_PEEK)
            val width = base.coerceIn(narrowest, widest)
            if (width < base * MIN_FACTOR) continue
            val distance = abs(width - base)
            if (distance < bestDistance) {
                best = width
                bestDistance = distance
            }
        }
        return best
    }

    /** A cut chip must show at least this much (dp) to be recognised as one. */
    const val MIN_VISIBLE_DP = 40f

    /** …and hide at least this much (dp), or it looks whole. */
    const val MIN_HIDDEN_DP = 24f

    /**
     * How clearly a row of items [widths] wide (dp, in order, [gap] apart, the first at [startPad]) shows that it
     * continues past [viewport]: 1 when everything fits or the first item crossing the edge shows at least
     * [MIN_VISIBLE_DP] and hides at least [MIN_HIDDEN_DP]; less the closer it comes to a sliver or to a whole item;
     * 0 when an item ends at the edge and the next one starts beyond it (the row looks finished).
     */
    fun cutScore(viewport: Float, startPad: Float, gap: Float, widths: List<Float>): Float {
        var x = startPad
        for (w in widths) {
            if (x + w > viewport) {
                val visible = viewport - x
                if (visible <= 0f) return 0f
                val hidden = w - visible
                return min(1f, min(visible / MIN_VISIBLE_DP, hidden / MIN_HIDDEN_DP))
            }
            x += w + gap
        }
        return 1f
    }

    /**
     * Whether a chip row should show the short label of its first chip (e.g. "All" for "All channels"): only when the
     * long one does not cut the row clearly and the short one cuts it more clearly. [widthsLong] are the chips with the
     * long label; the short label makes the first chip [shorterBy] dp narrower.
     */
    fun preferShortFirst(viewport: Float, startPad: Float, gap: Float, widthsLong: List<Float>, shorterBy: Float): Boolean {
        if (widthsLong.isEmpty() || shorterBy <= 0f) return false
        val long = cutScore(viewport, startPad, gap, widthsLong)
        if (long >= 1f) return false
        val short = cutScore(viewport, startPad, gap, listOf(widthsLong[0] - shorterBy) + widthsLong.drop(1))
        return short > long
    }
}
