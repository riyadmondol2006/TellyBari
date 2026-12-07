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

    // --- Channels ------------------------------------------------------------------------------------------------
    val playlistRefreshHours: Int = 24,
    val sortMode: SortMode = SortMode.NUMBER,
    /** Hide channels whose every stream failed recently. They come back automatically. */
    val hideUnavailableChannels: Boolean = false,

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
    val confirmExit: Boolean = false,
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
    val swipeToZap: Boolean = true,
    val brightnessVolumeGestures: Boolean = false,
    val doubleTapToFavorite: Boolean = false,
    val autoPictureInPicture: Boolean = true,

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
