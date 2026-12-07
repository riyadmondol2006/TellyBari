package com.riyadm.tellybari.core.playback

import com.riyadm.tellybari.core.model.FailureKind
import org.junit.Assert.assertEquals
import org.junit.Test

class RecoveryPolicyTest {
    private val policy = RecoveryPolicy(maxAutoRetries = 1)

    private fun failure(kind: FailureKind, retryable: Boolean, blw: Boolean = false) =
        Classification(kind, retryable, "test", behindLiveWindow = blw)

    private fun starting(index: Int = 0, count: Int = 3, retries: Int = 0) =
        StreamProgress(index, count, retries, hasStarted = false, reconnectsUsed = 0, liveWindowRecoveries = 0)

    private fun playing(index: Int = 0, count: Int = 2, reconnects: Int = 0, blw: Int = 0) =
        StreamProgress(index, count, retriesUsed = 0, hasStarted = true, reconnectsUsed = reconnects, liveWindowRecoveries = blw)

    @Test
    fun `retryable start failure retries same stream then moves on`() {
        val timeout = failure(FailureKind.TIMEOUT, retryable = true)
        assertEquals(RecoveryDecision.RetrySameStream(500), policy.decide(timeout, starting(retries = 0)))
        assertEquals(RecoveryDecision.NextStream(1), policy.decide(timeout, starting(retries = 1)))
    }

    @Test
    fun `non retryable start failure jumps to next stream immediately`() {
        for (kind in listOf(FailureKind.NOT_FOUND, FailureKind.FORBIDDEN, FailureKind.UNSUPPORTED)) {
            assertEquals(RecoveryDecision.NextStream(1), policy.decide(failure(kind, retryable = false), starting()))
        }
    }

    @Test
    fun `last stream failure fails with its kind`() {
        assertEquals(
            RecoveryDecision.Fail(FailureKind.FORBIDDEN),
            policy.decide(failure(FailureKind.FORBIDDEN, false), starting(index = 2, count = 3)),
        )
        assertEquals(
            RecoveryDecision.Fail(FailureKind.SERVER_ERROR),
            policy.decide(failure(FailureKind.SERVER_ERROR, true), starting(index = 0, count = 1, retries = 1)),
        )
    }

    @Test
    fun `no network fails at once and never walks the stream list`() {
        val offline = failure(FailureKind.NO_NETWORK, retryable = false)
        assertEquals(RecoveryDecision.Fail(FailureKind.NO_NETWORK), policy.decide(offline, starting(index = 0, count = 5)))
        assertEquals(RecoveryDecision.Fail(FailureKind.NO_NETWORK), policy.decide(offline, playing()))
    }

    @Test
    fun `retry backoff grows and is capped`() {
        val p = RecoveryPolicy(maxAutoRetries = 5)
        val t = failure(FailureKind.TIMEOUT, true)
        val delays = (0 until 5).map { (p.decide(t, starting(retries = it)) as RecoveryDecision.RetrySameStream).delayMs }
        assertEquals(listOf(500L, 1_500L, 3_000L, 3_000L, 3_000L), delays)
        assertEquals(RecoveryDecision.NextStream(1), p.decide(t, starting(retries = 5)))
    }

    @Test
    fun `max auto retries is clamped`() {
        assertEquals(0, RecoveryPolicy(-3).maxAutoRetries)
        assertEquals(RecoveryPolicy.MAX_AUTO_RETRIES_CAP, RecoveryPolicy(1_000).maxAutoRetries)
        assertEquals(
            RecoveryDecision.NextStream(1),
            RecoveryPolicy(0).decide(failure(FailureKind.TIMEOUT, true), starting()),
        )
    }

    @Test
    fun `mid playback failures reconnect 1s 3s 6s then next stream then fail`() {
        val err = failure(FailureKind.SERVER_ERROR, true)
        assertEquals(RecoveryDecision.Reconnect(1_000), policy.decide(err, playing(reconnects = 0)))
        assertEquals(RecoveryDecision.Reconnect(3_000), policy.decide(err, playing(reconnects = 1)))
        assertEquals(RecoveryDecision.Reconnect(6_000), policy.decide(err, playing(reconnects = 2)))
        assertEquals(RecoveryDecision.NextStream(1), policy.decide(err, playing(index = 0, reconnects = 3)))
        assertEquals(RecoveryDecision.Fail(FailureKind.SERVER_ERROR), policy.decide(err, playing(index = 1, reconnects = 3)))
    }

    @Test
    fun `mid playback forbidden still reconnects but unsupported moves on`() {
        assertEquals(RecoveryDecision.Reconnect(1_000), policy.decide(failure(FailureKind.FORBIDDEN, false), playing()))
        assertEquals(RecoveryDecision.NextStream(1), policy.decide(failure(FailureKind.UNSUPPORTED, false), playing()))
    }

    @Test
    fun `behind live window recovers a bounded number of times`() {
        val blw = failure(FailureKind.SERVER_ERROR, true, blw = true)
        assertEquals(RecoveryDecision.RecoverLiveWindow, policy.decide(blw, playing(blw = 0)))
        assertEquals(RecoveryDecision.RecoverLiveWindow, policy.decide(blw, starting()))
        assertEquals(RecoveryDecision.RecoverLiveWindow, policy.decide(blw, playing(blw = 2)))
        assertEquals(RecoveryDecision.Reconnect(1_000), policy.decide(blw, playing(blw = 3)))
    }

    @Test
    fun `every path terminates within a bounded number of decisions`() {
        // Simulate a channel whose every stream always fails retryably during start-up.
        val p = RecoveryPolicy(maxAutoRetries = 2)
        var progress = starting(index = 0, count = 4, retries = 0)
        var steps = 0
        while (true) {
            steps++
            when (val d = p.decide(failure(FailureKind.TIMEOUT, true), progress)) {
                is RecoveryDecision.RetrySameStream -> progress = progress.copy(retriesUsed = progress.retriesUsed + 1)
                is RecoveryDecision.NextStream -> progress = starting(index = d.index, count = 4)
                is RecoveryDecision.Fail -> break
                else -> error("unexpected $d")
            }
            check(steps < 100)
        }
        assertEquals(4 * 3, steps) // 4 streams x (1 try + 2 retries)
    }
}
