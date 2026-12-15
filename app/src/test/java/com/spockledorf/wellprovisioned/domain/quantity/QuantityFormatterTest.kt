package com.spockledorf.wellprovisioned.domain.quantity

import com.spockledorf.wellprovisioned.domain.SeedUnits.unit
import org.junit.Assert.assertEquals
import org.junit.Test

class QuantityFormatterTest {

    private fun format(quantity: Double, unitId: String?): String =
        QuantityFormatter.format(QuantityLine(quantity, unitId?.let(::unit)))

    @Test
    fun abbreviatedUnitsDoNotPluralize() {
        assertEquals("1 tsp", format(1.0, "tsp"))
        assertEquals("2 tsp", format(2.0, "tsp"))
        assertEquals("7 tbsp", format(7.0, "tbsp"))
        assertEquals("8 oz", format(8.0, "oz"))
        assertEquals("1 lb", format(1.0, "lb"))
    }

    @Test
    fun wordUnitsPluralizeAboveOne() {
        assertEquals("1/2 cup", format(0.5, "cup"))
        assertEquals("1 cup", format(1.0, "cup"))
        assertEquals("4 cups", format(4.0, "cup"))
        assertEquals("1 1/2 cups", format(1.5, "cup"))
        assertEquals("1 clove", format(1.0, "clove"))
        assertEquals("3 cloves", format(3.0, "clove"))
        assertEquals("2 bunches", format(2.0, "bunch"))
    }

    @Test
    fun pluralFollowsTheDisplayedAmount() {
        assertEquals("1 cup", format(1.004, "cup"))
    }

    @Test
    fun sizeUnits() {
        assertEquals("2 large", format(2.0, "large"))
        assertEquals("1 small", format(1.0, "small"))
    }

    @Test
    fun plainCounts() {
        assertEquals("2", format(2.0, null))
        assertEquals("2", format(2.0, "each"))
        assertEquals("1 1/2", format(1.5, null))
    }

    @Test
    fun metricUsesDecimalsNeverFractions() {
        assertEquals("1.2 l", format(1.2, "l"))
        assertEquals("750 g", format(750.0, "g"))
        assertEquals("1 l", format(1.0, "l"))
        assertEquals("2.5 kg", format(2.5, "kg"))
        assertEquals("0.5 l", format(0.5, "l"))
        assertEquals("0.13 l", format(0.125, "l"))
    }

    @Test
    fun unfriendlyAmountsFallBackToTwoDecimals() {
        assertEquals("0.1 tsp", format(0.1, "tsp"))
        assertEquals("0.44 cup", format(0.4375, "cup"))
    }

    @Test
    fun formatAmountAlone() {
        assertEquals("3/8", QuantityFormatter.formatAmount(0.375))
        assertEquals("0.38", QuantityFormatter.formatAmount(0.375, useDecimals = true))
    }
}
