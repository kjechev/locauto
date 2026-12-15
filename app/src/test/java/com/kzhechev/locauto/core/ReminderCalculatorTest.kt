package com.kzhechev.locauto.core

import com.kzhechev.locauto.core.calc.NextDue
import com.kzhechev.locauto.core.calc.OdometerReading
import com.kzhechev.locauto.core.calc.ReminderCalculator
import com.kzhechev.locauto.core.calc.ReminderSpec
import com.kzhechev.locauto.core.calc.ReminderState
import com.kzhechev.locauto.ui.reminder.ReminderTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ReminderCalculatorTest {
    private val today = LocalDate.of(2026, 6, 1)

    /** 50 km a day up to [daysAgo] days ago, at [km]. */
    private fun steady(km: Int = 10_000, daysAgo: Long = 0) = listOf(
        OdometerReading(today.minusDays(daysAgo + 60), km - 3000), OdometerReading(today.minusDays(daysAgo), km),
    )

    private fun state(spec: ReminderSpec, km: Int = 10_000, readings: List<OdometerReading> = emptyList()) =
        ReminderCalculator.status(spec, km, readings, today)

    @Test fun `pace needs two readings over a week`() {
        assertNull(ReminderCalculator.averageDailyKm(emptyList(), today))
        assertNull(ReminderCalculator.averageDailyKm(steady().take(1), today))
        assertNull(
            ReminderCalculator.averageDailyKm(
                listOf(OdometerReading(today.minusDays(6), 0), OdometerReading(today, 600)), today,
            ),
        )
        assertEquals(
            100.0,
            ReminderCalculator.averageDailyKm(
                listOf(OdometerReading(today.minusDays(7), 0), OdometerReading(today, 700)), today,
            )!!,
            1e-9,
        )
    }

    @Test fun `recent pace wins over all time`() {
        val old = OdometerReading(today.minusDays(1000), 0)
        assertEquals(50.0, ReminderCalculator.averageDailyKm(steady(100_000) + old, today)!!, 1e-9)
        // Nothing usable in the last 90 days.
        val sparse = listOf(OdometerReading(today.minusDays(300), 0), OdometerReading(today.minusDays(100), 2000))
        assertEquals(10.0, ReminderCalculator.averageDailyKm(sparse, today)!!, 1e-9)
    }

    @Test fun `date limits`() {
        fun at(days: Long) = state(ReminderSpec(dueDate = today.plusDays(days))).state
        assertEquals(ReminderState.OK, at(15))
        assertEquals(ReminderState.DUE_SOON, at(14))
        assertEquals(ReminderState.DUE_SOON, at(0))
        assertEquals(ReminderState.OVERDUE, at(-1))
    }

    @Test fun `km limits`() {
        fun at(left: Int) = state(ReminderSpec(dueOdometer = 10_000 + left)).state
        assertEquals(ReminderState.OK, at(1001))
        assertEquals(ReminderState.DUE_SOON, at(1000))
        assertEquals(ReminderState.DUE_SOON, at(0))
        assertEquals(ReminderState.OVERDUE, at(-1))
    }

    @Test fun `whichever comes first`() {
        assertEquals(
            ReminderState.OVERDUE,
            state(ReminderSpec(dueDate = today.plusDays(200), dueOdometer = 9_000)).state,
        )
        assertEquals(
            ReminderState.OVERDUE,
            state(ReminderSpec(dueDate = today.minusDays(1), dueOdometer = 90_000)).state,
        )
    }

    @Test fun `km estimate`() {
        val status = state(ReminderSpec(dueOdometer = 12_000), readings = steady())
        assertEquals(40L, status.estimatedDaysLeft)
        assertEquals(today.plusDays(40), status.estimatedDate)
        assertEquals(ReminderState.OK, status.state)
        // The last reading is 30 days old, so part of the distance is probably driven already.
        assertEquals(10L, state(ReminderSpec(dueOdometer = 12_000), readings = steady(daysAgo = 30)).estimatedDaysLeft)
        assertEquals(
            ReminderState.DUE_SOON,
            state(ReminderSpec(dueOdometer = 12_000), readings = steady(daysAgo = 30)).state,
        )
        // An estimate alone never says overdue.
        val stale = state(ReminderSpec(dueOdometer = 12_000), readings = steady(daysAgo = 80))
        assertEquals(0L, stale.estimatedDaysLeft)
        assertEquals(ReminderState.DUE_SOON, stale.state)
    }

    @Test fun `next due counts from when it was done`() {
        val spec = ReminderSpec(intervalKm = 15_000, intervalMonths = 12)
        assertEquals(NextDue(LocalDate.of(2027, 6, 1), 25_000), ReminderCalculator.nextDue(spec, today, 10_000))
        assertNull(ReminderCalculator.nextDue(ReminderSpec(dueDate = today), today, 0))
        assertEquals(
            LocalDate.of(2026, 2, 28),
            ReminderCalculator.nextDue(ReminderSpec(intervalMonths = 1), LocalDate.of(2026, 1, 31), 0)!!.date,
        )
    }

    @Test fun `fixed date stays on its calendar day`() {
        val spec = ReminderSpec(intervalMonths = 12, dueDate = LocalDate.of(2026, 11, 15), fixedCalendarDate = true)
        val next = LocalDate.of(2027, 11, 15)
        assertEquals(next, ReminderCalculator.nextDue(spec, LocalDate.of(2026, 11, 3), 0)!!.date)
        assertEquals(next, ReminderCalculator.nextDue(spec, LocalDate.of(2026, 12, 20), 0)!!.date)
        assertEquals(
            LocalDate.of(2029, 11, 15), ReminderCalculator.nextDue(spec, LocalDate.of(2028, 11, 15), 0)!!.date,
        )
    }

    @Test fun `seasonal templates start at the next occurrence`() {
        assertEquals(LocalDate.of(2026, 11, 15), ReminderTemplate.WINTER_TIRES.nextDate(today))
        assertEquals(LocalDate.of(2027, 3, 1), ReminderTemplate.SUMMER_TIRES.nextDate(today))
        assertNull(ReminderTemplate.OIL.nextDate(today))
    }
}
