package com.kzhechev.locauto.data

import android.Manifest
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.turbine.test
import com.kzhechev.locauto.core.calc.ReminderState
import com.kzhechev.locauto.core.model.EnergyType
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import com.kzhechev.locauto.data.db.EntryFull
import com.kzhechev.locauto.data.db.ExpenseDetailsEntity
import com.kzhechev.locauto.data.db.FuelDetailsEntity
import com.kzhechev.locauto.data.db.LocAutoDatabase
import com.kzhechev.locauto.data.db.ObdReadingEntity
import com.kzhechev.locauto.data.db.ServiceItemEntity
import com.kzhechev.locauto.data.repo.isSnoozed
import com.kzhechev.locauto.reminders.ReminderWorker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class DatabaseTest {
    @get:Rule
    val migrations = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), LocAutoDatabase::class.java)

    private lateinit var data: TestData

    @Before fun setUp() { data = TestData() }
    @After fun tearDown() = data.close()

    @Test fun `saved entries come back whole, newest first`() = runTest {
        val car = data.repository.car(data.seed())!!
        assertEquals(
            listOf(EntryType.ODOMETER, EntryType.EXPENSE, EntryType.TIRES, EntryType.REPAIR, EntryType.SERVICE, EntryType.FUEL),
            car.entries.map { it.entry.type },
        )
        assertEquals(40_123, car.entries.last().fuel!!.quantityMilli)
        assertEquals("Motul", car.entries[4].serviceItems[0].oilBrand)
        assertEquals(101_500, car.currentOdometer)
        assertEquals(400, car.tireUsage.kmBySet.values.single())
        assertEquals((5956 + 15_000 + 8_000 + 9_700) / 1500.0, car.costPerKm!!, 1e-9)
    }

    @Test fun `editing keeps photos and replaces details`() = runTest {
        val id = data.repository.car(data.seed())!!.entries.last().entry.id
        val before = data.repository.entry(id)!!
        data.repository.saveEntry(before.copy(entry = before.entry.copy(note = "x"), fuel = before.fuel!!.copy(quantityMilli = 1)))
        val after = data.repository.entry(id)!!
        assertEquals("x", after.entry.note)
        assertEquals(1, after.fuel!!.quantityMilli)
        assertEquals(before.attachments.map { it.filePath }, after.attachments.map { it.filePath })
        assertTrue(data.photos.file("receipt.jpg").exists())

        data.repository.saveEntry(after.copy(attachments = emptyList()))
        assertFalse(data.photos.file("receipt.jpg").exists())
    }

    @Test fun `deleting a car removes everything of it`() = runTest {
        data.repository.deleteVehicle(data.seed())
        assertEquals(1, data.db.backupDao().vehicles().size)
        with(data.db.backupDao()) {
            assertEquals(0, entries().size + fuel().size + serviceItems().size + tireSets().size + reminders().size)
        }
        assertTrue(data.photos.directory.listFiles()!!.isEmpty())
    }

    @Test fun `deleting a tire set keeps the entry`() = runTest {
        val car = data.repository.car(data.seed())!!
        data.repository.deleteTireSet(car.tireSets.single().id)
        val tire = data.repository.car(car.vehicle.id)!!.entries.first { it.entry.type == EntryType.TIRES }.tire
        assertNotNull(tire)
        assertNull(tire!!.tireSetId)
    }

    @Test fun `observers see changes`() = runBlocking {
        val id = data.seed()
        data.repository.observeCar(id).test {
            assertEquals(101_500, awaitItem()!!.currentOdometer)
            data.repository.saveEntry(EntryFull(data.entry(id, EntryType.ODOMETER, "2026-03-01", 102_000)))
            assertEquals(102_000, awaitItem()!!.currentOdometer)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `an entry completes its linked reminder`() = runTest {
        val id = data.seed()
        val service = EntryFull(
            data.entry(id, EntryType.SERVICE, "2026-12-01", 115_000),
            serviceItems = listOf(ServiceItemEntity(0, 0, ServiceItemKind.ENGINE_OIL)),
        )
        val reminder = data.repository.remindersCompletedBy(service).single()
        data.repository.markReminderDone(reminder.id, service.entry.date, 115_000)
        val rolled = data.repository.reminder(reminder.id)!!
        assertEquals(LocalDate.of(2027, 12, 1), rolled.dueDate)
        assertEquals(130_000, rolled.dueOdometer)
        assertFalse(rolled.isSnoozed(LocalDate.of(2026, 12, 2), 115_000))
        assertEquals(emptyList<Any>(), data.repository.remindersCompletedBy(service))

        // Switched off reminders are left alone.
        val insurance = EntryFull(
            data.entry(id, EntryType.EXPENSE, "2026-12-01", null, 1),
            expense = ExpenseDetailsEntity(0, ExpenseCategory.INSURANCE_LIABILITY),
        )
        assertEquals(emptyList<Any>(), data.repository.remindersCompletedBy(insurance))
    }

    @Test fun `worker picks only what is due, not snoozed and not archived`() = runTest {
        val id = data.seed()
        suspend fun due(date: String) =
            ReminderWorker.dueReminders(data.repository.observeGarage().first(), LocalDate.parse(date))
        assertEquals(0, due("2026-12-31").size)
        assertEquals(0, due("2027-03-01").size) // Snoozed until 115 500 km.
        val oil = data.repository.reminder(1)!!
        data.repository.saveReminder(oil.copy(snoozedUntilOdometer = null))
        assertEquals(ReminderState.OVERDUE, due("2027-03-01").single().status.state)
        data.repository.setArchived(id, true)
        assertEquals(0, due("2027-03-01").size)
    }

    @Test fun `five thousand entries load quickly`() = runBlocking {
        val id = data.seed()
        data.db.openHelper.writableDatabase.beginTransaction()
        data.db.openHelper.writableDatabase.endTransaction()
        val dao = data.db.backupDao()
        dao.insertEntries(
            (1..5000).map {
                data.entry(id, EntryType.FUEL, "2000-01-01", 200_000 + it * 10, 5000)
                    .copy(id = 1000L + it, date = LocalDate.of(2000, 1, 1).plusDays(it.toLong()))
            },
        )
        dao.insertFuel((1..5000).map { FuelDetailsEntity(1000L + it, EnergyType.PETROL, 700) })
        val start = System.nanoTime()
        val car = data.repository.car(id)!!
        val millis = (System.nanoTime() - start) / 1_000_000
        println("5000 entries loaded and computed in $millis ms")
        assertEquals(5006, car.entries.size)
        assertEquals(5000, car.consumption.getValue(EnergyType.PETROL).segments.size)
        assertTrue("took $millis ms", millis < 5000)
    }

    /** Starts from every released schema. Add a data check for each new Migration. */
    @Test fun `every schema version opens with the current app`() = runBlocking {
        for (version in 1..LocAutoDatabase.VERSION) {
            // The full path, because on Windows Room fails to match a bare name with its file.
            val name = data.context.getDatabasePath("migration-$version.db").apply { parentFile!!.mkdirs() }.absolutePath
            migrations.createDatabase(name, version).use {
                it.execSQL(
                    "INSERT INTO vehicle (id, name, make, model, initialOdometer, energyTypes, archived, createdAt) " +
                        "VALUES (1, 'Car', '', '', 10, 'PETROL,LPG', 0, 0)",
                )
                it.execSQL("INSERT INTO entry (id, vehicleId, type, date, odometer, createdAt, updatedAt) VALUES (1, 1, 'ODOMETER', 1, 20, 0, 0)")
            }
            val db = Room.databaseBuilder(data.context, LocAutoDatabase::class.java, name)
                .addMigrations(*LocAutoDatabase.MIGRATIONS).build()
            assertEquals(setOf(EnergyType.PETROL, EnergyType.LPG), db.vehicleDao().get(1)!!.energyTypes)
            assertNull(db.vehicleDao().get(1)!!.engine)
            assertEquals(20, db.backupDao().entries().single().odometer)
            db.obdDao().insert(ObdReadingEntity(vehicleId = 1, takenAt = data.now, faultCodes = "P0420"))
            assertEquals("P0420", db.backupDao().obdReadings().single().faultCodes)
            db.close()
        }
    }

    @Test fun `the app cannot go online`() {
        @Suppress("DEPRECATION")
        val requested = data.context.packageManager
            .getPackageInfo(data.context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertFalse(Manifest.permission.INTERNET in requested)
        assertFalse(Manifest.permission.CAMERA in requested)
        assertTrue(Manifest.permission.POST_NOTIFICATIONS in requested)
    }
}
