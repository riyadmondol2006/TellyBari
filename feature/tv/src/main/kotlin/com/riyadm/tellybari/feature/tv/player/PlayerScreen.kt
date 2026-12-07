package com.riyadm.tellybari.feature.tv.player

import android.view.KeyEvent as AndroidKeyEvent
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.RemoteAction
import com.riyadm.tellybari.core.model.UiDensity
import com.riyadm.tellybari.core.playback.PlaybackState
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.player.KeepScreenOnWhilePlaying
import com.riyadm.tellybari.core.ui.player.VideoSurface
import com.riyadm.tellybari.core.ui.player.WatchLifecycleEffect
import com.riyadm.tellybari.core.ui.browse.CategoryLists
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.ui.text.filterLabel
import com.riyadm.tellybari.core.ui.watch.StartupState
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.tv.TvBrowseViewModel
import com.riyadm.tellybari.feature.tv.components.KEY_OK
import com.riyadm.tellybari.feature.tv.components.KeyHint
import com.riyadm.tellybari.feature.tv.components.TvToastState
import com.riyadm.tellybari.feature.tv.components.backCloseHint
import com.riyadm.tellybari.feature.tv.components.displayZone
import com.riyadm.tellybari.feature.tv.components.leftKeyHint
import com.riyadm.tellybari.feature.tv.components.optionsKey
import com.riyadm.tellybari.feature.tv.components.rememberNowMillis
import com.riyadm.tellybari.feature.tv.components.rememberTimeFormat
import com.riyadm.tellybari.feature.tv.components.retryHint
import com.riyadm.tellybari.feature.tv.components.rightKeyHint
import com.riyadm.tellybari.feature.tv.components.tryRequestFocus
import com.riyadm.tellybari.feature.tv.components.zapHint
import com.riyadm.tellybari.feature.tv.input.BackDecision
import com.riyadm.tellybari.feature.tv.input.KeyGate
import com.riyadm.tellybari.feature.tv.input.KeyPhase
import com.riyadm.tellybari.feature.tv.input.PlayerLayer
import com.riyadm.tellybari.feature.tv.input.RemoteKey
import com.riyadm.tellybari.feature.tv.input.TvBackPolicy
import com.riyadm.tellybari.feature.tv.input.TvKeyAction
import com.riyadm.tellybari.feature.tv.input.TvKeyMapper
import com.riyadm.tellybari.feature.tv.input.TvKeys
import com.riyadm.tellybari.feature.tv.nav.TvNavigator
import com.riyadm.tellybari.feature.tv.nav.TvRoute
import com.riyadm.tellybari.feature.tv.sidebar.ChannelSidebar
import com.riyadm.tellybari.feature.tv.sidebar.SidebarData
import com.riyadm.tellybari.feature.tv.sidebar.sidebarWidthFraction
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import com.riyadm.tellybari.feature.tv.R as TvR

/** Converts a Compose key event into the mapper's input; null for anything that is not a down/up. */
fun KeyEvent.toRemoteKey(): RemoteKey? = when (type) {
    KeyEventType.KeyDown -> RemoteKey(key.nativeKeyCode, KeyPhase.DOWN, nativeKeyEvent.repeatCount)
    KeyEventType.KeyUp -> RemoteKey(key.nativeKeyCode, KeyPhase.UP, 0)
    else -> null
}

/**
 * The root of the TV app: live video full screen with everything else drawn on top. The video surface is created
 * once and never recreated while overlays or other screens open. In fullscreen this composable owns the remote
 * (via [TvKeyMapper]); while an overlay is open the overlay owns the D-pad and nothing zaps.
 */
@Composable
fun PlayerScreen(
    vm: WatchViewModel,
    settingsVm: SettingsViewModel,
    browseVm: TvBrowseViewModel,
    player: TvPlayerState,
    nav: TvNavigator,
    toast: TvToastState,
    gate: KeyGate,
    active: Boolean,
    onExit: () -> Unit,
) {
    val resources = LocalResources.current
    val density = LocalDensity.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val playback by vm.playbackState.collectAsStateWithLifecycle()
    val nowNext by vm.nowNext.collectAsStateWithLifecycle()
    val nowMillis by rememberNowMillis()
    val times = rememberTimeFormat(settings.displayZone())
    val favoriteGroups by vm.favoriteGroups.collectAsStateWithLifecycle()
    // While Up/Down go through all channels (the list has too few channels or none that works) no list is named.
    val lineupChip = state.lineupFilter.takeIf { it != ChannelFilter.All && !state.zapsThroughAllChannels }?.let { f ->
        val groupName = (f as? ChannelFilter.Favorites)?.let { g ->
            favoriteGroups.firstOrNull { it.id == g.groupId && it.id != FavoriteGroup.DEFAULT_ID }?.name
        }
        val label = filterLabel(f, groupName)
        stringResource(R.string.lineup_chip_label, if (f is ChannelFilter.Favorites) "★ $label" else label)
    }
    // Never offer Up/Down when there is no other channel to go to.
    val zapHintOrNull = zapHint().takeIf { state.canChangeChannel }
    val autoSkipSeconds = rememberAutoSkipSeconds(state.autoSkipAt)
    val mapper = remember { TvKeyMapper() }
    val rootFocus = remember { FocusRequester() }
    val overlayGroup = remember { FocusRequester() }

    KeepScreenOnWhilePlaying(playback)
    WatchLifecycleEffect(vm)

    val channel: Channel? = state.channel
    val failedNow = (playback as? PlaybackState.Failed)?.takeIf { it.channel.id == channel?.id }
    val failed = failedNow?.takeIf { it !== player.dismissedFailure }
    // Back on the error panel leaves a small strip instead of a blank black screen.
    val failureDismissed = failedNow != null && failed == null
    val ready = state.startup is StartupState.Ready
    val startupVisible = !ready && !player.browsingFromStartup
    val nothingPlaying = ready && channel == null
    val layer = when {
        startupVisible -> PlayerLayer.STARTUP
        player.dialog != null || state.pinRequestFor != null -> PlayerLayer.DIALOG
        player.overlay == PlayerOverlay.SIDEBAR -> PlayerLayer.SIDEBAR
        player.overlay == PlayerOverlay.QUICK_ACTIONS -> PlayerLayer.QUICK_ACTIONS
        player.overlay == PlayerOverlay.CONTROLS -> PlayerLayer.CONTROLS
        // Typed digits own OK (commit) and Back (cancel), also on top of the error panel.
        state.numberEntry != null -> PlayerLayer.NUMBER_ENTRY
        failed != null -> PlayerLayer.ERROR
        // Back put the error panel away: the strip's keys work like the panel's (OK = Try again).
        failureDismissed -> PlayerLayer.ERROR_STRIP
        nothingPlaying -> PlayerLayer.PANEL
        else -> PlayerLayer.FULLSCREEN
    }
    val currentLayer by rememberUpdatedState(layer)
    val currentSettings by rememberUpdatedState(settings)
    val timeouts = Telly.timeouts
    val currentTimeouts by rememberUpdatedState(timeouts)

    // Once start-up is over, "Browse channels" from a start-up screen is no longer special.
    LaunchedEffect(ready) { if (ready) player.browsingFromStartup = false }
    // Controls without a channel make no sense.
    LaunchedEffect(channel == null) { if (channel == null && player.overlay == PlayerOverlay.CONTROLS) player.closeOverlays() }

    fun closeOverlays() {
        player.closeOverlays()
        if (player.browsingFromStartup && vm.state.value.startup !is StartupState.Ready) player.browsingFromStartup = false
    }

    /** Closes a dialog, first handing focus back to the overlay that opened it (so nothing is left unfocused). */
    fun dismissDialog() {
        if (player.overlay == PlayerOverlay.QUICK_ACTIONS || player.overlay == PlayerOverlay.CONTROLS) overlayGroup.tryRequestFocus()
        player.dialog = null
    }

    fun openScreen(route: TvRoute, code: Int?) {
        code?.let(gate::arm)
        nav.push(route)
    }

    fun runRemote(action: RemoteAction, code: Int?) {
        when (action) {
            RemoteAction.NONE -> Unit
            RemoteAction.OPEN_CHANNEL_LIST -> {
                code?.let(gate::arm)
                player.open(PlayerOverlay.SIDEBAR)
            }
            RemoteAction.OPEN_QUICK_ACTIONS -> {
                code?.let(gate::arm)
                player.open(PlayerOverlay.QUICK_ACTIONS)
            }
            RemoteAction.TOGGLE_CONTROLS -> if (vm.state.value.channel != null) {
                code?.let(gate::arm)
                player.controlsActivity++
                player.open(if (player.overlay == PlayerOverlay.CONTROLS) PlayerOverlay.NONE else PlayerOverlay.CONTROLS)
            }
            RemoteAction.OPEN_GUIDE -> openScreen(TvRoute.Guide, code)
            RemoteAction.OPEN_SETTINGS -> openScreen(TvRoute.Settings, code)
            RemoteAction.TOGGLE_FAVORITE -> {
                player.favoriteUndo = if (code != null && code in TvKeys.OK) FavoriteUndo.HOLD_OK else FavoriteUndo.SAME_BUTTON
                vm.toggleFavorite()
            }
            RemoteAction.PREVIOUS_CHANNEL -> vm.previousChannel()
        }
    }

    fun perform(action: TvKeyAction, code: Int): Boolean {
        when (action) {
            TvKeyAction.NotHandled -> return false
            TvKeyAction.Consumed -> Unit
            TvKeyAction.NextChannel -> vm.zapNext()
            TvKeyAction.PreviousChannel -> vm.zapPrevious()
            is TvKeyAction.Remote -> runRemote(action.action, code)
            TvKeyAction.CommitNumber -> vm.commitNumberEntry()
            TvKeyAction.Retry -> vm.retry()
            is TvKeyAction.Digit -> {
                if (player.overlay == PlayerOverlay.CONTROLS) closeOverlays()
                vm.onDigit(action.value)
            }
            TvKeyAction.TogglePause -> vm.togglePause()
            TvKeyAction.Play -> if ((vm.playbackState.value as? PlaybackState.Playing)?.isPaused == true) vm.togglePause()
            TvKeyAction.Pause -> if ((vm.playbackState.value as? PlaybackState.Playing)?.isPaused == false) vm.togglePause()
            TvKeyAction.ShowInfo -> {
                if (player.overlay == PlayerOverlay.CONTROLS) closeOverlays()
                vm.showInfo()
            }
            TvKeyAction.OpenGuide -> openScreen(TvRoute.Guide, code)
            TvKeyAction.OpenSearch -> openScreen(TvRoute.Search, code)
            TvKeyAction.LastChannel -> vm.previousChannel()
            TvKeyAction.CloseOverlay -> {
                gate.arm(code)
                closeOverlays()
            }
        }
        return true
    }

    fun onBack() {
        val s = vm.state.value
        // Back during the automatic skip's countdown is a press like any other: the viewer stays, the panel stays.
        if (s.autoSkipAt != null && currentLayer == PlayerLayer.ERROR) {
            vm.cancelAutoSkip()
            return
        }
        if (currentLayer == PlayerLayer.STARTUP && s.startup is StartupState.FindingChannel) {
            vm.cancelStartupSearch()
            return
        }
        val backLayer = if (currentLayer == PlayerLayer.PANEL) PlayerLayer.FULLSCREEN else currentLayer
        val now = System.currentTimeMillis()
        when (TvBackPolicy.decide(backLayer, currentSettings, player.lastBackAt, now)) {
            BackDecision.CloseOverlay -> when {
                player.dialog != null -> dismissDialog()
                player.overlay != PlayerOverlay.NONE -> closeOverlays()
                failed != null -> player.dismissedFailure = failed
            }
            BackDecision.CancelNumberEntry -> vm.cancelNumberEntry()
            BackDecision.ShowExitHint -> {
                player.lastBackAt = now
                toast.show(resources.getString(R.string.press_back_again_to_exit), TvBackPolicy.EXIT_WINDOW_MS)
            }
            BackDecision.ShowExitDialog -> player.dialog = PlayerDialog.ExitConfirm
            BackDecision.Exit -> onExit()
        }
    }
    BackHandler(enabled = active, onBack = ::onBack)

    // The error panel (and the strip left after Back) has no buttons: the player root keeps the remote, as in fullscreen.
    val rootCanFocus = active && (layer == PlayerLayer.FULLSCREEN || layer == PlayerLayer.NUMBER_ENTRY || layer == PlayerLayer.ERROR ||
        layer == PlayerLayer.ERROR_STRIP)
    LaunchedEffect(rootCanFocus) {
        if (!rootCanFocus) return@LaunchedEffect
        repeat(8) {
            awaitFrame()
            if (rootFocus.tryRequestFocus()) return@LaunchedEffect
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black)
            .onPreviewKeyEvent { e ->
                // The automatic skip's countdown: the first press of any button means "stay here" and does only that (the
                // rest of the press is swallowed too), so the panel stays — what "Press any button to stay" promises (TV
                // review 5 K). Android's own keys (volume, Home, power) are left alone.
                // With an overlay open the countdown is not on screen: the press cancels it and still does its job there.
                val code = e.key.nativeKeyCode
                when {
                    e.type != KeyEventType.KeyDown || vm.state.value.autoSkipAt == null || !AutoSkipKeys.stays(code) -> false
                    currentLayer == PlayerLayer.ERROR -> {
                        vm.cancelAutoSkip()
                        gate.arm(code)
                        true
                    }
                    else -> {
                        vm.cancelAutoSkip()
                        false
                    }
                }
            }
            .onKeyEvent { e ->
                val key = e.toRemoteKey() ?: return@onKeyEvent false
                // Just after the controls hid by themselves, an arrow meant for the bar must not zap or open a panel.
                val guard = SystemClock.uptimeMillis() - player.controlsAutoHiddenAt < currentTimeouts.afterAutoHideKeyGuardMs
                perform(mapper.map(key, currentLayer, currentSettings, guardDirections = guard), key.code)
            }
            .onFocusChanged {
                // Focus moved away between OK down and OK up: never let that release click something else.
                if (!it.isFocused && mapper.okPending) {
                    gate.arm(AndroidKeyEvent.KEYCODE_DPAD_CENTER)
                    mapper.reset()
                }
            }
            .focusRequester(rootFocus)
            .focusProperties { canFocus = rootCanFocus }
            .focusable(),
    ) {
        val screenWidth = maxWidth
        VideoSurface(player = vm.player, aspectMode = settings.aspectMode, modifier = Modifier.fillMaxSize())

        val fullscreenish = layer == PlayerLayer.FULLSCREEN || layer == PlayerLayer.NUMBER_ENTRY || layer == PlayerLayer.ERROR_STRIP
        val noOverlay = player.overlay == PlayerOverlay.NONE && player.dialog == null && !startupVisible

        // One plain line pointing to Simple Mode on the first channel banner of the first few launches (never a dialog).
        var tipChecked by rememberSaveable { mutableStateOf(false) }
        var tipShowing by remember { mutableStateOf(false) }
        val tipKey = optionsKey(settings)
        val bannerOnScreen = state.banner != null && fullscreenish && channel != null && active
        LaunchedEffect(bannerOnScreen) {
            if (!bannerOnScreen || tipChecked) return@LaunchedEffect
            tipChecked = true
            val s = vm.settings.value
            if (s.simpleMode || s.simpleModeTipShown >= SIMPLE_MODE_TIP_LAUNCHES || optionsKeyAvailable(s).not()) return@LaunchedEffect
            settingsVm.update { it.copy(simpleModeTipShown = it.simpleModeTipShown + 1) }
            tipShowing = true
        }
        LaunchedEffect(tipShowing) {
            if (!tipShowing) return@LaunchedEffect
            delay(timeouts.tipMs)
            tipShowing = false
        }
        // Found it: Options is open (or Simple Mode is on) — the tip has done its job.
        LaunchedEffect(player.overlay == PlayerOverlay.QUICK_ACTIONS, settings.simpleMode) {
            if (player.overlay == PlayerOverlay.QUICK_ACTIONS || settings.simpleMode) tipShowing = false
        }
        val simpleModeTip = tipKey?.takeIf { tipShowing && fullscreenish && channel != null && noOverlay && active }
        if (settings.showDiagnosticsOverlay && channel != null && active && (fullscreenish || layer == PlayerLayer.CONTROLS)) {
            DiagnosticsOverlay(vm, Modifier.align(Alignment.TopStart))
        }

        val banner = state.banner
        AnimatedVisibility(
            visible = banner != null && fullscreenish && channel != null,
            enter = fadeIn(tween(Telly.motion.duration(Telly.motion.medium))),
            exit = fadeOut(tween(Telly.motion.duration(Telly.motion.fast))),
        ) {
            val b = banner ?: return@AnimatedVisibility
            ChannelBannerView(
                channel = if (b.channel.id == channel?.id) channel else b.channel,
                nowNext = nowNext,
                playback = playback,
                showHint = b.showHint,
                nowMillis = nowMillis,
                times = times,
                lineupLabel = lineupChip,
                remoteHints = listOfNotNull(zapHintOrNull, leftKeyHint(settings), rightKeyHint(settings)),
                simpleModeTipKey = simpleModeTip,
            )
        }
        if (simpleModeTip != null && banner == null) {
            // The banner has gone; the tip stays where it was (bottom left of the safe area) until its time is up.
            Box(Modifier.fillMaxSize().padding(horizontal = Telly.spacing.tvSafeHorizontal, vertical = Telly.spacing.tvSafeVertical)) {
                SimpleModeTip(simpleModeTip, Modifier.align(Alignment.BottomStart))
            }
        }
        if (banner == null && fullscreenish && channel != null) {
            PlaybackStatusPill(
                playback,
                channel,
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(horizontal = Telly.spacing.tvSafeHorizontal, vertical = Telly.spacing.tvSafeVertical),
            )
        }
        if (failed != null && noOverlay) {
            FailedChannelPanel(
                channel = failed.channel,
                kind = failed.kind,
                hints = listOfNotNull(
                    // While digits are typed OK means "go to that number" (said next to the digits).
                    retryHint().takeIf { state.numberEntry == null },
                    zapHintOrNull,
                    leftKeyHint(settings),
                    rightKeyHint(settings),
                ),
                autoSkipSeconds = autoSkipSeconds,
            )
        } else if (failureDismissed && noOverlay && channel != null && fullscreenish) {
            FailedChannelStrip(
                channel,
                hints = listOfNotNull(retryHint().takeIf { state.numberEntry == null }, zapHintOrNull, leftKeyHint(settings)),
            )
        } else if (nothingPlaying && player.overlay == PlayerOverlay.NONE && player.dialog == null && active) {
            NothingPlayingPanel(onBrowse = { player.open(PlayerOverlay.SIDEBAR) }, onHome = { nav.push(TvRoute.Home) })
        }
        // Typed digits sit above the error panel's scrim, with "Press OK to go".
        state.numberEntry?.let { if (!startupVisible) NumberEntryView(it) }

        val motion = Telly.motion
        // Overlays are composed only while the player is the visible screen, so focus can never wander into them
        // from Settings or the Guide; their focus memory lives in TvPlayerState.
        if (active) AnimatedVisibility(
            visible = active && !startupVisible && player.overlay == PlayerOverlay.CONTROLS && channel != null,
            enter = fadeIn(tween(motion.duration(motion.medium))),
            exit = fadeOut(tween(motion.duration(motion.fast))),
        ) {
            val ch = channel ?: return@AnimatedVisibility
            PlaybackControls(
                channel = ch,
                nowNext = nowNext,
                playback = playback,
                nowMillis = nowMillis,
                times = times,
                initialButton = player.controlsInitialButton(settings.simpleMode),
                activityToken = player.controlsActivity,
                onActivity = { player.controlsActivity++ },
                onFocusedButton = { player.controlsFocusedButton = it },
                onActivatedButton = { player.controlsActivatedButton = it },
                onAutoHide = {
                    if (player.overlay == PlayerOverlay.CONTROLS && player.dialog == null) {
                        player.controlsAutoHiddenAt = SystemClock.uptimeMillis()
                        closeOverlays()
                    }
                },
                onPrevious = vm::zapPrevious,
                onPlayPause = vm::togglePause,
                onNext = vm::zapNext,
                onFavorite = {
                    player.favoriteUndo = FavoriteUndo.PRESS_OK
                    vm.toggleFavorite()
                },
                onInfo = { player.dialog = PlayerDialog.ChannelInfo(ch.id) },
                onGuide = { nav.push(TvRoute.Guide) },
                refocusToken = player.dialog == null,
                buttonsGroup = overlayGroup,
                onRetry = vm::retry,
                legend = controlsLegend(),
                canChangeChannel = state.canChangeChannel,
            )
        }

        if (active) AnimatedVisibility(
            visible = active && !startupVisible && player.overlay == PlayerOverlay.SIDEBAR,
            enter = slideInHorizontally(tween(motion.duration(motion.slow), easing = motion.enter)) { -it },
            exit = slideOutHorizontally(tween(motion.duration(motion.medium), easing = motion.exit)) { -it },
            modifier = Modifier
                .align(Alignment.CenterStart)
                // Toasts ("Removed from Favorites") go beside the list, never over its rows or footer.
                .onGloballyPositioned { toast.reservedStart = with(density) { it.boundsInRoot().right.toDp() } },
        ) {
            DisposableEffect(Unit) { onDispose { toast.reservedStart = 0.dp } }
            SidebarHost(
                vm = vm,
                player = player,
                settings = settings,
                playingFailed = failedNow != null,
                screenWidth = screenWidth,
                gate = gate,
                onTune = { picked, list ->
                    // OK on a channel of the list on screen: Up/Down follow that list from now on (said once when it changed).
                    val switchedTo = vm.tuneFromChosenList(picked, list)
                    closeOverlays()
                    switchedTo?.let { showUpDownListToast(toast, resources, it, favoriteGroups) }
                },
                onSearch = { nav.push(TvRoute.Search) },
            )
        }

        if (active) AnimatedVisibility(
            visible = active && !startupVisible && player.overlay == PlayerOverlay.QUICK_ACTIONS,
            enter = slideInHorizontally(tween(motion.duration(motion.slow), easing = motion.enter)) { it },
            exit = slideOutHorizontally(tween(motion.duration(motion.medium), easing = motion.exit)) { it },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .onGloballyPositioned { toast.reservedEnd = with(density) { (screenWidth.toPx() - it.boundsInRoot().left).toDp() } },
        ) {
            DisposableEffect(Unit) { onDispose { toast.reservedEnd = 0.dp } }
            QuickActionsHost(
                vm = vm,
                settingsVm = settingsVm,
                player = player,
                nav = nav,
                settings = settings,
                screenWidth = screenWidth,
                nowMillis = nowMillis,
                onClose = ::closeOverlays,
                group = overlayGroup,
            )
        }

        if (active) {
            when (val d = player.dialog) {
                is PlayerDialog.ChannelInfo -> ChannelInfoHost(
                    channelId = d.channelId,
                    vm = vm,
                    settingsVm = settingsVm,
                    browseVm = browseVm,
                    toast = toast,
                    player = player,
                    onDismiss = ::dismissDialog,
                )
                PlayerDialog.ExitConfirm -> ExitConfirmDialog(onExit = onExit, onStay = ::dismissDialog)
                null -> Unit
            }
        }

        if (startupVisible) {
            StartupScreen(
                startup = state.startup,
                onCancelSearch = vm::cancelStartupSearch,
                onRetry = vm::retryStartup,
                onBrowse = {
                    player.browsingFromStartup = true
                    player.open(PlayerOverlay.SIDEBAR)
                },
            )
        }
    }
}

@Composable
private fun SidebarHost(
    vm: WatchViewModel,
    player: TvPlayerState,
    settings: AppSettings,
    playingFailed: Boolean,
    screenWidth: androidx.compose.ui.unit.Dp,
    gate: KeyGate,
    /** OK on a channel of the list shown (the second argument). */
    onTune: (Channel, ChannelFilter) -> Unit,
    onSearch: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val upDownList by vm.lineup.collectAsStateWithLifecycle()
    val groups by vm.favoriteGroups.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val countries by vm.countries.collectAsStateWithLifecycle()
    val languages by vm.languages.collectAsStateWithLifecycle()
    var visibleIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    val nowPlaying by remember(visibleIds, settings.epgEnabled) { vm.nowPlaying(visibleIds) }.collectAsStateWithLifecycle(emptyMap())
    val playingId = state.channel?.id
    // Re-open on the playing channel after a channel change; otherwise restore where the viewer left off.
    val initialFocus = remember {
        val restore = player.sidebarLastChannelSeen == playingId
        player.sidebarLastChannelSeen = playingId
        if (restore) player.sidebarFocusedChannelId ?: playingId else playingId
    }
    val startInFilters = remember { player.sidebarStartInFilters.also { player.sidebarStartInFilters = false } }
    val returnFromSearch = remember { player.sidebarReturnFromSearch.also { player.sidebarReturnFromSearch = null } }
    // The list on screen (TV review 5 E): it opens on the Up/Down list; a list chosen in the Lists column is only shown —
    // Up/Down follow it once OK tunes one of its channels. Kept while Search opened from here is on top.
    var shownChoice by remember { mutableStateOf(player.sidebarBrowseFilter ?: state.lineupFilter) }
    LaunchedEffect(shownChoice) { player.sidebarBrowseFilter = shownChoice }
    val shownFilter = CategoryLists.usable(shownChoice, settings.showCategories)
    val browsed by produceState<Pair<ChannelFilter, List<Channel>>?>(null, shownFilter, state.lineupFilter) {
        if (shownFilter == state.lineupFilter) return@produceState
        vm.channelsIn(shownFilter).collect { value = shownFilter to it }
    }
    val shown = remember { ShownList() }
    val ready = when {
        shownFilter == state.lineupFilter -> upDownList
        browsed?.first == shownFilter -> browsed?.second
        else -> null
    }
    // Until a newly chosen list has arrived, the rows of the list shown before stay (as a loading state).
    val loading = ready == null && shown.filter != shownFilter
    val channels = ready ?: shown.channels
    if (ready != null) shown.set(shownFilter, ready)
    ChannelSidebar(
        data = SidebarData(
            lineup = channels,
            filter = shownFilter,
            favoriteGroups = groups,
            categories = categories,
            countries = countries,
            languages = languages,
            nowPlaying = nowPlaying,
            playingChannelId = playingId,
            playingFailed = playingFailed,
            showCategories = settings.showCategories,
            loading = loading,
        ),
        screenWidth = screenWidth,
        // Simple Mode's and Extra large's larger type need a wider list to keep names readable.
        widthFraction = sidebarWidthFraction(settings),
        compactRows = settings.density == UiDensity.COMPACT,
        initialFocusChannelId = initialFocus,
        startInFilters = startInFilters,
        onSelectFilter = { shownChoice = it },
        onTune = { onTune(it, shownFilter) },
        onToggleFavorite = { ch, held ->
            // One press, one action: the rest of the held OK (its repeats and release) must not reach the row that takes
            // this one's place when it leaves the list, nor anything else.
            if (held) gate.arm(AndroidKeyEvent.KEYCODE_DPAD_CENTER)
            // Removing inside the Favorites list takes the row away: the toast then says where to find it again.
            val leavesList = ch.isFavorite && (shownFilter as? ChannelFilter.Favorites)?.groupId == FavoriteGroup.DEFAULT_ID
            player.favoriteUndo = when {
                leavesList -> FavoriteUndo.FROM_LIST
                held -> FavoriteUndo.HOLD_OK
                else -> FavoriteUndo.PRESS_OK
            }
            vm.toggleFavorite(ch)
        },
        onSearch = { origin ->
            player.sidebarReturnFromSearch = origin
            onSearch()
        },
        onFocusedChannel = { player.sidebarFocusedChannelId = it },
        onVisibleChannelsChanged = { visibleIds = it },
        returnFromSearch = returnFromSearch,
    )
}

@Composable
private fun QuickActionsHost(
    vm: WatchViewModel,
    settingsVm: SettingsViewModel,
    player: TvPlayerState,
    nav: TvNavigator,
    settings: AppSettings,
    screenWidth: androidx.compose.ui.unit.Dp,
    nowMillis: Long,
    onClose: () -> Unit,
    group: FocusRequester,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val playback by vm.playbackState.collectAsStateWithLifecycle()
    val channel = state.channel
    QuickActionsPanel(
        data = QuickActionsData(
            channel = channel,
            tracks = tracks,
            aspect = settings.aspectMode,
            sleepEndsAt = state.sleepTimerEndsAt,
            nowMillis = nowMillis,
            simpleMode = settings.simpleMode,
            tracksKnown = (playback as? PlaybackState.Playing)?.channel?.id == channel?.id,
        ),
        screenWidth = screenWidth,
        initialItem = remember { player.quickActionsInitialRow() },
        onFocusedItem = { player.quickFocusedItem = it },
        refocusToken = player.dialog == null,
        rootGroup = group,
        callbacks = QuickActionsCallbacks(
            onFavorite = {
                player.favoriteUndo = FavoriteUndo.PRESS_OK
                vm.toggleFavorite()
            },
            onLastChannel = {
                vm.previousChannel()
                onClose()
            },
            onGuide = { nav.push(TvRoute.Guide) },
            onAudio = vm::selectAudioTrack,
            onSubtitle = vm::selectSubtitleTrack,
            onAspect = vm::setAspectMode,
            onSleep = vm::setSleepTimer,
            onInfo = { channel?.let { player.dialog = PlayerDialog.ChannelInfo(it.id) } },
            onSettings = { nav.push(TvRoute.Settings) },
            onSimpleMode = { on -> settingsVm.update { it.copy(simpleMode = on) } },
        ),
    )
}

@Composable
private fun ChannelInfoHost(
    channelId: Long,
    vm: WatchViewModel,
    settingsVm: SettingsViewModel,
    browseVm: TvBrowseViewModel,
    toast: TvToastState,
    player: TvPlayerState,
    onDismiss: () -> Unit,
) {
    val resources = LocalResources.current
    val state by vm.state.collectAsStateWithLifecycle()
    val groups by vm.favoriteGroups.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val channel = state.channel?.takeIf { it.id == channelId }
    if (channel == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    var groupsVersion by remember { mutableIntStateOf(0) }
    val memberOf by remember(channelId, groupsVersion) { browseVm.groupsOf(channelId) }.collectAsStateWithLifecycle(null)
    ChannelInfoDialog(
        channel = channel,
        favoriteGroups = groups,
        memberOf = memberOf,
        onDismiss = onDismiss,
        showCategories = settings.showCategories,
        actions = ChannelInfoActions(
            onToggleFavorite = {
                player.favoriteUndo = FavoriteUndo.PRESS_OK
                vm.toggleFavorite(channel)
            },
            onSetInGroup = { g, member -> browseVm.setInGroup(channel.id, g, member) { groupsVersion++ } },
            onSetNumber = { n, result -> settingsVm.setCustomNumber(channel.id, n, result) },
            onHide = {
                settingsVm.setHidden(channel.id, true)
                toast.show(resources.getString(com.riyadm.tellybari.feature.tv.R.string.tv_channel_hidden))
                onDismiss()
            },
            onBlock = {
                // A blocked channel must not keep playing: move on first, then block.
                vm.zapNext()
                settingsVm.setBlocked(channel.id, true)
                toast.show(resources.getString(com.riyadm.tellybari.feature.tv.R.string.tv_channel_blocked))
                onDismiss()
            },
        ),
    )
}

/** The list the channel list showed last, kept on screen while a newly chosen list is on its way. Not snapshot state. */
private class ShownList {
    var filter: ChannelFilter? = null
        private set
    var channels: List<Channel> = emptyList()
        private set

    fun set(filter: ChannelFilter, channels: List<Channel>) {
        this.filter = filter
        this.channels = channels
    }
}

/** "Up/Down now goes through: News" — after OK on a channel made another list the Up/Down list. */
internal fun showUpDownListToast(toast: TvToastState, resources: android.content.res.Resources, list: ChannelFilter, groups: List<FavoriteGroup>) {
    val groupName = (list as? ChannelFilter.Favorites)?.let { f -> groups.firstOrNull { it.id == f.groupId }?.name }
    toast.show(resources.getString(TvR.string.tv_updown_list_now, filterLabel(resources, list, groupName)), UPDOWN_LIST_TOAST_MS)
}

/** Long enough to read which list Up/Down now follow. */
internal const val UPDOWN_LIST_TOAST_MS = 5_000L

/** The controls' own keys: while the bar is open Left/Right move between its buttons, so that is what it says. */
@Composable
internal fun controlsLegend(): List<KeyHint> = listOf(
    KeyHint(listOf("◀", "▶"), stringResource(TvR.string.tv_hint_choose_button)),
    KeyHint(listOf(KEY_OK), stringResource(TvR.string.tv_hint_select)),
    backCloseHint(),
)

/** Keys that answer "Press any button to stay" during the automatic skip's countdown: all but Android's own. */
object AutoSkipKeys {
    fun stays(keyCode: Int): Boolean = keyCode !in TvKeys.SYSTEM
}

/** How many launches show the Simple Mode tip (it never shows once Simple Mode has been used). */
const val SIMPLE_MODE_TIP_LAUNCHES = 3

private fun optionsKeyAvailable(s: AppSettings): Boolean =
    RemoteAction.OPEN_QUICK_ACTIONS.let { it == s.dpadRightAction || it == s.menuAction || it == s.dpadLeftAction }

/** Compact technical readout shown on top of the video when "Show playback details on screen" is on. */
@Composable
private fun DiagnosticsOverlay(vm: WatchViewModel, modifier: Modifier = Modifier) {
    val d by vm.diagnostics.collectAsStateWithLifecycle()
    val c = Telly.colors
    val none = stringResource(R.string.diag_none)
    val rows = diagnosticsRows(d, none).take(8)
    Column(
        modifier
            .padding(horizontal = Telly.spacing.tvSafeHorizontal, vertical = Telly.spacing.tvSafeVertical)
            .widthIn(max = 420.dp)
            .background(c.scrimStrong, RoundedCornerShape(Telly.radius.md))
            .padding(Telly.spacing.md),
    ) {
        for ((label, value) in rows) {
            Text(text = "$label: $value", style = Telly.type.label, color = c.textPrimary, maxLines = 1)
        }
    }
}
