package com.deskcal.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.deskcal.DeskCalApp

class SyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val container = (applicationContext as DeskCalApp).container
            container.repository.syncNow()
            container.reminderScheduler.scheduleNext()
            Result.success()
        } catch (_: Exception) {
            Result.success()
        }
    }
}
