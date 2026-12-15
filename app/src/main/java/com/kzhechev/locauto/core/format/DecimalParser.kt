package com.kzhechev.locauto.core.format

import java.math.BigDecimal
import java.math.RoundingMode

/** Parses user-typed decimals. Both `,` and `.` work as the decimal separator. */
object DecimalParser {
    private val PATTERN = Regex("""\d{0,9}([.,]\d{0,6})?""")

    fun parse(text: String): BigDecimal? {
        val clean = text.filterNot { it.isWhitespace() || it == ' ' || it == ' ' }
        if (clean.none { it.isDigit() } || !PATTERN.matches(clean)) return null
        return clean.replace(',', '.').toBigDecimalOrNull()
    }

    /** "12,345" -> 1235 cents. */
    fun parseCents(text: String): Long? = parse(text)?.toCents()

    /** "40,5" -> 40500 thousandths of a litre / kWh / kg. */
    fun parseMilli(text: String): Long? =
        parse(text)?.movePointRight(3)?.setScale(0, RoundingMode.HALF_UP)?.toLong()

    fun BigDecimal.toCents(): Long = movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()

    /** True while the text may still become a valid decimal; used to filter keystrokes. */
    fun isAcceptable(text: String): Boolean = PATTERN.matches(text)
}
