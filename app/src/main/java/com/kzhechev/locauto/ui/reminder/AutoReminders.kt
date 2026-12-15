package com.kzhechev.locauto.ui.reminder

import androidx.annotation.StringRes
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import com.kzhechev.locauto.data.db.ReminderEntity
import com.kzhechev.locauto.data.repo.CarSnapshot
import com.kzhechev.locauto.data.repo.markedDone
import com.kzhechev.locauto.ui.common.label
import java.time.LocalDate

/** How long a vignette lasts. A week cannot repeat by itself, so it has no months. */
enum class VignettePeriod(@param:StringRes val label: Int, val months: Int?, val notifyDaysBefore: Int) {
    WEEK(R.string.period_week, null, 1),
    MONTH(R.string.period_month, 1, 3),
    QUARTER(R.string.period_quarter, 3, 7),
    YEAR(R.string.period_year, 12, 14);

    fun end(start: LocalDate): LocalDate = if (months == null) start.plusDays(7) else start.plusMonths(months.toLong())
}

/** [reminder] is ready to save, except that a new one (id 0) still needs its title. */
data class PlannedReminder(@param:StringRes val title: Int, val reminder: ReminderEntity)

/** The next reminder that follows from logging a service or an expense. */
object AutoReminders {
    private class Interval(@param:StringRes val title: Int, val km: Int?, val months: Int?)

    private fun interval(item: ServiceItemKind): Interval? = when (item) {
        ServiceItemKind.ENGINE_OIL -> Interval(R.string.template_oil, 15_000, 12)
        ServiceItemKind.AIR_FILTER -> Interval(item.label, 30_000, 24)
        ServiceItemKind.CABIN_FILTER -> Interval(item.label, 15_000, 12)
        ServiceItemKind.FUEL_FILTER, ServiceItemKind.SPARK_PLUGS -> Interval(item.label, 60_000, null)
        ServiceItemKind.BRAKE_FLUID -> Interval(item.label, null, 24)
        ServiceItemKind.LPG_FILTERS -> Interval(item.label, 15_000, null)
        // The rest differ too much between cars to guess.
        else -> null
    }

    private fun interval(category: ExpenseCategory): Interval? = when (category) {
        ExpenseCategory.INSURANCE_LIABILITY, ExpenseCategory.INSURANCE_CASCO, ExpenseCategory.VIGNETTE,
        ExpenseCategory.ROAD_TAX, ExpenseCategory.INSPECTION,
        -> Interval(category.label, null, 12)
        else -> null
    }

    fun plan(
        car: CarSnapshot,
        items: Set<ServiceItemKind>,
        category: ExpenseCategory?,
        vignette: VignettePeriod,
        date: LocalDate,
        odometer: Int,
        today: LocalDate,
    ): List<PlannedReminder> {
        val service = items.sorted().mapNotNull { item ->
            val newer = car.entries.any { e -> e.entry.date > date && e.serviceItems.any { it.kind == item } }
            if (newer) return@mapNotNull null
            val linked = car.reminders.filter { it.linkedServiceItem == item }
            next(car, linked, interval(item), date, odometer) { it.copy(linkedServiceItem = item) }
        }
        val expense = category?.let { cat ->
            val newer = car.entries.any { it.entry.date > date && it.expense?.category == cat }
            if (newer) return@let null
            val linked = car.reminders.filter { it.linkedExpenseCategory == cat }
            val planned = next(car, linked, interval(cat), date, odometer) { it.copy(linkedExpenseCategory = cat) }
            if (cat == ExpenseCategory.VIGNETTE) planned?.let { it.copy(reminder = it.reminder.lasting(vignette, date)) }
            else planned
            // An old payment that has long run out says nothing about the current one.
        }?.takeIf { planned -> planned.reminder.dueDate.let { it == null || it >= today } }
        return service + listOfNotNull(expense)
    }

    private fun next(
        car: CarSnapshot,
        linked: List<ReminderEntity>,
        interval: Interval?,
        date: LocalDate,
        odometer: Int,
        link: (ReminderEntity) -> ReminderEntity,
    ): PlannedReminder? {
        val existing = linked.maxByOrNull { it.enabled }
        if (existing == null) {
            if (interval == null) return null
            val fresh = link(
                ReminderEntity(
                    vehicleId = car.vehicle.id, title = "", intervalKm = interval.km, intervalMonths = interval.months,
                ),
            )
            return PlannedReminder(interval.title, fresh.markedDone(date, odometer))
        }
        if (existing.lastDoneDate != null && existing.lastDoneDate >= date) return null
        val repeats = existing.intervalKm != null || existing.intervalMonths != null
        return when {
            // The user switched it off.
            repeats && !existing.enabled -> null
            repeats -> PlannedReminder(interval?.title ?: 0, existing.markedDone(date, odometer))
            interval == null -> null
            else -> PlannedReminder(
                interval.title,
                existing.copy(enabled = true, intervalKm = interval.km, intervalMonths = interval.months)
                    .markedDone(date, odometer),
            )
        }
    }

    private fun ReminderEntity.lasting(period: VignettePeriod, start: LocalDate) = copy(
        intervalKm = null, intervalMonths = period.months, dueDate = period.end(start), dueOdometer = null,
        fixedDate = false, notifyDaysBefore = period.notifyDaysBefore,
    )
}
