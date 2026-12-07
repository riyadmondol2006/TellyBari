package com.riyadm.tellybari.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.upstream.DefaultAllocator
import com.riyadm.tellybari.core.model.BufferProfile
import java.util.EnumMap

/**
 * DefaultLoadControl parameters per [BufferProfile]. These are design choices (documented in docs/playback.md),
 * not measurements. Media3 1.11 streaming defaults for comparison: min 50 s, max 50 s, start 1 s, after rebuffer 2 s,
 * target bytes computed from track types (≈131 MB for video).
 */
internal data class BufferValues(
    val minBufferMs: Int,
    val maxBufferMs: Int,
    /** Buffered media needed to start (or resume after a seek). Lower = faster channel start. */
    val bufferForPlaybackMs: Int,
    /** Buffered media needed to resume after a rebuffer. Higher = fewer repeated stalls. */
    val bufferForPlaybackAfterRebufferMs: Int,
    /** Memory cap for buffered media; protects low-RAM TV boxes. */
    val targetBufferBytes: Int,
) {
    init {
        require(bufferForPlaybackMs <= minBufferMs && bufferForPlaybackAfterRebufferMs <= minBufferMs)
        require(minBufferMs <= maxBufferMs && targetBufferBytes > 0)
    }
}

internal object BufferProfiles {
    private const val MB = 1024 * 1024

    /**
     * Memory caps on low-RAM devices ([DeviceMemory]): buffered media lives in the Java heap, and on a 1 GB box a
     * 40 MiB buffer is a large share of what the app may use. At 8 Mbit/s 16 MiB still holds ~16 s of video.
     */
    private val lowRamTargetBytes = mapOf(
        BufferProfile.FAST_START to 12 * MB,
        BufferProfile.BALANCED to 16 * MB,
        BufferProfile.STABLE to 24 * MB,
    )

    fun valuesFor(profile: BufferProfile, lowRam: Boolean): BufferValues {
        val values = valuesFor(profile)
        if (!lowRam) return values
        return values.copy(targetBufferBytes = minOf(values.targetBufferBytes, lowRamTargetBytes.getValue(profile)))
    }

    fun valuesFor(profile: BufferProfile): BufferValues = when (profile) {
        BufferProfile.FAST_START -> BufferValues(
            minBufferMs = 8_000,
            maxBufferMs = 25_000,
            bufferForPlaybackMs = 500,
            bufferForPlaybackAfterRebufferMs = 1_500,
            targetBufferBytes = 24 * MB,
        )
        BufferProfile.BALANCED -> BufferValues(
            minBufferMs = 15_000,
            maxBufferMs = 40_000,
            bufferForPlaybackMs = 1_000,
            bufferForPlaybackAfterRebufferMs = 2_500,
            targetBufferBytes = 40 * MB,
        )
        BufferProfile.STABLE -> BufferValues(
            minBufferMs = 30_000,
            maxBufferMs = 60_000,
            bufferForPlaybackMs = 2_500,
            bufferForPlaybackAfterRebufferMs = 5_000,
            targetBufferBytes = 64 * MB,
        )
    }

    @OptIn(UnstableApi::class)
    fun createLoadControl(profile: BufferProfile, allocator: DefaultAllocator, lowRam: Boolean = false): DefaultLoadControl {
        val v = valuesFor(profile, lowRam)
        return DefaultLoadControl.Builder()
            .setAllocator(allocator)
            .setBufferDurationsMs(v.minBufferMs, v.maxBufferMs, v.bufferForPlaybackMs, v.bufferForPlaybackAfterRebufferMs)
            .setTargetBufferBytes(v.targetBufferBytes)
            .setPrioritizeTimeOverSizeThresholds(false)
            // Live TV never seeks back; keep no back buffer.
            .setBackBuffer(0, false)
            .build()
    }
}

/**
 * A [LoadControl] whose [BufferProfile] can change while the single app-wide player lives on.
 *
 * Swapping a DefaultLoadControl under a running player is unsafe (it keeps per-player loading state), so a
 * requested profile is applied only in [onPrepared], i.e. when the player goes from IDLE to preparing. The
 * controller stops the player before every stream start, so a new profile applies on the next channel start.
 * All delegates share one allocator, which the player caches.
 *
 * Memory cap: since Media3 1.11, DefaultLoadControl counts buffered bytes per player through the allocator *it* hands
 * out (`getAllocator(playerId)`). The player here uses the shared allocator instead, so the delegates always see 0 bytes
 * and their `targetBufferBytes` never applied. This class therefore enforces the active profile's cap itself, with the
 * same rule DefaultLoadControl uses when time is not prioritised over size: at the cap, stop loading and allow playback
 * to start. (Before this, only the duration limits bounded the buffer.)
 *
 * All LoadControl callbacks run on the playback thread; [requestProfile] may be called from any thread.
 */
@OptIn(UnstableApi::class)
internal class SwitchableLoadControl(
    initial: BufferProfile,
    /** Low-RAM device: every profile gets the smaller memory cap from [BufferProfiles.valuesFor]. */
    private val lowRam: Boolean = false,
) : LoadControl {
    private val allocator = DefaultAllocator(/* trimOnReset = */ true, C.DEFAULT_BUFFER_SEGMENT_SIZE)
    private val delegates = EnumMap<BufferProfile, DefaultLoadControl>(BufferProfile::class.java)

    @Volatile
    private var requested: BufferProfile = initial

    /** Profile currently driving the player. */
    @Volatile
    var activeProfile: BufferProfile = initial
        private set

    private var active: DefaultLoadControl = delegateFor(initial)

    /** Memory cap of [activeProfile], in bytes of the shared allocator. */
    @Volatile
    private var activeTargetBytes: Int = BufferProfiles.valuesFor(initial, lowRam).targetBufferBytes

    fun requestProfile(profile: BufferProfile) {
        requested = profile
    }

    private fun delegateFor(profile: BufferProfile): DefaultLoadControl =
        delegates.getOrPut(profile) { BufferProfiles.createLoadControl(profile, allocator, lowRam) }

    override fun onPrepared(playerId: PlayerId) {
        val wanted = requested
        if (wanted != activeProfile) {
            active = delegateFor(wanted)
            activeProfile = wanted
            activeTargetBytes = BufferProfiles.valuesFor(wanted, lowRam).targetBufferBytes
        }
        active.onPrepared(playerId)
    }

    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>,
    ) = active.onTracksSelected(parameters, trackGroups, trackSelections)

    override fun onStopped(playerId: PlayerId) = active.onStopped(playerId)

    override fun onReleased(playerId: PlayerId) = active.onReleased(playerId)

    override fun getAllocator(playerId: PlayerId): Allocator = allocator

    override fun getBackBufferDurationUs(playerId: PlayerId): Long = active.getBackBufferDurationUs(playerId)

    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean = active.retainBackBufferFromKeyframe(playerId)

    private fun memoryFull(): Boolean = allocator.totalBytesAllocated >= activeTargetBytes

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean =
        !memoryFull() && active.shouldContinueLoading(parameters)

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean =
        active.shouldStartPlayback(parameters) || memoryFull()

    override fun shouldContinuePreloading(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long,
    ): Boolean = active.shouldContinuePreloading(playerId, timeline, mediaPeriodId, bufferedDurationUs)
}
