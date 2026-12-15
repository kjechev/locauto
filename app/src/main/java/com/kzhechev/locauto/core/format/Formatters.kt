package com.kzhechev.locauto.core.format

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The only place that knows the currency. Add a currency setting here later. */
object MoneyFormatter {
    const val SYMBOL = "€"

    fun format(cents: Long, locale: Locale = Locale.getDefault()): String =
        "${NumberFormatter.fixed(BigDecimal.valueOf(cents, 2), 2, locale)} $SYMBOL"

    /** For per-unit prices and per-km costs, where a cent is too coarse. Input is in cents. */
    fun formatPrecise(cents: Double, locale: Locale = Locale.getDefault()): String =
        "${NumberFormatter.fixed(BigDecimal.valueOf(cents).movePointLeft(2), 3, locale)} $SYMBOL"

    /** Plain editable text without a symbol or grouping. */
    fun toInput(cents: Long, locale: Locale = Locale.getDefault()): String =
        NumberFormatter.input(BigDecimal.valueOf(cents, 2), locale, minDecimals = 2)
}

object NumberFormatter {
    fun fixed(value: BigDecimal, decimals: Int, locale: Locale = Locale.getDefault()): String =
        NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = decimals
            maximumFractionDigits = decimals
            roundingMode = RoundingMode.HALF_UP
        }.format(value)

    fun fixed(value: Double, decimals: Int, locale: Locale = Locale.getDefault()): String =
        fixed(BigDecimal.valueOf(value), decimals, locale)

    fun integer(value: Long, locale: Locale = Locale.getDefault()): String =
        NumberFormat.getIntegerInstance(locale).format(value)

    /** Thousandths -> "40.5". */
    fun milli(value: Long, locale: Locale = Locale.getDefault()): String =
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 3 }
            .format(BigDecimal.valueOf(value, 3))

    fun milliToInput(value: Long, locale: Locale = Locale.getDefault()): String =
        input(BigDecimal.valueOf(value, 3), locale)

    fun input(value: BigDecimal, locale: Locale = Locale.getDefault(), minDecimals: Int = 0): String {
        var stripped = value.stripTrailingZeros()
        if (stripped.scale() < minDecimals) stripped = stripped.setScale(minDecimals)
        val separator = DecimalFormatSymbols.getInstance(locale).decimalSeparator
        return stripped.toPlainString().replace('.', if (separator == ',') ',' else '.')
    }
}

object DateFormatter {
    fun format(date: LocalDate, locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)
}
