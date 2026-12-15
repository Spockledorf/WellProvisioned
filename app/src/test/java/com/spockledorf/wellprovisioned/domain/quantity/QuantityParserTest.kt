package com.spockledorf.wellprovisioned.domain.quantity

import com.spockledorf.wellprovisioned.domain.quantity.ParsedQuantity.Amount
import com.spockledorf.wellprovisioned.domain.quantity.ParsedQuantity.Invalid
import com.spockledorf.wellprovisioned.domain.quantity.ParsedQuantity.Unspecified
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuantityParserTest {

    private fun assertAmount(expected: Double, input: String) {
        val result = QuantityParser.parse(input)
        assertTrue("'$input' should parse, got $result", result is Amount)
        assertEquals("'$input'", expected, (result as Amount).value, 1e-9)
    }

    private fun assertInvalid(input: String) {
        assertEquals("'$input' should be invalid", Invalid(input), QuantityParser.parse(input))
    }

    @Test
    fun wholeNumbers() {
        assertAmount(2.0, "2")
        assertAmount(12.0, "12")
    }

    @Test
    fun decimals() {
        assertAmount(0.5, "0.5")
        assertAmount(0.5, ".5")
        assertAmount(1.25, "1.25")
        assertAmount(2.0, "2.")
    }

    @Test
    fun simpleFractions() {
        assertAmount(0.5, "1/2")
        assertAmount(0.75, "3/4")
        assertAmount(0.125, "1/8")
        assertAmount(1.5, "3/2")
    }

    @Test
    fun mixedNumbers() {
        assertAmount(1.5, "1 1/2")
        assertAmount(2.75, "2 3/4")
        assertAmount(1.5, "  1   1/2  ")
    }

    @Test
    fun unicodeFractions() {
        assertAmount(0.5, "½")
        assertAmount(0.25, "¼")
        assertAmount(0.75, "¾")
        assertAmount(1.0 / 3.0, "⅓")
        assertAmount(2.0 / 3.0, "⅔")
        assertAmount(0.125, "⅛")
        assertAmount(0.875, "⅞")
    }

    @Test
    fun mixedWithUnicodeFraction() {
        assertAmount(1.5, "1½")
        assertAmount(1.5, "1 ½")
        assertAmount(2.25, "2¼")
    }

    @Test
    fun fractionSlash() = assertAmount(0.5, "1⁄2")

    @Test
    fun blankMeansUnspecified() {
        assertEquals(Unspecified, QuantityParser.parse(""))
        assertEquals(Unspecified, QuantityParser.parse("   "))
    }

    @Test
    fun badInputIsInvalidNotACrash() {
        listOf(
            "abc", "1/0", "0", "0/4", "-1", "1-2", "1 to 2", "1/2/3", "1 1", "1 3/2",
            "½ ½", "1..5", "/2", "1/", "NaN", "Infinity", "1e3", "1,5",
        ).forEach(::assertInvalid)
    }
}
