package com.kzhechev.locauto.ui.reminder

import androidx.annotation.StringRes
import com.kzhechev.locauto.R
import com.kzhechev.locauto.core.model.ExpenseCategory
import com.kzhechev.locauto.core.model.ServiceItemKind
import java.time.LocalDate
import java.time.MonthDay

enum class ReminderTemplate(
    @param:StringRes val title: Int,
    val intervalKm: Int? = null,
    val intervalMonths: Int? = null,
    val serviceItem: ServiceItemKind? = null,
    val category: ExpenseCategory? = null,
    val yearlyOn: MonthDay? = null,
    val lpgOnly: Boolean = false,
) {
    OIL(R.string.template_oil, 15_000, 12, ServiceItemKind.ENGINE_OIL),
    INSPECTION(R.string.template_inspection, intervalMonths = 12, category = ExpenseCategory.INSPECTION),
    LIABILITY(R.string.template_liability, intervalMonths = 12, category = ExpenseCategory.INSURANCE_LIABILITY),
    VIGNETTE(R.string.template_vignette, intervalMonths = 12, category = ExpenseCategory.VIGNETTE),
    ROAD_TAX(R.string.template_road_tax, intervalMonths = 12, category = ExpenseCategory.ROAD_TAX),
    WINTER_TIRES(R.string.template_winter_tires, intervalMonths = 12, yearlyOn = MonthDay.of(11, 15)),
    SUMMER_TIRES(R.string.template_summer_tires, intervalMonths = 12, yearlyOn = MonthDay.of(3, 1)),
    TIMING_BELT(R.string.template_timing_belt, serviceItem = ServiceItemKind.TIMING_BELT),
    LPG_FILTERS(R.string.template_lpg_filters, 15_000, serviceItem = ServiceItemKind.LPG_FILTERS, lpgOnly = true);

    /** The next time the fixed calendar day comes around, today included. */
    fun nextDate(today: LocalDate): LocalDate? = yearlyOn?.let {
        val thisYear = it.atYear(today.year)
        if (thisYear < today) it.atYear(today.year + 1) else thisYear
    }
}
