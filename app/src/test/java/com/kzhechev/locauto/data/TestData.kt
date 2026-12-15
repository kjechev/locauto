package com.kzhechev.locauto.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kzhechev.locauto.core.model.EnergyType
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import com.kzhechev.locauto.core.model.TireAction
import com.kzhechev.locauto.core.model.TireSeason
import com.kzhechev.locauto.data.backup.BackupManager
import com.kzhechev.locauto.data.db.AttachmentEntity
import com.kzhechev.locauto.data.db.EntryEntity
import com.kzhechev.locauto.data.db.EntryFull
import com.kzhechev.locauto.data.db.ExpenseDetailsEntity
import com.kzhechev.locauto.data.db.FuelDetailsEntity
import com.kzhechev.locauto.data.db.LocAutoDatabase
import com.kzhechev.locauto.data.db.ObdReadingEntity
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.db.RepairDetailsEntity
import com.kzhechev.locauto.data.db.ServiceDetailsEntity
import com.kzhechev.locauto.data.db.ServiceItemEntity
import com.kzhechev.locauto.data.db.TireDetailsEntity
import com.kzhechev.locauto.data.db.TireSetEntity
import com.kzhechev.locauto.data.db.VehicleEntity
import com.kzhechev.locauto.data.repo.LogRepository
import com.kzhechev.locauto.data.repo.PhotoStore
import com.kzhechev.locauto.data.repo.SettingsRepository
import com.kzhechev.locauto.reminders.ReminderScheduler
import java.io.File
import java.time.Instant
import java.time.LocalDate

/** The real data layer on an in-memory database. */
class TestData {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = Room.inMemoryDatabaseBuilder(context, LocAutoDatabase::class.java).build()
    val photos = PhotoStore(context)
    val scheduler = object : ReminderScheduler {
        override fun checkNow() = Unit
        override fun scheduleDaily() = Unit
    }
    val repository =
        LogRepository(db.vehicleDao(), db.entryDao(), db.tireSetDao(), db.reminderDao(), db.obdDao(), photos, scheduler)
    val settings = SettingsRepository(
        PreferenceDataStoreFactory.create { File(context.cacheDir, "test-${System.nanoTime()}.preferences_pb") },
    )
    val backups = BackupManager(context, db, photos, settings, scheduler)
    val now: Instant = Instant.ofEpochMilli(1_760_000_000_123)

    fun entry(
        vehicleId: Long, type: EntryType, date: String, odometer: Int? = null, cost: Long? = null,
        note: String? = null,
    ) = EntryEntity(0, vehicleId, type, LocalDate.parse(date), odometer, cost, note, now, now)

    fun photo(name: String, content: String = name): String = name.also { photos.file(it).writeText(content) }

    /** Two cars with every kind of entry, every optional field used at least once. */
    suspend fun seed(): Long {
        val car = repository.saveVehicle(
            VehicleEntity(
                name = "Голфът", make = "VW", model = "Golf", year = 2015, plate = "СВ1234АВ", vin = "WVW123",
                photoPath = photo("car.jpg"), initialOdometer = 100_000,
                energyTypes = setOf(EnergyType.PETROL, EnergyType.LPG), tankCapacityMilli = 50_000,
                lpgTankCapacityMilli = 42_500, createdAt = now, engine = "1.4 TSI", powerKw = 92,
                ratedConsumptionMilli = 5_200,
            ),
        )
        repository.saveVehicle(
            VehicleEntity(
                name = "EV", initialOdometer = 5, energyTypes = setOf(EnergyType.ELECTRIC),
                batteryCapacityMilli = 58_000, archived = true, createdAt = now,
            ),
        )
        val set = repository.saveTireSet(
            TireSetEntity(0, car, "Nokian", TireSeason.WINTER, "Nokian", "205/55 R16", 2022, true),
        )
        repository.saveEntry(
            EntryFull(
                entry(car, EntryType.FUEL, "2026-01-05", 100_400, 5956, "Бележка с \"кавички\""),
                fuel = FuelDetailsEntity(0, EnergyType.PETROL, 40_123, 149, true, true, "OMV"),
                attachments = listOf(AttachmentEntity(0, 0, photo("receipt.jpg"), now)),
            ),
        )
        repository.saveEntry(
            EntryFull(
                entry(car, EntryType.SERVICE, "2026-02-01", 101_000, 15_000), service = ServiceDetailsEntity(0, "Bosch"),
                serviceItems = listOf(
                    ServiceItemEntity(0, 0, ServiceItemKind.ENGINE_OIL, null, "Motul", "5W-30", 4_300),
                    ServiceItemEntity(0, 0, ServiceItemKind.OTHER, "Чистачки"),
                ),
            ),
        )
        repository.saveEntry(
            EntryFull(
                entry(car, EntryType.REPAIR, "2026-02-02", null, 8_000),
                repair = RepairDetailsEntity(0, "Алтернатор", "диоден мост", "Бай Иван"),
            ),
        )
        repository.saveEntry(
            EntryFull(entry(car, EntryType.TIRES, "2026-02-03", 101_100), tire = TireDetailsEntity(0, TireAction.SWAP, set)),
        )
        repository.saveEntry(
            EntryFull(
                entry(car, EntryType.EXPENSE, "2026-02-04", null, 9_700),
                expense = ExpenseDetailsEntity(0, ExpenseCategory.VIGNETTE),
            ),
        )
        repository.saveEntry(EntryFull(entry(car, EntryType.ODOMETER, "2026-02-05", 101_500)))
        repository.saveReminder(
            ReminderEntity(
                0, car, "Масло", ServiceItemKind.ENGINE_OIL, null, 15_000, 12, LocalDate.of(2027, 2, 1), 116_000,
                LocalDate.of(2026, 2, 1), 101_000, 10, 500, true, LocalDate.of(2027, 1, 1), 115_500, false,
            ),
        )
        repository.saveReminder(
            ReminderEntity(
                0, car, "ГО", linkedExpenseCategory = ExpenseCategory.INSURANCE_LIABILITY, intervalMonths = 12,
                dueDate = LocalDate.of(2026, 5, 1), enabled = false, fixedDate = true,
            ),
        )
        db.obdDao().insert(
            ObdReadingEntity(0, car, now, 101_500, 1_200, 3, true, "P0420", "P0133", 12_600, 88, 91, -4, 47),
        )
        return car
    }

    suspend fun dump(): List<Any?> = with(db.backupDao()) {
        listOf(
            vehicles(), entries(), fuel(), services(), serviceItems(), repairs(), tireSets(), tires(), expenses(),
            attachments(), reminders(), obdReadings(), photos.directory.listFiles()!!.associate { it.name to it.readText() },
        )
    }

    fun close() {
        db.close()
        photos.directory.deleteRecursively()
    }
}
