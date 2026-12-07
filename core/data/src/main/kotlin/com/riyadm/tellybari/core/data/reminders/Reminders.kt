package com.riyadm.tellybari.core.data.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.riyadm.tellybari.core.data.Clock
import com.riyadm.tellybari.core.data.R
import com.riyadm.tellybari.core.data.db.ReminderEntity
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.data.work.BackgroundScheduler
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.Program
import com.riyadm.tellybari.core.model.ProgramReminder
import com.riyadm.tellybari.core.model.ReminderRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Date

class DefaultReminderRepository(
    private val db: TellyBariDatabase,
    private val scheduler: BackgroundScheduler,
    private val clock: Clock,
    /** How long before the start the notification fires. */
    private val leadMillis: Long = DEFAULT_LEAD_MILLIS,
) : ReminderRepository {

    override fun observeReminders(): Flow<List<ProgramReminder>> = db.reminderDao().observeAll().map { list ->
        list.map { ProgramReminder(it.programId, it.channelId, it.title, it.startMs) }
    }

    override suspend fun setReminder(program: Program, channel: Channel) {
        val now = clock.nowMillis()
        if (program.startMillis <= now) return
        db.reminderDao().upsert(
            ReminderEntity(
                programId = program.id,
                channelId = channel.id,
                channelKey = channel.key,
                channelName = channel.name,
                title = program.title,
                startMs = program.startMillis,
                createdAt = now,
            ),
        )
        scheduler.scheduleReminder(program.id, (program.startMillis - leadMillis - now).coerceAtLeast(0))
    }

    override suspend fun cancelReminder(programId: Long) {
        db.reminderDao().delete(programId)
        scheduler.cancelReminder(programId)
    }

    companion object {
        const val DEFAULT_LEAD_MILLIS = 2 * 60_000L
    }
}

/** Posts reminder notifications. Opening one launches the app with [ACTION_PLAY_CHANNEL] + [EXTRA_CHANNEL_KEY]. */
class ReminderNotifier(private val context: Context) {

    fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Returns false when notifications are not permitted (nothing is posted then). */
    fun post(reminder: ReminderEntity): Boolean {
        if (!canPost()) return false
        ensureChannel()
        val pm = context.packageManager
        val launch = pm.getLaunchIntentForPackage(context.packageName)
            ?: pm.getLeanbackLaunchIntentForPackage(context.packageName)
            ?: return false
        val intent = Intent(launch).apply {
            action = ACTION_PLAY_CHANNEL
            putExtra(EXTRA_CHANNEL_KEY, reminder.channelKey)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context,
            reminder.programId.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val time = DateFormat.getTimeFormat(context).format(Date(reminder.startMs))
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tellybari)
            .setContentTitle(reminder.title)
            .setContentText(context.getString(R.string.reminder_notification_text, time, reminder.channelName))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        // Checked again right before posting (permission can be revoked at any time; also lets lint verify it).
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return try {
            NotificationManagerCompat.from(context).notify(reminder.programId.hashCode(), notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.reminder_channel_description) }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "program_reminders"
        const val ACTION_PLAY_CHANNEL = "com.riyadm.tellybari.action.PLAY_CHANNEL"
        const val EXTRA_CHANNEL_KEY = "channel_key"
    }
}
