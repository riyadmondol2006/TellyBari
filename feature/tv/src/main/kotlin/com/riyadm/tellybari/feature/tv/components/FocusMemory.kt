package com.riyadm.tellybari.feature.tv.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

/**
 * Remembers which item (by a stable string key) had focus on a screen, across leaving and re-entering the screen
 * (it is saved in the screen's saveable state), and puts focus back there when the screen is shown again. Falls back
 * to the item marked as default.
 */
@Stable
class FocusMemory internal constructor(initialKey: String?) {
    var lastKey by mutableStateOf(initialKey)
        internal set
    internal val restore = FocusRequester()
    internal val fallback = FocusRequester()
    internal var restoreKey: String? = initialKey

    /** Attach to every focusable item that should be remembered. [isDefault] marks the fallback target. */
    fun Modifier.trackFocus(key: String, isDefault: Boolean = false): Modifier {
        val requesterModifier = when {
            key == restoreKey -> Modifier.focusRequester(restore)
            isDefault -> Modifier.focusRequester(fallback)
            else -> Modifier
        }
        return this
            .then(requesterModifier)
            .onFocusChanged { if (it.isFocused) lastKey = key }
    }
}

@Composable
fun rememberFocusMemory(): FocusMemory {
    var saved by rememberSaveable { mutableStateOf<String?>(null) }
    val memory = remember { FocusMemory(saved) }
    LaunchedEffect(memory.lastKey) { saved = memory.lastKey }
    LaunchedEffect(memory) {
        repeat(8) {
            withFrameNanos { }
            if (memory.restoreKey != null && memory.restore.tryRequestFocus()) return@LaunchedEffect
            if (memory.fallback.tryRequestFocus()) return@LaunchedEffect
        }
    }
    return memory
}
