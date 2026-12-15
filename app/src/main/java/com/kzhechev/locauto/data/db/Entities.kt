package com.kzhechev.locauto.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.kzhechev.locauto.core.model.EnergyType
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import com.kzhechev.locauto.core.model.TireAction
import com.kzhechev.locauto.core.model.TireSeason
import java.time.Instant
import java.time.LocalDate

// Any change here needs a new schema version, a Migration and a migration test (PLAN.md, rule 2),
// plus the matching field in data/backup/BackupModels.kt.

@Entity(tableName = "vehicle")
data class VehicleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val make: String = "",
    val model: String = "",
    val year: Int? = null,
    val plate: String? = null,
    val vin: String? = null,
    /** File name inside the photos directory. */
    val photoPath: String? = null,
    val initialOdometer: Int,
    val energyTypes: Set<EnergyType>,
    val tankCapacityMilli: Long? = null,
    val lpgTankCapacityMilli: Long? = null,
    val batteryCapacityMilli: Long? = null,
    val archived: Boolean = false,
    val createdAt: Instant,
    /** For example "1.7 CDTI". */
    val engine: String? = null,
    val powerKw: Int? = null,
    /** The manufacturer's combined consumption per 100 km, in thousandths of a litre. */
    val ratedConsumptionMilli: Long? = null,
)

@Entity(
    tableName = "entry",
    foreignKeys = [
        ForeignKey(VehicleEntity::class, ["id"], ["vehicleId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("vehicleId", "date")],
)
data class EntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val type: EntryType,
    val date: LocalDate,
    val odometer: Int? = null,
    val totalCost: Long? = null,
    val note: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Entity(
    tableName = "fuel_details",
    foreignKeys = [ForeignKey(EntryEntity::class, ["id"], ["entryId"], onDelete = ForeignKey.CASCADE)],
)
data class FuelDetailsEntity(
    @PrimaryKey val entryId: Long,
    val energyType: EnergyType,
    /** Thousandths of L / kWh / kg, so sums stay exact. */
    val quantityMilli: Long,
    val unitPrice: Long? = null,
    val isFull: Boolean = true,
    val missedPrevious: Boolean = false,
    val station: String? = null,
)

@Entity(
    tableName = "service_details",
    foreignKeys = [ForeignKey(EntryEntity::class, ["id"], ["entryId"], onDelete = ForeignKey.CASCADE)],
)
data class ServiceDetailsEntity(@PrimaryKey val entryId: Long, val shop: String? = null)

@Entity(
    tableName = "service_item",
    foreignKeys = [ForeignKey(EntryEntity::class, ["id"], ["entryId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("entryId")],
)
data class ServiceItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entryId: Long,
    val kind: ServiceItemKind,
    val details: String? = null,
    val oilBrand: String? = null,
    val oilViscosity: String? = null,
    val oilQuantityMilli: Long? = null,
)

@Entity(
    tableName = "repair_details",
    foreignKeys = [ForeignKey(EntryEntity::class, ["id"], ["entryId"], onDelete = ForeignKey.CASCADE)],
)
data class RepairDetailsEntity(
    @PrimaryKey val entryId: Long,
    val description: String,
    val parts: String? = null,
    val shop: String? = null,
)

@Entity(
    tableName = "tire_set",
    foreignKeys = [
        ForeignKey(VehicleEntity::class, ["id"], ["vehicleId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("vehicleId")],
)
data class TireSetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val name: String,
    val season: TireSeason,
    val brand: String? = null,
    val size: String? = null,
    val dotYear: Int? = null,
    val active: Boolean = true,
)

@Entity(
    tableName = "tire_details",
    foreignKeys = [
        ForeignKey(EntryEntity::class, ["id"], ["entryId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(TireSetEntity::class, ["id"], ["tireSetId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("tireSetId")],
)
data class TireDetailsEntity(
    @PrimaryKey val entryId: Long,
    val action: TireAction,
    val tireSetId: Long? = null,
)

@Entity(
    tableName = "expense_details",
    foreignKeys = [ForeignKey(EntryEntity::class, ["id"], ["entryId"], onDelete = ForeignKey.CASCADE)],
)
data class ExpenseDetailsEntity(@PrimaryKey val entryId: Long, val category: ExpenseCategory)

@Entity(
    tableName = "attachment",
    foreignKeys = [ForeignKey(EntryEntity::class, ["id"], ["entryId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("entryId")],
)
data class AttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entryId: Long,
    /** File name inside the photos directory. */
    val filePath: String,
    val createdAt: Instant,
)

@Entity(
    tableName = "reminder",
    foreignKeys = [
        ForeignKey(VehicleEntity::class, ["id"], ["vehicleId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("vehicleId")],
)
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val title: String,
    val linkedServiceItem: ServiceItemKind? = null,
    val linkedExpenseCategory: ExpenseCategory? = null,
    val intervalKm: Int? = null,
    val intervalMonths: Int? = null,
    val dueDate: LocalDate? = null,
    val dueOdometer: Int? = null,
    val lastDoneDate: LocalDate? = null,
    val lastDoneOdometer: Int? = null,
    val notifyDaysBefore: Int = 14,
    val notifyKmBefore: Int = 1000,
    val enabled: Boolean = true,
    val snoozedUntil: LocalDate? = null,
    val snoozedUntilOdometer: Int? = null,
    /** Repeats on the same calendar day (tire season) instead of counting from the day it was done. */
    val fixedDate: Boolean = false,
)

/** What the car's computer said during one sync. Everything is optional: cars differ in what they share. */
@Entity(
    tableName = "obd_reading",
    foreignKeys = [
        ForeignKey(VehicleEntity::class, ["id"], ["vehicleId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("vehicleId")],
)
data class ObdReadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val takenAt: Instant,
    /** The odometer the user confirmed, the base for estimating the next one. */
    val odometer: Int? = null,
    val kmSinceCleared: Int? = null,
    val kmWithWarningLight: Int? = null,
    val warningLight: Boolean? = null,
    /** Space separated, for example "P0420 P0133". Empty when the car reported none. */
    val faultCodes: String? = null,
    val pendingCodes: String? = null,
    val voltageMilli: Int? = null,
    val coolantC: Int? = null,
    val oilC: Int? = null,
    val ambientC: Int? = null,
    val fuelPercent: Int? = null,
)

/** An entry together with everything that belongs to it. */
data class EntryFull(
    @Embedded val entry: EntryEntity,
    @Relation(parentColumn = "id", entityColumn = "entryId") val fuel: FuelDetailsEntity? = null,
    @Relation(parentColumn = "id", entityColumn = "entryId") val service: ServiceDetailsEntity? = null,
    @Relation(parentColumn = "id", entityColumn = "entryId") val serviceItems: List<ServiceItemEntity> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "entryId") val repair: RepairDetailsEntity? = null,
    @Relation(parentColumn = "id", entityColumn = "entryId") val tire: TireDetailsEntity? = null,
    @Relation(parentColumn = "id", entityColumn = "entryId") val expense: ExpenseDetailsEntity? = null,
    @Relation(parentColumn = "id", entityColumn = "entryId") val attachments: List<AttachmentEntity> = emptyList(),
)

data class ReadingRow(val entryId: Long, val vehicleId: Long, val date: LocalDate, val odometer: Int)
