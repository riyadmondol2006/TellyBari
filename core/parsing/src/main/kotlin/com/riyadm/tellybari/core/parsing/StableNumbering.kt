package com.riyadm.tellybari.core.parsing

/**
 * Stable automatic channel numbers.
 *
 * A key keeps its number forever once assigned — also when the channel disappears from the playlist and comes
 * back later. New keys get numbers after the current maximum automatic number, in playlist order. User-chosen custom
 * numbers live separately ([effectiveNumber]) and are passed as [reserved] so automatic numbering skips them.
 */
object StableNumbering {
    const val FIRST_NUMBER = 1

    /**
     * Returns numbers for the keys of [keysInPlaylistOrder] that are not in [existing]. Existing entries are never
     * changed; the result contains only the newly assigned keys.
     */
    fun assignNew(
        existing: Map<String, Int>,
        keysInPlaylistOrder: Iterable<String>,
        reserved: Set<Int> = emptySet(),
    ): Map<String, Int> {
        // Continue after the highest automatic number; custom numbers are skipped, not jumped past, so one custom
        // number such as 900 does not push every new channel above 900.
        var next = maxOf(existing.values.maxOrNull() ?: 0, FIRST_NUMBER - 1) + 1
        val assigned = LinkedHashMap<String, Int>()
        for (key in keysInPlaylistOrder) {
            if (key in existing || key in assigned) continue
            while (next in reserved) next++
            assigned[key] = next++
        }
        return assigned
    }

    /** The number shown and used for direct entry: the custom number when set, otherwise the automatic one. */
    fun effectiveNumber(autoNumber: Int, customNumber: Int?): Int = customNumber ?: autoNumber
}
