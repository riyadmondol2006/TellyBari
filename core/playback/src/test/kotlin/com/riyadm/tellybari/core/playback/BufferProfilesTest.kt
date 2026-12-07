package com.riyadm.tellybari.core.playback

import androidx.media3.common.C
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.test.utils.FakeTimeline
import com.riyadm.tellybari.core.model.BufferProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BufferProfilesTest {
    @Test
    fun `documented values per profile`() {
        assertEquals(BufferValues(8_000, 25_000, 500, 1_500, 24 * 1024 * 1024), BufferProfiles.valuesFor(BufferProfile.FAST_START))
        assertEquals(BufferValues(15_000, 40_000, 1_000, 2_500, 40 * 1024 * 1024), BufferProfiles.valuesFor(BufferProfile.BALANCED))
        assertEquals(BufferValues(30_000, 60_000, 2_500, 5_000, 64 * 1024 * 1024), BufferProfiles.valuesFor(BufferProfile.STABLE))
    }

    @Test
    fun `low-RAM devices cap the buffer memory and keep the durations`() {
        val mb = 1024 * 1024
        assertEquals(12 * mb, BufferProfiles.valuesFor(BufferProfile.FAST_START, lowRam = true).targetBufferBytes)
        assertEquals(16 * mb, BufferProfiles.valuesFor(BufferProfile.BALANCED, lowRam = true).targetBufferBytes)
        assertEquals(24 * mb, BufferProfiles.valuesFor(BufferProfile.STABLE, lowRam = true).targetBufferBytes)
        for (profile in BufferProfile.entries) {
            val normal = BufferProfiles.valuesFor(profile)
            assertEquals(normal, BufferProfiles.valuesFor(profile, lowRam = false))
            assertEquals(normal.copy(targetBufferBytes = BufferProfiles.valuesFor(profile, lowRam = true).targetBufferBytes),
                BufferProfiles.valuesFor(profile, lowRam = true))
            assertTrue(BufferProfiles.valuesFor(profile, lowRam = true).targetBufferBytes < normal.targetBufferBytes)
        }
    }

    @Test
    fun `profiles are ordered from fastest start to most buffer`() {
        val (fast, balanced, stable) = BufferProfile.entries.map(BufferProfiles::valuesFor)
        assertTrue(fast.bufferForPlaybackMs < balanced.bufferForPlaybackMs && balanced.bufferForPlaybackMs < stable.bufferForPlaybackMs)
        assertTrue(fast.maxBufferMs < balanced.maxBufferMs && balanced.maxBufferMs < stable.maxBufferMs)
    }

    private val timeline = FakeTimeline()

    private fun params(bufferedMs: Long, rebuffering: Boolean = false) = LoadControl.Parameters(
        PlayerId.UNSET,
        timeline,
        MediaSource.MediaPeriodId(timeline.getUidOfPeriod(0)),
        /* playbackPositionUs = */ 0,
        /* bufferedDurationUs = */ bufferedMs * 1000,
        /* playbackSpeed = */ 1f,
        /* playWhenReady = */ true,
        rebuffering,
        /* targetLiveOffsetUs = */ C.TIME_UNSET,
        /* lastRebufferRealtimeMs = */ C.TIME_UNSET,
    )

    @Test
    fun `profile change applies only when the player prepares again`() {
        val control = SwitchableLoadControl(BufferProfile.BALANCED)
        control.onPrepared(PlayerId.UNSET)
        assertFalse("BALANCED needs 1000 ms to start", control.shouldStartPlayback(params(bufferedMs = 600)))

        control.requestProfile(BufferProfile.FAST_START)
        assertEquals(BufferProfile.BALANCED, control.activeProfile)
        assertFalse(control.shouldStartPlayback(params(bufferedMs = 600)))

        control.onStopped(PlayerId.UNSET)
        assertEquals("still BALANCED until prepared", BufferProfile.BALANCED, control.activeProfile)
        control.onPrepared(PlayerId.UNSET)
        assertEquals(BufferProfile.FAST_START, control.activeProfile)
        assertTrue("FAST_START starts at 500 ms", control.shouldStartPlayback(params(bufferedMs = 600)))
        assertFalse("after rebuffer FAST_START needs 1500 ms", control.shouldStartPlayback(params(600, rebuffering = true)))
    }

    /** Buffers [mib] MiB through the allocator the player gets, then asks the load control. */
    private fun withBuffered(control: SwitchableLoadControl, mib: Int, ask: (SwitchableLoadControl) -> Boolean): Boolean {
        control.onPrepared(PlayerId.UNSET)
        val allocator = control.getAllocator(PlayerId.UNSET)
        repeat(mib * 1024 * 1024 / allocator.individualAllocationLength) { allocator.allocate() }
        return ask(control)
    }

    @Test
    fun `memory cap stops loading even below the minimum duration`() {
        // Regression: Media3 1.11 counts bytes per player via DefaultLoadControl's own allocator, which the player
        // never used, so no cap applied before. 5 s buffered is below every profile's minimum duration.
        val loading = { c: SwitchableLoadControl -> c.shouldContinueLoading(params(bufferedMs = 5_000)) }
        assertTrue("BALANCED keeps loading at 17 MiB", withBuffered(SwitchableLoadControl(BufferProfile.BALANCED), 17, loading))
        assertFalse("BALANCED stops at 40 MiB", withBuffered(SwitchableLoadControl(BufferProfile.BALANCED), 41, loading))
        assertFalse("low-RAM BALANCED stops at 16 MiB", withBuffered(SwitchableLoadControl(BufferProfile.BALANCED, lowRam = true), 17, loading))
    }

    @Test
    fun `a full buffer lets playback start`() {
        // As in DefaultLoadControl: when memory is full, playback may start below the start threshold (no deadlock).
        val start = { c: SwitchableLoadControl -> c.shouldStartPlayback(params(bufferedMs = 300)) }
        assertFalse(withBuffered(SwitchableLoadControl(BufferProfile.STABLE, lowRam = true), 1, start))
        assertTrue(withBuffered(SwitchableLoadControl(BufferProfile.STABLE, lowRam = true), 25, start))
    }

    @Test
    fun `memory cap follows the profile applied at prepare`() {
        val control = SwitchableLoadControl(BufferProfile.STABLE)
        control.requestProfile(BufferProfile.FAST_START)
        assertFalse("FAST_START caps at 24 MiB", withBuffered(control, 25) { it.shouldContinueLoading(params(bufferedMs = 5_000)) })
    }

    @Test
    fun `allocator is shared across profiles`() {
        val control = SwitchableLoadControl(BufferProfile.STABLE)
        val before = control.getAllocator(PlayerId.UNSET)
        control.requestProfile(BufferProfile.FAST_START)
        control.onPrepared(PlayerId.UNSET)
        assertSame(before, control.getAllocator(PlayerId.UNSET))
        assertEquals(0L, control.getBackBufferDurationUs(PlayerId.UNSET))
    }
}
