package com.riyadm.tellybari.core.model

import kotlinx.coroutines.flow.StateFlow

/** A newer TellyBari release published on the project's GitHub Releases page. */
data class AppUpdate(
    val versionName: String,
    val versionCode: Int,
    /** Release notes (plain text / light Markdown), already trimmed for display. */
    val notes: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    /** URL of the "<apk>.sha256" asset; updates without a checksum are refused. */
    val sha256Url: String,
    /** The APK's SHA-256 when the release manifest already carries it (no extra request needed). */
    val sha256: String? = null,
    val releasePageUrl: String,
)

enum class UpdateFailure {
    NO_NETWORK,
    /** GitHub unreachable or the release data could not be read. */
    CHECK_FAILED,
    DOWNLOAD_FAILED,
    /** Checksum or signing certificate did not match: the file is not a genuine TellyBari update. */
    VERIFY_FAILED,
    /** Android refused or the user cancelled the installation. */
    INSTALL_FAILED,

    /** TellyBari is not yet allowed to install apps ("Install unknown apps"); the user has to allow it once. */
    PERMISSION_NEEDED,
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val update: AppUpdate) : UpdateState

    /** [progress] 0..1, or null while the size is unknown. */
    data class Downloading(val update: AppUpdate, val progress: Float?) : UpdateState

    /** Verified and handed to Android's installer; the system confirmation dialog is shown. */
    data class Installing(val update: AppUpdate) : UpdateState
    data class Failed(val reason: UpdateFailure, val update: AppUpdate?) : UpdateState
}

/**
 * In-app updates from the project's GitHub Releases (sideloaded installs; one universal APK for phone and TV).
 * The download is verified (SHA-256 and same signing certificate as the installed app) before Android's
 * package installer is asked to install it.
 */
interface UpdateRepository {
    /** False for builds that cannot update themselves (debug builds, or not signed with the release key). */
    val isSupported: Boolean

    val state: StateFlow<UpdateState>

    /**
     * Looks for a newer release. Automatic checks run at most once a day and only when enabled in settings;
     * [manual] checks always run.
     */
    suspend fun check(manual: Boolean)

    /** Downloads, verifies and installs [update]. Progress is reported through [state]. */
    fun downloadAndInstall(update: AppUpdate)

    /** The user chose "Later": do not prompt again for this version until the next daily check. */
    fun dismiss()
}
