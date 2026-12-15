package com.kzhechev.locauto.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration

@Database(
    entities = [
        VehicleEntity::class, EntryEntity::class, FuelDetailsEntity::class, ServiceDetailsEntity::class,
        ServiceItemEntity::class, RepairDetailsEntity::class, TireSetEntity::class, TireDetailsEntity::class,
        ExpenseDetailsEntity::class, AttachmentEntity::class, ReminderEntity::class,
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
    abstract fun backupDao(): BackupDao

    companion object {
        const val VERSION = 1
        const val NAME = "locauto.db"

        /** One written Migration per version step. Destructive migration is never allowed. */
        val MIGRATIONS: Array<Migration> = arrayOf()
    }
}
