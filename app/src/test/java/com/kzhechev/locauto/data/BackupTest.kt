package com.kzhechev.locauto.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kzhechev.locauto.data.backup.BackupError
import com.kzhechev.locauto.data.backup.BackupException
import com.kzhechev.locauto.data.backup.BackupManager
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class BackupTest {
    private lateinit var data: TestData

    @Before fun setUp() { data = TestData() }
    @After fun tearDown() = data.close()

    private suspend fun export(): File =
        File(data.context.cacheDir, "export.zip").also { file -> file.outputStream().use { data.backups.write(it) } }

    private fun zip(vararg parts: Pair<String, String>): File =
        File(data.context.cacheDir, "made.zip").also { file ->
            ZipOutputStream(file.outputStream()).use { zip ->
                parts.forEach { (name, text) ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(text.toByteArray())
                    zip.closeEntry()
                }
            }
        }

    /** Importing [file] must fail with [error] and leave everything as it was. */
    private suspend fun assertRejected(error: BackupError, file: File) {
        val before = data.dump()
        try {
            data.backups.import(data.backups.prepareImport(file))
            fail("accepted a bad backup")
        } catch (e: BackupException) {
            assertEquals(error, e.error)
        }
        assertEquals(before, data.dump())
    }

    @Test fun `export, wipe, import gives identical data`() = runTest {
        data.seed()
        val before = data.dump()
        val file = export()

        data.db.backupDao().deleteEverything()
        data.photos.directory.listFiles()!!.forEach { it.delete() }
        assertTrue(data.db.backupDao().entries().isEmpty())

        val prepared = data.backups.prepareImport(file)
        assertEquals(2, prepared.manifest.vehicles)
        assertEquals(6, prepared.manifest.entries)
        assertEquals(2, prepared.manifest.photos)
        assertEquals(0, prepared.missingPhotos)
        data.backups.import(prepared)
        assertEquals(before, data.dump())
    }

    @Test fun `import replaces, removes orphan photos and can be undone`() = runTest {
        data.seed()
        val file = export()
        val car = data.db.backupDao().vehicles().first()
        data.repository.saveVehicle(car.copy(name = "Renamed", photoPath = data.photo("new.jpg")))
        val changed = data.dump()

        data.backups.import(data.backups.prepareImport(file))
        assertEquals("Голфът", data.db.backupDao().vehicles().first().name)
        assertEquals(setOf("car.jpg", "receipt.jpg"), data.photos.directory.list()!!.toSet())

        data.backups.import(data.backups.prepareSafetyImport()!!)
        assertEquals(changed, data.dump())
    }

    @Test fun `only a few safety backups are kept`() = runTest {
        data.seed()
        val file = export()
        repeat(5) {
            data.backups.import(data.backups.prepareImport(file))
            Thread.sleep(2)
        }
        assertEquals(3, data.backups.safetyBackups().size)
    }

    @Test fun `bad files are rejected without touching data`() = runTest {
        data.seed()
        val manifest = """{"app":"LocAuto","backupFormat":1}"""
        val rubbish = File(data.context.cacheDir, "rubbish.zip").apply { writeText("not a zip") }
        assertRejected(BackupError.NOT_A_BACKUP, rubbish)
        assertRejected(BackupError.NOT_A_BACKUP, zip("a.txt" to "x"))
        assertRejected(BackupError.NOT_A_BACKUP, zip("manifest.json" to manifest))
        assertRejected(BackupError.NOT_A_BACKUP, zip("manifest.json" to "{", "data.json" to "{}"))
        assertRejected(BackupError.NOT_A_BACKUP, zip("manifest.json" to manifest, "data.json" to "{}"))
        assertRejected(
            BackupError.NOT_A_BACKUP,
            zip("manifest.json" to """{"app":"Other","backupFormat":1}""", "data.json" to """{"vehicles":[],"entries":[]}"""),
        )
        assertRejected(
            BackupError.NOT_A_BACKUP, zip("manifest.json" to """{"app":"LocAuto","backupFormat":0}""", "data.json" to "{}"),
        )
        assertRejected(
            BackupError.NEWER_VERSION, zip("manifest.json" to """{"app":"LocAuto","backupFormat":99}""", "data.json" to "{}"),
        )
    }

    @Test fun `truncated backup is rejected`() = runTest {
        data.seed()
        val file = export()
        val cut = File(data.context.cacheDir, "cut.zip").apply { writeBytes(file.readBytes().copyOf(file.length().toInt() / 2)) }
        assertRejected(BackupError.NOT_A_BACKUP, cut)
    }

    @Test fun `records that break the database roll back`() = runTest {
        data.seed()
        val entry = """{"id":1,"vehicleId":77,"type":"FUEL","date":1,"createdAt":1,"updatedAt":1}"""
        assertRejected(
            BackupError.NOT_A_BACKUP,
            zip(
                "manifest.json" to """{"app":"LocAuto","backupFormat":1}""",
                "data.json" to """{"vehicles":[],"entries":[$entry]}""",
            ),
        )
    }

    @Test fun `photo names cannot escape the photo folder`() = runTest {
        data.seed()
        val car = """{"id":1,"name":"a","photoPath":"../x.jpg","initialOdometer":1,"energyTypes":["PETROL"],"createdAt":1}"""
        assertRejected(
            BackupError.NOT_A_BACKUP,
            zip(
                "manifest.json" to """{"app":"LocAuto","backupFormat":1}""",
                "data.json" to """{"vehicles":[$car],"entries":[]}""", "photos/../x.jpg" to "x",
            ),
        )
    }

    /** Frozen sample of format 1. It must stay importable forever; add one per new format. */
    @Test fun `format 1 sample still imports`() = runTest {
        val sample = javaClass.getResource("/backup-format-1.json")!!.readText()
        val file = zip(
            "manifest.json" to
                """{"app":"LocAuto","backupFormat":1,"dbSchemaVersion":1,"appVersion":"1.0.0","exportedAt":"2026-01-01T00:00:00Z"}""",
            "data.json" to sample,
        )
        val prepared = data.backups.prepareImport(file)
        assertEquals(1, prepared.missingPhotos)
        data.backups.import(prepared)
        val car = data.repository.car(1)!!
        assertEquals(2, car.entries.size)
        assertEquals(40_123, car.entries.first { it.fuel != null }.fuel!!.quantityMilli)
        assertEquals(15_000, car.reminders.single().intervalKm)
    }

    @Test fun `manifest and data sit where the format says`() = runTest {
        data.seed()
        ZipFile(export()).use { zip ->
            assertEquals(
                setOf("manifest.json", "data.json", "photos/car.jpg", "photos/receipt.jpg"),
                zip.entries().asSequence().map { it.name }.toSet(),
            )
        }
    }

    @Test fun `rotation deletes only the oldest of our own files`() {
        val names = listOf(
            "locauto-backup-20260101-0900.zip", "locauto-backup-20260103-0900.zip", "locauto-backup-20260102-0900.zip",
            "locauto-backup-20260103-0900 (1).zip", "locauto-backup.zip", "holiday.zip", "locauto-backup-notes.txt",
        )
        assertEquals(
            listOf("locauto-backup-20260102-0900.zip", "locauto-backup-20260101-0900.zip"), BackupManager.expired(names, 2),
        )
        assertEquals(emptyList<String>(), BackupManager.expired(names, 7))
        assertEquals(3, BackupManager.expired(names, 0).size) // The newest always stays.
        assertEquals("locauto-backup-20260102-0304.zip", BackupManager.fileName(LocalDateTime.of(2026, 1, 2, 3, 4)))
    }
}
