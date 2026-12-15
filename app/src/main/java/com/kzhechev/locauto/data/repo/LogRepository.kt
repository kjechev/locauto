package com.kzhechev.locauto.data.repo

import com.kzhechev.locauto.core.calc.OdometerReading
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.data.db.EntryDao
import com.kzhechev.locauto.data.db.EntryFull
import com.kzhechev.locauto.data.db.EntryEntity
import com.kzhechev.locauto.data.db.ObdDao
import com.kzhechev.locauto.data.db.ObdReadingEntity
import com.kzhechev.locauto.data.db.ReminderDao
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.db.TireSetDao
import com.kzhechev.locauto.data.db.TireSetEntity
import com.kzhechev.locauto.data.db.VehicleDao
import com.kzhechev.locauto.data.db.VehicleEntity
import com.kzhechev.locauto.reminders.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

data class GarageCar(
    val vehicle: VehicleEntity,
    val readings: List<OdometerReading>,
    val reminders: List<ReminderEntity>,
)

@Singleton
class LogRepository @Inject constructor(
    private val vehicles: VehicleDao,
    private val entries: EntryDao,
    private val tireSets: TireSetDao,
    private val reminders: ReminderDao,
    private val obd: ObdDao,
    private val photos: PhotoStore,
    private val scheduler: ReminderScheduler,
) {
    fun observeGarage(): Flow<List<GarageCar>> =
        combine(vehicles.observeAll(), entries.observeReadings(), reminders.observeAll()) { cars, readings, all ->
            val readingsByCar = readings.groupBy({ it.vehicleId }) { OdometerReading(it.date, it.odometer, it.entryId) }
            val remindersByCar = all.groupBy { it.vehicleId }
            cars.map { GarageCar(it, readingsByCar[it.id].orEmpty(), remindersByCar[it.id].orEmpty()) }
        }.flowOn(Dispatchers.Default)

    /** Null when the car does not exist (any more). */
    fun observeCar(vehicleId: Long): Flow<CarSnapshot?> =
        combine(
            vehicles.observe(vehicleId),
            entries.observeForVehicle(vehicleId),
            tireSets.observeForVehicle(vehicleId),
            reminders.observeForVehicle(vehicleId),
        ) { car, list, sets, due -> car?.let { CarSnapshot(it, list, sets, due) } }
            .flowOn(Dispatchers.Default)

    suspend fun car(vehicleId: Long): CarSnapshot? = observeCar(vehicleId).first()

    suspend fun vehicle(id: Long): VehicleEntity? = vehicles.get(id)

    suspend fun saveVehicle(vehicle: VehicleEntity): Long {
        val oldPhoto = if (vehicle.id == 0L) null else vehicles.get(vehicle.id)?.photoPath
        val id = if (vehicle.id == 0L) vehicles.insert(vehicle) else vehicle.id.also { vehicles.update(vehicle) }
        if (oldPhoto != null && oldPhoto != vehicle.photoPath) photos.delete(listOf(oldPhoto))
        scheduler.checkNow()
        return id
    }

    suspend fun setArchived(id: Long, archived: Boolean) {
        vehicles.setArchived(id, archived)
        scheduler.checkNow()
    }

    suspend fun deleteVehicle(id: Long) {
        val snapshot = car(id) ?: return
        vehicles.delete(id)
        photos.delete(
            snapshot.entries.flatMap { e -> e.attachments.map { it.filePath } } +
                listOfNotNull(snapshot.vehicle.photoPath),
        )
        scheduler.checkNow()
    }

    suspend fun entry(id: Long): EntryFull? = entries.get(id)

    suspend fun saveEntry(entry: EntryFull): Long {
        val before = if (entry.entry.id == 0L) emptyList()
        else entries.get(entry.entry.id)?.attachments.orEmpty().map { it.filePath }
        val id = entries.save(entry)
        // Files go only after the database no longer points at them.
        photos.delete(before - entry.attachments.map { it.filePath }.toSet())
        scheduler.checkNow()
        return id
    }

    suspend fun deleteEntry(id: Long) {
        val files = entries.get(id)?.attachments.orEmpty().map { it.filePath }
        entries.delete(id)
        photos.delete(files)
        scheduler.checkNow()
    }

    suspend fun saveTireSet(set: TireSetEntity): Long =
        if (set.id == 0L) tireSets.insert(set) else set.id.also { tireSets.update(set) }

    suspend fun deleteTireSet(id: Long) = tireSets.delete(id)

    suspend fun reminder(id: Long): ReminderEntity? = reminders.get(id)

    suspend fun saveReminder(reminder: ReminderEntity): Long {
        val id = if (reminder.id == 0L) reminders.insert(reminder) else reminder.id.also { reminders.update(reminder) }
        scheduler.checkNow()
        return id
    }

    suspend fun deleteReminder(id: Long) {
        reminders.delete(id)
        scheduler.checkNow()
    }

    fun observeLastObdReading(vehicleId: Long): Flow<ObdReadingEntity?> = obd.observeLast(vehicleId)

    suspend fun lastObdReadingWithOdometer(vehicleId: Long): ObdReadingEntity? = obd.lastWithOdometer(vehicleId)

    /** Keeps the reading, and logs its odometer when the car has moved on. */
    suspend fun saveObdReading(reading: ObdReadingEntity, vin: String?) {
        val snapshot = car(reading.vehicleId) ?: return
        obd.insert(reading)
        if (vin != null && snapshot.vehicle.vin.isNullOrBlank()) vehicles.update(snapshot.vehicle.copy(vin = vin))
        val odometer = reading.odometer
        if (odometer != null && odometer != snapshot.currentOdometer) {
            entries.save(
                EntryFull(
                    EntryEntity(
                        vehicleId = reading.vehicleId, type = EntryType.ODOMETER,
                        date = reading.takenAt.atZone(ZoneId.systemDefault()).toLocalDate(), odometer = odometer,
                        note = "OBD2", createdAt = reading.takenAt, updatedAt = reading.takenAt,
                    ),
                ),
            )
        }
        scheduler.checkNow()
    }

    suspend fun markReminderDone(id: Long, date: LocalDate, odometer: Int) {
        reminders.get(id)?.let { saveReminder(it.markedDone(date, odometer)) }
    }

    /** Enabled reminders this entry probably completes. */
    suspend fun remindersCompletedBy(entry: EntryFull): List<ReminderEntity> {
        val kinds = entry.serviceItems.map { it.kind }.toSet()
        val category = entry.expense?.category
        return reminders.observeForVehicle(entry.entry.vehicleId).first().filter {
            it.enabled && (it.lastDoneDate == null || it.lastDoneDate < entry.entry.date) && when (entry.entry.type) {
                EntryType.SERVICE -> it.linkedServiceItem in kinds
                EntryType.EXPENSE -> category != null && it.linkedExpenseCategory == category
                else -> false
            }
        }
    }
}
