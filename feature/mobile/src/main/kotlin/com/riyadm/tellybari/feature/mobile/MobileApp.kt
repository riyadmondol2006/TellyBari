package com.riyadm.tellybari.feature.mobile

import android.util.Rational
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.core.ui.guide.GuideEvent
import com.riyadm.tellybari.core.ui.guideViewModel
import com.riyadm.tellybari.core.ui.player.KeepScreenOnWhilePlaying
import com.riyadm.tellybari.core.ui.player.WatchLifecycleEffect
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.settingsViewModel
import com.riyadm.tellybari.core.ui.text.filterLabel
import com.riyadm.tellybari.core.ui.watch.StartDestination
import com.riyadm.tellybari.core.ui.watch.StartupState
import com.riyadm.tellybari.core.ui.watch.WatchEvent
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.core.ui.watchViewModel
import com.riyadm.tellybari.feature.mobile.app.MiniPlayerBar
import com.riyadm.tellybari.feature.mobile.app.miniBarHeightDp
import com.riyadm.tellybari.feature.mobile.app.MobileAppState
import com.riyadm.tellybari.feature.mobile.app.MobileBottomBar
import com.riyadm.tellybari.feature.mobile.app.MobileNav
import com.riyadm.tellybari.feature.mobile.app.MobileRail
import com.riyadm.tellybari.feature.mobile.app.MoreRoute
import com.riyadm.tellybari.feature.mobile.app.OrientationLock
import com.riyadm.tellybari.feature.mobile.app.QuickSheet
import com.riyadm.tellybari.feature.mobile.app.StartupScreen
import com.riyadm.tellybari.feature.mobile.app.navLabelLineHeightDp
import com.riyadm.tellybari.feature.mobile.app.navLabelLines
import com.riyadm.tellybari.feature.mobile.app.navRailWidthDp
import com.riyadm.tellybari.feature.mobile.app.rememberMobileAppState
import com.riyadm.tellybari.feature.mobile.channels.ChannelActionsSheet
import com.riyadm.tellybari.feature.mobile.channels.ChannelsScreen
import com.riyadm.tellybari.feature.mobile.channels.LocalFailedChannelId
import com.riyadm.tellybari.feature.mobile.common.ConfirmDialog
import com.riyadm.tellybari.feature.mobile.common.LocalImmersive
import com.riyadm.tellybari.feature.mobile.common.PinDialog
import com.riyadm.tellybari.feature.mobile.common.latinString
import com.riyadm.tellybari.feature.mobile.common.place
import com.riyadm.tellybari.feature.mobile.favorites.FavoritesScreen
import com.riyadm.tellybari.feature.mobile.guide.GuideScreen
import com.riyadm.tellybari.feature.mobile.layout.EdgesDp
import com.riyadm.tellybari.feature.mobile.layout.GeometryInput
import com.riyadm.tellybari.feature.mobile.layout.MobileGeometry
import com.riyadm.tellybari.feature.mobile.layout.MobileTab
import com.riyadm.tellybari.feature.mobile.layout.NavStyle
import com.riyadm.tellybari.feature.mobile.live.LiveTvScreen
import com.riyadm.tellybari.feature.mobile.live.QuickSheetHost
import com.riyadm.tellybari.feature.mobile.more.MoreScreen
import com.riyadm.tellybari.feature.mobile.more.rememberBackupController
import com.riyadm.tellybari.feature.mobile.player.LightSystemBarIcons
import com.riyadm.tellybari.feature.mobile.player.OrientationLockEffect
import com.riyadm.tellybari.feature.mobile.player.PictureInPictureEffect
import com.riyadm.tellybari.feature.mobile.player.PlayerActions
import com.riyadm.tellybari.feature.mobile.player.PlayerHost
import com.riyadm.tellybari.feature.mobile.player.SystemBarsEffect
import com.riyadm.tellybari.feature.mobile.player.buildPipParams
import com.riyadm.tellybari.feature.mobile.player.enterPip
import com.riyadm.tellybari.feature.mobile.player.isPictureInPictureSupported
import com.riyadm.tellybari.feature.mobile.player.pipAspect
import com.riyadm.tellybari.feature.mobile.player.rememberIsInPictureInPicture
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Entry point of the phone/tablet interface (called by MainActivity inside TellyBariTheme(isTv = false)).
 *
 * Layout: one pure [MobileGeometry] decides where the navigation (bottom bar / rail), the tab content, the mini
 * player bar and the one video surface go. The [PlayerHost] is composed unconditionally in a fixed slot, so tab
 * switches, rotation, fullscreen and picture-in-picture only move/resize it — playback is never interrupted.
 */
@Composable
fun MobileApp() {
    val vm = watchViewModel()
    val settingsVm = settingsViewModel()
    val guideVm = guideViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val playback by vm.playbackState.collectAsStateWithLifecycle()
    val nowNext by vm.nowNext.collectAsStateWithLifecycle()
    val app = rememberMobileAppState()
    val activity = LocalActivity.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val density = LocalDensity.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val inPip = rememberIsInPictureInPicture()
    val pipSupported = remember(context) { isPictureInPictureSupported(context) }
    val holder = rememberSaveableStateHolder()
    var immersive by remember { mutableStateOf(false) }
    // The Live TV channel information was scrolled out of view (stacked card): the banner on the video is shown again.
    var channelInfoHidden by remember { mutableStateOf(false) }

    KeepScreenOnWhilePlaying(playback)
    WatchLifecycleEffect(vm)
    LightSystemBarIcons()

    val showMessage: (String) -> Unit = { text ->
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(text)
        }
    }
    val backup = rememberBackupController(settingsVm, showMessage)

    // Start destination from settings, applied once.
    LaunchedEffect(state.startDestination) {
        val d = state.startDestination ?: return@LaunchedEffect
        if (!app.startApplied) {
            app.tab = when (d) {
                StartDestination.PLAYER, StartDestination.HOME -> MobileTab.LIVE
                StartDestination.CHANNEL_LIST -> MobileTab.CHANNELS
                StartDestination.FAVORITES -> MobileTab.FAVORITES
            }
            app.startApplied = true
        }
    }

    // Simple Mode automatic skip of a failed channel: any touch anywhere in the app means "stay".
    val autoSkipPending by rememberUpdatedState(state.autoSkipAt != null)
    val failedChannelId = (playback as? PlaybackState.Failed)?.channel?.id
    CompositionLocalProvider(LocalFailedChannelId provides failedChannelId) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Telly.colors.background)
                .pointerInput(vm) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Press && autoSkipPending) vm.cancelAutoSkip()
                        }
                    }
                },
        ) {
            val w = maxWidth.value
            val h = maxHeight.value
            val landscape = w > h
            val tablet = MobileGeometry.isTablet(w, h)
            val multiWindow = activity?.isInMultiWindowMode == true
            val hasChannel = state.channel != null
            val startupBlocking = state.startup !is StartupState.Ready &&
                !(app.browseOverride && state.startup == StartupState.NoWorkingChannel)
            val autoFullscreen = !tablet && MobileGeometry.isPhoneLandscape(w, h) && app.tab == MobileTab.LIVE &&
                !app.suppressAutoFullscreen
            val fullscreen = hasChannel && (inPip || app.userFullscreen || autoFullscreen)

            val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
            val insets = EdgesDp(
                left = bars.getLeft(density, LayoutDirection.Ltr) / density.density,
                top = bars.getTop(density) / density.density,
                right = bars.getRight(density, LayoutDirection.Ltr) / density.density,
                bottom = bars.getBottom(density) / density.density,
            )
            val type = Telly.type
            // Room for the navigation labels: one line, two when a two-word label wraps in its item.
            val navLabelLines = navLabelLines(((w - insets.left - insets.right) / MobileTab.entries.size).dp)
            val bottomBarHeight = max(80f, 60f + navLabelLines * navLabelLineHeightDp(density, type.label))
            // Two lines as they are drawn (Android 14+ scales large text non-linearly, so not lineHeight × fontScale);
            // a channel name may take both.
            val miniBarHeight = with(density) {
                miniBarHeightDp(rowTitleLine = type.rowTitle.lineHeight.toDp().value, captionLine = type.caption.lineHeight.toDp().value)
            }
            // Tablets get larger rail labels; the rail is as wide as its longest label word.
            val railWidth = navRailWidthDp(largeLabels = tablet)
            val g = remember(w, h, insets, app.tab, fullscreen, hasChannel, bottomBarHeight, railWidth, miniBarHeight) {
                MobileGeometry.compute(
                    GeometryInput(
                        width = w,
                        height = h,
                        insets = insets,
                        tab = app.tab,
                        fullscreen = fullscreen,
                        hasChannel = hasChannel,
                        bottomBarHeight = bottomBarHeight,
                        railWidth = railWidth,
                        miniBarHeight = miniBarHeight,
                    ),
                )
            }

            // --- orientation, immersive mode, picture-in-picture ---------------------------------------------------
            val exitFullscreen: () -> Unit = {
                app.userFullscreen = false
                app.panelOpen = false
                if (!tablet) {
                    if (landscape) {
                        app.suppressAutoFullscreen = true
                        app.orientationLock = if (multiWindow) OrientationLock.NONE else OrientationLock.PORTRAIT_UNTIL_UPRIGHT
                    } else {
                        app.orientationLock = OrientationLock.NONE
                    }
                }
            }
            val enterFullscreen: () -> Unit = {
                app.userFullscreen = true
                app.suppressAutoFullscreen = false
                if (!tablet && !multiWindow && !landscape) app.orientationLock = OrientationLock.LANDSCAPE
            }
            // The portrait hold after leaving fullscreen only matters on Live TV (where sideways means fullscreen).
            LaunchedEffect(app.tab) {
                if (app.tab != MobileTab.LIVE && app.orientationLock == OrientationLock.PORTRAIT_UNTIL_UPRIGHT) {
                    app.orientationLock = OrientationLock.NONE
                }
            }
            LaunchedEffect(landscape) {
                app.suppressAutoFullscreen = false
                if (!landscape && !tablet && app.orientationLock != OrientationLock.LANDSCAPE) app.userFullscreen = false
            }
            OrientationLockEffect(
                lock = if (tablet) OrientationLock.NONE else app.orientationLock,
                onUprightReleased = { app.orientationLock = OrientationLock.NONE },
                onTurnedUpright = {
                    app.userFullscreen = false
                    app.panelOpen = false
                    app.orientationLock = OrientationLock.NONE
                },
            )
            SystemBarsEffect(hidden = fullscreen)
            SideEffect { immersive = fullscreen }

            val playingNow = when (val p = playback) {
                is PlaybackState.Playing -> !p.isPaused
                is PlaybackState.Connecting, is PlaybackState.Buffering -> true
                else -> false
            }
            val aspect = (playback as? PlaybackState.Playing)?.video?.let { pipAspect(it.width, it.height) } ?: Rational(16, 9)
            val sourceRect = remember(g.playerRect, density) {
                val r = g.playerRect
                if (r.width <= 0f || r.height <= 0f) {
                    null
                } else {
                    android.graphics.Rect(
                        (r.x * density.density).roundToInt(),
                        (r.y * density.density).roundToInt(),
                        (r.right * density.density).roundToInt(),
                        (r.bottom * density.density).roundToInt(),
                    )
                }
            }
            val autoPip = pipSupported && settings.autoPictureInPicture && hasChannel && playingNow && !startupBlocking
            PictureInPictureEffect(autoEnter = autoPip, aspect = aspect, sourceRect = sourceRect)
            val pipFailed = stringResource(R.string.mobile_pip_unavailable)
            val enterPipNow: (() -> Unit)? = if (pipSupported && activity != null) {
                {
                    app.panelOpen = false
                    if (!activity.enterPip(buildPipParams(aspect, sourceRect, autoPip))) showMessage(pipFailed)
                }
            } else {
                null
            }

            // --- navigation actions ---------------------------------------------------------------------------------
            val nav = remember(app, vm) {
                MobileNav(
                    app = app,
                    watch = { channel: Channel, filter: ChannelFilter? ->
                        vm.tune(channel, filter)
                        app.tab = MobileTab.LIVE
                    },
                    watchFromGuide = { channel: Channel, guideList: ChannelFilter ->
                        val switchedTo = vm.tuneFromList(channel, pickedFrom = guideList)
                        app.tab = MobileTab.LIVE
                        if (switchedTo != null) {
                            showMessage(resources.getString(R.string.mobile_zap_list_now, filterLabel(resources, switchedTo)))
                        }
                    },
                )
            }
            val playerActions = PlayerActions(
                enterFullscreen = enterFullscreen,
                exitFullscreen = exitFullscreen,
                enterPip = enterPipNow,
                openSheet = { app.sheet = it },
                openLive = { app.tab = MobileTab.LIVE },
                setPanelOpen = { app.panelOpen = it },
                openChannelActions = { app.channelActions = it },
                openChannelList = {
                    if (fullscreen) exitFullscreen()
                    app.tab = MobileTab.CHANNELS
                },
                openGuide = { if (fullscreen) app.sheet = QuickSheet.GUIDE else app.tab = MobileTab.GUIDE },
            )

            // --- one-shot events -----------------------------------------------------------------------------------
            val goodnight = stringResource(UiR.string.sleep_ended)
            val currentFullscreen by rememberUpdatedState(fullscreen)
            val currentExitFullscreen by rememberUpdatedState(exitFullscreen)
            LaunchedEffect(vm) {
                vm.events.collect { e ->
                    when (e) {
                        is WatchEvent.Message -> showMessage(resources.latinString(e.text, *e.args.toTypedArray()))
                        WatchEvent.SleepTimerEnded -> {
                            showMessage(goodnight)
                            delay(3_000)
                            activity?.finish()
                        }
                        WatchEvent.OpenChannelList -> {
                            if (currentFullscreen) currentExitFullscreen()
                            app.tab = MobileTab.CHANNELS
                        }
                    }
                }
            }
            LaunchedEffect(guideVm) {
                guideVm.events.collect { e ->
                    // Reminder set / cancelled is confirmed inside the program sheet (a snackbar would sit under its scrim).
                    if (e is GuideEvent.Message && e.text != UiR.string.reminder_set && e.text != UiR.string.reminder_cancelled) {
                        showMessage(resources.getString(e.text))
                    }
                }
            }

            // --- Back ------------------------------------------------------------------------------------------------
            BackHandler(
                enabled = !startupBlocking &&
                    (app.panelOpen || fullscreen || app.moreStack.isNotEmpty() || app.tab != MobileTab.LIVE || settings.confirmExit),
            ) {
                when {
                    app.panelOpen -> app.panelOpen = false
                    fullscreen && !inPip -> exitFullscreen()
                    app.pop() -> Unit
                    app.tab != MobileTab.LIVE -> app.tab = MobileTab.LIVE
                    settings.confirmExit -> app.exitDialog = true
                }
            }

            // --- chrome and content ----------------------------------------------------------------------------------
            g.railRect?.let { rect ->
                MobileRail(app.tab, app::selectTab, g.chromePadding, Modifier.place(rect), largeLabels = tablet)
            }
            Box(Modifier.place(g.contentRect)) {
                if (!fullscreen) {
                    holder.SaveableStateProvider(app.tab) {
                        when (app.tab) {
                            MobileTab.LIVE -> LiveTvScreen(
                                vm = vm,
                                settingsVm = settingsVm,
                                geometry = g,
                                nav = nav,
                                onChannelInfoHidden = { channelInfoHidden = it },
                            )
                            MobileTab.CHANNELS -> ChannelsScreen(
                                vm = vm,
                                padding = g.contentPadding,
                                nav = nav,
                                belowContent = (h - g.contentRect.bottom).dp,
                            )
                            MobileTab.FAVORITES -> FavoritesScreen(
                                vm = vm,
                                padding = g.contentPadding,
                                nav = nav,
                                showMessage = showMessage,
                            )
                            MobileTab.GUIDE -> GuideScreen(
                                vm = vm,
                                guideVm = guideVm,
                                settingsVm = settingsVm,
                                padding = g.contentPadding,
                                nav = nav,
                            )
                            MobileTab.MORE -> MoreScreen(
                                vm = vm,
                                settingsVm = settingsVm,
                                padding = g.contentPadding,
                                nav = nav,
                                backup = backup,
                                showMessage = showMessage,
                                belowContent = (h - g.contentRect.bottom).dp,
                            )
                        }
                    }
                }
            }
            g.miniBarRect?.let { rect ->
                MiniPlayerBar(
                    channel = state.channel,
                    autoSkipAt = state.autoSkipAt,
                    nowTitle = nowNext.now?.title,
                    playback = playback,
                    thumbEnd = g.miniThumbEnd.dp,
                    bottomInset = if (g.nav == NavStyle.RAIL) g.chromePadding.bottom.dp else 0.dp,
                    onOpen = { app.tab = MobileTab.LIVE },
                    onTogglePause = vm::togglePause,
                    modifier = Modifier.place(rect),
                )
            }
            g.bottomBarRect?.let { rect ->
                MobileBottomBar(app.tab, app::selectTab, g.chromePadding, Modifier.place(rect))
            }

            // The one video surface. Always composed here, in this slot.
            PlayerHost(
                vm = vm,
                mode = g.player,
                inPip = inPip,
                panelOpen = app.panelOpen,
                actions = playerActions,
                modifier = Modifier.place(g.playerRect),
                // Inline and beside the lineup the Live TV card shows the channel (unless scrolled away).
                channelOnScreen = app.tab == MobileTab.LIVE && !channelInfoHidden,
                covered = startupBlocking || app.sheet != null || app.channelActions != null || app.exitDialog ||
                    state.pinRequestFor != null,
            )

            if (startupBlocking && !inPip) {
                StartupScreen(
                    startup = state.startup,
                    onRetry = vm::retryStartup,
                    onCancelSearch = vm::cancelStartupSearch,
                    onBrowse = {
                        app.browseOverride = true
                        app.tab = MobileTab.CHANNELS
                    },
                )
            }

            val snackbarBottom = when {
                fullscreen -> insets.bottom + 16f
                else -> h - (g.miniBarRect?.y ?: g.bottomBarRect?.y ?: (h - insets.bottom)) + 8f
            }
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = snackbarBottom.dp, start = 16.dp, end = 16.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(),
            ) { data ->
                Snackbar(
                    containerColor = Telly.colors.surfaceHigh,
                    contentColor = Telly.colors.textPrimary,
                ) {
                    Text(data.visuals.message, style = Telly.type.body)
                }
            }
        }
    }

    // --- sheets and dialogs (separate windows) -----------------------------------------------------------------------
    CompositionLocalProvider(LocalImmersive provides immersive) {
        Sheets(app, vm, settingsVm, showMessage)
    }
    state.pinRequestFor?.let { channel ->
        val wrong = stringResource(UiR.string.pin_wrong)
        PinDialog(
            title = stringResource(UiR.string.pin_locked_channel),
            message = channel.name,
            onSubmit = { pin -> if (vm.submitPin(pin)) null else wrong },
            onDismiss = vm::cancelPinRequest,
        )
    }
    if (app.exitDialog) {
        ConfirmDialog(
            title = stringResource(UiR.string.exit_confirm_title),
            message = null,
            confirmLabel = stringResource(UiR.string.action_exit),
            dismissLabel = stringResource(UiR.string.action_stay),
            onConfirm = { activity?.finish() },
            onDismiss = { app.exitDialog = false },
        )
    }
}

/** Quick-action and channel-action sheets (separate windows; immersive while the player is fullscreen). */
@Composable
private fun Sheets(
    app: MobileAppState,
    vm: WatchViewModel,
    settingsVm: SettingsViewModel,
    showMessage: (String) -> Unit,
) {
    QuickSheetHost(
        sheet = app.sheet,
        vm = vm,
        onDismiss = { app.sheet = null },
        onOpen = { app.sheet = it },
        onOpenGuideTab = {
            app.sheet = null
            app.userFullscreen = false
            app.tab = MobileTab.GUIDE
        },
        onOpenDiagnosticsPage = {
            app.sheet = null
            app.openMore(MoreRoute.DIAGNOSTICS)
        },
    )
    app.channelActions?.let { channel ->
        ChannelActionsSheet(
            channel = channel,
            vm = vm,
            settingsVm = settingsVm,
            onDismiss = { app.channelActions = null },
            showMessage = showMessage,
        )
    }
}
