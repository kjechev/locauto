package com.kzhechev.locauto.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VehicleDao {
    @Query("SELECT * FROM vehicle ORDER BY archived, name COLLATE NOCASE, id")
    fun observeAll(): Flow<List<VehicleEntity>>

    @Query("SELECT * FROM vehicle WHERE id = :id")
    fun observe(id: Long): Flow<VehicleEntity?>

    @Query("SELECT * FROM vehicle WHERE id = :id")
    suspend fun get(id: Long): VehicleEntity?

    @Insert suspend fun insert(vehicle: VehicleEntity): Long
    @Update suspend fun update(vehicle: VehicleEntity)

    @Query("DELETE FROM vehicle WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE vehicle SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean)
}

@Dao
abstract class EntryDao {
    @Transaction
    @Query("SELECT * FROM entry WHERE vehicleId = :vehicleId ORDER BY date DESC, odometer DESC, id DESC")
    abstract fun observeForVehicle(vehicleId: Long): Flow<List<EntryFull>>

    @Transaction
    @Query("SELECT * FROM entry WHERE id = :id")
    abstract suspend fun get(id: Long): EntryFull?

    @Query("SELECT id AS entryId, vehicleId, date, odometer FROM entry WHERE odometer IS NOT NULL")
    abstract fun observeReadings(): Flow<List<ReadingRow>>

    @Insert abstract suspend fun insertEntry(entry: EntryEntity): Long
    @Update abstract suspend fun updateEntry(entry: EntryEntity)
    @Insert abstract suspend fun insertFuel(details: FuelDetailsEntity)
    @Insert abstract suspend fun insertService(details: ServiceDetailsEntity)
    @Insert abstract suspend fun insertServiceItems(items: List<ServiceItemEntity>)
    @Insert abstract suspend fun insertRepair(details: RepairDetailsEntity)
    @Insert abstract suspend fun insertTire(details: TireDetailsEntity)
    @Insert abstract suspend fun insertExpense(details: ExpenseDetailsEntity)
    @Insert abstract suspend fun insertAttachments(items: List<AttachmentEntity>)

    @Query("DELETE FROM entry WHERE id = :id") abstract suspend fun delete(id: Long)
    @Query("DELETE FROM fuel_details WHERE entryId = :id") abstract suspend fun deleteFuel(id: Long)
    @Query("DELETE FROM service_details WHERE entryId = :id") abstract suspend fun deleteService(id: Long)
    @Query("DELETE FROM service_item WHERE entryId = :id") abstract suspend fun deleteServiceItems(id: Long)
    @Query("DELETE FROM repair_details WHERE entryId = :id") abstract suspend fun deleteRepair(id: Long)
    @Query("DELETE FROM tire_details WHERE entryId = :id") abstract suspend fun deleteTire(id: Long)
    @Query("DELETE FROM expense_details WHERE entryId = :id") abstract suspend fun deleteExpense(id: Long)
    @Query("DELETE FROM attachment WHERE entryId = :id") abstract suspend fun deleteAttachments(id: Long)

    /** Inserts or fully replaces an entry with its details. Returns the entry id. */
    @Transaction
    open suspend fun save(full: EntryFull): Long {
        val id = if (full.entry.id == 0L) insertEntry(full.entry) else full.entry.id.also { updateEntry(full.entry) }
        deleteFuel(id)
        deleteService(id)
        deleteServiceItems(id)
        deleteRepair(id)
        deleteTire(id)
        deleteExpense(id)
        deleteAttachments(id)
        full.fuel?.let { insertFuel(it.copy(entryId = id)) }
        full.service?.let { insertService(it.copy(entryId = id)) }
        insertServiceItems(full.serviceItems.map { it.copy(id = 0, entryId = id) })
        full.repair?.let { insertRepair(it.copy(entryId = id)) }
        full.tire?.let { insertTire(it.copy(entryId = id)) }
        full.expense?.let { insertExpense(it.copy(entryId = id)) }
        insertAttachments(full.attachments.map { it.copy(id = 0, entryId = id) })
        return id
    }
}

@Dao
interface TireSetDao {
    @Query("SELECT * FROM tire_set WHERE vehicleId = :vehicleId ORDER BY active DESC, name COLLATE NOCASE, id")
    fun observeForVehicle(vehicleId: Long): Flow<List<TireSetEntity>>

    @Insert suspend fun insert(set: TireSetEntity): Long
    @Update suspend fun update(set: TireSetEntity)

    @Query("DELETE FROM tire_set WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminder ORDER BY id")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminder WHERE vehicleId = :vehicleId ORDER BY id")
    fun observeForVehicle(vehicleId: Long): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminder WHERE id = :id")
    suspend fun get(id: Long): ReminderEntity?

    @Insert suspend fun insert(reminder: ReminderEntity): Long
    @Update suspend fun update(reminder: ReminderEntity)

    @Query("DELETE FROM reminder WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ObdDao {
    @Query("SELECT * FROM obd_reading WHERE vehicleId = :vehicleId ORDER BY takenAt DESC, id DESC LIMIT 1")
    fun observeLast(vehicleId: Long): Flow<ObdReadingEntity?>

    /** The newest reading that later ones can be measured from. */
    @Query(
        "SELECT * FROM obd_reading WHERE vehicleId = :vehicleId AND odometer IS NOT NULL " +
            "AND kmSinceCleared IS NOT NULL ORDER BY takenAt DESC, id DESC LIMIT 1",
    )
    suspend fun lastWithOdometer(vehicleId: Long): ObdReadingEntity?

    @Insert suspend fun insert(reading: ObdReadingEntity): Long
}

/** Whole-table access for backup and restore only. */
@Dao
interface BackupDao {
    @Query("SELECT * FROM vehicle ORDER BY id") suspend fun vehicles(): List<VehicleEntity>
    @Query("SELECT * FROM entry ORDER BY id") suspend fun entries(): List<EntryEntity>
    @Query("SELECT * FROM fuel_details ORDER BY entryId") suspend fun fuel(): List<FuelDetailsEntity>
    @Query("SELECT * FROM service_details ORDER BY entryId") suspend fun services(): List<ServiceDetailsEntity>
    @Query("SELECT * FROM service_item ORDER BY id") suspend fun serviceItems(): List<ServiceItemEntity>
    @Query("SELECT * FROM repair_details ORDER BY entryId") suspend fun repairs(): List<RepairDetailsEntity>
    @Query("SELECT * FROM tire_set ORDER BY id") suspend fun tireSets(): List<TireSetEntity>
    @Query("SELECT * FROM tire_details ORDER BY entryId") suspend fun tires(): List<TireDetailsEntity>
    @Query("SELECT * FROM expense_details ORDER BY entryId") suspend fun expenses(): List<ExpenseDetailsEntity>
    @Query("SELECT * FROM attachment ORDER BY id") suspend fun attachments(): List<AttachmentEntity>
    @Query("SELECT * FROM reminder ORDER BY id") suspend fun reminders(): List<ReminderEntity>

    @Query("SELECT * FROM obd_reading ORDER BY id") suspend fun obdReadings(): List<ObdReadingEntity>

    /** Everything else hangs off a vehicle and goes with it. */
    @Query("DELETE FROM vehicle") suspend fun deleteEverything()

    @Insert suspend fun insertVehicles(items: List<VehicleEntity>)
    @Insert suspend fun insertEntries(items: List<EntryEntity>)
    @Insert suspend fun insertFuel(items: List<FuelDetailsEntity>)
    @Insert suspend fun insertServices(items: List<ServiceDetailsEntity>)
    @Insert suspend fun insertServiceItems(items: List<ServiceItemEntity>)
    @Insert suspend fun insertRepairs(items: List<RepairDetailsEntity>)
    @Insert suspend fun insertTireSets(items: List<TireSetEntity>)
    @Insert suspend fun insertTires(items: List<TireDetailsEntity>)
    @Insert suspend fun insertExpenses(items: List<ExpenseDetailsEntity>)
    @Insert suspend fun insertAttachments(items: List<AttachmentEntity>)
    @Insert suspend fun insertReminders(items: List<ReminderEntity>)
    @Insert suspend fun insertObdReadings(items: List<ObdReadingEntity>)

    @Query("SELECT filePath FROM attachment UNION SELECT photoPath FROM vehicle WHERE photoPath IS NOT NULL")
    suspend fun referencedPhotos(): List<String>
}
