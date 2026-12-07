package com.riyadm.tellybari.feature.tv.nav

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import com.riyadm.tellybari.core.model.ChannelFilter

/** Full-screen destinations drawn over the always-present player. The player itself is the implicit root. */
sealed interface TvRoute {
    data object Home : TvRoute
    data class Browse(val filter: ChannelFilter) : TvRoute
    data object Guide : TvRoute
    data object Settings : TvRoute
    data object Search : TvRoute
}

/**
 * A tiny back stack (no navigation library): Back always pops exactly one screen, and an empty stack means the
 * live player. The player stays composed underneath, so the video surface is never recreated.
 */
@Stable
class TvNavigator {
    private val stack = mutableStateListOf<TvRoute>()

    /** Called for every screen that leaves the stack, so its saved UI state can be dropped. */
    var onRemoved: ((TvRoute) -> Unit)? = null

    val top: TvRoute? get() = stack.lastOrNull()
    val isPlayerOnTop: Boolean get() = stack.isEmpty()
    val routes: List<TvRoute> get() = stack

    fun push(route: TvRoute) {
        if (stack.lastOrNull() == route) return
        // Opening a screen that is already further down the stack goes back to it instead of stacking a copy.
        val existing = stack.indexOf(route)
        if (existing >= 0) {
            while (stack.size > existing + 1) onRemoved?.invoke(stack.removeAt(stack.lastIndex))
            return
        }
        stack.add(route)
    }

    fun pop(): Boolean {
        if (stack.isEmpty()) return false
        onRemoved?.invoke(stack.removeAt(stack.lastIndex))
        return true
    }

    fun popToPlayer() {
        while (stack.isNotEmpty()) onRemoved?.invoke(stack.removeAt(stack.lastIndex))
    }
}
