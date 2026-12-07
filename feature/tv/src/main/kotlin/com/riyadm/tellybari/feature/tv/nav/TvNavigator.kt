package com.riyadm.tellybari.feature.tv.nav

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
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

    /** Takes every screen matching [predicate] off the stack (wherever it is); the others keep their order. */
    fun removeWhere(predicate: (TvRoute) -> Boolean) {
        for (i in stack.indices.reversed()) {
            if (predicate(stack[i])) onRemoved?.invoke(stack.removeAt(i))
        }
    }

    companion object {
        /**
         * Keeps the open screens across an activity re-creation (changing the app language recreates the activity): the
         * viewer stays in Settings instead of dropping back to live TV.
         */
        val Saver: Saver<TvNavigator, Any> = listSaver(
            save = { nav -> nav.stack.map { encodeRoute(it) } },
            restore = { saved -> TvNavigator().apply { saved.mapNotNull { decodeRoute(it) }.forEach { stack.add(it) } } },
        )
    }
}

/** A route as a plain string (for saved instance state). */
internal fun encodeRoute(route: TvRoute): String = when (route) {
    TvRoute.Home -> "home"
    TvRoute.Guide -> "guide"
    TvRoute.Settings -> "settings"
    TvRoute.Search -> "search"
    is TvRoute.Browse -> "browse|" + encodeFilter(route.filter)
}

internal fun decodeRoute(saved: String): TvRoute? = when {
    saved == "home" -> TvRoute.Home
    saved == "guide" -> TvRoute.Guide
    saved == "settings" -> TvRoute.Settings
    saved == "search" -> TvRoute.Search
    saved.startsWith("browse|") -> decodeFilter(saved.removePrefix("browse|"))?.let { TvRoute.Browse(it) }
    else -> null
}

internal fun encodeFilter(f: ChannelFilter): String = when (f) {
    ChannelFilter.All -> "all"
    ChannelFilter.Recent -> "recent"
    is ChannelFilter.Favorites -> "fav:" + f.groupId
    is ChannelFilter.Category -> "cat:" + f.id
    is ChannelFilter.Country -> "country:" + f.code
    is ChannelFilter.Language -> "lang:" + f.code
}

internal fun decodeFilter(saved: String): ChannelFilter? {
    val value = saved.substringAfter(':', "")
    return when (saved.substringBefore(':')) {
        "all" -> ChannelFilter.All
        "recent" -> ChannelFilter.Recent
        "fav" -> value.toLongOrNull()?.let { ChannelFilter.Favorites(it) }
        "cat" -> ChannelFilter.Category(value)
        "country" -> ChannelFilter.Country(value)
        "lang" -> ChannelFilter.Language(value)
        else -> null
    }
}
