package com.spockledorf.wellprovisioned.domain.quantity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FriendlyFractionsTest {

    private fun friendly(value: Double): String? = FriendlyFractions.nearest(value)?.toString()

    @Test
    fun eachFriendlyFraction() {
        mapOf(
            0.125 to "1/8", 0.25 to "1/4", 1.0 / 3 to "1/3", 0.375 to "3/8", 0.5 to "1/2",
            0.625 to "5/8", 2.0 / 3 to "2/3", 0.75 to "3/4", 0.875 to "7/8",
        ).forEach { (value, expected) -> assertEquals(expected, friendly(value)) }
    }

    @Test
    fun wholeAndMixedNumbers() {
        assertEquals("4", friendly(4.0))
        assertEquals("7", friendly(7.0))
        assertEquals("1 1/2", friendly(1.5))
        assertEquals("2 3/4", friendly(2.75))
    }

    @Test
    fun withinTwoPercentRoundsToFriendly() {
        assertEquals("1", friendly(0.999997)) // 3 tsp in tbsp, in floating point
        assertEquals("1", friendly(0.99))
        assertEquals("2", friendly(2.01))
        assertEquals("2/3", friendly(0.66))
        assertEquals("1/3", friendly(0.33))
    }

    @Test
    fun beyondTwoPercentIsNotFriendly() {
        assertNull(friendly(0.4375)) // 7/16: 3/8 and 1/2 are both 14% away
        assertNull(friendly(0.1))
        assertNull(friendly(0.98)) // 1 is 2.04% away
    }

    @Test
    fun zeroNegativeAndNonFiniteAreNotFriendly() {
        assertNull(friendly(0.0))
        assertNull(friendly(-0.5))
        assertNull(friendly(Double.NaN))
        assertNull(friendly(Double.POSITIVE_INFINITY))
    }
}
