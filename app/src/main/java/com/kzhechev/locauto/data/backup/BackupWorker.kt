package com.kzhechev.locauto.data.backup

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kzhechev.locauto.data.repo.AppSettings
import com.kzhechev.locauto.data.repo.BackupFrequency
import com.kzhechev.locauto.reminders.Notifier
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@HiltWorker
class BackupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val backups: BackupManager,
    private val notifier: Notifier,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val error = backups.backupToTarget()
        return when {
            error == null -> {
                notifier.cancelBackupFailed()
                Result.success()
            }
            error != BackupError.PERMISSION_LOST && runAttemptCount < MAX_RETRIES -> Result.retry()
            else -> {
                notifier.backupFailed(error)
                Result.failure() // Periodic work still runs again next period.
            }
        }
    }

    private companion object {
        const val MAX_RETRIES = 3
    }
}

@Singleton
class BackupScheduler @Inject constructor(@param:ApplicationContext private val context: Context) {
    fun apply(settings: AppSettings) {
        val work = WorkManager.getInstance(context)
        if (settings.backupTarget == null || settings.backupFrequency == BackupFrequency.OFF) {
            work.cancelUniqueWork(NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<BackupWorker>(settings.backupFrequency.days, TimeUnit.DAYS)
            // Choosing a target already makes a backup; without the delay a second one would follow at once.
            .setInitialDelay(settings.backupFrequency.days, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private companion object {
        const val NAME = "auto-backup"
    }
}
