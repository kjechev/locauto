package com.kzhechev.locauto.data.backup

import com.kzhechev.locauto.core.model.EnergyType
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import com.kzhechev.locauto.core.model.TireAction
import com.kzhechev.locauto.core.model.TireSeason
import com.kzhechev.locauto.data.db.AttachmentEntity
import com.kzhechev.locauto.data.db.EntryEntity
import com.kzhechev.locauto.data.db.ExpenseDetailsEntity
import com.kzhechev.locauto.data.db.FuelDetailsEntity
import com.kzhechev.locauto.data.db.ObdReadingEntity
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.db.RepairDetailsEntity
import com.kzhechev.locauto.data.db.ServiceDetailsEntity
import com.kzhechev.locauto.data.db.ServiceItemEntity
import com.kzhechev.locauto.data.db.TireDetailsEntity
import com.kzhechev.locauto.data.db.TireSetEntity
import com.kzhechev.locauto.data.db.VehicleEntity
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

// The on-disk backup format. Fields may be added (always with a default) but never renamed,
// removed or given another meaning; that needs a higher BACKUP_FORMAT and a converter in
// BackupManager.decode. Dates are epoch days, instants epoch millis, money cents.

const val BACKUP_APP = "LocAuto"
const val BACKUP_FORMAT = 1

@Serializable
data class BackupManifest(
    val app: String,
    val backupFormat: Int,
    val dbSchemaVersion: Int = 0,
    val appVersion: String = "",
    val exportedAt: String = "",
    val vehicles: Int = 0,
    val entries: Int = 0,
    val photos: Int = 0,
)

@Serializable
data class BackupData(
    val vehicles: List<VehicleDto>,
    val entries: List<EntryDto>,
    val fuel: List<FuelDto> = emptyList(),
    val services: List<ServiceDto> = emptyList(),
    val serviceItems: List<ServiceItemDto> = emptyList(),
    val repairs: List<RepairDto> = emptyList(),
    val tireSets: List<TireSetDto> = emptyList(),
    val tires: List<TireDto> = emptyList(),
    val expenses: List<ExpenseDto> = emptyList(),
    val attachments: List<AttachmentDto> = emptyList(),
    val reminders: List<ReminderDto> = emptyList(),
    val obdReadings: List<ObdReadingDto> = emptyList(),
) {
    val photoNames: Set<String>
        get() = (attachments.map { it.filePath } + vehicles.mapNotNull { it.photoPath }).toSet()
}

@Serializable
data class VehicleDto(
    val id: Long, val name: String, val make: String = "", val model: String = "", val year: Int? = null,
    val plate: String? = null, val vin: String? = null, val photoPath: String? = null,
    val initialOdometer: Int, val energyTypes: List<EnergyType>, val tankCapacityMilli: Long? = null,
    val lpgTankCapacityMilli: Long? = null, val batteryCapacityMilli: Long? = null,
    val archived: Boolean = false, val createdAt: Long, val engine: String? = null, val powerKw: Int? = null,
    val ratedConsumptionMilli: Long? = null,
) {
    fun toEntity() = VehicleEntity(
        id, name, make, model, year, plate, vin, photoPath, initialOdometer, energyTypes.toSet(),
        tankCapacityMilli, lpgTankCapacityMilli, batteryCapacityMilli, archived, Instant.ofEpochMilli(createdAt),
        engine, powerKw, ratedConsumptionMilli,
    )
}

fun VehicleEntity.toDto() = VehicleDto(
    id, name, make, model, year, plate, vin, photoPath, initialOdometer, energyTypes.sorted(),
    tankCapacityMilli, lpgTankCapacityMilli, batteryCapacityMilli, archived, createdAt.toEpochMilli(),
    engine, powerKw, ratedConsumptionMilli,
)

@Serializable
data class EntryDto(
    val id: Long, val vehicleId: Long, val type: EntryType, val date: Long, val odometer: Int? = null,
    val totalCost: Long? = null, val note: String? = null, val createdAt: Long, val updatedAt: Long,
) {
    fun toEntity() = EntryEntity(
        id, vehicleId, type, LocalDate.ofEpochDay(date), odometer, totalCost, note,
        Instant.ofEpochMilli(createdAt), Instant.ofEpochMilli(updatedAt),
    )
}

fun EntryEntity.toDto() = EntryDto(
    id, vehicleId, type, date.toEpochDay(), odometer, totalCost, note,
    createdAt.toEpochMilli(), updatedAt.toEpochMilli(),
)

@Serializable
data class FuelDto(
    val entryId: Long, val energyType: EnergyType, val quantityMilli: Long, val unitPrice: Long? = null,
    val isFull: Boolean, val missedPrevious: Boolean = false, val station: String? = null,
) {
    fun toEntity() = FuelDetailsEntity(entryId, energyType, quantityMilli, unitPrice, isFull, missedPrevious, station)
}

fun FuelDetailsEntity.toDto() =
    FuelDto(entryId, energyType, quantityMilli, unitPrice, isFull, missedPrevious, station)

@Serializable
data class ServiceDto(val entryId: Long, val shop: String? = null) {
    fun toEntity() = ServiceDetailsEntity(entryId, shop)
}

fun ServiceDetailsEntity.toDto() = ServiceDto(entryId, shop)

@Serializable
data class ServiceItemDto(
    val id: Long, val entryId: Long, val kind: ServiceItemKind, val details: String? = null,
    val oilBrand: String? = null, val oilViscosity: String? = null, val oilQuantityMilli: Long? = null,
) {
    fun toEntity() = ServiceItemEntity(id, entryId, kind, details, oilBrand, oilViscosity, oilQuantityMilli)
}

fun ServiceItemEntity.toDto() =
    ServiceItemDto(id, entryId, kind, details, oilBrand, oilViscosity, oilQuantityMilli)

@Serializable
data class RepairDto(
    val entryId: Long, val description: String, val parts: String? = null, val shop: String? = null,
) {
    fun toEntity() = RepairDetailsEntity(entryId, description, parts, shop)
}

fun RepairDetailsEntity.toDto() = RepairDto(entryId, description, parts, shop)

@Serializable
data class TireSetDto(
    val id: Long, val vehicleId: Long, val name: String, val season: TireSeason, val brand: String? = null,
    val size: String? = null, val dotYear: Int? = null, val active: Boolean = true,
) {
    fun toEntity() = TireSetEntity(id, vehicleId, name, season, brand, size, dotYear, active)
}

fun TireSetEntity.toDto() = TireSetDto(id, vehicleId, name, season, brand, size, dotYear, active)

@Serializable
data class TireDto(val entryId: Long, val action: TireAction, val tireSetId: Long? = null) {
    fun toEntity() = TireDetailsEntity(entryId, action, tireSetId)
}

fun TireDetailsEntity.toDto() = TireDto(entryId, action, tireSetId)

@Serializable
data class ExpenseDto(val entryId: Long, val category: ExpenseCategory) {
    fun toEntity() = ExpenseDetailsEntity(entryId, category)
}

fun ExpenseDetailsEntity.toDto() = ExpenseDto(entryId, category)

@Serializable
data class AttachmentDto(val id: Long, val entryId: Long, val filePath: String, val createdAt: Long) {
    fun toEntity() = AttachmentEntity(id, entryId, filePath, Instant.ofEpochMilli(createdAt))
}

fun AttachmentEntity.toDto() = AttachmentDto(id, entryId, filePath, createdAt.toEpochMilli())

@Serializable
data class ReminderDto(
    val id: Long, val vehicleId: Long, val title: String, val linkedServiceItem: ServiceItemKind? = null,
    val linkedExpenseCategory: ExpenseCategory? = null, val intervalKm: Int? = null,
    val intervalMonths: Int? = null, val dueDate: Long? = null, val dueOdometer: Int? = null,
    val lastDoneDate: Long? = null, val lastDoneOdometer: Int? = null, val notifyDaysBefore: Int = 14,
    val notifyKmBefore: Int = 1000, val enabled: Boolean = true, val snoozedUntil: Long? = null,
    val snoozedUntilOdometer: Int? = null, val fixedDate: Boolean = false,
) {
    fun toEntity() = ReminderEntity(
        id, vehicleId, title, linkedServiceItem, linkedExpenseCategory, intervalKm, intervalMonths,
        dueDate?.let(LocalDate::ofEpochDay), dueOdometer, lastDoneDate?.let(LocalDate::ofEpochDay),
        lastDoneOdometer, notifyDaysBefore, notifyKmBefore, enabled, snoozedUntil?.let(LocalDate::ofEpochDay),
        snoozedUntilOdometer, fixedDate,
    )
}

fun ReminderEntity.toDto() = ReminderDto(
    id, vehicleId, title, linkedServiceItem, linkedExpenseCategory, intervalKm, intervalMonths,
    dueDate?.toEpochDay(), dueOdometer, lastDoneDate?.toEpochDay(), lastDoneOdometer, notifyDaysBefore,
    notifyKmBefore, enabled, snoozedUntil?.toEpochDay(), snoozedUntilOdometer, fixedDate,
)

@Serializable
data class ObdReadingDto(
    val id: Long, val vehicleId: Long, val takenAt: Long, val odometer: Int? = null,
    val kmSinceCleared: Int? = null, val kmWithWarningLight: Int? = null, val warningLight: Boolean? = null,
    val faultCodes: String? = null, val pendingCodes: String? = null, val voltageMilli: Int? = null,
    val coolantC: Int? = null, val oilC: Int? = null, val ambientC: Int? = null, val fuelPercent: Int? = null,
) {
    fun toEntity() = ObdReadingEntity(
        id, vehicleId, Instant.ofEpochMilli(takenAt), odometer, kmSinceCleared, kmWithWarningLight, warningLight,
        faultCodes, pendingCodes, voltageMilli, coolantC, oilC, ambientC, fuelPercent,
    )
}

fun ObdReadingEntity.toDto() = ObdReadingDto(
    id, vehicleId, takenAt.toEpochMilli(), odometer, kmSinceCleared, kmWithWarningLight, warningLight,
    faultCodes, pendingCodes, voltageMilli, coolantC, oilC, ambientC, fuelPercent,
)
