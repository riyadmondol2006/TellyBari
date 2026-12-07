package com.riyadm.tellybari.core.data.work

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/** Everything the repositories need from WorkManager; abstracted so repository tests run without it. */
interface BackgroundScheduler {
    fun schedulePlaylistRefresh(intervalHours: Int)

    /** [enabled] false cancels the periodic guide refresh. */
    fun scheduleEpgRefresh(intervalHours: Int, enabled: Boolean)

    fun scheduleReminder(programId: Long, delayMillis: Long)

    fun cancelReminder(programId: Long)
}

/**
 * Runs one [block] at a time in [scope]; concurrent callers share the running call's result. Because the work runs
 * in [scope], a caller being cancelled (e.g. a screen closing) does not abort a refresh half-way.
 */
internal class SingleFlight<T>(private val scope: CoroutineScope) {
    private val lock = Any()
    private var running: Deferred<T>? = null

    suspend fun run(block: suspend () -> T): T {
        val deferred = synchronized(lock) {
            running?.takeIf { it.isActive } ?: scope.async { block() }.also { running = it }
        }
        return deferred.await()
    }
}
