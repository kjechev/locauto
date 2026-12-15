package com.kzhechev.locauto.core

import com.kzhechev.locauto.core.calc.ConsumptionCalculator
import com.kzhechev.locauto.core.calc.ConsumptionResult
import com.kzhechev.locauto.core.calc.DateRange
import com.kzhechev.locauto.core.calc.Fill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ConsumptionCalculatorTest {
    private var nextId = 1L

    private fun fill(
        odo: Int, litres: Double, full: Boolean = true, missed: Boolean = false, cost: Long? = 1000,
        date: LocalDate = LocalDate.of(2026, 1, 1).plusDays(odo / 50L),
    ) = Fill(nextId++, date, odo, Math.round(litres * 1000), cost, full, missed)

    private fun calc(vararg fills: Fill): ConsumptionResult = ConsumptionCalculator.calculate(fills.toList())

    private fun assertNothing(result: ConsumptionResult) {
        assertTrue(result.segments.isEmpty())
        assertNull(result.averagePer100Km)
        assertNull(result.costCentsPer100Km)
        assertNull(result.last)
    }

    @Test fun `nothing to compute`() {
        assertNothing(calc())
        assertNothing(calc(fill(1000, 40.0)))
        assertNothing(calc(fill(1000, 40.0, full = false), fill(1500, 30.0, full = false)))
        assertNothing(calc(fill(1000, 40.0), fill(1500, 30.0, full = false)))
        assertNothing(calc(fill(1000, 40.0, full = false), fill(1500, 30.0)))
    }

    @Test fun `first full fill only sets the anchor`() {
        val result = calc(fill(1000, 99.0), fill(1500, 35.0, cost = 5250))
        assertEquals(7.0, result.averagePer100Km!!, 1e-9)
        assertEquals(1050.0, result.costCentsPer100Km!!, 1e-9)
    }

    @Test fun `partial fills count in the segment they belong to`() {
        val result = calc(
            fill(800, 20.0, full = false), fill(1000, 40.0), fill(1200, 10.0, full = false), fill(1600, 32.0),
        )
        assertEquals(1, result.segments.size)
        assertEquals(42_000, result.segments[0].quantityMilli)
        assertEquals(7.0, result.averagePer100Km!!, 1e-9)
    }

    @Test fun `average is weighted by distance`() {
        // 100 km at 10, 900 km at 5: the mean of ratios would say 7.5
        val result = calc(fill(0, 1.0), fill(100, 10.0), fill(1000, 45.0))
        assertEquals(5.5, result.averagePer100Km!!, 1e-9)
        assertEquals(5.0, result.last!!.per100Km, 1e-9)
    }

    @Test fun `missed fill invalidates only its own segment`() {
        val result = calc(fill(1000, 40.0), fill(1500, 35.0), fill(2500, 30.0, missed = true), fill(3000, 40.0))
        assertEquals(listOf(1500, 3000), result.segments.map { it.endOdometer })
        assertEquals(7.5, result.averagePer100Km!!, 1e-9)
    }

    @Test fun `missed on a partial fill invalidates the segment`() {
        val result = calc(
            fill(1000, 40.0), fill(1200, 10.0, full = false, missed = true), fill(1500, 30.0), fill(2000, 30.0),
        )
        assertEquals(listOf(2000), result.segments.map { it.endOdometer })
    }

    @Test fun `second fill at the same odometer tops up the previous segment`() {
        val day = LocalDate.of(2026, 3, 1)
        val result = calc(fill(1000, 40.0, date = day), fill(1500, 30.0, date = day), fill(1500, 5.0, date = day), fill(2000, 35.0))
        assertEquals(listOf(35_000L, 35_000L), result.segments.map { it.quantityMilli })
        assertEquals(listOf(2000L, 1000L), result.segments.map { it.costCents })
    }

    @Test fun `same odometer as the very first anchor never divides by zero`() {
        val result = calc(fill(1000, 40.0), fill(1000, 5.0), fill(1500, 35.0))
        assertEquals(1, result.segments.size)
        assertEquals(7.0, result.averagePer100Km!!, 1e-9)
    }

    @Test fun `order of entry does not matter`() {
        val fills = listOf(fill(1000, 40.0), fill(1500, 35.0), fill(2000, 25.0), fill(2300, 20.0, full = false), fill(2600, 20.0))
        val expected = ConsumptionCalculator.calculate(fills)
        fills.indices.forEach {
            assertEquals(expected, ConsumptionCalculator.calculate(fills.drop(it) + fills.take(it)))
        }
        // Deleting a middle fill merges nothing wrongly: the later segment now spans both stretches.
        val without = ConsumptionCalculator.calculate(fills.filter { it.odometer != 1500 })
        assertEquals(1000, without.segments.first().distanceKm)
    }

    @Test fun `quantities add up exactly`() {
        val fills = listOf(fill(0, 1.0)) + (1..10).map { fill(it * 100, 0.1, full = it == 10) }
        assertEquals(1000L, ConsumptionCalculator.calculate(fills).segments.single().quantityMilli)
    }

    @Test fun `unknown cost leaves the segment out of the cost only`() {
        val result = calc(fill(0, 1.0), fill(100, 5.0, cost = null), fill(200, 5.0, cost = 800))
        assertEquals(5.0, result.averagePer100Km!!, 1e-9)
        assertEquals(800.0, result.costCentsPer100Km!!, 1e-9)
    }

    @Test fun `range filters by segment end`() {
        val result = calc(
            fill(0, 1.0, date = LocalDate.of(2025, 12, 1)), fill(100, 5.0, date = LocalDate.of(2025, 12, 31)),
            fill(200, 6.0, date = LocalDate.of(2026, 1, 1)),
        )
        assertEquals(6.0, result.inRange(DateRange.year(2026)).averagePer100Km!!, 1e-9)
    }
}
