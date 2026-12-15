package com.kzhechev.locauto.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        VehicleEntity::class, EntryEntity::class, FuelDetailsEntity::class, ServiceDetailsEntity::class,
        ServiceItemEntity::class, RepairDetailsEntity::class, TireSetEntity::class, TireDetailsEntity::class,
        ExpenseDetailsEntity::class, AttachmentEntity::class, ReminderEntity::class,
        ObdReadingEntity::class,
    ],
    version = LocAutoDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class LocAutoDatabase : RoomDatabase() {
    abstract fun vehicleDao(): VehicleDao
    abstract fun entryDao(): EntryDao
    abstract fun tireSetDao(): TireSetDao
    abstract fun reminderDao(): ReminderDao
    abstract fun obdDao(): ObdDao
    abstract fun backupDao(): BackupDao

    companion object {
        const val VERSION = 2
        const val NAME = "locauto.db"

        /** One written Migration per version step. Destructive migration is never allowed. */
        val MIGRATIONS: Array<Migration> = arrayOf(
            // Car details from the catalog, and readings from the car's computer.
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE vehicle ADD COLUMN engine TEXT")
                    db.execSQL("ALTER TABLE vehicle ADD COLUMN powerKw INTEGER")
                    db.execSQL("ALTER TABLE vehicle ADD COLUMN ratedConsumptionMilli INTEGER")
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS obd_reading (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "vehicleId INTEGER NOT NULL, takenAt INTEGER NOT NULL, odometer INTEGER, " +
                            "kmSinceCleared INTEGER, kmWithWarningLight INTEGER, warningLight INTEGER, " +
                            "faultCodes TEXT, pendingCodes TEXT, voltageMilli INTEGER, coolantC INTEGER, " +
                            "oilC INTEGER, ambientC INTEGER, fuelPercent INTEGER, " +
                            "FOREIGN KEY(vehicleId) REFERENCES vehicle(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_obd_reading_vehicleId ON obd_reading (vehicleId)")
                }
            },
        )
    }
}
