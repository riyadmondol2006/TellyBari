package com.riyadm.tellybari.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/**
 * Loader-level retries inside Media3 (per manifest/segment request), below our own stream-level policy.
 *
 * Media3's default retries every load 3 times (6 for progressive live) with 1–5 s delays, which hides a dead
 * stream for many seconds. We keep a little resilience for single bad segments but fail fast on errors that a
 * retry cannot fix:
 *  - HTTP 4xx except 408/429 -> no loader retry (403/404 surface at once so we can switch stream).
 *  - everything else -> at most [MIN_RETRIES] retries, 500 ms / 1000 ms apart.
 * Track/variant exclusion (HLS multi-variant fallback) is inherited unchanged.
 */
@OptIn(UnstableApi::class)
internal class FastFailLoadErrorPolicy : DefaultLoadErrorHandlingPolicy(MIN_RETRIES) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val error = loadErrorInfo.exception
        if (error is HttpDataSource.InvalidResponseCodeException &&
            error.responseCode in 400..499 && error.responseCode != 408 && error.responseCode != 429
        ) {
            return C.TIME_UNSET
        }
        val defaultDelay = super.getRetryDelayMsFor(loadErrorInfo)
        if (defaultDelay == C.TIME_UNSET) return C.TIME_UNSET
        return (RETRY_STEP_MS * loadErrorInfo.errorCount).coerceAtMost(MAX_RETRY_DELAY_MS)
    }

    companion object {
        const val MIN_RETRIES = 2
        const val RETRY_STEP_MS = 500L
        const val MAX_RETRY_DELAY_MS = 1_000L
    }
}

/** No retries at all: for links that may be used up by the first request. */
@OptIn(UnstableApi::class)
internal object SingleUseLinkPolicy : DefaultLoadErrorHandlingPolicy(0) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long = C.TIME_UNSET
}
