package com.riyadm.tellybari.feature.tv.sidebar

/**
 * How far one auto-repeat of a held Up/Down moves focus in a long list (TV review 3, M6). A press moves exactly one row;
 * holding the key speeds up in a few bounded steps, so 11,000 channels can be crossed without a CH+/CH− key, and letting
 * go stops at once. A short hold by a trembling hand (under [FIRST_STEP_MS]) still moves one row at a time.
 */
object HeldKeyStep {
    const val FIRST_STEP_MS = 700L
    const val SECOND_STEP_MS = 2_000L
    const val THIRD_STEP_MS = 4_000L
    const val MAX_ROWS = 30

    /** Rows to move for a key event held for [heldMs] (event time − down time) with [repeatCount] repeats so far. */
    fun rows(heldMs: Long, repeatCount: Int): Int = when {
        repeatCount <= 0 -> 1
        heldMs < FIRST_STEP_MS -> 1
        heldMs < SECOND_STEP_MS -> 4
        heldMs < THIRD_STEP_MS -> 12
        else -> MAX_ROWS
    }

    /** The row [rows] away from [from] in a list of [size] rows, kept inside the list (no wrapping while held). */
    fun target(from: Int, direction: Int, rows: Int, size: Int): Int =
        if (size <= 0) 0 else (from + direction.coerceIn(-1, 1) * rows).coerceIn(0, size - 1)
}
