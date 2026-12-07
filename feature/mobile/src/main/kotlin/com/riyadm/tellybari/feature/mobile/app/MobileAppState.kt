package com.riyadm.tellybari.feature.mobile.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.feature.mobile.layout.MobileTab

/** Sub-pages inside the More tab (the only tab with depth). */
enum class MoreRoute {
    HOME,
    GENERAL,
    PLAYBACK,
    CHANNELS,
    APPEARANCE,
    ACCESSIBILITY,
    GESTURES,
    GUIDE,
    PARENTAL,
    ADVANCED,
    ABOUT,
    HIDDEN_CHANNELS,
    BLOCKED_CHANNELS,
    FAVORITE_GROUPS,
    PLAYLISTS,
    EPG_SOURCES,
    DIAGNOSTICS,
    LICENSES,
}

/** Bottom sheets opened from the player, the Live TV quick actions and the fullscreen options button. */
enum class QuickSheet { OPTIONS, GUIDE, AUDIO, SUBTITLES, PICTURE, SLEEP, INFO, DIAGNOSTICS }

/** Orientation request the UI currently holds (phones only). */
enum class OrientationLock {
    NONE,

    /** Fullscreen button pressed: landscape until fullscreen is left. */
    LANDSCAPE,

    /** Fullscreen left while the phone was sideways: portrait until the phone is held upright, then released. */
    PORTRAIT_UNTIL_UPRIGHT,
}

/**
 * UI-only state of the mobile app shell: selected tab, More sub-pages, fullscreen, open sheets and panels.
 * Playback/channel state lives in the shared WatchViewModel.
 */
@Stable
class MobileAppState(
    tab: MobileTab = MobileTab.LIVE,
    moreStack: List<MoreRoute> = emptyList(),
    startApplied: Boolean = false,
) {
    var tab by mutableStateOf(tab)
    var moreStack by mutableStateOf(moreStack)

    /** The start destination from settings was applied once (never re-applied after the user navigates). */
    var startApplied by mutableStateOf(startApplied)

    /** The user pressed the fullscreen button. */
    var userFullscreen by mutableStateOf(false)

    /** The user left fullscreen while sideways: do not re-enter automatically until the orientation changes. */
    var suppressAutoFullscreen by mutableStateOf(false)

    var orientationLock by mutableStateOf(OrientationLock.NONE)

    var sheet by mutableStateOf<QuickSheet?>(null)

    /** Long-press actions for this channel. */
    var channelActions by mutableStateOf<Channel?>(null)

    /** Fullscreen slide-in channel list. */
    var panelOpen by mutableStateOf(false)

    /** "Browse channels" chosen on the No-working-channel screen: show the app although start-up failed. */
    var browseOverride by mutableStateOf(false)

    var exitDialog by mutableStateOf(false)

    fun selectTab(target: MobileTab) {
        if (target == tab && target == MobileTab.MORE) moreStack = emptyList()
        tab = target
    }

    fun push(route: MoreRoute) {
        tab = MobileTab.MORE
        moreStack = moreStack + route
    }

    /** Opens [route] as the only sub-page of More (from another tab). */
    fun openMore(route: MoreRoute) {
        tab = MobileTab.MORE
        moreStack = listOf(route)
    }

    /** Returns true when a sub-page was closed. */
    fun pop(): Boolean {
        if (tab != MobileTab.MORE || moreStack.isEmpty()) return false
        moreStack = moreStack.dropLast(1)
        return true
    }

    companion object {
        val Saver: Saver<MobileAppState, Any> = listSaver(
            save = { s -> listOf(s.tab.name, s.moreStack.joinToString(",") { it.name }, s.startApplied.toString()) },
            restore = { list ->
                MobileAppState(
                    tab = runCatching { MobileTab.valueOf(list[0]) }.getOrDefault(MobileTab.LIVE),
                    moreStack = list[1].split(',').filter { it.isNotEmpty() }.mapNotNull { n ->
                        runCatching { MoreRoute.valueOf(n) }.getOrNull()
                    },
                    startApplied = list[2].toBoolean(),
                )
            },
        )
    }
}

@Composable
fun rememberMobileAppState(): MobileAppState = rememberSaveable(saver = MobileAppState.Saver) { MobileAppState() }
