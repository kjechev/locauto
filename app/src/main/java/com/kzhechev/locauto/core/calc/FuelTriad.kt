package com.kzhechev.locauto.core.calc

import com.kzhechev.locauto.core.format.DecimalParser.toCents
import java.math.BigDecimal
import java.math.RoundingMode

enum class FuelField { QUANTITY, UNIT_PRICE, TOTAL }

/** Any two of quantity / unit price / total give the third. */
object FuelTriad {
    /**
     * Which field to fill in after the user edited [edited]. A field that was [computed] before
     * stays the computed one, so it keeps following while the user types. When the user overrules
     * the computed field itself, the unit price gives way first: the quantity on the pump and the
     * total on the receipt are exact, while the price is rounded.
     */
    fun target(edited: FuelField, computed: FuelField?, blank: Set<FuelField>): FuelField {
        if (computed != null && computed != edited) return computed
        (blank - edited).singleOrNull()?.let { return it }
        return if (edited == FuelField.UNIT_PRICE) FuelField.TOTAL else FuelField.UNIT_PRICE
    }

    fun compute(
        target: FuelField,
        quantity: BigDecimal?,
        unitPrice: BigDecimal?,
        total: BigDecimal?,
    ): BigDecimal? = when (target) {
        FuelField.TOTAL ->
            if (quantity == null || unitPrice == null) null
            else BigDecimal.valueOf((quantity * unitPrice).toCents(), 2)
        FuelField.QUANTITY -> divide(total, unitPrice, 3)
        FuelField.UNIT_PRICE -> divide(total, quantity, 3)
    }

    /**
     * Pump prices have three decimals (1.489) but money is stored in whole cents. The exact price
     * is recovered from total / quantity as long as it agrees with the stored cents.
     */
    fun displayUnitPrice(unitPriceCents: Long?, quantityMilli: Long, totalCents: Long?): BigDecimal? {
        val stored = unitPriceCents?.let { BigDecimal.valueOf(it, 2) }
        val derived = totalCents?.let {
            divide(BigDecimal.valueOf(it, 2), BigDecimal.valueOf(quantityMilli, 3), 3)
        }
        return when {
            stored == null -> derived
            derived == null -> stored
            (derived - stored).abs() <= BigDecimal("0.006") -> derived
            else -> stored
        }
    }

    private fun divide(a: BigDecimal?, b: BigDecimal?, scale: Int): BigDecimal? =
        if (a == null || b == null || b.signum() == 0) null else a.divide(b, scale, RoundingMode.HALF_UP)
}
