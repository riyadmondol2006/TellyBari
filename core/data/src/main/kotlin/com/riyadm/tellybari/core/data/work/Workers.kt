package com.riyadm.tellybari.core.data.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.data.reminders.ReminderNotifier
import com.riyadm.tellybari.core.model.EpgRepository
import com.riyadm.tellybari.core.model.PlaylistRepository
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.RefreshResult
import java.util.concurrent.TimeUnit

/** WorkManager-backed [BackgroundScheduler]. [workManager] is resolved lazily (the app initialises WorkManager on demand). */
class WorkManagerScheduler(private val workManager: () -> WorkManager) : BackgroundScheduler {

    private val networkConstraint = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    override fun schedulePlaylistRefresh(intervalHours: Int) {
        val request = PeriodicWorkRequestBuilder<PlaylistRefreshWorker>(intervalHours.toLong().coerceAtLeast(6), TimeUnit.HOURS)
            .setConstraints(networkConstraint)
            .setInitialDelay(intervalHours.toLong().coerceAtLeast(6), TimeUnit.HOURS)
            .build()
        workManager().enqueueUniquePeriodicWork(PLAYLIST_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    override fun scheduleEpgRefresh(intervalHours: Int, enabled: Boolean) {
        if (!enabled) {
            workManager().cancelUniqueWork(EPG_WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<EpgRefreshWorker>(intervalHours.toLong().coerceAtLeast(6), TimeUnit.HOURS)
            .setConstraints(networkConstraint)
            .setInitialDelay(intervalHours.toLong().coerceAtLeast(6), TimeUnit.HOURS)
            .build()
        workManager().enqueueUniquePeriodicWork(EPG_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    override fun scheduleReminder(programId: Long, delayMillis: Long) {
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delayMillis.coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(ReminderWorker.KEY_PROGRAM_ID to programId))
            .build()
        workManager().enqueueUniqueWork(reminderWorkName(programId), ExistingWorkPolicy.REPLACE, request)
    }

    override fun cancelReminder(programId: Long) {
        workManager().cancelUniqueWork(reminderWorkName(programId))
    }

    companion object {
        const val PLAYLIST_WORK = "tellybari-playlist-refresh"
        const val EPG_WORK = "tellybari-epg-refresh"
        fun reminderWorkName(programId: Long) = "tellybari-reminder-$programId"
    }
}

class PlaylistRefreshWorker(
    context: Context,
    params: WorkerParameters,
    private val playlists: PlaylistRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = playlists.refresh().toWorkResult(runAttemptCount)
}

class EpgRefreshWorker(
    context: Context,
    params: WorkerParameters,
    private val epg: EpgRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = epg.refresh().toWorkResult(runAttemptCount)
}

/** Retries only transient failures, a few times; content/HTTP errors wait for the next period. */
private fun RefreshResult.toWorkResult(attempt: Int): ListenableWorker.Result = when (this) {
    is RefreshResult.Failed -> if ((reason == RefreshFailure.IO_ERROR || reason == RefreshFailure.NO_NETWORK) && attempt < 3) {
        ListenableWorker.Result.retry()
    } else {
        ListenableWorker.Result.success()
    }
    else -> ListenableWorker.Result.success()
}

class ReminderWorker(
    context: Context,
    params: WorkerParameters,
    private val db: TellyBariDatabase,
    private val notifier: ReminderNotifier,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val programId = inputData.getLong(KEY_PROGRAM_ID, Long.MIN_VALUE)
        if (programId == Long.MIN_VALUE) return Result.success()
        val reminder = db.reminderDao().get(programId) ?: return Result.success()
        // Posting is skipped silently when notifications are not permitted; the reminder is consumed either way.
        notifier.post(reminder)
        db.reminderDao().delete(programId)
        return Result.success()
    }

    companion object {
        const val KEY_PROGRAM_ID = "program_id"
    }
}

/** Creates TellyBari workers with explicit dependencies. Returns null for other workers (default factory then). */
class TellyBariWorkerFactory(
    private val playlists: () -> PlaylistRepository,
    private val epg: () -> EpgRepository,
    private val db: () -> TellyBariDatabase,
    private val notifier: () -> ReminderNotifier,
) : WorkerFactory() {
    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? =
        when (workerClassName) {
            PlaylistRefreshWorker::class.java.name -> PlaylistRefreshWorker(appContext, workerParameters, playlists())
            EpgRefreshWorker::class.java.name -> EpgRefreshWorker(appContext, workerParameters, epg())
            ReminderWorker::class.java.name -> ReminderWorker(appContext, workerParameters, db(), notifier())
            else -> null
        }
}
