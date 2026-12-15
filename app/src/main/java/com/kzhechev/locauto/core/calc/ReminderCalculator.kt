package com.kzhechev.locauto.core.calc

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

data class ReminderSpec(
    val intervalKm: Int? = null,
    val intervalMonths: Int? = null,
    val dueDate: LocalDate? = null,
    val dueOdometer: Int? = null,
    val notifyDaysBefore: Int = 14,
    val notifyKmBefore: Int = 1000,
    /** Same calendar day every year (tire season) instead of counting from the day it was done. */
    val fixedCalendarDate: Boolean = false,
)

enum class ReminderState { OVERDUE, DUE_SOON, OK }

data class ReminderStatus(
    val state: ReminderState,
    val daysLeft: Long?,
    val kmLeft: Int?,
    /** When the km limit will be reached at the average pace. */
    val estimatedDate: LocalDate?,
    val estimatedDaysLeft: Long?,
) {
    /** Smaller is more urgent. */
    val urgencyDays: Long
        get() = when {
            kmLeft != null && kmLeft < 0 -> minOf(daysLeft ?: -1, -1)
            else -> listOfNotNull(daysLeft, estimatedDaysLeft).minOrNull() ?: Long.MAX_VALUE
        }
}

data class NextDue(val date: LocalDate?, val odometer: Int?)

object ReminderCalculator {
    private const val WINDOW_DAYS = 90L
    private const val MIN_SPAN_DAYS = 7L

    /** Average km per day over the last 90 days, else over all time; null without enough data. */
    fun averageDailyKm(readings: List<OdometerReading>, today: LocalDate): Double? {
        val windowStart = today.minusDays(WINDOW_DAYS)
        return pace(readings.filter { it.date in DateRange(windowStart, today) }) ?: pace(readings)
    }

    private fun pace(readings: List<OdometerReading>): Double? {
        if (readings.size < 2) return null
        val first = readings.minWith(compareBy({ it.date }, { it.odometer }))
        val last = readings.maxWith(compareBy({ it.date }, { it.odometer }))
        val days = ChronoUnit.DAYS.between(first.date, last.date)
        val km = last.odometer - first.odometer
        return if (days < MIN_SPAN_DAYS || km <= 0) null else km.toDouble() / days
    }

    fun status(
        spec: ReminderSpec,
        currentOdometer: Int,
        readings: List<OdometerReading>,
        today: LocalDate,
    ): ReminderStatus {
        val daysLeft = spec.dueDate?.let { ChronoUnit.DAYS.between(today, it) }
        val kmLeft = spec.dueOdometer?.let { it - currentOdometer }

        // Count from the day of the last reading: the car kept moving since then. An estimate
        // never makes a reminder overdue, only a real reading or date does.
        val estimatedDaysLeft = if (kmLeft == null || kmLeft < 0) null else {
            averageDailyKm(readings, today)?.let { pace ->
                val since = readings.filter { it.odometer == currentOdometer }.minOfOrNull { it.date } ?: today
                val fromReading = ceil(kmLeft / pace).toLong().coerceAtMost(36_500)
                (ChronoUnit.DAYS.between(today, since) + fromReading).coerceAtLeast(0)
            }
        }

        val state = when {
            (daysLeft != null && daysLeft < 0) || (kmLeft != null && kmLeft < 0) -> ReminderState.OVERDUE
            (daysLeft != null && daysLeft <= spec.notifyDaysBefore) ||
                (kmLeft != null && kmLeft <= spec.notifyKmBefore) ||
                (estimatedDaysLeft != null && estimatedDaysLeft <= spec.notifyDaysBefore) -> ReminderState.DUE_SOON
            else -> ReminderState.OK
        }
        return ReminderStatus(
            state, daysLeft, kmLeft, estimatedDaysLeft?.let { today.plusDays(it) }, estimatedDaysLeft,
        )
    }

    /** Null when the reminder does not repeat. */
    fun nextDue(spec: ReminderSpec, doneDate: LocalDate, doneOdometer: Int): NextDue? {
        if (spec.intervalKm == null && spec.intervalMonths == null) return null
        val date = spec.intervalMonths?.let { months ->
            val due = spec.dueDate
            if (spec.fixedCalendarDate && due != null && months > 0) {
                generateSequence(1L) { it + 1 }.map { due.plusMonths(it * months) }.first { it > doneDate }
            } else {
                doneDate.plusMonths(months.toLong())
            }
        }
        return NextDue(date, spec.intervalKm?.let { doneOdometer + it })
    }
}
