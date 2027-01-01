package com.deskcal.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.deskcal.MainActivity
import com.deskcal.data.SettingsRepository
import com.deskcal.data.db.AppDatabase
import com.deskcal.util.Clock
import com.deskcal.week.OccurrenceLike
import com.deskcal.week.TimeFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class ReminderScheduler(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val clock: Clock,
    private val scope: CoroutineScope,
) {

    fun scheduleNext() {
        val minutes = settings.settingsFlow.value.reminderMinutesBefore
        val workManager = WorkManager.getInstance(context)
        if (minutes <= 0) {
            workManager.cancelUniqueWork(REMINDER_WORK)
            return
        }
        scope.launch {
            val now = clock.now()
            val rows = db.occurrenceDao().upcoming(now, now + 14L * 24 * 60 * 60 * 1000)
            val occurrences = rows.map {
                OccurrenceLike(
                    uid = it.eventUid,
                    title = it.title,
                    location = it.location,
                    description = it.description,
                    startMillis = it.startMillis,
                    endMillis = it.endMillis,
                    allDay = it.allDay,
                    calendarColor = it.calendarColor,
                )
            }
            val plan = nextReminder(occurrences, now, minutes.toLong())
            if (plan == null) {
                // No upcoming event: drop a pending reminder left over from a deleted
                // or moved event instead of firing it for something that is gone.
                workManager.cancelUniqueWork(REMINDER_WORK)
                return@launch
            }
            val delay = (plan.fireAtMillis - now).coerceAtLeast(0L)
            val work = OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setInputData(
                    workDataOf(
                        "uid" to plan.eventUid,
                        "title" to plan.title,
                        "start" to plan.startMillis,
                    )
                )
                .build()
            workManager.enqueueUniqueWork(REMINDER_WORK, ExistingWorkPolicy.REPLACE, work)
        }
    }

    companion object {
        const val REMINDER_WORK = "deskcal_reminder"
    }
}

class ReminderWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val title = inputData.getString("title") ?: "Event"
        val start = inputData.getLong("start", 0L)
        val container = (applicationContext as com.deskcal.DeskCalApp).container
        showNotification(title, start, container.settings.settingsFlow.value.timeFormat24h)
        container.reminderScheduler.scheduleNext()
        return Result.success()
    }

    private fun showNotification(title: String, start: Long, hour24: Boolean) {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Event reminders", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val intent = Intent(applicationContext, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            applicationContext,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(com.deskcal.R.drawable.ic_launcher)
            .setContentTitle("Upcoming: $title")
            .setContentText("Starts at ${TimeFormat.time(start, hour24)}")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        // Include the start so two events with the same title do not overwrite each other.
        nm.notify((title + start).hashCode(), notification)
    }

    companion object {
        const val CHANNEL_ID = "reminders"
    }
}
