package com.kzhechev.locauto.ui.entry

import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.calc.FuelField
import com.kzhechev.locauto.core.calc.FuelTriad
import com.kzhechev.locauto.core.format.DecimalParser
import com.kzhechev.locauto.core.format.MoneyFormatter
import com.kzhechev.locauto.core.format.NumberFormatter
import com.kzhechev.locauto.core.model.EnergyType
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import com.kzhechev.locauto.core.model.TireAction
import com.kzhechev.locauto.data.db.AttachmentEntity
import com.kzhechev.locauto.data.db.EntryEntity
import com.kzhechev.locauto.data.db.EntryFull
import com.kzhechev.locauto.data.db.ExpenseDetailsEntity
import com.kzhechev.locauto.data.db.FuelDetailsEntity
import com.kzhechev.locauto.data.db.RepairDetailsEntity
import com.kzhechev.locauto.data.db.ServiceDetailsEntity
import com.kzhechev.locauto.data.db.ServiceItemEntity
import com.kzhechev.locauto.data.db.TireDetailsEntity
import com.kzhechev.locauto.data.repo.CarSnapshot
import com.kzhechev.locauto.ui.reminder.AutoReminders
import com.kzhechev.locauto.ui.reminder.PlannedReminder
import com.kzhechev.locauto.ui.reminder.VignettePeriod
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate

@Serializable
data class ServiceItemForm(
    val kind: ServiceItemKind,
    val details: String = "",
    val brand: String = "",
    val viscosity: String = "",
    val litres: String = "",
)

enum class EntryField { ODOMETER, TOTAL, QUANTITY, UNIT_PRICE, ITEMS, DESCRIPTION }

/** What the user has typed, as text. Fields of other entry types are kept while switching type. */
@Serializable
data class EntryForm(
    val type: EntryType = EntryType.FUEL,
    val dateEpochDay: Long = 0,
    val odometer: String = "",
    val total: String = "",
    val note: String = "",
    val photos: List<String> = emptyList(),
    val energyType: EnergyType = EnergyType.PETROL,
    val quantity: String = "",
    val unitPrice: String = "",
    /** The one of quantity / price / total the app filled in, not the user. */
    val computed: FuelField? = null,
    val isFull: Boolean = true,
    val missedPrevious: Boolean = false,
    val station: String = "",
    val shop: String = "",
    val items: List<ServiceItemForm> = emptyList(),
    val description: String = "",
    val parts: String = "",
    val tireAction: TireAction = TireAction.SWAP,
    val tireSetId: Long? = null,
    val category: ExpenseCategory = ExpenseCategory.INSURANCE_LIABILITY,
    /** Set up the reminder for the next time. */
    val remind: Boolean = true,
    val vignette: VignettePeriod = VignettePeriod.YEAR,
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(dateEpochDay)

    /** The reminders this entry will set, if the user leaves that on. */
    fun plannedReminders(car: CarSnapshot, today: LocalDate): List<PlannedReminder> = AutoReminders.plan(
        car,
        if (type == EntryType.SERVICE) items.map { it.kind }.toSet() else emptySet(),
        category.takeIf { type == EntryType.EXPENSE },
        vignette, date, odometer.toIntOrNull() ?: car.currentOdometer, today,
    )

    /** Applies a typed value and fills in the third of quantity / price / total. */
    fun editFuel(field: FuelField, text: String): EntryForm {
        val edited = when (field) {
            FuelField.QUANTITY -> copy(quantity = text)
            FuelField.UNIT_PRICE -> copy(unitPrice = text)
            FuelField.TOTAL -> copy(total = text)
        }
        val blank = buildSet {
            if (edited.quantity.isBlank()) add(FuelField.QUANTITY)
            if (edited.unitPrice.isBlank()) add(FuelField.UNIT_PRICE)
            if (edited.total.isBlank()) add(FuelField.TOTAL)
        }
        val target = FuelTriad.target(field, computed, blank)
        val result = FuelTriad.compute(
            target, DecimalParser.parse(edited.quantity), DecimalParser.parse(edited.unitPrice),
            DecimalParser.parse(edited.total),
        ) ?: return edited.copy(computed = computed.takeIf { it != field })
        return when (target) {
            FuelField.QUANTITY -> edited.copy(computed = target, quantity = NumberFormatter.input(result))
            FuelField.UNIT_PRICE -> edited.copy(computed = target, unitPrice = NumberFormatter.input(result, minDecimals = 2))
            FuelField.TOTAL -> edited.copy(computed = target, total = NumberFormatter.input(result, minDecimals = 2))
        }
    }

    /** Switches the energy type and offers the last price paid for it. */
    fun withEnergyType(type: EnergyType, car: CarSnapshot): EntryForm {
        val base = copy(energyType = type, unitPrice = "", computed = computed.takeIf { it != FuelField.UNIT_PRICE })
        val price = car.lastUnitPrice(type) ?: return base
        return base.copy(unitPrice = price)
            .let { if (it.quantity.isNotEmpty()) it.editFuel(FuelField.QUANTITY, it.quantity) else it }
    }

    fun toggleItem(kind: ServiceItemKind): EntryForm =
        if (items.any { it.kind == kind }) copy(items = items.filter { it.kind != kind })
        else copy(items = (items + ServiceItemForm(kind)).sortedBy { it.kind })

    fun updateItem(kind: ServiceItemKind, change: (ServiceItemForm) -> ServiceItemForm): EntryForm =
        copy(items = items.map { if (it.kind == kind) change(it) else it })

    fun validate(): Map<EntryField, Int> = buildMap {
        // A fill without km would silently distort consumption, so it is required there.
        val needsOdometer = type == EntryType.FUEL || type == EntryType.ODOMETER
        if (odometer.isBlank() && needsOdometer) put(EntryField.ODOMETER, R.string.error_required)
        if (type != EntryType.ODOMETER && total.isNotBlank() && DecimalParser.parseCents(total) == null) {
            put(EntryField.TOTAL, R.string.error_number)
        }
        when (type) {
            EntryType.FUEL -> {
                val milli = DecimalParser.parseMilli(quantity)
                if (milli == null || milli <= 0) put(EntryField.QUANTITY, R.string.error_quantity)
                if (unitPrice.isNotBlank() && DecimalParser.parseCents(unitPrice) == null) {
                    put(EntryField.UNIT_PRICE, R.string.error_number)
                }
            }
            EntryType.SERVICE -> if (items.isEmpty()) put(EntryField.ITEMS, R.string.error_service_items)
            EntryType.REPAIR -> if (description.isBlank()) put(EntryField.DESCRIPTION, R.string.error_required)
            EntryType.EXPENSE -> if (total.isBlank()) put(EntryField.TOTAL, R.string.error_required)
            EntryType.TIRES, EntryType.ODOMETER -> Unit
        }
    }

    /** Call only after [validate] found nothing. */
    fun toEntry(id: Long, vehicleId: Long, original: EntryFull?, now: Instant): EntryFull {
        fun String.orNull() = trim().ifEmpty { null }
        val known = original?.attachments.orEmpty().associateBy { it.filePath }
        return EntryFull(
            entry = EntryEntity(
                id, vehicleId, type, date, odometer.toIntOrNull(),
                if (type == EntryType.ODOMETER) null else DecimalParser.parseCents(total),
                note.orNull(), original?.entry?.createdAt ?: now, now,
            ),
            fuel = if (type != EntryType.FUEL) null else FuelDetailsEntity(
                id, energyType, DecimalParser.parseMilli(quantity)!!, DecimalParser.parseCents(unitPrice),
                isFull, missedPrevious, station.orNull(),
            ),
            service = if (type != EntryType.SERVICE) null else ServiceDetailsEntity(id, shop.orNull()),
            serviceItems = if (type != EntryType.SERVICE) emptyList() else items.map {
                val oil = it.kind == ServiceItemKind.ENGINE_OIL
                ServiceItemEntity(
                    0, id, it.kind, it.details.orNull(),
                    if (oil) it.brand.orNull() else null,
                    if (oil) it.viscosity.orNull() else null,
                    if (oil) DecimalParser.parseMilli(it.litres) else null,
                )
            },
            repair = if (type != EntryType.REPAIR) null
            else RepairDetailsEntity(id, description.trim(), parts.orNull(), shop.orNull()),
            tire = if (type != EntryType.TIRES) null else TireDetailsEntity(id, tireAction, tireSetId),
            expense = if (type != EntryType.EXPENSE) null else ExpenseDetailsEntity(id, category),
            attachments = photos.map { known[it] ?: AttachmentEntity(0, id, it, now) },
        )
    }

    companion object {
        fun from(full: EntryFull): EntryForm = EntryForm(
            type = full.entry.type,
            dateEpochDay = full.entry.date.toEpochDay(),
            odometer = full.entry.odometer?.toString().orEmpty(),
            total = full.entry.totalCost?.let { MoneyFormatter.toInput(it) }.orEmpty(),
            note = full.entry.note.orEmpty(),
            photos = full.attachments.map { it.filePath },
            energyType = full.fuel?.energyType ?: EnergyType.PETROL,
            quantity = full.fuel?.let { NumberFormatter.milliToInput(it.quantityMilli) }.orEmpty(),
            unitPrice = full.unitPriceText().orEmpty(),
            isFull = full.fuel?.isFull ?: true,
            missedPrevious = full.fuel?.missedPrevious ?: false,
            station = full.fuel?.station.orEmpty(),
            shop = full.service?.shop ?: full.repair?.shop.orEmpty(),
            items = full.serviceItems.map {
                ServiceItemForm(
                    it.kind, it.details.orEmpty(), it.oilBrand.orEmpty(), it.oilViscosity.orEmpty(),
                    it.oilQuantityMilli?.let { q -> NumberFormatter.milliToInput(q) }.orEmpty(),
                )
            },
            description = full.repair?.description.orEmpty(),
            parts = full.repair?.parts.orEmpty(),
            tireAction = full.tire?.action ?: TireAction.SWAP,
            tireSetId = full.tire?.tireSetId,
            category = full.expense?.category ?: ExpenseCategory.INSURANCE_LIABILITY,
        )

        fun new(
            car: CarSnapshot,
            type: EntryType?,
            item: ServiceItemKind?,
            category: ExpenseCategory?,
            today: LocalDate,
        ): EntryForm {
            val lastEnergy = car.entries.firstOrNull { it.fuel != null }?.fuel?.energyType
                ?.takeIf { it in car.vehicle.energyTypes }
            return EntryForm(
                type = type ?: EntryType.FUEL,
                dateEpochDay = today.toEpochDay(),
                odometer = car.currentOdometer.toString(),
                items = listOfNotNull(item?.let { ServiceItemForm(it) }),
                category = category ?: ExpenseCategory.INSURANCE_LIABILITY,
            ).withEnergyType(lastEnergy ?: car.vehicle.energyTypes.minOrNull() ?: EnergyType.PETROL, car)
        }
    }
}

private fun EntryFull.unitPriceText(): String? = fuel?.let { fuel ->
    FuelTriad.displayUnitPrice(fuel.unitPrice, fuel.quantityMilli, entry.totalCost)
        ?.let { NumberFormatter.input(it, minDecimals = 2) }
}

private fun CarSnapshot.lastUnitPrice(type: EnergyType): String? =
    entries.firstNotNullOfOrNull { full -> full.takeIf { it.fuel?.energyType == type }?.unitPriceText() }
