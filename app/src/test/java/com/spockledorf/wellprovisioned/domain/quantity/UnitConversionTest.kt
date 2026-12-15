package com.spockledorf.wellprovisioned.domain.quantity

import com.spockledorf.wellprovisioned.domain.SeedUnits
import com.spockledorf.wellprovisioned.domain.SeedUnits.unit
import com.spockledorf.wellprovisioned.domain.model.Dimension
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitConversionTest {

    private fun assertConverts(expected: Double, amount: Double, from: String, to: String) {
        val result = UnitConversion.convert(amount, unit(from), unit(to))
        assertNotNull("$from -> $to should convert", result)
        assertEquals(expected, result!!, expected * 1e-4)
    }

    @Test
    fun threeTeaspoonsAreOneTablespoon() = assertConverts(1.0, 3.0, "tsp", "tbsp")

    @Test
    fun fourTablespoonsAreAQuarterCup() = assertConverts(0.25, 4.0, "tbsp", "cup")

    @Test
    fun sixteenOuncesAreOnePound() = assertConverts(1.0, 16.0, "oz", "lb")

    @Test
    fun metricVolumeAndWeight() {
        assertConverts(1.2, 1200.0, "ml", "l")
        assertConverts(0.75, 750.0, "g", "kg")
    }

    @Test
    fun usAndMetricVolumeConvert() = assertConverts(236.588, 1.0, "cup", "ml")

    @Test
    fun volumeNeverConvertsToWeight() {
        assertNull(UnitConversion.convert(1.0, unit("cup"), unit("oz")))
        assertNull(UnitConversion.convert(1.0, unit("g"), unit("ml")))
    }

    @Test
    fun countAndSizeUnitsDoNotConvert() {
        assertNull(UnitConversion.convert(1.0, unit("clove"), unit("tsp")))
        assertNull(UnitConversion.convert(1.0, unit("small"), unit("large")))
        assertFalse(unit("clove").isConvertible)
        assertFalse(unit("large").isConvertible)
    }

    @Test
    fun toBaseUsesMillilitersAndGrams() {
        assertEquals(14.7868, UnitConversion.toBase(1.0, unit("tbsp"))!!, 1e-9)
        assertEquals(453.592, UnitConversion.toBase(1.0, unit("lb"))!!, 1e-9)
        assertNull(UnitConversion.toBase(2.0, unit("clove")))
    }

    @Test
    fun eachMeansAPlainCount() {
        assertTrue(unit("each").isPlainCount)
        assertFalse(unit("clove").isPlainCount)
    }

    @Test
    fun seedVolumeAndWeightUnitsAreComplete() {
        SeedUnits.catalog.all
            .filter { it.dimension == Dimension.VOLUME || it.dimension == Dimension.WEIGHT }
            .forEach {
                assertTrue("${it.id} should be convertible", it.isConvertible)
                assertNotNull("${it.id} needs a system", it.system)
            }
    }

    @Test
    fun metricFlag() {
        assertTrue(unit("ml").isMetric)
        assertTrue(unit("kg").isMetric)
        assertFalse(unit("cup").isMetric)
        assertFalse(unit("clove").isMetric)
    }
}
