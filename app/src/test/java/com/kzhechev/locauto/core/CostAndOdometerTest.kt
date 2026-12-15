package com.kzhechev.locauto.core

import com.kzhechev.locauto.core.calc.ConsumptionCalculator
import com.kzhechev.locauto.core.calc.CostCalculator
import com.kzhechev.locauto.core.calc.CostCategory
import com.kzhechev.locauto.core.calc.CostItem
import com.kzhechev.locauto.core.calc.DateRange
import com.kzhechev.locauto.core.calc.Fill
import com.kzhechev.locauto.core.calc.OdometerCalculator
import com.kzhechev.locauto.core.calc.OdometerReading
import com.kzhechev.locauto.core.calc.OdometerWarning
import com.kzhechev.locauto.core.calc.TireCalculator
import com.kzhechev.locauto.core.calc.TireMount
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CostAndOdometerTest {
    private fun day(text: String) = LocalDate.parse(text)

    private val costs = listOf(
        CostItem(day("2025-12-31"), EntryType.FUEL, 5000),
        CostItem(day("2026-01-01"), EntryType.FUEL, 6000),
        CostItem(day("2026-03-31"), EntryType.EXPENSE, 9700, ExpenseCategory.VIGNETTE),
        CostItem(day("2026-03-01"), EntryType.EXPENSE, 20000, ExpenseCategory.INSURANCE_LIABILITY),
        CostItem(day("2026-03-02"), EntryType.SERVICE, 0),
    )

    @Test fun `totals respect range borders`() {
        assertEquals(40700, CostCalculator.total(costs))
        assertEquals(35700, CostCalculator.total(costs, DateRange.year(2026)))
        assertEquals(29700, CostCalculator.total(costs, DateRange.month(YearMonth.of(2026, 3))))
        assertEquals(mapOf(2025 to 5000L, 2026 to 35700L), CostCalculator.byYear(costs))
    }

    @Test fun `categories are split and sorted, zero ones dropped`() {
        assertEquals(
            listOf(
                CostCategory(EntryType.EXPENSE, ExpenseCategory.INSURANCE_LIABILITY) to 20000L,
                CostCategory(EntryType.FUEL) to 11000L,
                CostCategory(EntryType.EXPENSE, ExpenseCategory.VIGNETTE) to 9700L,
            ),
            CostCalculator.byCategory(costs),
        )
    }

    @Test fun `months without costs are kept`() {
        val months = CostCalculator.byMonth(costs)
        assertEquals(listOf("2025-12", "2026-01", "2026-02", "2026-03"), months.map { it.first.toString() })
        assertEquals(emptyMap<EntryType, Long>(), months[2].second)
        assertEquals(29700L, months[3].second[EntryType.EXPENSE])
        assertEquals(emptyList<Any>(), CostCalculator.byMonth(emptyList()))
    }

    @Test fun `cost per km`() {
        assertEquals(12.5, CostCalculator.perKm(1250, 100)!!, 1e-9)
        assertNull(CostCalculator.perKm(1250, 0))
    }

    @Test fun `combined fuel cost sums the types and waits for all of them`() {
        fun result(cost: Long, vararg odo: Int) = ConsumptionCalculator.calculate(
            odo.map { Fill(it.toLong(), day("2026-01-01"), it, 10_000, cost, isFull = true, missedPrevious = false) },
        )
        val petrol = result(200, 0, 1000)
        val lpg = result(500, 0, 100)
        assertEquals(520.0, CostCalculator.combinedFuelPer100Km(listOf(petrol, lpg))!!, 1e-9)
        assertNull(CostCalculator.combinedFuelPer100Km(listOf(petrol, result(500, 0))))
        assertNull(CostCalculator.combinedFuelPer100Km(emptyList()))
    }

    private val readings = listOf(
        OdometerReading(day("2026-01-10"), 1000), OdometerReading(day("2026-02-10"), 2000),
        OdometerReading(day("2026-03-10"), 3000),
    )

    @Test fun `current odometer is the highest known`() {
        assertEquals(500, OdometerCalculator.current(500, emptyList()))
        assertEquals(3000, OdometerCalculator.current(500, readings))
        assertEquals(9000, OdometerCalculator.current(9000, readings))
    }

    @Test fun `odometer is checked against neighbours by date`() {
        fun check(date: String, km: Int) = OdometerCalculator.validate(day(date), km, 500, readings)
        assertNull(check("2026-04-01", 3500))
        assertNull(check("2026-02-20", 2500))
        assertNull(check("2026-02-10", 1500))
        assertEquals(OdometerWarning.LowerThanEarlier(3000), check("2026-04-01", 2999))
        assertEquals(OdometerWarning.HigherThanLater(3000), check("2026-02-20", 3001))
        assertEquals(OdometerWarning.LowerThanEarlier(500), check("2025-01-01", 400))
    }

    @Test fun `distance in a range starts from the reading before it`() {
        assertEquals(1000, OdometerCalculator.distance(500, readings, DateRange.month(YearMonth.of(2026, 2))))
        assertEquals(2500, OdometerCalculator.distance(500, readings, DateRange.year(2026)))
        assertEquals(0, OdometerCalculator.distance(500, readings, DateRange.year(2027)))
    }

    @Test fun `tire km come from the swaps`() {
        val usage = TireCalculator.usage(
            listOf(
                TireMount(3, day("2026-11-15"), 30_000, 1),
                TireMount(1, day("2025-11-15"), 10_000, 1),
                TireMount(2, day("2026-03-15"), 14_000, 2),
            ),
            currentOdometer = 31_000,
        )
        assertEquals(mapOf(1L to 5_000, 2L to 16_000), usage.kmBySet)
        assertEquals(1L, usage.mountedSetId)
    }

    @Test fun `tire swap without odometer is not guessed`() {
        val usage = TireCalculator.usage(
            listOf(TireMount(1, day("2025-11-15"), 10_000, 1), TireMount(2, day("2026-03-15"), null, 2)), 20_000,
        )
        assertEquals(emptyMap<Long, Int>(), usage.kmBySet)
        assertEquals(2L, usage.mountedSetId)
    }
}
