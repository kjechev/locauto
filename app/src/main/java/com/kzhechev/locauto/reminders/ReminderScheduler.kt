package com.kzhechev.locauto.reminders

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

interface ReminderScheduler {
    /** Re-evaluates reminders after the data changed. */
    fun checkNow()
    fun scheduleDaily()
}

@Singleton
class WorkReminderScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ReminderScheduler {
    override fun checkNow() {
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInputData(Data.Builder().putBoolean(ReminderWorker.AFTER_CHANGE, true).build())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("reminder-check", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    override fun scheduleDaily() {
        val now = ZonedDateTime.now()
        var next = now.with(LocalTime.of(9, 0))
        if (!next.isAfter(now)) next = next.plusDays(1)
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(Duration.ofDays(1))
            .setInitialDelay(Duration.between(now, next))
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork("reminder-daily", ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
