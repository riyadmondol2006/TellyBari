package com.riyadm.tellybari.core.playback

import com.riyadm.tellybari.core.model.FailureKind

/** Where we are with the current channel when a failure arrives. */
internal data class StreamProgress(
    /** 0-based index into the request's streams. */
    val streamIndex: Int,
    val streamCount: Int,
    /** Automatic retries of this stream already used during start-up. */
    val retriesUsed: Int,
    /** True once this stream rendered media (first frame / audio) for the current request. */
    val hasStarted: Boolean,
    /** Mid-playback reconnects of this stream already used since the last stable period. */
    val reconnectsUsed: Int,
    /** Behind-live-window recoveries of this stream since the last stable period. */
    val liveWindowRecoveries: Int,
)

internal sealed interface RecoveryDecision {
    /** Seek to the live edge and prepare again. Not counted as a failure. */
    data object RecoverLiveWindow : RecoveryDecision

    /** Start-up failure: try the same stream again after [delayMs]. */
    data class RetrySameStream(val delayMs: Long) : RecoveryDecision

    /** Mid-playback failure: re-open the same stream after [delayMs]. */
    data class Reconnect(val delayMs: Long) : RecoveryDecision

    /** Give up on this stream; report failure; open stream [index] immediately. */
    data class NextStream(val index: Int) : RecoveryDecision

    /** Nothing left to try. */
    data class Fail(val kind: FailureKind) : RecoveryDecision
}

/**
 * The bounded retry / fallback rules. Pure: no clocks, no player, no coroutines.
 *
 * Start-up (before first frame):
 *  - NO_NETWORK -> Fail immediately (the UI offers Retry; the app retries when connectivity returns).
 *  - retryable kinds -> retry the same stream up to `maxAutoRetries` times ([startRetryDelaysMs] backoff),
 *    then the next stream.
 *  - non-retryable kinds (404/410/DNS, 401/403/451, unsupported) -> next stream at once.
 *  - after the last stream -> Fail with the last kind.
 *
 * Mid-playback (after first frame):
 *  - behind live window -> seek to live edge, at most [maxLiveWindowRecoveries] times per stable period.
 *  - UNSUPPORTED -> next stream (re-opening the same bytes cannot help).
 *  - anything else -> reconnect with [reconnectDelaysMs] backoff (1 s, 3 s, 6 s), then next stream, then Fail.
 *
 * Budgets reset only after a stable period (see ExoPlaybackController.STABLE_PLAYBACK_MS), so a stream that keeps
 * dying right after starting cannot loop forever.
 */
internal class RecoveryPolicy(
    maxAutoRetries: Int,
    private val startRetryDelaysMs: List<Long> = DEFAULT_START_RETRY_DELAYS_MS,
    private val reconnectDelaysMs: List<Long> = DEFAULT_RECONNECT_DELAYS_MS,
    private val maxLiveWindowRecoveries: Int = DEFAULT_MAX_LIVE_WINDOW_RECOVERIES,
) {
    val maxAutoRetries: Int = maxAutoRetries.coerceIn(0, MAX_AUTO_RETRIES_CAP)

    fun decide(failure: Classification, progress: StreamProgress): RecoveryDecision {
        if (failure.kind == FailureKind.NO_NETWORK) return RecoveryDecision.Fail(FailureKind.NO_NETWORK)

        if (failure.behindLiveWindow && progress.liveWindowRecoveries < maxLiveWindowRecoveries) {
            return RecoveryDecision.RecoverLiveWindow
        }

        if (progress.hasStarted) {
            if (failure.kind != FailureKind.UNSUPPORTED && progress.reconnectsUsed < reconnectDelaysMs.size) {
                return RecoveryDecision.Reconnect(reconnectDelaysMs[progress.reconnectsUsed])
            }
            return nextOrFail(failure, progress)
        }

        if (failure.retryable && progress.retriesUsed < maxAutoRetries) {
            val delay = startRetryDelaysMs[progress.retriesUsed.coerceAtMost(startRetryDelaysMs.lastIndex)]
            return RecoveryDecision.RetrySameStream(delay)
        }
        return nextOrFail(failure, progress)
    }

    private fun nextOrFail(failure: Classification, progress: StreamProgress): RecoveryDecision =
        if (progress.streamIndex + 1 < progress.streamCount) {
            RecoveryDecision.NextStream(progress.streamIndex + 1)
        } else {
            RecoveryDecision.Fail(failure.kind)
        }

    companion object {
        const val MAX_AUTO_RETRIES_CAP = 5
        val DEFAULT_START_RETRY_DELAYS_MS = listOf(500L, 1_500L, 3_000L)
        val DEFAULT_RECONNECT_DELAYS_MS = listOf(1_000L, 3_000L, 6_000L)
        const val DEFAULT_MAX_LIVE_WINDOW_RECOVERIES = 3
    }
}
