package com.riyadm.tellybari.core.playback

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** Bounded log of recent attempts for the diagnostics screen. Lines are URL-redacted on entry. */
internal class DiagnosticsLog(private val capacity: Int = DEFAULT_CAPACITY) {
    private val lines = ArrayDeque<String>(capacity)

    fun add(line: String) {
        if (lines.size == capacity) lines.removeFirst()
        lines.addLast(UrlRedactor.redactText(line))
    }

    fun snapshot(): List<String> = lines.toList()

    companion object {
        const val DEFAULT_CAPACITY = 60
    }
}

/**
 * System-facing seams of the controller. Production uses [forContext]; tests substitute clocks, connectivity and
 * player construction.
 */
@OptIn(UnstableApi::class)
internal class PlaybackEnvironment(
    /** Connectivity at the moment of a failure. Unknown -> true, so real stream failures still count. */
    val isOnline: () -> Boolean,
    /** Monotonic clock for latency measurements and stall detection. */
    val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime,
    /** Dispatcher for timers; must run on the player's application (main) thread. */
    val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    /** Last-moment customisation of the player (tests inject a fake clock / renderers). */
    val configurePlayer: (ExoPlayer.Builder) -> Unit = {},
    /** Media session id; must be unique per process. */
    val sessionId: String = "TellyBari",
    val createMediaSession: Boolean = true,
    /** Low-RAM device ([DeviceMemory]): smaller media buffers. */
    val lowRam: Boolean = false,
) {
    companion object {
        fun forContext(context: Context): PlaybackEnvironment {
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            return PlaybackEnvironment(isOnline = { isOnline(connectivity) }, lowRam = DeviceMemory.isLowRam(context))
        }

        fun isOnline(connectivity: ConnectivityManager?): Boolean {
            if (connectivity == null) return true
            return try {
                val network = connectivity.activeNetwork ?: return false
                val caps = connectivity.getNetworkCapabilities(network) ?: return false
                // Deliberately not requiring NET_CAPABILITY_VALIDATED: LAN-only setups and some TV boxes never
                // validate, yet streams work.
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } catch (_: SecurityException) {
                true
            }
        }
    }
}

@OptIn(UnstableApi::class)
internal object UserAgents {
    /** e.g. "TellyBari/1.0.0 (Android) Media3/1.11.1". Identifies the app, never the user or device. */
    fun default(context: Context): String {
        val version = try {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.versionName
        } catch (_: Exception) {
            null
        }
        val app = if (version.isNullOrBlank()) "TellyBari" else "TellyBari/$version"
        return "$app (Android) Media3/${MediaLibraryInfo.VERSION}"
    }
}
