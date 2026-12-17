package com.spockledorf.wellprovisioned.domain.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The platform functions behind domain/. On the JVM they are java.time and BigDecimal, so passing
 * there pins the expected values; the same tests on JavaScript prove the web app agrees.
 */
class PlatformTest {

    @Test
    fun datesPrintAndParseAsIso() {
        assertEquals("2026-12-16", dateOf(2026, 12, 16).toString())
        assertEquals("0987-01-05", dateOf(987, 1, 5).toString())
        assertEquals(dateOf(2024, 2, 29), parseDate("2024-02-29"))
        assertEquals(dateOf(2024, 2, 29).hashCode(), parseDate("2024-02-29").hashCode())
        assertNotEquals(dateOf(2024, 2, 29), dateOf(2024, 3, 1))
    }

    @Test
    fun invalidDatesAreRefused() {
        listOf("2023-02-29", "2026-13-01", "2026-04-31", "2026-1-5", "16/12/2026", "").forEach {
            assertFailsWith<RuntimeException>(it) { parseDate(it) }
        }
        assertFailsWith<RuntimeException> { dateOf(2026, 2, 30) }
    }

    @Test
    fun epochDaysMatchJavaTime() {
        assertEquals(0L, dateOf(1970, 1, 1).toEpochDay())
        assertEquals(-1L, dateOf(1969, 12, 31).toEpochDay())
        assertEquals(20_438L, dateOf(2025, 12, 16).toEpochDay())
        assertEquals(11_016L, dateOf(2000, 2, 29).toEpochDay())
        assertEquals(-25_508L, dateOf(1900, 3, 1).toEpochDay())
    }

    @Test
    fun arithmeticCrossesMonthsYearsAndLeapDays() {
        assertEquals(dateOf(2025, 1, 1), dateOf(2024, 12, 31).plusDays(1))
        assertEquals(dateOf(2024, 3, 1), dateOf(2024, 2, 28).plusDays(2))
        assertEquals(dateOf(2023, 3, 1), dateOf(2023, 2, 28).plusDays(1))
        assertEquals(dateOf(2100, 3, 1), dateOf(2100, 2, 28).plusDays(1)) // not a leap year
        assertEquals(dateOf(2026, 11, 30), dateOf(2026, 12, 14).plusDays(-14))
        assertEquals(dateOf(2027, 1, 13), dateOf(2026, 12, 16).plusWeeks(4))
        assertTrue(dateOf(2026, 12, 15).isBefore(dateOf(2026, 12, 16)))
        assertTrue(dateOf(2026, 12, 17).isAfter(dateOf(2026, 12, 16)))
        assertTrue(!dateOf(2026, 12, 16).isBefore(dateOf(2026, 12, 16)))
    }

    @Test
    fun weekdays() {
        assertEquals(DayOfWeek.THURSDAY, dateOf(1970, 1, 1).dayOfWeekOf())
        assertEquals(DayOfWeek.WEDNESDAY, dateOf(2026, 12, 16).dayOfWeekOf())
        assertEquals(DayOfWeek.SUNDAY, dateOf(1969, 12, 28).dayOfWeekOf())
        assertEquals(dateOf(2026, 12, 14), dateOf(2026, 12, 16).previousOrSame(DayOfWeek.MONDAY))
        assertEquals(dateOf(2026, 12, 16), dateOf(2026, 12, 16).previousOrSame(DayOfWeek.WEDNESDAY))
        assertEquals(dateOf(2026, 12, 10), dateOf(2026, 12, 16).previousOrSame(DayOfWeek.THURSDAY))
    }

    @Test
    fun multiplyRoundsHalfUpOnTheDecimalAsWritten() {
        assertEquals(78L, multiplyRoundHalfUp(1_307, 6.0, 100)) // 78.42
        assertEquals(1L, multiplyRoundHalfUp(10, 5.0, 100)) // 0.5 rounds up
        assertEquals(0L, multiplyRoundHalfUp(10, 4.9, 100))
        assertEquals(116L, multiplyRoundHalfUp(1_307, 8.875, 100)) // 115.99625
        assertEquals(558L, multiplyRoundHalfUp(349, 1.6, 1)) // 558.4
        assertEquals(35L, multiplyRoundHalfUp(1, 34.5, 1)) // a tie away from zero
        assertEquals(-35L, multiplyRoundHalfUp(-1, 34.5, 1))
        assertEquals(1L, multiplyRoundHalfUp(1, 1.005, 1))
        // 0.1 counts as exactly a tenth, not the binary 0.1000000000000000055...
        assertEquals(1L, multiplyRoundHalfUp(5, 0.1, 1)) // 0.5
        assertEquals(100_000_000_000L, multiplyRoundHalfUp(100_000_000, 100_000_000.0, 100_000))
        assertEquals(0L, multiplyRoundHalfUp(3, 1e-7, 1))
    }

    @Test
    fun plainDecimalsRoundHalfUpWithoutTrailingZerosOrExponents() {
        assertEquals("7.5", plainDecimal(7.5, 2))
        assertEquals("750", plainDecimal(750.0, 2))
        assertEquals("0.33", plainDecimal(1.0 / 3, 2))
        assertEquals("0.67", plainDecimal(2.0 / 3, 2))
        assertEquals("1.01", plainDecimal(1.005, 2)) // the decimal 1.005, a tie
        assertEquals("0.01", plainDecimal(0.005, 2))
        assertEquals("0", plainDecimal(0.004, 2))
        assertEquals("0", plainDecimal(0.0, 2))
        assertEquals("0", plainDecimal(-0.0, 2))
        assertEquals("0", plainDecimal(1e-7, 2))
        assertEquals("-1.26", plainDecimal(-1.255, 2))
        assertEquals("1500000000000000000000", plainDecimal(1.5e21, 2))
        assertEquals("2", plainDecimal(1.999, 2))
        assertEquals("0", plainDecimal(Double.NaN, 2))
        assertEquals("0", plainDecimal(Double.POSITIVE_INFINITY, 2))
        assertEquals("3", plainDecimal(2.5, 0))
    }

    @Test
    fun isoDurationsInWholeMinutes() {
        assertEquals(90L, isoDurationMinutes("PT1H30M"))
        assertEquals(15L, isoDurationMinutes("pt15m"))
        assertEquals(1_440L, isoDurationMinutes("P1D"))
        assertEquals(1_545L, isoDurationMinutes("P1DT1H45M"))
        assertEquals(1L, isoDurationMinutes("PT90S"))
        assertEquals(0L, isoDurationMinutes("PT59.9S"))
        assertEquals(2L, isoDurationMinutes("PT2M0.5S"))
        assertEquals(-90L, isoDurationMinutes("-PT1H30M"))
        assertEquals(50L, isoDurationMinutes("PT1H-10M"))
        assertEquals(0L, isoDurationMinutes("PT-1.5S")) // -2 whole seconds, 0 minutes
        assertEquals(-1L, isoDurationMinutes("-PT60.5S"))
        assertEquals(1L, isoDurationMinutes("+PT1M"))
        listOf("", "P", "PT", "P1DT", "PT1.5M", "P1W", "P1Y", "1H", "PT1H 30M", "PTXM").forEach {
            assertNull(isoDurationMinutes(it), it)
        }
    }

    @Test
    fun uuidsAreRandomAndWellFormed() {
        val a = randomUuid()
        val b = randomUuid()
        assertNotEquals(a, b)
        assertTrue(Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}").matches(a), a)
    }
}
