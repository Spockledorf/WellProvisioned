package com.spockledorf.wellprovisioned.domain.cart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTextTest {

    @Test
    fun parsesWhatPeopleType() {
        assertEquals(349L, MoneyText.parse("3.49", 2))
        assertEquals(349L, MoneyText.parse(" $3.49 ", 2))
        assertEquals(349L, MoneyText.parse("3,49", 2))
        assertEquals(300L, MoneyText.parse("3", 2))
        assertEquals(350L, MoneyText.parse("3.5", 2))
        assertEquals(50L, MoneyText.parse(".50", 2))
        assertEquals(120000L, MoneyText.parse("1,200.00", 2))
        // A currency with no minor unit (yen).
        assertEquals(500L, MoneyText.parse("500", 0))
    }

    @Test
    fun rejectsWhatIsNotAPrice() {
        listOf("", "abc", "-3", "3.499", "1.2.3", "3.49.", "0", "0.00", "1e3", "10000000").forEach {
            assertNull(it, MoneyText.parse(it, 2))
        }
        assertNull(MoneyText.parse("5.5", 0))
    }

    @Test
    fun formatsForAnEditField() {
        assertEquals("3.49", MoneyText.plain(349, 2))
        assertEquals("3.00", MoneyText.plain(300, 2))
        assertEquals("500", MoneyText.plain(500, 0))
    }

    @Test
    fun parsesATaxPercentage() {
        assertEquals(6.0, MoneyText.parsePercent("6")!!, 0.0)
        assertEquals(8.875, MoneyText.parsePercent("8.875 %")!!, 0.0)
        assertEquals(0.0, MoneyText.parsePercent("0")!!, 0.0)
        assertEquals(7.5, MoneyText.parsePercent("7,5")!!, 0.0)
        listOf("", "-1", "31", "abc").forEach { assertNull(it, MoneyText.parsePercent(it)) }
    }
}
