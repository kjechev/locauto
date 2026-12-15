package com.kzhechev.locauto.core.calc

import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.core.model.ExpenseCategory
import java.time.LocalDate
import java.time.YearMonth

data class CostItem(
    val date: LocalDate,
    val type: EntryType,
    val cents: Long,
    val expenseCategory: ExpenseCategory? = null,
)

/** Fuel, service, repair and tires each form a category; expenses are split further. */
data class CostCategory(val type: EntryType, val expenseCategory: ExpenseCategory? = null)

object CostCalculator {
    fun total(items: List<CostItem>, range: DateRange = DateRange.ALL): Long =
        items.filter { it.date in range }.sumOf { it.cents }

    /** Largest first; categories that add up to zero are left out. */
    fun byCategory(items: List<CostItem>, range: DateRange = DateRange.ALL): List<Pair<CostCategory, Long>> =
        items.filter { it.date in range }
            .groupBy { CostCategory(it.type, it.expenseCategory) }
            .mapValues { (_, list) -> list.sumOf { it.cents } }
            .filterValues { it != 0L }
            .toList()
            .sortedByDescending { it.second }

    /** Every month between the first and last cost, including the empty ones. */
    fun byMonth(
        items: List<CostItem>,
        range: DateRange = DateRange.ALL,
    ): List<Pair<YearMonth, Map<EntryType, Long>>> {
        val grouped = items.filter { it.date in range && it.cents != 0L }.groupBy { YearMonth.from(it.date) }
        if (grouped.isEmpty()) return emptyList()
        val last = grouped.keys.max()
        return generateSequence(grouped.keys.min()) { it.plusMonths(1) }
            .takeWhile { it <= last }
            .map { month ->
                month to grouped[month].orEmpty().groupBy { it.type }
                    .mapValues { (_, list) -> list.sumOf { it.cents } }
            }
            .toList()
    }

    fun byYear(items: List<CostItem>): Map<Int, Long> =
        items.groupBy { it.date.year }.mapValues { (_, list) -> list.sumOf { it.cents } }.toSortedMap()

    /** Cents per km, or null before the car has moved. */
    fun perKm(totalCents: Long, distanceKm: Int): Double? =
        if (distanceKm <= 0) null else totalCents.toDouble() / distanceKm

    /**
     * Cost per 100 km over all energy types of the car. Null until every type that has fills also
     * has a measured stretch; a partial sum would look too cheap.
     */
    fun combinedFuelPer100Km(results: Collection<ConsumptionResult>): Double? {
        if (results.isEmpty()) return null
        return results.sumOf { it.costCentsPer100Km ?: return null }
    }
}
