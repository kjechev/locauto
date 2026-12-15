package com.kzhechev.locauto.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.calc.ReminderStatus
import com.kzhechev.locauto.data.backup.BackupError
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.db.VehicleEntity
import com.kzhechev.locauto.ui.MainActivity
import com.kzhechev.locauto.ui.common.label
import com.kzhechev.locauto.ui.common.reminderStatusText
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class DueReminder(val vehicle: VehicleEntity, val reminder: ReminderEntity, val status: ReminderStatus)

@Singleton
class Notifier @Inject constructor(@param:ApplicationContext private val appContext: Context) {
    private val manager = NotificationManagerCompat.from(appContext)

    /** Workers run on the app context, which does not follow the in-app language by itself. */
    private val context: Context get() = ContextCompat.getContextForLanguage(appContext)

    fun createChannels() {
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(REMINDERS, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.channel_reminders)).build(),
                NotificationChannelCompat.Builder(BACKUP, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.channel_backup)).build(),
            ),
        )
    }

    fun canNotify(): Boolean =
        (
            Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
                appContext, Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            ) && manager.areNotificationsEnabled()

    /**
     * Shows one notification per reminder, grouped per car, and clears those no longer due.
     * With [onlyNew], reminders already shown today stay quiet, so saving an entry does not bring
     * back what the user just swiped away.
     */
    @SuppressLint("MissingPermission") // canNotify() checks it
    fun showReminders(due: List<DueReminder>, onlyNew: Boolean) {
        val dueIds = due.map { it.reminder.id.toInt() }.toSet()
        val dueCars = due.map { it.vehicle.id.toInt() }.toSet()
        for (active in manager.activeNotifications) {
            val stale = (active.tag == REMINDERS && active.id !in dueIds) ||
                (active.tag == SUMMARY && active.id !in dueCars)
            if (stale) manager.cancel(active.tag, active.id)
        }
        if (!canNotify()) return

        val prefs = appContext.getSharedPreferences("shown_reminders", Context.MODE_PRIVATE)
        val today = LocalDate.now().toEpochDay()
        val fresh = due.filter { !onlyNew || prefs.getLong(it.reminder.id.toString(), -1) != today }
        for ((vehicle, items) in fresh.groupBy { it.vehicle }) {
            val group = "car-${vehicle.id}"
            items.forEach { manager.notify(REMINDERS, it.reminder.id.toInt(), build(it, group)) }
            if (due.count { it.vehicle.id == vehicle.id } > 1) {
                val summary = NotificationCompat.Builder(context, REMINDERS)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(vehicle.name)
                    .setGroup(group)
                    .setGroupSummary(true)
                    .setAutoCancel(true)
                    .setContentIntent(open(vehicle.id, null, MainActivity.ACTION_REMINDERS))
                    .build()
                manager.notify(SUMMARY, vehicle.id.toInt(), summary)
            }
        }
        prefs.edit {
            clear()
            due.forEach { putLong(it.reminder.id.toString(), today) }
        }
    }

    private fun build(due: DueReminder, group: String) =
        NotificationCompat.Builder(context, REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${due.vehicle.name}: ${due.reminder.title}")
            .setContentText(reminderStatusText(context.resources, due.status))
            .setGroup(group)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(open(due.vehicle.id, due.reminder.id, MainActivity.ACTION_REMINDERS))
            .addAction(
                0, context.getString(R.string.action_done),
                open(due.vehicle.id, due.reminder.id, MainActivity.ACTION_DONE),
            )
            .addAction(
                0, context.getString(R.string.action_snooze),
                open(due.vehicle.id, due.reminder.id, MainActivity.ACTION_SNOOZE),
            )
            .build()

    private fun open(vehicleId: Long, reminderId: Long?, action: String): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java)
            .setAction(action)
            .putExtra(MainActivity.EXTRA_VEHICLE, vehicleId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (reminderId != null) intent.putExtra(MainActivity.EXTRA_REMINDER, reminderId)
        // Action and request code together keep the intents of different reminders apart.
        val requestCode = reminderId?.toInt() ?: -vehicleId.toInt()
        return PendingIntent.getActivity(
            appContext, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun cancelReminder(id: Long) = manager.cancel(REMINDERS, id.toInt())

    @SuppressLint("MissingPermission")
    fun backupFailed(error: BackupError) {
        if (!canNotify()) return
        val intent = Intent(appContext, MainActivity::class.java).setAction(MainActivity.ACTION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val notification = NotificationCompat.Builder(context, BACKUP)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.backup_failed_title))
            .setContentText(context.getString(error.label))
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(appContext, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            .build()
        manager.notify(BACKUP, 1, notification)
    }

    fun cancelBackupFailed() = manager.cancel(BACKUP, 1)

    private companion object {
        const val REMINDERS = "reminders"
        const val SUMMARY = "reminders-summary"
        const val BACKUP = "backup"
    }
}
