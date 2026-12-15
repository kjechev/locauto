package com.kzhechev.locauto.data.repo

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class BackupFrequency(val days: Long) { OFF(0), DAILY(1), WEEKLY(7) }

/** FOLDER keeps several dated copies; FILE overwrites one document. */
enum class BackupTargetKind { FOLDER, FILE }

data class BackupTarget(val kind: BackupTargetKind, val uri: String)

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColors: Boolean = false,
    val backupTarget: BackupTarget? = null,
    val backupFrequency: BackupFrequency = BackupFrequency.DAILY,
    val backupsToKeep: Int = 7,
    val lastBackupAt: Instant? = null,
    /** Bluetooth address of the OBD2 adapter used last. */
    val obdAdapter: String? = null,
    /** Null when the last attempt succeeded, else a BackupError name. */
    val lastBackupError: String? = null,
)

@Singleton
class SettingsRepository @Inject constructor(private val store: DataStore<Preferences>) {
    val settings: Flow<AppSettings> = store.data.map { p ->
        val uri = p[TARGET_URI]
        val kind = enumOrNull<BackupTargetKind>(p[TARGET_KIND])
        AppSettings(
            theme = enumOrNull<ThemeMode>(p[THEME]) ?: ThemeMode.SYSTEM,
            dynamicColors = p[DYNAMIC] ?: false,
            backupTarget = if (uri != null && kind != null) BackupTarget(kind, uri) else null,
            backupFrequency = enumOrNull<BackupFrequency>(p[FREQUENCY]) ?: BackupFrequency.DAILY,
            backupsToKeep = p[KEEP] ?: 7,
            lastBackupAt = p[LAST_AT]?.let(Instant::ofEpochMilli),
            lastBackupError = p[LAST_ERROR],
            obdAdapter = p[OBD_ADAPTER],
        )
    }

    suspend fun setTheme(value: ThemeMode) { store.edit { it[THEME] = value.name } }
    suspend fun setDynamicColors(value: Boolean) { store.edit { it[DYNAMIC] = value } }
    suspend fun setBackupFrequency(value: BackupFrequency) { store.edit { it[FREQUENCY] = value.name } }
    suspend fun setBackupsToKeep(value: Int) { store.edit { it[KEEP] = value.coerceIn(1, 100) } }

    /** Says whether the question about notifications may still be asked on its own, and uses that up. */
    suspend fun claimNotificationQuestion(): Boolean {
        var first = false
        store.edit {
            first = it[ASKED_NOTIFICATIONS] != true
            it[ASKED_NOTIFICATIONS] = true
        }
        return first
    }

    suspend fun setObdAdapter(address: String) { store.edit { it[OBD_ADAPTER] = address } }

    suspend fun setBackupTarget(target: BackupTarget?) {
        store.edit {
            if (target == null) {
                it.remove(TARGET_URI)
                it.remove(TARGET_KIND)
            } else {
                it[TARGET_URI] = target.uri
                it[TARGET_KIND] = target.kind.name
            }
            it.remove(LAST_AT)
            it.remove(LAST_ERROR)
        }
    }

    suspend fun setBackupResult(at: Instant, error: String?) {
        store.edit {
            it[LAST_AT] = at.toEpochMilli()
            if (error == null) it.remove(LAST_ERROR) else it[LAST_ERROR] = error
        }
    }

    private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? =
        enumValues<T>().firstOrNull { it.name == name }

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val DYNAMIC = booleanPreferencesKey("dynamic_colors")
        val TARGET_URI = stringPreferencesKey("backup_target_uri")
        val TARGET_KIND = stringPreferencesKey("backup_target_kind")
        val FREQUENCY = stringPreferencesKey("backup_frequency")
        val KEEP = intPreferencesKey("backups_to_keep")
        val ASKED_NOTIFICATIONS = booleanPreferencesKey("asked_notifications")
        val OBD_ADAPTER = stringPreferencesKey("obd_adapter")
        val LAST_AT = longPreferencesKey("last_backup_at")
        val LAST_ERROR = stringPreferencesKey("last_backup_error")
    }
}
