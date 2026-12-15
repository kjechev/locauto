package com.kzhechev.locauto

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.kzhechev.locauto.data.backup.BackupScheduler
import com.kzhechev.locauto.data.repo.SettingsRepository
import com.kzhechev.locauto.reminders.Notifier
import com.kzhechev.locauto.reminders.ReminderScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class LocAutoApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var reminderScheduler: ReminderScheduler
    @Inject lateinit var backupScheduler: BackupScheduler
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var notifier: Notifier

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        notifier.createChannels()
        reminderScheduler.scheduleDaily()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            settings.settings
                .distinctUntilChangedBy { it.backupTarget to it.backupFrequency }
                .collect(backupScheduler::apply)
        }
    }
}
