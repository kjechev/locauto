package com.kzhechev.locauto.core.calc

import java.time.LocalDate

data class OdometerReading(val date: LocalDate, val odometer: Int, val entryId: Long = 0)

sealed interface OdometerWarning {
    /** Lower than a reading from an earlier date. */
    data class LowerThanEarlier(val odometer: Int) : OdometerWarning

    /** Higher than a reading from a later date. */
    data class HigherThanLater(val odometer: Int) : OdometerWarning
}

object OdometerCalculator {
    fun current(initialOdometer: Int, readings: List<OdometerReading>): Int =
        maxOf(initialOdometer, readings.maxOfOrNull { it.odometer } ?: 0)

    /** Checks a new reading against its neighbours by date. Same-day readings are not compared. */
    fun validate(
        date: LocalDate,
        odometer: Int,
        initialOdometer: Int,
        others: List<OdometerReading>,
    ): OdometerWarning? {
        val before = maxOf(
            initialOdometer,
            others.filter { it.date < date }.maxOfOrNull { it.odometer } ?: 0,
        )
        if (odometer < before) return OdometerWarning.LowerThanEarlier(before)
        val after = others.filter { it.date > date }.minOfOrNull { it.odometer }
        if (after != null && odometer > after) return OdometerWarning.HigherThanLater(after)
        return null
    }

    /** Distance driven inside [range]; starts from the last reading known before the range. */
    fun distance(initialOdometer: Int, readings: List<OdometerReading>, range: DateRange): Int {
        val inside = readings.filter { it.date in range }
        if (inside.isEmpty()) return 0
        val before = range.start?.let { s -> readings.filter { it.date < s }.maxOfOrNull { it.odometer } }
        val first = inside.minOf { it.odometer }
        val base = when {
            before != null -> before
            else -> minOf(first, initialOdometer)
        }
        return (inside.maxOf { it.odometer } - base).coerceAtLeast(0)
    }
}
