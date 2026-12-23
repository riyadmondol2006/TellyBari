package com.riyadm.tellybari.core.model

import kotlinx.serialization.Serializable

/**
 * Every user preference, persisted locally as one JSON document (DataStore) and included in backups.
 *
 * Rules:
 * - Every field has a default, so older backups and new app versions deserialize safely (unknown keys ignored).
 * - Defaults must give the zero-configuration experience: open app -> fullscreen TV.
 */
@Serializable
data class AppSettings(
    // --- General -------------------------------------------------------------------------------------------------
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    /** ISO 3166-1 alpha-2. Only used to rank/sort — never to hide the worldwide catalog. */
    val preferredCountry: String? = null,
    /** ISO 639-3. Only used to rank/sort. */
    val preferredChannelLanguage: String? = null,
    val startupBehavior: StartupBehavior = StartupBehavior.RESUME_LAST,
    /** Channel key used by [StartupBehavior.SPECIFIC_CHANNEL] / [StartupBehavior.FAVORITE_CHANNEL]. */
    val startupChannelKey: String? = null,
    /** Which lineup Up/Down zapping and the sidebar start in. */
    val defaultLineup: LineupSetting = LineupSetting.ALL,

    // --- Playback ------------------------------------------------------------------------------------------------
    val bufferProfile: BufferProfile = BufferProfile.BALANCED,
    val connectTimeoutSeconds: Int = 10,
    /** Automatic retries of the same stream before moving to an alternative stream. */
    val maxAutoRetries: Int = 1,
    val aspectMode: AspectMode = AspectMode.FIT,
    /** ISO 639 code or null for the stream default. */
    val preferredAudioLanguage: String? = null,
    val subtitlesEnabled: Boolean = false,
    val preferredSubtitleLanguage: String? = null,
    val decoderMode: DecoderMode = DecoderMode.HARDWARE_PREFERRED,
    /** Seconds the channel info banner stays on screen. */
    val infoOverlaySeconds: Int = 5,
    /**
     * A channel reached by changing channels (Up/Down, CH+/CH−, swipe, media keys) that does not work moves on to the
     * next one after a short visible countdown. Channels chosen directly keep the "not working" panel. Simple Mode always
     * skips, whatever this says.
     */
    val skipFailedWhenZapping: Boolean = true,

    // --- Channels ------------------------------------------------------------------------------------------------
    val playlistRefreshHours: Int = 24,
    val sortMode: SortMode = SortMode.NUMBER,
    /** Hide channels whose every stream failed recently. They come back automatically. */
    val hideUnavailableChannels: Boolean = false,
    /**
     * Offer category lists (News, Sports, Movies …) for browsing and Up/Down. Off by default (DECISIONS D42): the UIs
     * then show no category entry points and a category list in use falls back to all channels. Search and parental
     * locks by category work either way.
     */
    val showCategories: Boolean = false,

    // --- Appearance ----------------------------------------------------------------------------------------------
    val theme: ThemeMode = ThemeMode.DARK,
    val textSize: TextSize = TextSize.DEFAULT,
    /** Wide by default: full channel names are easier to read (UX review). */
    val sidebarWidth: SidebarWidth = SidebarWidth.WIDE,
    val motion: MotionPreference = MotionPreference.SYSTEM,
    val density: UiDensity = UiDensity.COMFORTABLE,

    // --- Accessibility -------------------------------------------------------------------------------------------
    val simpleMode: Boolean = false,
    val highContrast: Boolean = false,
    /**
     * Phones: the "Ask before exiting" choice. TVs ask by default: there the effective value is [asksBeforeExit], which
     * reads this field only once [confirmExitChosen] says the viewer set it.
     */
    val confirmExit: Boolean = false,
    /** The viewer changed "Ask before exiting" on a TV (from then on [confirmExit] is their choice there too). */
    val confirmExitChosen: Boolean = false,
    /** In Simple Mode, hide the Advanced / technical settings sections. */
    val hideTechnicalSettings: Boolean = true,

    // --- Remote control ------------------------------------------------------------------------------------------
    /** When true, D-Pad Up goes to the previous (lower) channel instead of the next one. */
    val invertChannelKeys: Boolean = false,
    val numericEntryEnabled: Boolean = true,
    val dpadLeftAction: RemoteAction = RemoteAction.OPEN_CHANNEL_LIST,
    val dpadRightAction: RemoteAction = RemoteAction.OPEN_QUICK_ACTIONS,
    val menuAction: RemoteAction = RemoteAction.OPEN_QUICK_ACTIONS,
    val longPressOkAction: RemoteAction = RemoteAction.TOGGLE_FAVORITE,
    val backBehavior: BackBehavior = BackBehavior.PRESS_TWICE_TO_EXIT,

    // --- Program guide -------------------------------------------------------------------------------------------
    val epgEnabled: Boolean = true,
    val epgRefreshHours: Int = 12,
    /** Null = device time zone. Otherwise a java.time ZoneId string. */
    val guideTimeZoneId: String? = null,

    // --- Mobile ----------------------------------------------------------------------------------------------------
    val gesturesEnabled: Boolean = true,
    /** Before [swipeUpDown] existed: false = swiping up/down does nothing. Read through [upDownSwipe] only. */
    val swipeToZap: Boolean = true,
    /** Phones: what swiping up/down on the picture does. Null = never chosen, see [upDownSwipe]. */
    val swipeUpDown: SwipeAction? = null,
    /** Phones: what swiping left/right on the picture does. */
    val swipeLeftRight: SwipeAction = SwipeAction.OFF,
    val brightnessVolumeGestures: Boolean = false,
    val doubleTapToFavorite: Boolean = false,
    val autoPictureInPicture: Boolean = true,

    // --- Hints ------------------------------------------------------------------------------------------------------
    /** How many times the TV showed its one-line pointer to Simple Mode (it stops after a few launches). Not a choice. */
    val simpleModeTipShown: Int = 0,

    // --- Updates ---------------------------------------------------------------------------------------------------
    /** Check GitHub Releases for a newer TellyBari once a day and offer it in a popup. */
    val autoUpdateCheck: Boolean = true,

    // --- Advanced --------------------------------------------------------------------------------------------------
    val backgroundValidation: Boolean = false,
    val showDiagnosticsOverlay: Boolean = false,

    // --- Parental controls (optional) -------------------------------------------------------------------------------
    /** Salted SHA-256 of the PIN, or null when parental controls are off. Never store the raw PIN. */
    val parentalPinHash: String? = null,
    val restrictedCategories: Set<String> = emptySet(),
)

/** What a swipe on the phone's picture does. */
enum class SwipeAction {
    OFF,

    /** Up or left = next channel, down or right = previous channel. */
    CHANGE_CHANNEL,

    /** Up = channel list, down = program guide. */
    LIST_AND_GUIDE,
}

/** The up/down swipe in use: the viewer's choice, or what the older on/off setting said. */
fun AppSettings.upDownSwipe(): SwipeAction = swipeUpDown ?: if (swipeToZap) SwipeAction.CHANGE_CHANNEL else SwipeAction.OFF

/**
 * Whether Back on the live picture asks before leaving. TVs ask unless the viewer turned it off there; phones keep the
 * stored [AppSettings.confirmExit] (off by default).
 */
fun AppSettings.asksBeforeExit(isTv: Boolean): Boolean = if (isTv && !confirmExitChosen) true else confirmExit

/** The viewer's own "Ask before exiting" choice, remembered as made (so a TV keeps it instead of its default). */
fun AppSettings.withConfirmExit(on: Boolean): AppSettings = copy(confirmExit = on, confirmExitChosen = true)

/**
 * The text size in use: Simple Mode uses at least [TextSize.LARGE]; a larger chosen size wins. The two never multiply
 * (TV review 4, M3).
 */
fun AppSettings.effectiveTextSize(): TextSize =
    if (simpleMode && textSize.scale < TextSize.LARGE.scale) TextSize.LARGE else textSize

@Serializable
enum class AppLanguage(val tag: String?) { SYSTEM(null), ENGLISH("en"), BENGALI("bn") }

@Serializable
enum class StartupBehavior {
    /** Default: fullscreen playback of the last watched channel (auto-picked on first launch). */
    RESUME_LAST,
    SPECIFIC_CHANNEL,
    FAVORITE_CHANNEL,
    CHANNEL_LIST,
    FAVORITES,
    HOME,
}

@Serializable
enum class LineupSetting { ALL, FAVORITES }

@Serializable
enum class ThemeMode { DARK, TRUE_BLACK }

@Serializable
enum class TextSize(val scale: Float) { DEFAULT(1.0f), LARGE(1.15f), EXTRA_LARGE(1.3f) }

@Serializable
enum class SidebarWidth(val fraction: Float) { COMPACT(0.30f), STANDARD(0.35f), WIDE(0.40f) }

@Serializable
enum class MotionPreference { SYSTEM, FULL, REDUCED }

@Serializable
enum class UiDensity { COMFORTABLE, COMPACT }

@Serializable
enum class RemoteAction {
    NONE,
    OPEN_CHANNEL_LIST,
    OPEN_QUICK_ACTIONS,
    TOGGLE_CONTROLS,
    OPEN_GUIDE,
    OPEN_SETTINGS,
    TOGGLE_FAVORITE,
    PREVIOUS_CHANNEL,
}

@Serializable
enum class BackBehavior {
    /** First Back shows "Press Back again to exit"; second Back within ~2.5 s exits. */
    PRESS_TWICE_TO_EXIT,
    /** Back during fullscreen playback shows an Exit? dialog. */
    CONFIRM_DIALOG,
    EXIT_IMMEDIATELY,
}
