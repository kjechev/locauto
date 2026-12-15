package com.kzhechev.locauto.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.os.LocaleListCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kzhechev.locauto.BuildConfig
import com.kzhechev.locauto.R
import com.kzhechev.locauto.data.backup.BackupError
import com.kzhechev.locauto.data.backup.BackupException
import com.kzhechev.locauto.data.backup.BackupManager
import com.kzhechev.locauto.data.backup.PreparedImport
import com.kzhechev.locauto.data.repo.AppSettings
import com.kzhechev.locauto.data.repo.BackupFrequency
import com.kzhechev.locauto.data.repo.BackupTarget
import com.kzhechev.locauto.data.repo.BackupTargetKind
import com.kzhechev.locauto.data.repo.SettingsRepository
import com.kzhechev.locauto.data.repo.ThemeMode
import com.kzhechev.locauto.ui.common.BackTopBar
import com.kzhechev.locauto.ui.common.ChipChoice
import com.kzhechev.locauto.ui.common.ConfirmDialog
import com.kzhechev.locauto.ui.common.LabelValue
import com.kzhechev.locauto.ui.common.SectionCard
import com.kzhechev.locauto.ui.common.SwitchRow
import com.kzhechev.locauto.ui.common.label
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: SettingsRepository,
    private val backups: BackupManager,
) : ViewModel() {
    val settings = repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val busy = MutableStateFlow(false)
    val prepared = MutableStateFlow<PreparedImport?>(null)
    val hasSafetyBackup = MutableStateFlow(backups.safetyBackups().isNotEmpty())
    private val messageChannel = Channel<Int>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    fun setTheme(value: ThemeMode) = launch { repository.setTheme(value) }
    fun setDynamic(value: Boolean) = launch { repository.setDynamicColors(value) }
    fun setFrequency(value: BackupFrequency) = launch { repository.setBackupFrequency(value) }
    fun setKeep(value: Int) = launch { repository.setBackupsToKeep(value) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private fun working(block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: BackupException) {
                messageChannel.send(e.error.label)
            } finally {
                busy.value = false
            }
        }
    }

    fun export(uri: Uri) = working {
        backups.exportTo(uri)
        messageChannel.send(R.string.backup_done)
    }

    fun openImport(uri: Uri) = working { prepared.value = backups.prepareImport(uri) }

    fun openSafetyBackup() = working { prepared.value = backups.prepareSafetyImport() }

    fun cancelImport() {
        prepared.value?.file?.delete()
        prepared.value = null
    }

    fun confirmImport() {
        val import = prepared.value ?: return
        prepared.value = null
        working {
            try {
                backups.import(import)
                messageChannel.send(R.string.import_done)
            } finally {
                import.file.delete()
                hasSafetyBackup.value = backups.safetyBackups().isNotEmpty()
            }
        }
    }

    fun setTarget(kind: BackupTargetKind, uri: Uri) = working {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: SecurityException) {
            // This provider would forget us after a restart, so automatic backup cannot work there.
            messageChannel.send(R.string.backup_target_not_supported)
            return@working
        }
        releaseTarget(except = uri)
        repository.setBackupTarget(BackupTarget(kind, uri.toString()))
        report(backups.backupToTarget())
    }

    fun removeTarget() = launch {
        releaseTarget(except = null)
        repository.setBackupTarget(null)
    }

    private fun releaseTarget(except: Uri?) {
        val resolver = context.contentResolver
        resolver.persistedUriPermissions.filter { it.uri != except }.forEach {
            runCatching {
                resolver.releasePersistableUriPermission(
                    it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
    }

    fun backupNow() = working { report(backups.backupToTarget()) }

    fun noPicker() {
        messageChannel.trySend(R.string.no_file_picker)
    }

    private suspend fun report(error: BackupError?) = messageChannel.send(error?.label ?: R.string.backup_done)
}

private enum class Language(val tag: String, val label: Int) {
    SYSTEM("", R.string.language_system),
    ENGLISH("en", R.string.language_english),
    BULGARIAN("bg", R.string.language_bulgarian),
}

private val ThemeMode.label: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    }

private val BackupFrequency.label: Int
    get() = when (this) {
        BackupFrequency.OFF -> R.string.frequency_off
        BackupFrequency.DAILY -> R.string.frequency_daily
        BackupFrequency.WEEKLY -> R.string.frequency_weekly
    }

private fun dateTime(instant: Instant): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(Locale.getDefault())
        .withZone(ZoneId.systemDefault()).format(instant)

/** The last part of the picked folder or file, which is all the system tells us. */
private fun targetName(target: BackupTarget): String {
    val uri = target.uri.toUri()
    val id = runCatching {
        if (target.kind == BackupTargetKind.FOLDER) DocumentsContract.getTreeDocumentId(uri)
        else DocumentsContract.getDocumentId(uri)
    }.getOrNull().orEmpty()
    return if (':' in id && uri.authority == "com.android.externalstorage.documents") id.substringAfter(':') else uri.authority.orEmpty()
}

@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val prepared by viewModel.prepared.collectAsStateWithLifecycle()
    val hasSafety by viewModel.hasSafetyBackup.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(resources.getString(it)) } }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupManager.MIME)) {
        if (it != null) viewModel.export(it)
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) viewModel.openImport(it)
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        if (it != null) viewModel.setTarget(BackupTargetKind.FOLDER, it)
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupManager.MIME)) {
        if (it != null) viewModel.setTarget(BackupTargetKind.FILE, it)
    }
    fun launching(block: () -> Unit) = try {
        block()
    } catch (_: ActivityNotFoundException) {
        viewModel.noPicker()
    }

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.settings), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            SectionCard(stringResource(R.string.appearance)) {
                Text(stringResource(R.string.theme))
                ChipChoice(ThemeMode.entries, { it == settings.theme }, { stringResource(it.label) }, viewModel::setTheme)
                if (Build.VERSION.SDK_INT >= 31) {
                    SwitchRow(
                        stringResource(R.string.dynamic_colors), settings.dynamicColors, viewModel::setDynamic,
                        stringResource(R.string.dynamic_colors_hint),
                    )
                }
                Text(stringResource(R.string.language))
                val current = AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore('-')
                ChipChoice(
                    Language.entries, { it.tag == current }, { stringResource(it.label) },
                    { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it.tag)) },
                )
            }

            SectionCard(stringResource(R.string.auto_backup)) {
                val target = settings.backupTarget
                if (target == null) {
                    Text(stringResource(R.string.auto_backup_intro))
                } else {
                    LabelValue(
                        stringResource(
                            if (target.kind == BackupTargetKind.FOLDER) R.string.backup_folder else R.string.backup_file,
                        ),
                        remember(target) { targetName(target) },
                    )
                    val at = settings.lastBackupAt
                    val error = BackupError.entries.find { it.name == settings.lastBackupError }
                    Text(
                        when {
                            at == null -> stringResource(R.string.no_backup_yet)
                            error != null -> stringResource(R.string.last_backup_failed, dateTime(at), stringResource(error.label))
                            else -> stringResource(R.string.last_backup_ok, dateTime(at))
                        },
                        color = if (at != null && error != null) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface,
                    )
                    ChipChoice(
                        BackupFrequency.entries, { it == settings.backupFrequency }, { stringResource(it.label) },
                        viewModel::setFrequency,
                    )
                    if (target.kind == BackupTargetKind.FOLDER) {
                        Text(stringResource(R.string.backups_to_keep))
                        ChipChoice(
                            listOf(3, 7, 14, 30), { it == settings.backupsToKeep }, { it.toString() }, viewModel::setKeep,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(viewModel::backupNow, enabled = !busy) { Text(stringResource(R.string.backup_now)) }
                        TextButton(viewModel::removeTarget) { Text(stringResource(R.string.stop_backup)) }
                    }
                }
                OutlinedButton({ launching { folder.launch(null) } }, enabled = !busy) {
                    Text(stringResource(R.string.choose_folder))
                }
                OutlinedButton({ launching { file.launch(BackupManager.SINGLE_FILE_NAME) } }, enabled = !busy) {
                    Text(stringResource(R.string.choose_file))
                }
                Text(
                    stringResource(R.string.drive_note), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(stringResource(R.string.manual_backup)) {
                OutlinedButton({ launching { export.launch(BackupManager.fileName()) } }, enabled = !busy) {
                    Text(stringResource(R.string.export_backup))
                }
                OutlinedButton(
                    // Some providers report zip files with a generic type.
                    {
                        launching {
                            import.launch(
                                arrayOf(BackupManager.MIME, "application/x-zip-compressed", "application/octet-stream"),
                            )
                        }
                    },
                    enabled = !busy,
                ) { Text(stringResource(R.string.import_backup)) }
                if (hasSafety) {
                    TextButton(viewModel::openSafetyBackup, enabled = !busy) {
                        Text(stringResource(R.string.undo_import))
                    }
                }
            }

            SectionCard(stringResource(R.string.about)) {
                LabelValue(stringResource(R.string.version), BuildConfig.VERSION_NAME)
                Text(stringResource(R.string.about_text), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(R.string.about_sources), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    prepared?.let { import ->
        val date = runCatching { dateTime(Instant.parse(import.manifest.exportedAt)) }.getOrDefault("–")
        val data = import.data
        ConfirmDialog(
            stringResource(R.string.import_title),
            buildString {
                append(
                    stringResource(
                        R.string.import_preview, date, data.vehicles.size, data.entries.size,
                        data.photoNames.size - import.missingPhotos,
                    ),
                )
                if (import.missingPhotos > 0) {
                    append("\n\n").append(stringResource(R.string.import_missing_photos, import.missingPhotos))
                }
                append("\n\n").append(stringResource(R.string.import_warning))
            },
            stringResource(R.string.replace_data),
            onConfirm = viewModel::confirmImport,
            onDismiss = viewModel::cancelImport,
        )
    }
}
