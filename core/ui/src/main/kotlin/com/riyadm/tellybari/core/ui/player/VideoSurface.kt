package com.riyadm.tellybari.core.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import com.riyadm.tellybari.core.model.AspectMode
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import kotlin.math.roundToInt

/** Extra magnification for [AspectMode.ZOOM] (e.g. 4:3 programmes broadcast window-boxed inside 16:9). */
private const val ZOOM_FACTOR = 1.25f

/**
 * The live video. Both UIs place exactly one of these at the bottom of their player screen and draw overlays
 * on top, so opening menus never recreates the surface. A black shutter covers the surface until the first frame
 * of a new channel, so a previous channel's last frame is never shown frozen.
 *
 * [AspectMode]: FIT = whole picture (letterbox), FILL = fill screen keeping proportions (crops edges),
 * STRETCH = fill screen ignoring proportions, ZOOM = FILL plus extra magnification for window-boxed content.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(
    player: Player,
    aspectMode: AspectMode,
    modifier: Modifier = Modifier,
    surfaceType: Int = SURFACE_TYPE_SURFACE_VIEW,
) {
    val scale = when (aspectMode) {
        AspectMode.FIT -> ContentScale.Fit
        AspectMode.FILL, AspectMode.ZOOM -> ContentScale.Crop
        AspectMode.STRETCH -> ContentScale.FillBounds
    }
    Box(modifier.background(Color.Black).clipToBounds(), contentAlignment = Alignment.Center) {
        val frameModifier = if (aspectMode == AspectMode.ZOOM) {
            Modifier.fillMaxSize().layout { measurable, constraints ->
                val w = (constraints.maxWidth * ZOOM_FACTOR).roundToInt()
                val h = (constraints.maxHeight * ZOOM_FACTOR).roundToInt()
                val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = h, maxHeight = h))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place((constraints.maxWidth - w) / 2, (constraints.maxHeight - h) / 2)
                }
            }
        } else {
            Modifier.fillMaxSize()
        }
        ContentFrame(
            player = player,
            modifier = frameModifier,
            surfaceType = surfaceType,
            contentScale = scale,
            keepContentOnReset = false,
            shutter = { Box(Modifier.fillMaxSize().background(Color.Black)) },
        )
    }
}

/** Keeps the display awake while a stream is starting or playing; released when paused, failed or idle. */
@Composable
fun KeepScreenOnWhilePlaying(state: PlaybackState) {
    val active = when (state) {
        is PlaybackState.Playing -> !state.isPaused
        is PlaybackState.Connecting, is PlaybackState.Buffering -> true
        is PlaybackState.Failed, PlaybackState.Idle -> false
    }
    val view = LocalView.current
    DisposableEffect(view, active) {
        view.keepScreenOn = active
        onDispose { view.keepScreenOn = false }
    }
}

/**
 * Stops the stream when the activity is no longer visible (Home pressed, TV standby, picture-in-picture closed)
 * and resumes the same channel when it becomes visible again. Picture-in-picture keeps playing because the
 * activity is only paused, not stopped, while in PiP.
 */
@Composable
fun WatchLifecycleEffect(vm: WatchViewModel) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.onBackground() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.onForeground() }
}
