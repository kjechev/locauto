package com.kzhechev.locauto.core

import com.kzhechev.locauto.core.calc.FuelField
import com.kzhechev.locauto.core.calc.FuelTriad
import com.kzhechev.locauto.core.format.DecimalParser
import com.kzhechev.locauto.core.format.MoneyFormatter
import com.kzhechev.locauto.core.format.NumberFormatter
import com.kzhechev.locauto.ui.entry.EntryForm
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

class FormatTest {
    private val bg = Locale.forLanguageTag("bg-BG")
    private val saved = Locale.getDefault()

    @Before fun setUp() = Locale.setDefault(bg)
    @After fun tearDown() = Locale.setDefault(saved)

    @Test fun `comma and dot both work`() {
        assertEquals(1234L, DecimalParser.parseCents("12,34"))
        assertEquals(1234L, DecimalParser.parseCents("12.34"))
        assertEquals(1200L, DecimalParser.parseCents("12"))
        assertEquals(1200L, DecimalParser.parseCents("12,"))
        assertEquals(50L, DecimalParser.parseCents(",5"))
        assertEquals(123456L, DecimalParser.parseCents("1 234,56"))
        assertEquals(1235L, DecimalParser.parseCents("12,345"))
        assertEquals(40_505L, DecimalParser.parseMilli("40,505"))
    }

    @Test fun `rubbish is rejected`() {
        listOf("", " ", ",", ".", "abc", "1,2,3", "1.234,56", "-5", "1e5").forEach {
            assertNull(it, DecimalParser.parse(it))
        }
    }

    @Test fun `money round trips through the input field`() {
        for (locale in listOf(bg, Locale.US)) {
            for (cents in listOf(0L, 5L, 50L, 1200L, 123_456_789L)) {
                assertEquals(cents, DecimalParser.parseCents(MoneyFormatter.toInput(cents, locale)))
            }
        }
        assertEquals("12,30", MoneyFormatter.toInput(1230, bg))
        assertEquals("40,5", NumberFormatter.milliToInput(40_500, bg))
        assertEquals("100", NumberFormatter.milliToInput(100_000, bg))
    }

    @Test fun `money display`() {
        assertEquals("12.30 €", MoneyFormatter.format(1230, Locale.US))
        assertEquals("12,30 €", MoneyFormatter.format(1230, bg))
        assertEquals("0.125 €", MoneyFormatter.formatPrecise(12.5, Locale.US))
    }

    @Test fun `any two give the third`() {
        var form = EntryForm().editFuel(FuelField.QUANTITY, "40").editFuel(FuelField.UNIT_PRICE, "1,489")
        assertEquals("59,56", form.total)
        // The receipt says something else: the price follows, what was typed stays.
        form = form.editFuel(FuelField.TOTAL, "60")
        assertEquals("40", form.quantity)
        assertEquals("1,50", form.unitPrice)

        form = EntryForm().editFuel(FuelField.TOTAL, "50").editFuel(FuelField.QUANTITY, "40")
        assertEquals("1,25", form.unitPrice)
        form = EntryForm().editFuel(FuelField.UNIT_PRICE, "1,25").editFuel(FuelField.TOTAL, "50")
        assertEquals("40", form.quantity)
    }

    @Test fun `the computed field follows every keystroke`() {
        var form = EntryForm(unitPrice = "1,25")
        for (text in listOf("5", "50")) form = form.editFuel(FuelField.TOTAL, text)
        assertEquals("40", form.quantity)
        // Then the exact litres from the pump: the total paid stays.
        for (text in listOf("", "3", "39", "39,9")) form = form.editFuel(FuelField.QUANTITY, text)
        assertEquals("50", form.total)
        assertEquals("1,253", form.unitPrice)
    }

    @Test fun `prefilled price is used when only the quantity is typed`() {
        assertEquals("59,56", EntryForm(unitPrice = "1,489").editFuel(FuelField.QUANTITY, "40").total)
    }

    @Test fun `zero does not divide`() {
        assertEquals("", EntryForm().editFuel(FuelField.TOTAL, "50").editFuel(FuelField.QUANTITY, "0").unitPrice)
    }

    @Test fun `three decimal pump price survives storage in cents`() {
        assertEquals(BigDecimal("1.489"), FuelTriad.displayUnitPrice(149, 40_000, 5956))
        assertEquals(BigDecimal("1.49"), FuelTriad.displayUnitPrice(149, 40_000, null))
        assertEquals(BigDecimal("1.49"), FuelTriad.displayUnitPrice(149, 40_000, 100))
        assertNull(FuelTriad.displayUnitPrice(null, 40_000, null))
    }
}
