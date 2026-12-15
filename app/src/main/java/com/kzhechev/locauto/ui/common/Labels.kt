package com.kzhechev.locauto.ui.common

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CarRepair
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TireRepair
import androidx.compose.ui.graphics.vector.ImageVector
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.calc.CostCategory
import com.kzhechev.locauto.core.calc.ReminderStatus
import com.kzhechev.locauto.core.format.DateFormatter
import com.kzhechev.locauto.core.format.NumberFormatter
import com.kzhechev.locauto.core.model.EnergyType
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import com.kzhechev.locauto.core.model.TireAction
import com.kzhechev.locauto.core.model.TireSeason
import com.kzhechev.locauto.data.backup.BackupError
import com.kzhechev.locauto.data.db.EntryFull
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.db.TireSetEntity
import kotlin.math.abs

@get:StringRes
val EnergyType.label: Int
    get() = when (this) {
        EnergyType.PETROL -> R.string.energy_petrol
        EnergyType.DIESEL -> R.string.energy_diesel
        EnergyType.LPG -> R.string.energy_lpg
        EnergyType.CNG -> R.string.energy_cng
        EnergyType.ELECTRIC -> R.string.energy_electric
    }

@get:StringRes
val EnergyType.unit: Int
    get() = when (this) {
        EnergyType.ELECTRIC -> R.string.unit_kwh
        EnergyType.CNG -> R.string.unit_kg
        else -> R.string.unit_litre
    }

@get:StringRes
val EnergyType.per100: Int
    get() = when (this) {
        EnergyType.ELECTRIC -> R.string.kwh_per_100
        EnergyType.CNG -> R.string.kg_per_100
        else -> R.string.litres_per_100
    }

@get:StringRes
val EntryType.label: Int
    get() = when (this) {
        EntryType.FUEL -> R.string.type_fuel
        EntryType.SERVICE -> R.string.type_service
        EntryType.REPAIR -> R.string.type_repair
        EntryType.TIRES -> R.string.type_tires
        EntryType.EXPENSE -> R.string.type_expense
        EntryType.ODOMETER -> R.string.type_odometer
    }

val EntryType.icon: ImageVector
    get() = when (this) {
        EntryType.FUEL -> Icons.Filled.LocalGasStation
        EntryType.SERVICE -> Icons.Filled.Build
        EntryType.REPAIR -> Icons.Filled.CarRepair
        EntryType.TIRES -> Icons.Filled.TireRepair
        EntryType.EXPENSE -> Icons.Filled.Payments
        EntryType.ODOMETER -> Icons.Filled.Speed
    }

val EntryFull.icon: ImageVector
    get() = if (fuel?.energyType == EnergyType.ELECTRIC) Icons.Filled.EvStation else entry.type.icon

@get:StringRes
val ServiceItemKind.label: Int
    get() = when (this) {
        ServiceItemKind.ENGINE_OIL -> R.string.item_engine_oil
        ServiceItemKind.OIL_FILTER -> R.string.item_oil_filter
        ServiceItemKind.AIR_FILTER -> R.string.item_air_filter
        ServiceItemKind.CABIN_FILTER -> R.string.item_cabin_filter
        ServiceItemKind.FUEL_FILTER -> R.string.item_fuel_filter
        ServiceItemKind.SPARK_PLUGS -> R.string.item_spark_plugs
        ServiceItemKind.TIMING_BELT -> R.string.item_timing_belt
        ServiceItemKind.BRAKE_PADS -> R.string.item_brake_pads
        ServiceItemKind.BRAKE_DISCS -> R.string.item_brake_discs
        ServiceItemKind.BRAKE_FLUID -> R.string.item_brake_fluid
        ServiceItemKind.COOLANT -> R.string.item_coolant
        ServiceItemKind.TRANSMISSION_OIL -> R.string.item_transmission_oil
        ServiceItemKind.BATTERY -> R.string.item_battery
        ServiceItemKind.LPG_FILTERS -> R.string.item_lpg_filters
        ServiceItemKind.OTHER -> R.string.other
    }

@get:StringRes
val ExpenseCategory.label: Int
    get() = when (this) {
        ExpenseCategory.INSURANCE_LIABILITY -> R.string.cat_insurance_liability
        ExpenseCategory.INSURANCE_CASCO -> R.string.cat_insurance_casco
        ExpenseCategory.VIGNETTE -> R.string.cat_vignette
        ExpenseCategory.ROAD_TAX -> R.string.cat_road_tax
        ExpenseCategory.INSPECTION -> R.string.cat_inspection
        ExpenseCategory.WASH -> R.string.cat_wash
        ExpenseCategory.PARKING -> R.string.cat_parking
        ExpenseCategory.FINE -> R.string.cat_fine
        ExpenseCategory.TOLL -> R.string.cat_toll
        ExpenseCategory.ACCESSORIES -> R.string.cat_accessories
        ExpenseCategory.OTHER -> R.string.cat_other_expense
    }

@get:StringRes
val CostCategory.label: Int get() = expenseCategory?.label ?: type.label

@get:StringRes
val TireAction.label: Int
    get() = when (this) {
        TireAction.SWAP -> R.string.tire_swap
        TireAction.NEW_SET -> R.string.tire_new_set
        TireAction.ROTATION -> R.string.tire_rotation
        TireAction.REPAIR -> R.string.tire_repair
    }

@get:StringRes
val TireSeason.label: Int
    get() = when (this) {
        TireSeason.SUMMER -> R.string.season_summer
        TireSeason.WINTER -> R.string.season_winter
        TireSeason.ALL_SEASON -> R.string.season_all
    }

@get:StringRes
val BackupError.label: Int
    get() = when (this) {
        BackupError.NOT_A_BACKUP -> R.string.backup_error_not_a_backup
        BackupError.NEWER_VERSION -> R.string.backup_error_newer
        BackupError.PERMISSION_LOST -> R.string.backup_error_permission
        BackupError.WRITE_FAILED -> R.string.backup_error_write
        BackupError.READ_FAILED -> R.string.backup_error_read
    }

fun kmText(res: Resources, km: Int): String = res.getString(R.string.km_value, NumberFormatter.integer(km.toLong()))

/** One line that says what the entry is about. */
fun entryTitle(res: Resources, full: EntryFull, tireSets: List<TireSetEntity>): String {
    val type = res.getString(full.entry.type.label)
    return when (full.entry.type) {
        EntryType.FUEL -> full.fuel?.let {
            "${res.getString(it.energyType.label)} · ${NumberFormatter.milli(it.quantityMilli)} ${res.getString(it.energyType.unit)}"
        }
        EntryType.SERVICE -> full.serviceItems.joinToString { item ->
            if (item.kind == ServiceItemKind.OTHER && !item.details.isNullOrBlank()) item.details
            else res.getString(item.kind.label)
        }.ifEmpty { null }
        EntryType.REPAIR -> full.repair?.description
        EntryType.TIRES -> full.tire?.let { tire ->
            listOfNotNull(res.getString(tire.action.label), tireSets.find { it.id == tire.tireSetId }?.name)
                .joinToString(" · ")
        }
        EntryType.EXPENSE -> full.expense?.let { res.getString(it.category.label) }
        EntryType.ODOMETER -> null
    } ?: type
}

/** When a reminder is due, for example "16 Dec 2027 or 130,000 km". */
fun reminderDueText(res: Resources, reminder: ReminderEntity): String {
    val date = reminder.dueDate?.let { DateFormatter.format(it) }
    val km = reminder.dueOdometer?.let { kmText(res, it) }
    return if (date != null && km != null) res.getString(R.string.date_or_km, date, km) else date ?: km.orEmpty()
}

/** For example "12 days left · 800 km left (≈ 20 days)". */
fun reminderStatusText(res: Resources, status: ReminderStatus): String {
    fun days(count: Long) = res.getQuantityString(
        R.plurals.days, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), NumberFormatter.integer(count),
    )
    val parts = mutableListOf<String>()
    status.daysLeft?.let {
        parts += when {
            it < 0 -> res.getString(R.string.overdue_by, days(-it))
            it == 0L -> res.getString(R.string.due_today)
            else -> res.getString(R.string.time_left, days(it))
        }
    }
    status.kmLeft?.let {
        val km = kmText(res, abs(it))
        parts += when {
            it < 0 -> res.getString(R.string.overdue_by, km)
            else -> {
                val left = res.getString(R.string.time_left, km)
                val estimate = status.estimatedDaysLeft
                if (estimate == null) left else res.getString(R.string.with_estimate, left, days(estimate))
            }
        }
    }
    return parts.joinToString(" · ").ifEmpty { res.getString(R.string.no_due_set) }
}
