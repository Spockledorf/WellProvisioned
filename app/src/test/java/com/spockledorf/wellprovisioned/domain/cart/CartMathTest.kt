package com.spockledorf.wellprovisioned.domain.cart

import com.spockledorf.wellprovisioned.domain.SeedUnits
import com.spockledorf.wellprovisioned.domain.model.Price
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** M8: cart subtotal, estimated tax and total, in cents. */
class CartMathTest {

    private fun item(name: String, price: Price?, status: ShoppingStatus = ShoppingStatus.BOUGHT) =
        ShoppingItem(id = name, listId = "l", key = name, displayName = name, status = status, price = price)

    @Test
    fun aPerUnitPriceIsTheUnitPriceTimesTheAmountRounded() {
        // $3.49/lb x 1.6 lb = 5.584 -> $5.58
        assertEquals(558L, Price.PerUnit(349, 1.6, SeedUnits.unit("lb")).totalCents())
        // 2.99 x 1.25 = 3.7375 -> 3.74 (half up)
        assertEquals(374L, Price.PerUnit(299, 1.25, SeedUnits.unit("kg")).totalCents())
        assertEquals(1250L, Price.Total(1250).totalCents())
    }

    @Test
    fun theDoneWhenExample() {
        // Three checked items with prices, one by weight: 2.50 + 4.99 + 3.49/lb x 1.6 lb.
        val totals = CartMath.totals(
            listOf(
                item("Milk", Price.Total(250)),
                item("Coffee", Price.Total(499)),
                item("Apples", Price.PerUnit(349, 1.6, SeedUnits.unit("lb"))),
            ),
            taxPercent = 6.0,
        )
        assertEquals(1307L, totals.subtotalCents)
        assertEquals(3, totals.pricedCount)
        assertEquals(0, totals.unpricedCount)
        // 13.07 x 6% = 0.7842 -> 0.78
        assertEquals(78L, totals.taxCents)
        assertEquals(1385L, totals.totalCents)
    }

    @Test
    fun onlyCheckedItemsCountAndUnpricedOnesAreCounted() {
        val totals = CartMath.totals(
            listOf(
                item("Milk", Price.Total(250)),
                item("Eggs", null),
                item("Bread", Price.Total(300), status = ShoppingStatus.NEED),
                item("Salt", Price.Total(100), status = ShoppingStatus.HAVE_AT_HOME),
            ),
            taxPercent = 6.0,
        )
        assertEquals(250L, totals.subtotalCents)
        assertEquals(1, totals.pricedCount)
        assertEquals(1, totals.unpricedCount)
    }

    @Test
    fun zeroTaxMeansNoTaxLine() {
        val totals = CartMath.totals(listOf(item("Milk", Price.Total(250))), taxPercent = 0.0)
        assertNull(totals.taxCents)
        assertEquals(250L, totals.totalCents)
        assertEquals(CartTotals(0, 0, 0, 0, 0), CartMath.totals(emptyList(), 6.0))
    }

    @Test
    fun taxRoundsHalfUp() {
        // 0.25 x 6% = 0.015 -> 0.02
        assertEquals(2L, CartMath.totals(listOf(item("Gum", Price.Total(25))), 6.0).taxCents)
        // 10.00 x 8.875% = 0.8875 -> 0.89
        assertEquals(89L, CartMath.totals(listOf(item("X", Price.Total(1000))), 8.875).taxCents)
    }
}
