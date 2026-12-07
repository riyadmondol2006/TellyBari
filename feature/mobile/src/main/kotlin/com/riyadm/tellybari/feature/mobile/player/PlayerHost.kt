package com.riyadm.tellybari.feature.mobile.player

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.player.VideoSurface
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.app.QuickSheet
import com.riyadm.tellybari.feature.mobile.layout.PlayerMode
import kotlinx.coroutines.delay

/** False in screenshot tests (no real Media3 player); the video area is then drawn black. */
val LocalVideoEnabled = staticCompositionLocalOf { true }

/** Actions the player overlays need from the app shell. */
class PlayerActions(
    val enterFullscreen: () -> Unit,
    val exitFullscreen: () -> Unit,
    /** Null when the device has no picture-in-picture. */
    val enterPip: (() -> Unit)?,
    val openSheet: (QuickSheet) -> Unit,
    val openLive: () -> Unit,
    val setPanelOpen: (Boolean) -> Unit,
    val openChannelActions: (Channel) -> Unit,
    /** Leave the player for the full channel list (Channels tab). */
    val openChannelList: () -> Unit = {},
)

/**
 * The single video surface of the mobile UI plus its overlays. It is composed once, unconditionally, by
 * MobileApp; only its size/position ([mode]) changes, so switching tabs, rotating or entering picture-in-picture
 * never recreates the surface or interrupts playback.
 *
 * [channelOnScreen]: the Live TV channel card next to the video shows the tuned channel, so the channel banner on
 * the video (the same number, name and programme) is left out; only its first-run hint is still shown.
 */
@Composable
fun PlayerHost(
    vm: WatchViewModel,
    mode: PlayerMode,
    inPip: Boolean,
    panelOpen: Boolean,
    actions: PlayerActions,
    modifier: Modifier = Modifier,
    channelOnScreen: Boolean = false,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val playback by vm.playbackState.collectAsStateWithLifecycle()
    Box(modifier.background(Color.Black).clipToBounds()) {
        if (LocalVideoEnabled.current) {
            VideoSurface(player = vm.player, aspectMode = settings.aspectMode, modifier = Modifier.fillMaxSize())
        }
        if (!inPip) {
            when (mode) {
                PlayerMode.HIDDEN -> Unit
                PlayerMode.MINI -> {
                    if (playback is PlaybackState.Connecting || playback is PlaybackState.Buffering) {
                        TellyLoadingIndicator(size = 24.dp, modifier = Modifier.align(Alignment.Center))
                    }
                }
                PlayerMode.INLINE, PlayerMode.SIDE, PlayerMode.FULLSCREEN -> PlayerOverlay(
                    vm = vm,
                    fullscreen = mode == PlayerMode.FULLSCREEN,
                    panelOpen = panelOpen,
                    actions = actions,
                    bannerHintOnly = mode != PlayerMode.FULLSCREEN && channelOnScreen,
                )
            }
        }
    }
}

@Composable
private fun PlayerOverlay(
    vm: WatchViewModel,
    fullscreen: Boolean,
    panelOpen: Boolean,
    actions: PlayerActions,
    bannerHintOnly: Boolean,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val playback by vm.playbackState.collectAsStateWithLifecycle()
    val nowNext by vm.nowNext.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val bv = remember(activity) { activity?.let { BrightnessVolume(it) } }
    val motion = Telly.motion
    val simple = Telly.simpleMode

    var controlsVisible by remember { mutableStateOf(false) }
    var interactions by remember { mutableIntStateOf(0) }
    var adjust by remember { mutableStateOf<Pair<GestureZone, Float>?>(null) }

    val channel = state.channel
    val failed = (playback as? PlaybackState.Failed)?.takeIf { it.channel.id == channel?.id }
    val paused = (playback as? PlaybackState.Playing)?.isPaused == true
    val touch: () -> Unit = { interactions++ }

    LaunchedEffect(controlsVisible, interactions, paused, failed) {
        if (controlsVisible && !paused && failed == null) {
            delay(if (simple) 8_000L else 4_000L)
            controlsVisible = false
        }
    }
    LaunchedEffect(panelOpen) { if (panelOpen) controlsVisible = false }
    // Brightness set by the gesture belongs to fullscreen viewing only.
    DisposableEffect(fullscreen) { onDispose { if (fullscreen) bv?.resetBrightness() } }

    val gestureConfig = GestureConfig(
        enabled = settings.gesturesEnabled && channel != null && !panelOpen,
        swipeToZap = settings.swipeToZap,
        brightnessVolume = settings.brightnessVolumeGestures && fullscreen && bv != null,
        doubleTapToFavorite = settings.doubleTapToFavorite,
        edgePanel = fullscreen,
    )
    val callbacks = VideoGestureCallbacks(
        onTap = {
            controlsVisible = !controlsVisible
            touch()
        },
        onDoubleTap = { vm.toggleFavorite() },
        onZap = { dir ->
            controlsVisible = false
            if (dir > 0) vm.zapNext() else vm.zapPrevious()
        },
        onAdjustStart = { zone ->
            val level = when (zone) {
                GestureZone.BRIGHTNESS -> bv?.brightness() ?: 0.5f
                GestureZone.VOLUME -> bv?.volume() ?: 0.5f
                GestureZone.ZAP -> 0f
            }
            adjust = zone to level
            level
        },
        onAdjust = { zone, level ->
            val applied = when (zone) {
                GestureZone.BRIGHTNESS -> level.also { bv?.setBrightness(it) }
                GestureZone.VOLUME -> bv?.setVolume(level) ?: level
                GestureZone.ZAP -> level
            }
            adjust = zone to applied
        },
        onAdjustEnd = { adjust = null },
        onEdgeSwipe = { actions.setPanelOpen(true) },
    )

    Box(
        Modifier
            .fillMaxSize()
            .videoGestures(gestureConfig, atWindowEdges = true, callbacks = callbacks),
    ) {
        PlaybackStatus(
            playback = playback,
            channel = channel,
            compact = !fullscreen,
            modifier = Modifier.align(Alignment.Center),
        )
        if (settings.showDiagnosticsOverlay && !controlsVisible) {
            DiagnosticsOverlay(vm, Modifier.align(Alignment.TopStart))
        }
        AnimatedVisibility(
            visible = state.banner.let { it != null && (!bannerHintOnly || it.showHint) } &&
                !controlsVisible && failed == null && !panelOpen,
            enter = fadeIn(tween(motion.duration(motion.medium), easing = motion.enter)),
            exit = fadeOut(tween(motion.duration(motion.fast), easing = motion.exit)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val banner = state.banner
            if (banner != null) ChannelBannerOverlay(banner, nowNext, playback, settings, fullscreen, hintOnly = bannerHintOnly)
        }
        if (failed != null) {
            PlaybackErrorOverlay(
                kind = failed.kind,
                fullscreen = fullscreen,
                autoSkipAt = state.autoSkipAt,
                onRetry = { vm.retry() },
                onNext = { vm.zapNext() },
                onChannelList = { if (fullscreen) actions.setPanelOpen(true) else actions.openChannelList() },
            )
        }
        AnimatedVisibility(
            visible = controlsVisible && channel != null,
            enter = fadeIn(tween(motion.duration(motion.fast))),
            exit = fadeOut(tween(motion.duration(motion.fast))),
        ) {
            if (channel != null) {
                PlayerControls(
                    vm = vm,
                    channel = channel,
                    playback = playback,
                    nowNext = nowNext,
                    sleepEndsAt = state.sleepTimerEndsAt,
                    fullscreen = fullscreen,
                    actions = actions,
                    onInteraction = touch,
                    onHide = { controlsVisible = false },
                    failed = failed != null,
                )
            }
        }
        adjust?.let { (zone, level) ->
            AdjustIndicator(zone, level, Modifier.align(Alignment.Center))
        }
        if (fullscreen) {
            ChannelPanel(
                vm = vm,
                open = panelOpen,
                widthFraction = settings.sidebarWidth.fraction,
                onClose = { actions.setPanelOpen(false) },
                onChannelActions = actions.openChannelActions,
            )
        }
    }
}
