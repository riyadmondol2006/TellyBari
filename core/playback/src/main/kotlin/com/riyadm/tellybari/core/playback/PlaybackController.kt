package com.riyadm.tellybari.core.playback

import androidx.media3.common.Player
import com.riyadm.tellybari.core.model.BufferProfile
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.DecoderMode
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.StreamSource
import kotlinx.coroutines.flow.StateFlow

/**
 * The single, app-scoped live TV playback engine. One ExoPlayer instance is reused for every channel
 * switch; UI layers attach [player] to a surface and never create their own player.
 *
 * Threading: all methods must be called on the main thread (Media3 requirement).
 */
interface PlaybackController {
    /** Media3 player to render on a surface. Same instance for the controller's lifetime. */
    val player: Player

    val state: StateFlow<PlaybackState>

    val tracks: StateFlow<TrackOptions>

    /** Technical details for the optional diagnostics screen. Never shown to ordinary users by default. */
    val diagnostics: StateFlow<PlaybackDiagnostics>

    /**
     * Start [request]. Latest request wins: any in-flight attempt (including retries/fallbacks of a previous
     * channel) is cancelled immediately, so rapid zapping never plays stale channels or overlapping audio.
     *
     * Per stream: up to `config.maxAutoRetries` retries (with backoff) on retryable failures, each bounded by
     * `config.connectTimeoutSeconds` until first frame. Then the next stream in `request.streams`. When all fail,
     * [state] becomes [PlaybackState.Failed]. No infinite retry loops.
     */
    fun play(request: PlayRequest)

    /** Retry the current channel from its best stream (user pressed Retry, or network came back). */
    fun retry()

    /** Stop and clear media, releasing network connections. Player instance stays reusable. */
    fun stop()

    fun pause()

    fun resume()

    /** null = automatic (preferred language / stream default). */
    fun selectAudioTrack(trackId: String?)

    /** null = subtitles off. */
    fun selectSubtitleTrack(trackId: String?)

    /** Disable the video renderer to save bandwidth/battery where supported. */
    fun setAudioOnly(enabled: Boolean)

    /** Apply new settings; takes effect on the next stream start where a restart would be needed. */
    fun updateConfig(config: PlaybackConfig)

    /**
     * Receives "next/previous" requests that arrive through the media session (Bluetooth/headset buttons,
     * TV media keys routed by the system, Picture-in-Picture actions). +1 = next channel, -1 = previous.
     * The shared watch ViewModel registers itself here; null clears it.
     */
    fun setChannelSkipHandler(handler: ((direction: Int) -> Unit)?)

    /**
     * Activity to open when the user taps the system media notification / TV "now playing" surface.
     * Called by :app once the activity exists.
     */
    fun setSessionActivity(intent: android.app.PendingIntent)

    /** Release the player for good (app shutdown). */
    fun release()
}

data class PlayRequest(
    val channel: Channel,
    /** Ordered best-first by the data layer. Must not be empty. */
    val streams: List<StreamSource>,
)

data class PlaybackConfig(
    val connectTimeoutSeconds: Int = 10,
    val maxAutoRetries: Int = 1,
    val bufferProfile: BufferProfile = BufferProfile.BALANCED,
    val decoderMode: DecoderMode = DecoderMode.HARDWARE_PREFERRED,
    val preferredAudioLanguage: String? = null,
    val subtitlesEnabled: Boolean = false,
    val preferredSubtitleLanguage: String? = null,
)

sealed interface PlaybackState {
    val channel: Channel?

    data object Idle : PlaybackState {
        override val channel: Channel? = null
    }

    /** Opening a stream. [streamIndex] is 0-based into the request's streams. */
    data class Connecting(
        override val channel: Channel,
        val streamIndex: Int,
        val streamCount: Int,
        val attempt: Int,
    ) : PlaybackState

    /** Was playing, now rebuffering. */
    data class Buffering(override val channel: Channel) : PlaybackState

    data class Playing(
        override val channel: Channel,
        val isPaused: Boolean = false,
        val video: VideoInfo? = null,
    ) : PlaybackState

    /** Every stream for the channel failed. The UI shows Retry / Next Channel. */
    data class Failed(
        override val channel: Channel,
        val kind: FailureKind,
        /** Technical detail for diagnostics only (exception class, HTTP code). Never show to normal users. */
        val detail: String,
    ) : PlaybackState
}

data class VideoInfo(val width: Int, val height: Int, val frameRate: Float?, val codec: String?) {
    /** e.g. "1080p", "720p", "4K" — derived from the actual decoded size, not playlist claims. */
    val qualityLabel: String
        get() = when {
            height >= 2000 -> "4K"
            height >= 1000 -> "1080p"
            height >= 700 -> "720p"
            height >= 560 -> "576p"
            height >= 470 -> "480p"
            height > 0 -> "${height}p"
            else -> ""
        }
}

data class TrackOption(val id: String, val label: String, val language: String?, val isSelected: Boolean)

data class TrackOptions(
    val audio: List<TrackOption> = emptyList(),
    val subtitles: List<TrackOption> = emptyList(),
    val subtitlesOff: Boolean = true,
)

data class PlaybackDiagnostics(
    val streamUrl: String? = null,
    val streamIndex: Int = 0,
    val streamCount: Int = 0,
    val attempt: Int = 0,
    /** Request issued -> first frame rendered, for the last successful start. Measured, never estimated. */
    val lastStartupLatencyMs: Long? = null,
    val bufferedMs: Long = 0,
    val bitrateEstimate: Long? = null,
    val droppedFrames: Int = 0,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val resolution: String? = null,
    val lastErrorKind: FailureKind? = null,
    val lastErrorDetail: String? = null,
    /** Recent attempts, newest last, bounded. */
    val log: List<String> = emptyList(),
)
