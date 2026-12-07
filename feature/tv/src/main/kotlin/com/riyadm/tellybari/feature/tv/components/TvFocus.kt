package com.riyadm.tellybari.feature.tv.components

import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties

/**
 * Keeps D-pad focus inside an overlay or dialog: focus can move freely between its children but never leaves the
 * group (no escaping into the video layer or a hidden panel). Back is the way out.
 */
fun Modifier.containFocus(): Modifier = this
    .focusProperties { onExit = { cancelFocusChange() } }
    .focusGroup()

/** Requests focus, tolerating a requester that is not attached yet. Returns true on success. */
fun FocusRequester.tryRequestFocus(): Boolean = runCatching { requestFocus(androidx.compose.ui.focus.FocusDirection.Enter) }.getOrDefault(false)

/**
 * Moves focus to [requester] when this composable appears (and again whenever [key] changes). Waits a frame or two
 * so lazily composed or animated content is attached first.
 */
@Composable
fun FocusOnShow(requester: FocusRequester, key: Any? = Unit) {
    LaunchedEffect(requester, key) {
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos { }
            if (requester.tryRequestFocus()) return@LaunchedEffect
        }
    }
}

private const val FOCUS_ATTEMPTS = 4
