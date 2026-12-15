package com.spockledorf.wellprovisioned.domain.shopping

import com.spockledorf.wellprovisioned.domain.SeedUnits
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import org.junit.Assert.assertEquals
import org.junit.Test

/** M9: recipe amounts in the units the user prefers. */
class PreferredUnitsTest {

    private fun line(q: Double, unitId: String?) = QuantityLine(q, unitId?.let(SeedUnits::unit))
    private val metric = ShoppingListAggregator(SeedUnits.catalog, preferMetric = true)
    private val us = ShoppingListAggregator(SeedUnits.catalog, preferMetric = false)

    private fun assertLine(expectedQ: Double, expectedUnit: String?, actual: QuantityLine) {
        assertEquals(expectedUnit, actual.unit?.id)
        assertEquals(expectedQ, actual.quantity, expectedQ * 1e-3)
    }

    @Test
    fun metricConvertsUsVolumeAndWeight() {
        assertLine(473.176, "ml", metric.inPreferredUnits(line(2.0, "cup")))
        assertLine(907.185, "g", metric.inPreferredUnits(line(2.0, "lb")))
        assertLine(1.814, "kg", metric.inPreferredUnits(line(4.0, "lb")))
    }

    @Test
    fun countsSizesAndMetricStayAsWritten() {
        assertLine(3.0, "clove", metric.inPreferredUnits(line(3.0, "clove")))
        assertLine(2.0, null, metric.inPreferredUnits(line(2.0, null)))
        assertLine(200.0, "g", metric.inPreferredUnits(line(200.0, "g")))
    }

    @Test
    fun usShowsRecipesAsWritten() {
        assertLine(2.0, "cup", us.inPreferredUnits(line(2.0, "cup")))
        assertLine(200.0, "g", us.inPreferredUnits(line(200.0, "g")))
    }
}
