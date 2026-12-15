package com.spockledorf.wellprovisioned.domain.model

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * What a checked item cost, in minor units (cents) of the phone's currency (docs/PLAN.md, M8).
 * Money is whole cents, never a floating-point amount.
 */
public sealed interface Price {
    /** A total: "$4.99". */
    public data class Total(val cents: Long) : Price

    /** A price per [unit] times an amount: "$3.49/lb x 1.6 lb". A null [unit] means each. */
    public data class PerUnit(val unitCents: Long, val amount: Double, val unit: UnitDef?) : Price

    /** The cost in cents, rounded half up. */
    public fun totalCents(): Long = when (this) {
        is Total -> cents
        is PerUnit -> BigDecimal.valueOf(unitCents)
            .multiply(BigDecimal.valueOf(amount))
            .setScale(0, RoundingMode.HALF_UP)
            .toLong()
    }
}

/** The last price paid for an item, keyed like the pantry (normalized name). */
public data class LastPrice(val key: String, val price: Price, val updatedAt: Long = 0L)
