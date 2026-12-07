package com.riyadm.tellybari.feature.mobile.favorites

/** Pure list reordering used by the favorites drag-and-drop and Move up / Move down. */
object Reorder {
    /** [list] with the element at [from] moved to [to] (indices clamped). */
    fun <T> move(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices) return list
        val target = to.coerceIn(0, list.lastIndex)
        if (from == target) return list
        val result = list.toMutableList()
        val item = result.removeAt(from)
        result.add(target, item)
        return result
    }

    /**
     * Applies a pending (not yet persisted) [order] of ids to [list]. When the set of ids differs (a channel was
     * added or removed meanwhile) the pending order is stale and [list] is returned unchanged.
     */
    fun <T> applyOrder(list: List<T>, order: List<Long>?, id: (T) -> Long): List<T> {
        if (order == null || order.size != list.size) return list
        val byId = list.associateBy(id)
        if (byId.size != list.size || !order.all { it in byId }) return list
        return order.map { byId.getValue(it) }
    }

    /**
     * During a drag: the index the dragged item should move to, given its current [index], how far it has been
     * dragged ([offset], px, positive = down) and the positions/heights of the visible items (by list index;
     * missing entries mean "not visible", no swap). The item moves one place once its leading edge passes the
     * centre of the neighbour it is dragged over.
     */
    fun dragTarget(index: Int, offset: Float, itemTops: Map<Int, Int>, itemSizes: Map<Int, Int>): Int {
        val top = itemTops[index] ?: return index
        val size = itemSizes[index] ?: return index
        if (offset > 0) {
            val nextTop = itemTops[index + 1] ?: return index
            val nextSize = itemSizes[index + 1] ?: return index
            return if (top + offset + size > nextTop + nextSize / 2f) index + 1 else index
        }
        if (offset < 0) {
            val prevTop = itemTops[index - 1] ?: return index
            val prevSize = itemSizes[index - 1] ?: return index
            return if (top + offset < prevTop + prevSize / 2f) index - 1 else index
        }
        return index
    }
}
