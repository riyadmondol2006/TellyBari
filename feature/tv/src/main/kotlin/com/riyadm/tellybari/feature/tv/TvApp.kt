package com.riyadm.tellybari.feature.tv

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLockup
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.guide.GuideEvent
import com.riyadm.tellybari.core.ui.guideViewModel
import com.riyadm.tellybari.core.ui.settings.SettingsEvent
import com.riyadm.tellybari.core.ui.settingsViewModel
import com.riyadm.tellybari.core.ui.text.filterLabel
import com.riyadm.tellybari.core.ui.text.latinString
import com.riyadm.tellybari.core.ui.watch.StartDestination
import com.riyadm.tellybari.core.ui.watch.WatchEvent
import com.riyadm.tellybari.core.ui.watchViewModel
import com.riyadm.tellybari.feature.tv.components.DigitEntryDialog
import com.riyadm.tellybari.feature.tv.components.TvToastHost
import com.riyadm.tellybari.feature.tv.components.rememberTvToastState
import com.riyadm.tellybari.feature.tv.guide.TvGuide
import com.riyadm.tellybari.feature.tv.home.TvBrowseScreen
import com.riyadm.tellybari.feature.tv.home.TvHome
import com.riyadm.tellybari.feature.tv.input.KeyGate
import com.riyadm.tellybari.feature.tv.nav.TvNavigator
import com.riyadm.tellybari.feature.tv.nav.TvRoute
import com.riyadm.tellybari.feature.tv.player.FavoriteUndo
import com.riyadm.tellybari.feature.tv.player.PlayerOverlay
import com.riyadm.tellybari.feature.tv.player.PlayerScreen
import com.riyadm.tellybari.feature.tv.player.TvPlayerState
import com.riyadm.tellybari.feature.tv.player.UPDOWN_LIST_TOAST_MS
import com.riyadm.tellybari.feature.tv.player.showUpDownListToast
import com.riyadm.tellybari.feature.tv.player.toRemoteKey
import com.riyadm.tellybari.feature.tv.search.TvSearch
import com.riyadm.tellybari.feature.tv.settings.BackupController
import com.riyadm.tellybari.feature.tv.settings.TvSettings
import com.riyadm.tellybari.feature.tv.settings.rememberBackupController
import kotlinx.coroutines.delay
import java.text.DecimalFormatSymbols
import java.util.Locale
import com.riyadm.tellybari.feature.tv.R as TvR

/**
 * Entry point of the 10-foot interface (called by MainActivity inside `TellyBariTheme(settings, isTv = true)`).
 *
 * Structure: the live player is always at the bottom; Home, Browse, Guide, Settings and Search are full-screen
 * destinations pushed on top of it by a small back stack ([TvNavigator]). The PIN prompt, toasts and the sleep
 * timer's goodnight screen sit above everything.
 */
@Composable
fun TvApp() {
    ProvideLatinDigits { TvAppContent() }
}

@Composable
private fun TvAppContent() {
    val resources = LocalResources.current
    val activity = LocalActivity.current
    val vm = watchViewModel()
    val settingsVm = settingsViewModel()
    val guideVm = guideViewModel()
    val browseVm = tvBrowseViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    // Both survive an activity re-creation (a language change): the viewer stays on the screen they were on.
    val nav = rememberSaveable(saver = TvNavigator.Saver) { TvNavigator() }
    val player = rememberSaveable(saver = TvPlayerState.Saver) { TvPlayerState() }
    val toast = rememberTvToastState()
    val gate = remember { KeyGate() }
    val backup: BackupController = rememberBackupController(settingsVm, toast)
    var goodnight by remember { mutableStateOf(false) }
    val saveable = rememberSaveableStateHolder()
    // A screen opened again later starts fresh; only screens still on the stack keep their state.
    nav.onRemoved = { saveable.removeState(it.toString()) }
    var startHandled by rememberSaveable { mutableStateOf(false) }

    val exit: () -> Unit = { activity?.finish() }

    fun tuneAndWatch(channel: Channel) {
        vm.tune(channel)
        nav.popToPlayer()
        player.closeOverlays()
        player.dialog = null
    }

    /** OK on a channel of a list the viewer opened (a Browse screen): Up/Down follow that list from now on (D6). */
    fun tuneFromChosenList(channel: Channel, list: ChannelFilter) {
        val switchedTo = vm.tuneFromChosenList(channel, list)
        nav.popToPlayer()
        player.closeOverlays()
        player.dialog = null
        switchedTo?.let { showUpDownListToast(toast, resources, it, vm.favoriteGroups.value) }
    }

    /**
     * The guide lists the viewer's own channels (Favorites first, D18), which need not be the Up/Down list: Up/Down keep
     * their list when it has the channel, else follow the guide's list and say so once (TV review 4, M2).
     */
    fun tuneFromGuide(channel: Channel, guideList: ChannelFilter) {
        val switchedTo = vm.tuneFromList(channel, pickedFrom = guideList)
        nav.popToPlayer()
        player.closeOverlays()
        player.dialog = null
        switchedTo?.let { showUpDownListToast(toast, resources, it, vm.favoriteGroups.value) }
    }

    // A category list stays open only while "Channel categories" is on (D42): turning it off (or a screen restored after
    // it was turned off) takes it away, so Back never returns to a list that no longer exists. Only once the settings
    // were read (startDestination is set then): until that, they are the defaults.
    val showCategories = vm.settings.collectAsStateWithLifecycle().value.showCategories
    val settingsRead = state.startDestination != null
    LaunchedEffect(showCategories, settingsRead) {
        if (settingsRead && !showCategories) nav.removeWhere { it is TvRoute.Browse && it.filter is ChannelFilter.Category }
    }

    LaunchedEffect(state.startDestination) {
        val destination = state.startDestination ?: return@LaunchedEffect
        if (startHandled) return@LaunchedEffect
        startHandled = true
        when (destination) {
            StartDestination.HOME -> nav.push(TvRoute.Home)
            StartDestination.CHANNEL_LIST, StartDestination.FAVORITES -> player.open(PlayerOverlay.SIDEBAR)
            StartDestination.PLAYER -> Unit
        }
    }

    LaunchedEffect(vm) {
        vm.events.collect { e ->
            when (e) {
                // "Removed from Favorites" says how to undo it, for the control that removed it.
                is WatchEvent.Message -> if (e.text == R.string.favorite_removed) {
                    toast.show(resources.getString(favoriteRemovedText(player.favoriteUndo)), FAVORITE_REMOVED_TOAST_MS)
                } else if (e.text == R.string.zap_favorites_now) {
                    // Simple Mode put the favourites first (TV review 5 B): said with the TV's own keys.
                    toast.show(resources.getString(TvR.string.tv_updown_favorites_now), UPDOWN_LIST_TOAST_MS)
                } else {
                    toast.show(resources.latinString(e.text, *e.args.toTypedArray()))
                }
                WatchEvent.SleepTimerEnded -> goodnight = true
                WatchEvent.OpenChannelList -> {
                    nav.popToPlayer()
                    player.open(PlayerOverlay.SIDEBAR)
                }
            }
        }
    }
    LaunchedEffect(settingsVm) {
        settingsVm.events.collect { e ->
            when (e) {
                is SettingsEvent.Message -> toast.show(resources.getString(e.text))
                is SettingsEvent.BackupReady -> backup.write(e.json)
            }
        }
    }
    LaunchedEffect(guideVm) {
        guideVm.events.collect { e ->
            when (e) {
                is GuideEvent.Message -> toast.show(resources.getString(e.text))
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { e -> e.toRemoteKey()?.let(gate::shouldSwallow) ?: false },
    ) {
        PlayerScreen(
            vm = vm,
            settingsVm = settingsVm,
            browseVm = browseVm,
            player = player,
            nav = nav,
            toast = toast,
            gate = gate,
            active = nav.isPlayerOnTop && !goodnight,
            onExit = exit,
        )

        val route = nav.top
        if (route != null) {
            // Each screen keeps its saveable state (scroll positions, focused item) while another screen is on top
            // of it, so Back returns to exactly where the viewer was.
            saveable.SaveableStateProvider(route.toString()) {
                when (route) {
                    TvRoute.Home -> TvHome(
                        onTune = { tuneAndWatch(it) },
                        onBrowse = { nav.push(TvRoute.Browse(it)) },
                        onLiveTv = { nav.popToPlayer() },
                        onGuide = { nav.push(TvRoute.Guide) },
                        onSearch = { nav.push(TvRoute.Search) },
                        onSettings = { nav.push(TvRoute.Settings) },
                        onBack = { nav.pop() },
                    )
                    is TvRoute.Browse -> key(route) {
                        TvBrowseScreen(
                            filter = route.filter,
                            browseVm = browseVm,
                            watchVm = vm,
                            onTune = { tuneFromChosenList(it, route.filter) },
                            onBack = { nav.pop() },
                        )
                    }
                    TvRoute.Guide -> TvGuide(
                        guideVm = guideVm,
                        watchVm = vm,
                        browseVm = browseVm,
                        onTune = { ch, filter -> tuneFromGuide(ch, filter) },
                        onBack = { nav.pop() },
                    )
                    TvRoute.Settings -> TvSettings(
                        vm = settingsVm,
                        watchVm = vm,
                        browseVm = browseVm,
                        backup = backup,
                        toast = toast,
                        onOpenHome = { nav.push(TvRoute.Home) },
                        onBack = { nav.pop() },
                    )
                    TvRoute.Search -> TvSearch(
                        watchVm = vm,
                        onTune = { tuneAndWatch(it) },
                        onBack = { nav.pop() },
                    )
                }
            }
        }

        state.pinRequestFor?.let { locked ->
            key(locked.id) { PinPrompt(channel = locked, onSubmit = vm::submitPin, onCancel = vm::cancelPinRequest) }
        }

        if (goodnight) GoodnightScreen(onDone = exit)

        TvToastHost(toast, Modifier.align(Alignment.BottomCenter))
    }
}

/** Parental PIN for a locked channel. Wrong PINs clear the digits and say so; Back cancels. */
@Composable
private fun PinPrompt(channel: Channel, onSubmit: (String) -> Boolean, onCancel: () -> Unit) {
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val wrong = stringResource(R.string.pin_wrong)
    DigitEntryDialog(
        title = stringResource(R.string.pin_locked_channel),
        message = stringResource(R.string.pin_enter) + " · " + channel.name + "\n" + stringResource(TvR.string.tv_pin_forgotten),
        maxDigits = 4,
        masked = true,
        error = error,
        resetKey = attempt,
        onSubmit = { pin ->
            if (!onSubmit(pin)) {
                error = wrong
                attempt++
            }
        },
        onDismiss = onCancel,
    )
}

/** The sleep timer ended: playback is already stopped; say goodnight, then leave the app. */
@Composable
private fun GoodnightScreen(onDone: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(GOODNIGHT_MS)
        onDone()
    }
    Box(Modifier.fillMaxSize().background(Telly.colors.background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TellyBariLockup(height = 48.dp)
            Spacer(Modifier.height(Telly.spacing.xxl))
            Text(
                text = stringResource(R.string.sleep_ended),
                style = Telly.type.display,
                color = Telly.colors.textPrimary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private const val GOODNIGHT_MS = 4_000L

/** Long enough to read the undo instruction. */
private const val FAVORITE_REMOVED_TOAST_MS = 5_000L

private fun favoriteRemovedText(undo: FavoriteUndo): Int = when (undo) {
    FavoriteUndo.HOLD_OK -> TvR.string.tv_favorite_removed_hold_again
    FavoriteUndo.PRESS_OK -> TvR.string.tv_favorite_removed_press_again
    FavoriteUndo.SAME_BUTTON -> TvR.string.tv_favorite_removed_same_button
    FavoriteUndo.FROM_LIST -> TvR.string.tv_favorite_removed_from_list
}

/**
 * Numbers in the TV interface use Latin digits in every language, matching the remote's buttons and the on-screen
 * keypad (Bengali would otherwise format "%d" with Bengali digits: "৪ সংখ্যার পিন", "১১৪২৩টি চ্যানেল"). Only the
 * numbering system changes; texts, plurals and dates stay in the chosen language.
 */
@Composable
internal fun ProvideLatinDigits(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val base = LocalResources.current
    val resources = remember(context, configuration, base) { latinDigitResources(context, configuration) ?: base }
    CompositionLocalProvider(LocalResources provides resources, content = content)
}

/**
 * Resources for [configuration] with Latin digits, or null when its locales already use them. Lint's
 * AppBundleLocaleChanges does not apply: the languages stay the ones already in use (only the `nu` extension is added),
 * and TellyBari ships as one universal APK (DECISIONS D15), so no language split has to be downloaded.
 */
@SuppressLint("AppBundleLocaleChanges")
private fun latinDigitResources(context: Context, configuration: Configuration): Resources? {
    val locales = configuration.locales
    val all = List(locales.size()) { locales[it] }
    if (all.all { DecimalFormatSymbols.getInstance(it).zeroDigit == '0' }) return null
    val latin = all.map { Locale.Builder().setLocale(it).setUnicodeLocaleKeyword("nu", "latn").build() }
    val config = Configuration(configuration).apply { setLocales(LocaleList(*latin.toTypedArray())) }
    return context.createConfigurationContext(config).resources
}
