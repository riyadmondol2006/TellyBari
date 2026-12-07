package com.riyadm.tellybari.core.data

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.riyadm.tellybari.core.data.reminders.DefaultReminderRepository
import com.riyadm.tellybari.core.data.reminders.ReminderNotifier
import com.riyadm.tellybari.core.data.work.EpgRefreshWorker
import com.riyadm.tellybari.core.data.work.PlaylistRefreshWorker
import com.riyadm.tellybari.core.data.work.ReminderWorker
import com.riyadm.tellybari.core.data.work.TellyBariWorkerFactory
import com.riyadm.tellybari.core.data.work.WorkManagerScheduler
import com.riyadm.tellybari.core.model.Program
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File

@RunWith(RobolectricTestRunner::class)
class PlatformIntegrationTest {
    private val env = TestEnv()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() = env.close()

    private suspend fun importOne(): com.riyadm.tellybari.core.model.Channel {
        env.server.enqueue(ok(m3u(listOf(E("SomoyTV.bd@SD", "Somoy TV", "https://s.example/somoy.m3u8", "News")))))
        env.playlists.refresh()
        return env.channels.getChannelByKey("somoytv.bd")!!
    }

    @Test
    fun schemaIsExportedAndForeignKeysAreEnforced() = runBlocking {
        val schema = File("schemas/com.riyadm.tellybari.core.data.db.TellyBariDatabase/1.json")
        assertTrue("exported Room schema missing at ${schema.absolutePath}", schema.isFile)
        val text = schema.readText()
        for (table in listOf("channels", "streams", "channel_categories", "channel_languages", "channel_numbers", "channel_prefs",
            "favorite_groups", "favorite_items", "history", "programs", "reminders", "playlist_sources", "epg_sources")) {
            assertTrue("table $table missing", text.contains("\"tableName\": \"$table\""))
        }
        assertTrue(text.contains("index_programs_channel_id_start_ms"))

        val channel = importOne()
        // Cascade: deleting a channel row removes its streams.
        env.db.openHelper.writableDatabase.execSQL("DELETE FROM channels WHERE id = ${channel.id}")
        assertEquals(0, env.db.streamDao().forChannel(channel.id).size)
        // Seeded rows always exist.
        assertNotNull(env.db.favoriteDao().group(1))
        assertNotNull(env.db.sourceDao().playlist(1))
    }

    @Test
    fun remindersScheduleCancelAndNotify() = runBlocking {
        val channel = importOne()
        val reminders = DefaultReminderRepository(env.db, env.scheduler, env.clock)
        val start = env.clock.now + 60 * 60_000L
        val program = Program(id = 4242, channelId = channel.id, title = "Evening News", startMillis = start, endMillis = start + 1_800_000)
        reminders.setReminder(program, channel)
        assertEquals("reminder:4242:${60 * 60_000L - 2 * 60_000L}", env.scheduler.calls.last())
        assertEquals(listOf("Evening News"), reminders.observeReminders().first().map { it.title })
        // Programs in the past are ignored.
        reminders.setReminder(program.copy(id = 1, startMillis = env.clock.now - 1), channel)
        assertEquals(1, reminders.observeReminders().first().size)

        // The worker posts a notification that opens the app with the channel key. A library test has no launcher
        // activity, so register one like the app's manifest does.
        val app = context as Application
        val launcher = ComponentName(context.packageName, "com.riyadm.tellybari.MainActivity")
        shadowOf(context.packageManager).addActivityIfNotPresent(launcher)
        shadowOf(context.packageManager).addIntentFilterForActivity(
            launcher,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val factory = TellyBariWorkerFactory({ env.playlists }, { env.epg }, { env.db }, { ReminderNotifier(context) })
        val worker = TestListenableWorkerBuilder<ReminderWorker>(context)
            .setWorkerFactory(factory)
            .setInputData(workDataOf(ReminderWorker.KEY_PROGRAM_ID to 4242L))
            .build()
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        val manager = context.getSystemService(NotificationManager::class.java)
        val posted = shadowOf(manager).allNotifications.single()
        val intent = shadowOf(posted.contentIntent).savedIntent
        assertEquals(ReminderNotifier.ACTION_PLAY_CHANNEL, intent.action)
        assertEquals("somoytv.bd", intent.getStringExtra(ReminderNotifier.EXTRA_CHANNEL_KEY))
        assertNotNull(manager.getNotificationChannel(ReminderNotifier.CHANNEL_ID))
        // Consumed after firing.
        assertEquals(0, reminders.observeReminders().first().size)

        // Without permission nothing is posted (and nothing crashes).
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        reminders.setReminder(program.copy(id = 7), channel)
        val second = TestListenableWorkerBuilder<ReminderWorker>(context)
            .setWorkerFactory(factory)
            .setInputData(workDataOf(ReminderWorker.KEY_PROGRAM_ID to 7L))
            .build()
        assertEquals(ListenableWorker.Result.success(), second.doWork())
        assertEquals(1, shadowOf(manager).allNotifications.size)

        reminders.setReminder(program.copy(id = 8), channel)
        reminders.cancelReminder(8)
        assertEquals("cancel:8", env.scheduler.calls.last())
        assertFalse(reminders.observeReminders().first().any { it.programId == 8L })
    }

    @Test
    fun workManagerSchedulingAndWorkerFactory() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())
        val workManager = WorkManager.getInstance(context)
        val scheduler = WorkManagerScheduler { workManager }
        scheduler.schedulePlaylistRefresh(24)
        scheduler.scheduleEpgRefresh(12, enabled = true)
        scheduler.scheduleReminder(5, 60_000)
        assertEquals(WorkInfo.State.ENQUEUED, workManager.getWorkInfosForUniqueWork(WorkManagerScheduler.PLAYLIST_WORK).get().single().state)
        assertEquals(WorkInfo.State.ENQUEUED, workManager.getWorkInfosForUniqueWork(WorkManagerScheduler.EPG_WORK).get().single().state)
        assertEquals(1, workManager.getWorkInfosForUniqueWork(WorkManagerScheduler.reminderWorkName(5)).get().size)
        scheduler.scheduleEpgRefresh(12, enabled = false)
        assertEquals(WorkInfo.State.CANCELLED, workManager.getWorkInfosForUniqueWork(WorkManagerScheduler.EPG_WORK).get().single().state)
        scheduler.cancelReminder(5)
        assertEquals(WorkInfo.State.CANCELLED, workManager.getWorkInfosForUniqueWork(WorkManagerScheduler.reminderWorkName(5)).get().single().state)

        val factory = TellyBariWorkerFactory({ env.playlists }, { env.epg }, { env.db }, { ReminderNotifier(context) })
        // build() fails if the factory cannot create the worker.
        assertEquals(PlaylistRefreshWorker::class.java, TestListenableWorkerBuilder<PlaylistRefreshWorker>(context).setWorkerFactory(factory).build().javaClass)
        assertEquals(EpgRefreshWorker::class.java, TestListenableWorkerBuilder<EpgRefreshWorker>(context).setWorkerFactory(factory).build().javaClass)
    }

    @Test
    fun playlistWorkerRunsARefresh() = runBlocking {
        env.server.enqueue(ok(m3u(listOf(E("A.us@SD", "Alpha", "https://s.example/a.m3u8")))))
        val factory = TellyBariWorkerFactory({ env.playlists }, { env.epg }, { env.db }, { ReminderNotifier(context) })
        val worker = TestListenableWorkerBuilder<PlaylistRefreshWorker>(context).setWorkerFactory(factory).build()
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertEquals(1, env.channels.count())
    }

    @Test
    fun dataContainerWiresEverything() {
        val container = DataContainer(context, env.scope)
        assertNotNull(container.channelRepository)
        assertNotNull(container.playlistRepository)
        assertNotNull(container.epgRepository)
        assertNotNull(container.favoritesRepository)
        assertNotNull(container.historyRepository)
        assertNotNull(container.settingsRepository)
        assertNotNull(container.reminderRepository)
        assertNotNull(container.backupRepository)
        assertNotNull(container.networkMonitor)
        assertNotNull(container.streamHealthReporter)
        assertNotNull(container.okHttpClient)
        val worker = TestListenableWorkerBuilder<ReminderWorker>(context).setWorkerFactory(container.workerFactory).build()
        assertEquals(ReminderWorker::class.java, worker.javaClass)
        container.database.close()
    }
}
