package com.kzhechev.locauto.data.backup

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import com.kzhechev.locauto.BuildConfig
import com.kzhechev.locauto.data.db.LocAutoDatabase
import com.kzhechev.locauto.data.repo.BackupTarget
import com.kzhechev.locauto.data.repo.BackupTargetKind
import com.kzhechev.locauto.data.repo.PhotoStore
import com.kzhechev.locauto.data.repo.SettingsRepository
import com.kzhechev.locauto.reminders.ReminderScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

enum class BackupError { NOT_A_BACKUP, NEWER_VERSION, PERMISSION_LOST, WRITE_FAILED, READ_FAILED }

class BackupException(val error: BackupError, cause: Throwable? = null) : Exception(error.name, cause)

/** A backup that has been fully read and checked, waiting for the user to confirm. */
class PreparedImport(
    val file: File,
    val manifest: BackupManifest,
    val data: BackupData,
    /** Photos the records refer to that are not in the zip. */
    val missingPhotos: Int,
)

@Singleton
class BackupManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: LocAutoDatabase,
    private val photos: PhotoStore,
    private val settings: SettingsRepository,
    private val scheduler: ReminderScheduler,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()
    private val safetyDir: File get() = File(context.filesDir, "safety-backups").apply { mkdirs() }

    // ---- Export ----

    suspend fun write(out: OutputStream): BackupManifest = withContext(Dispatchers.IO) {
        val data = readAll()
        val files = data.photoNames.sorted().map { photos.file(it) }.filter { it.isFile }
        val manifest = BackupManifest(
            app = BACKUP_APP,
            backupFormat = BACKUP_FORMAT,
            dbSchemaVersion = LocAutoDatabase.VERSION,
            appVersion = BuildConfig.VERSION_NAME,
            exportedAt = Instant.now().toString(),
            vehicles = data.vehicles.size,
            entries = data.entries.size,
            photos = files.size,
        )
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(json.encodeToString(BackupManifest.serializer(), manifest).toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(DATA))
            zip.write(json.encodeToString(BackupData.serializer(), data).toByteArray())
            zip.closeEntry()
            for (file in files) {
                zip.putNextEntry(ZipEntry(PHOTOS + file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        manifest
    }

    suspend fun exportTo(uri: Uri): Unit = mutex.withLock { writeToDocument(uri) }

    /** Builds the zip locally first, so a failure while reading never damages the target document. */
    private suspend fun writeToDocument(uri: Uri): Unit = withContext(Dispatchers.IO) {
        val temp = File.createTempFile("export", ".zip", context.cacheDir)
        try {
            temp.outputStream().use { write(it) }
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No stream")
            out.use { target -> temp.inputStream().use { it.copyTo(target) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            throw BackupException(BackupError.PERMISSION_LOST, e)
        } catch (e: Exception) { // Document providers throw all sorts of things.
            throw BackupException(BackupError.WRITE_FAILED, e)
        } finally {
            temp.delete()
        }
    }

    // ---- Automatic backup ----

    /** Backs up to the chosen target and records the outcome. Returns null when it went well. */
    suspend fun backupToTarget(): BackupError? {
        val current = settings.settings.first()
        val target = current.backupTarget ?: return null
        val error = try {
            mutex.withLock {
                when (target.kind) {
                    BackupTargetKind.FILE -> writeToDocument(target.uri.toUri())
                    BackupTargetKind.FOLDER -> writeToFolder(target, current.backupsToKeep)
                }
            }
            null
        } catch (e: BackupException) {
            e.error
        }
        settings.setBackupResult(Instant.now(), error?.name)
        return error
    }

    private suspend fun writeToFolder(target: BackupTarget, keep: Int): Unit = withContext(Dispatchers.IO) {
        val folder = try {
            DocumentFile.fromTreeUri(context, target.uri.toUri())?.takeIf { it.canWrite() }
        } catch (_: Exception) {
            null
        } ?: throw BackupException(BackupError.PERMISSION_LOST)

        val document = try {
            folder.createFile(MIME, fileName())
        } catch (e: SecurityException) {
            throw BackupException(BackupError.PERMISSION_LOST, e)
        } catch (e: Exception) {
            throw BackupException(BackupError.WRITE_FAILED, e)
        } ?: throw BackupException(BackupError.WRITE_FAILED)

        try {
            writeToDocument(document.uri)
        } catch (e: Exception) {
            runCatching { document.delete() }
            throw e
        }
        // The new copy is safe; failing to tidy up old ones is not a failed backup.
        runCatching {
            val byName = folder.listFiles().associateBy { it.name.orEmpty() }
            expired(byName.keys, keep).forEach { byName[it]?.delete() }
        }
    }

    // ---- Import ----

    /** Reads and checks everything without touching existing data. */
    suspend fun prepareImport(uri: Uri): PreparedImport = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "import.zip")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("No stream")
            input.use { source -> file.outputStream().use { source.copyTo(it) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            file.delete()
            throw BackupException(BackupError.READ_FAILED, e)
        }
        prepareImport(file)
    }

    suspend fun prepareImport(file: File): PreparedImport = withContext(Dispatchers.IO) {
        try {
            ZipFile(file).use { zip ->
                val manifest = json.decodeFromString(BackupManifest.serializer(), zip.text(MANIFEST))
                if (manifest.app != BACKUP_APP || manifest.backupFormat < 1) {
                    throw BackupException(BackupError.NOT_A_BACKUP)
                }
                if (manifest.backupFormat > BACKUP_FORMAT) throw BackupException(BackupError.NEWER_VERSION)
                val data = decode(manifest.backupFormat, zip.text(DATA))
                // Also keeps "../" out of file names.
                if (data.photoNames.any { !PHOTO_NAME.matches(it) }) throw BackupException(BackupError.NOT_A_BACKUP)
                PreparedImport(file, manifest, data, data.photoNames.count { zip.getEntry(PHOTOS + it) == null })
            }
        } catch (e: ZipException) {
            throw BackupException(BackupError.NOT_A_BACKUP, e)
        } catch (e: IOException) {
            throw BackupException(BackupError.READ_FAILED, e)
        } catch (e: IllegalArgumentException) { // Includes SerializationException.
            throw BackupException(BackupError.NOT_A_BACKUP, e)
        }
    }

    /** Every older format must stay readable: add a branch, never remove one. */
    @Throws(SerializationException::class)
    private fun decode(format: Int, text: String): BackupData = when (format) {
        1 -> json.decodeFromString(BackupData.serializer(), text)
        else -> throw BackupException(BackupError.NEWER_VERSION)
    }

    /** Replaces all data. On any failure the existing data is left exactly as it was. */
    suspend fun import(prepared: PreparedImport): Unit = mutex.withLock {
        withContext(Dispatchers.IO) {
            createSafetyBackup()
            val added = mutableListOf<File>()
            try {
                ZipFile(prepared.file).use { zip ->
                    for (name in prepared.data.photoNames) {
                        val target = photos.file(name)
                        if (target.exists()) continue // Names are random and files never change.
                        val entry = zip.getEntry(PHOTOS + name) ?: continue
                        val temp = photos.file("$name.tmp")
                        added += temp
                        zip.getInputStream(entry).use { input -> temp.outputStream().use { input.copyTo(it) } }
                        added += target
                        if (!temp.renameTo(target)) throw IOException("Cannot save photo")
                    }
                }
                replaceAll(prepared.data)
            } catch (e: Exception) {
                added.forEach { it.delete() }
                when (e) {
                    is CancellationException -> throw e
                    is IOException -> throw BackupException(BackupError.READ_FAILED, e)
                    else -> throw BackupException(BackupError.NOT_A_BACKUP, e)
                }
            }
            deleteOrphanPhotos()
            scheduler.checkNow()
        }
    }

    private suspend fun createSafetyBackup() {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS", Locale.ROOT))
        val file = File(safetyDir, stamp + SAFETY_SUFFIX)
        val temp = File(safetyDir, "${file.name}.tmp")
        try {
            temp.outputStream().use { write(it) }
            if (!temp.renameTo(file)) throw IOException("Cannot save safety backup")
        } catch (e: IOException) {
            temp.delete()
            throw BackupException(BackupError.WRITE_FAILED, e)
        }
        safetyBackups().drop(SAFETY_KEEP).forEach { it.delete() }
    }

    /** Newest first. */
    fun safetyBackups(): List<File> =
        safetyDir.listFiles { f -> f.name.endsWith(SAFETY_SUFFIX) }.orEmpty().sortedByDescending { it.name }

    /** Restoring adds another safety backup and may drop the oldest, so work on a copy. */
    suspend fun prepareSafetyImport(): PreparedImport? = withContext(Dispatchers.IO) {
        safetyBackups().firstOrNull()?.let {
            prepareImport(it.copyTo(File(context.cacheDir, "import.zip"), overwrite = true))
        }
    }

    private suspend fun readAll(): BackupData = db.withTransaction {
        val dao = db.backupDao()
        BackupData(
            vehicles = dao.vehicles().map { it.toDto() },
            entries = dao.entries().map { it.toDto() },
            fuel = dao.fuel().map { it.toDto() },
            services = dao.services().map { it.toDto() },
            serviceItems = dao.serviceItems().map { it.toDto() },
            repairs = dao.repairs().map { it.toDto() },
            tireSets = dao.tireSets().map { it.toDto() },
            tires = dao.tires().map { it.toDto() },
            expenses = dao.expenses().map { it.toDto() },
            attachments = dao.attachments().map { it.toDto() },
            reminders = dao.reminders().map { it.toDto() },
            obdReadings = dao.obdReadings().map { it.toDto() },
        )
    }

    private suspend fun replaceAll(data: BackupData) = db.withTransaction {
        val dao = db.backupDao()
        dao.deleteEverything()
        dao.insertVehicles(data.vehicles.map { it.toEntity() })
        dao.insertTireSets(data.tireSets.map { it.toEntity() })
        dao.insertEntries(data.entries.map { it.toEntity() })
        dao.insertFuel(data.fuel.map { it.toEntity() })
        dao.insertServices(data.services.map { it.toEntity() })
        dao.insertServiceItems(data.serviceItems.map { it.toEntity() })
        dao.insertRepairs(data.repairs.map { it.toEntity() })
        dao.insertTires(data.tires.map { it.toEntity() })
        dao.insertExpenses(data.expenses.map { it.toEntity() })
        dao.insertAttachments(data.attachments.map { it.toEntity() })
        dao.insertReminders(data.reminders.map { it.toEntity() })
        dao.insertObdReadings(data.obdReadings.map { it.toEntity() })
    }

    private suspend fun deleteOrphanPhotos() {
        val used = db.backupDao().referencedPhotos().toSet()
        photos.directory.listFiles().orEmpty().filter { it.name !in used }.forEach { it.delete() }
    }

    private fun ZipFile.text(name: String): String {
        val entry = getEntry(name) ?: throw BackupException(BackupError.NOT_A_BACKUP)
        return getInputStream(entry).use { it.readBytes().decodeToString() }
    }

    companion object {
        const val MIME = "application/zip"

        /** The one document that gets overwritten when the target is a file, not a folder. */
        const val SINGLE_FILE_NAME = "locauto-backup.zip"
        private const val MANIFEST = "manifest.json"
        private const val DATA = "data.json"
        private const val PHOTOS = "photos/"
        private const val SAFETY_SUFFIX = "-safety.zip"
        private const val SAFETY_KEEP = 3
        private val PHOTO_NAME = Regex("""[A-Za-z0-9_-]+\.[A-Za-z0-9]+""")

        /** Our own dated backups, also when the provider added " (1)" to the name. */
        private val FILE_PATTERN = Regex("""locauto-backup-\d{8}-\d{4}( ?\(\d+\))?\.zip""")

        /** Which of the files in the backup folder to delete. Anything not ours is never returned. */
        fun expired(names: Collection<String>, keep: Int): List<String> =
            names.filter { FILE_PATTERN.matches(it) }
                .sortedWith(compareByDescending<String> { it.take(DATED_LENGTH) }.thenByDescending { it.length }.thenByDescending { it })
                .drop(keep.coerceAtLeast(1))

        private const val DATED_LENGTH = "locauto-backup-yyyyMMdd-HHmm".length

        fun fileName(now: LocalDateTime = LocalDateTime.now()): String =
            "locauto-backup-${now.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.ROOT))}.zip"
    }
}
