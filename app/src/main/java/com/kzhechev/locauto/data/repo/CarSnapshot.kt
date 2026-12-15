package com.kzhechev.locauto.data.repo

import com.kzhechev.locauto.core.calc.ConsumptionCalculator
import com.kzhechev.locauto.core.calc.ConsumptionResult
import com.kzhechev.locauto.core.calc.CostCalculator
import com.kzhechev.locauto.core.calc.CostItem
import com.kzhechev.locauto.core.calc.DateRange
import com.kzhechev.locauto.core.calc.Fill
import com.kzhechev.locauto.core.calc.OdometerCalculator
import com.kzhechev.locauto.core.calc.OdometerReading
import com.kzhechev.locauto.core.calc.ReminderCalculator
import com.kzhechev.locauto.core.calc.ReminderSpec
import com.kzhechev.locauto.core.calc.ReminderStatus
import com.kzhechev.locauto.core.calc.TireCalculator
import com.kzhechev.locauto.core.calc.TireMount
import com.kzhechev.locauto.core.calc.TireUsage
import com.kzhechev.locauto.core.model.EnergyType
import com.kzhechev.locauto.core.model.TireAction
import com.kzhechev.locauto.data.db.EntryFull
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.db.TireSetEntity
import com.kzhechev.locauto.data.db.VehicleEntity
import java.time.LocalDate
import java.time.ZoneId

/** Everything known about one car, with the derived numbers every screen shares. */
class CarSnapshot(
    val vehicle: VehicleEntity,
    /** Newest first. */
    val entries: List<EntryFull>,
    val tireSets: List<TireSetEntity>,
    val reminders: List<ReminderEntity>,
) {
    val readings: List<OdometerReading> = entries.mapNotNull { full ->
        full.entry.odometer?.let { OdometerReading(full.entry.date, it, full.entry.id) }
    }
    val currentOdometer: Int = OdometerCalculator.current(vehicle.initialOdometer, readings)
    val firstOdometer: Int = minOf(vehicle.initialOdometer, readings.minOfOrNull { it.odometer } ?: Int.MAX_VALUE)

    val costs: List<CostItem> = entries.mapNotNull { full ->
        full.entry.totalCost?.let { CostItem(full.entry.date, full.entry.type, it, full.expense?.category) }
    }

    /** Only energy types that have at least one fill, in enum order. */
    val consumption: Map<EnergyType, ConsumptionResult> = entries
        .filter { it.fuel != null && it.entry.odometer != null }
        .groupBy { it.fuel!!.energyType }
        .toSortedMap()
        .mapValues { (_, list) ->
            ConsumptionCalculator.calculate(
                list.map {
                    Fill(
                        it.entry.id, it.entry.date, it.entry.odometer!!, it.fuel!!.quantityMilli,
                        it.entry.totalCost, it.fuel.isFull, it.fuel.missedPrevious,
                    )
                },
            )
        }

    val costPerKm: Double? get() = CostCalculator.perKm(CostCalculator.total(costs), currentOdometer - firstOdometer)

    fun distance(range: DateRange): Int =
        if (range == DateRange.ALL) currentOdometer - firstOdometer
        else OdometerCalculator.distance(vehicle.initialOdometer, readings, range)

    val tireUsage: TireUsage by lazy {
        TireCalculator.usage(
            entries.filter { it.tire?.action == TireAction.SWAP || it.tire?.action == TireAction.NEW_SET }
                .map { TireMount(it.entry.id, it.entry.date, it.entry.odometer, it.tire!!.tireSetId) },
            currentOdometer,
        )
    }

    /** Enabled first, most urgent first. */
    fun reminderStatuses(today: LocalDate): List<Pair<ReminderEntity, ReminderStatus>> =
        reminders.map { it to it.status(vehicle, readings, today) }
            .sortedWith(compareBy({ !it.first.enabled }, { it.second.state }, { it.second.urgencyDays }))
}

fun ReminderEntity.toSpec() = ReminderSpec(
    intervalKm, intervalMonths, dueDate, dueOdometer, notifyDaysBefore, notifyKmBefore, fixedDate,
)

fun ReminderEntity.status(
    vehicle: VehicleEntity,
    readings: List<OdometerReading>,
    today: LocalDate,
): ReminderStatus {
    val initial = OdometerReading(
        vehicle.createdAt.atZone(ZoneId.systemDefault()).toLocalDate(), vehicle.initialOdometer,
    )
    // The starting odometer counts as a reading unless older history was entered afterwards.
    val all = if (readings.none { it.date <= initial.date }) readings + initial else readings
    return ReminderCalculator.status(
        toSpec(), OdometerCalculator.current(vehicle.initialOdometer, readings), all, today,
    )
}

fun ReminderEntity.isSnoozed(today: LocalDate, currentOdometer: Int): Boolean =
    (snoozedUntil != null && today < snoozedUntil) ||
        (snoozedUntilOdometer != null && currentOdometer < snoozedUntilOdometer)

fun ReminderEntity.markedDone(date: LocalDate, odometer: Int): ReminderEntity {
    val next = ReminderCalculator.nextDue(toSpec(), date, odometer)
    return copy(
        lastDoneDate = date,
        lastDoneOdometer = odometer,
        dueDate = if (next == null) dueDate else next.date,
        dueOdometer = if (next == null) dueOdometer else next.odometer,
        enabled = enabled && next != null,
        snoozedUntil = null,
        snoozedUntilOdometer = null,
    )
}
