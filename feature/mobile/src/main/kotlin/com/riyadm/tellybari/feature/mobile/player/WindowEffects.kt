package com.riyadm.tellybari.feature.mobile.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.util.Rational
import android.view.OrientationEventListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.riyadm.tellybari.feature.mobile.app.OrientationLock

private const val TAG = "TellyBari/MobileWindow"

/** Hides the status and navigation bars (immersive, swipe to peek) while [hidden]. */
@Composable
fun SystemBarsEffect(hidden: Boolean) {
    val activity = LocalActivity.current
    val view = LocalView.current
    DisposableEffect(activity, view, hidden) {
        val window = activity?.window
        if (window == null) return@DisposableEffect onDispose { }
        val controller = WindowCompat.getInsetsController(window, view)
        if (hidden) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { if (hidden) controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

/** The UI is always dark: keep the status and navigation bar icons light. */
@Composable
fun LightSystemBarIcons() {
    val activity = LocalActivity.current
    val view = LocalView.current
    SideEffect {
        val window = activity?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (controller.isAppearanceLightStatusBars) controller.isAppearanceLightStatusBars = false
        if (controller.isAppearanceLightNavigationBars) controller.isAppearanceLightNavigationBars = false
    }
}

/**
 * Applies [lock] to the activity (phones only; callers pass NONE on tablets).
 *
 * - LANDSCAPE: sensor landscape. When the viewer, after holding the phone sideways, turns it upright again,
 *   [onTurnedUpright] is called so fullscreen can end naturally.
 * - PORTRAIT_UNTIL_UPRIGHT: portrait until the phone is physically upright, then [onUprightReleased] releases the
 *   request so auto-rotate works again.
 */
@Composable
fun OrientationLockEffect(lock: OrientationLock, onUprightReleased: () -> Unit, onTurnedUpright: () -> Unit) {
    val activity = LocalActivity.current ?: return
    val released by rememberUpdatedState(onUprightReleased)
    val turnedUpright by rememberUpdatedState(onTurnedUpright)
    DisposableEffect(activity, lock) {
        val requested = when (lock) {
            OrientationLock.NONE -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            OrientationLock.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationLock.PORTRAIT_UNTIL_UPRIGHT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        if (activity.requestedOrientation != requested) activity.requestedOrientation = requested
        var listener: OrientationEventListener? = null
        if (lock != OrientationLock.NONE) {
            var seenSideways = false
            val l = object : OrientationEventListener(activity) {
                override fun onOrientationChanged(orientation: Int) {
                    if (orientation == ORIENTATION_UNKNOWN) return
                    val upright = orientation <= 25 || orientation >= 335
                    val sideways = orientation in 65..115 || orientation in 245..295
                    if (sideways) seenSideways = true
                    when (lock) {
                        OrientationLock.PORTRAIT_UNTIL_UPRIGHT -> if (upright) released()
                        OrientationLock.LANDSCAPE -> if (upright && seenSideways) turnedUpright()
                        OrientationLock.NONE -> Unit
                    }
                }
            }
            if (l.canDetectOrientation()) {
                l.enable()
                listener = l
            } else if (lock == OrientationLock.PORTRAIT_UNTIL_UPRIGHT) {
                released()
            }
        }
        onDispose { listener?.disable() }
    }
}

fun isPictureInPictureSupported(context: Context): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

/** True while the activity is shown in picture-in-picture. */
@Composable
fun rememberIsInPictureInPicture(): Boolean {
    val activity = LocalActivity.current as? ComponentActivity
    var inPip by remember(activity) { mutableStateOf(activity?.isInPictureInPictureMode == true) }
    DisposableEffect(activity) {
        if (activity == null) return@DisposableEffect onDispose { }
        val listener = Consumer<PictureInPictureModeChangedInfo> { info -> inPip = info.isInPictureInPictureMode }
        activity.addOnPictureInPictureModeChangedListener(listener)
        onDispose { activity.removeOnPictureInPictureModeChangedListener(listener) }
    }
    return inPip
}

/** PiP aspect ratios must lie between 1:2.39 and 2.39:1. */
fun pipAspect(width: Int, height: Int): Rational {
    if (width <= 0 || height <= 0) return Rational(16, 9)
    val ratio = width.toFloat() / height
    return when {
        ratio > 2.39f -> Rational(239, 100)
        ratio < 1f / 2.39f -> Rational(100, 239)
        else -> Rational(width, height)
    }
}

fun buildPipParams(aspect: Rational, sourceRect: Rect?, autoEnter: Boolean): PictureInPictureParams {
    val builder = PictureInPictureParams.Builder().setAspectRatio(aspect)
    if (sourceRect != null && !sourceRect.isEmpty) builder.setSourceRectHint(sourceRect)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        builder.setAutoEnterEnabled(autoEnter)
        builder.setSeamlessResizeEnabled(true)
    }
    return builder.build()
}

/** Enters picture-in-picture now. Returns false when the system refused (e.g. PiP turned off for the app). */
fun Activity.enterPip(params: PictureInPictureParams): Boolean = try {
    enterPictureInPictureMode(params)
} catch (e: IllegalStateException) {
    Log.w(TAG, "enterPictureInPictureMode refused: ${e.javaClass.simpleName}")
    false
}

/**
 * Keeps the activity's PiP parameters current and enters PiP automatically when the viewer leaves the app while
 * [autoEnter] is true: API 31+ through `setAutoEnterEnabled`, API 26-30 from `onUserLeaveHint`.
 */
@Composable
fun PictureInPictureEffect(autoEnter: Boolean, aspect: Rational, sourceRect: Rect?) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    val supported = remember(activity) { isPictureInPictureSupported(activity) }
    if (!supported) return
    LaunchedEffect(activity, autoEnter, aspect, sourceRect) {
        runCatching { activity.setPictureInPictureParams(buildPipParams(aspect, sourceRect, autoEnter)) }
            .onFailure { Log.w(TAG, "setPictureInPictureParams failed: ${it.javaClass.simpleName}") }
    }
    val params by rememberUpdatedState(buildPipParams(aspect, sourceRect, autoEnter))
    DisposableEffect(activity, autoEnter) {
        if (!autoEnter || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return@DisposableEffect onDispose { }
        val listener = Runnable { activity.enterPip(params) }
        activity.addOnUserLeaveHintListener(listener)
        onDispose { activity.removeOnUserLeaveHintListener(listener) }
    }
}

/**
 * Window brightness and media volume for the video gestures. No permissions: brightness is a window attribute
 * (reset when leaving fullscreen) and the music stream volume is app-adjustable.
 */
class BrightnessVolume(private val activity: Activity) {
    private val audio = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager?

    fun brightness(): Float {
        val current = activity.window?.attributes?.screenBrightness ?: -1f
        if (current >= 0f) return current
        val system = runCatching { Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS) }.getOrNull()
        return ((system ?: 128) / 255f).coerceIn(0f, 1f)
    }

    fun setBrightness(level: Float) {
        val window = activity.window ?: return
        val attrs = window.attributes
        // Never fully black: 1 % keeps the picture visible.
        attrs.screenBrightness = level.coerceIn(0.01f, 1f)
        window.attributes = attrs
    }

    fun resetBrightness() {
        val window = activity.window ?: return
        val attrs = window.attributes
        if (attrs.screenBrightness == -1f) return
        attrs.screenBrightness = -1f
        window.attributes = attrs
    }

    fun volume(): Float {
        val a = audio ?: return 0f
        val max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return a.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    /** Returns the level actually set (volume has discrete steps). */
    fun setVolume(level: Float): Float {
        val a = audio ?: return level
        val max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val index = GestureMath.volumeIndex(level, max)
        runCatching { a.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0) }
        return index.toFloat() / max
    }
}
