package com.kzhechev.locauto.core.calc

import java.time.LocalDate
import java.time.YearMonth

/** Inclusive on both ends; null means open. */
data class DateRange(val start: LocalDate? = null, val end: LocalDate? = null) {
    operator fun contains(date: LocalDate): Boolean =
        (start == null || date >= start) && (end == null || date <= end)

    companion object {
        val ALL = DateRange()
        fun month(month: YearMonth) = DateRange(month.atDay(1), month.atEndOfMonth())
        fun year(year: Int) = DateRange(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
    }
}
