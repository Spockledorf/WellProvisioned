package com.spockledorf.wellprovisioned.domain.cart

import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.platform.multiplyRoundHalfUp

/**
 * The cart: checked items only.
 *
 * @property taxCents null when the tax percentage is zero (no tax line).
 */
public data class CartTotals(
    val subtotalCents: Long,
    val pricedCount: Int,
    val unpricedCount: Int,
    val taxCents: Long?,
    val totalCents: Long,
)

/** Subtotal, estimated sales tax and estimated total (docs/PLAN.md, M8). */
public object CartMath {

    public fun totals(items: List<ShoppingItem>, taxPercent: Double): CartTotals {
        val inCart = items.filter { it.status == ShoppingStatus.BOUGHT }
        val priced = inCart.mapNotNull { it.price }
        val subtotal = priced.sumOf { it.totalCents() }
        val tax = if (taxPercent > 0.0) tax(subtotal, taxPercent) else null
        return CartTotals(subtotal, priced.size, inCart.size - priced.size, tax, subtotal + (tax ?: 0L))
    }

    private fun tax(subtotalCents: Long, percent: Double): Long = multiplyRoundHalfUp(subtotalCents, percent, 100)
}
