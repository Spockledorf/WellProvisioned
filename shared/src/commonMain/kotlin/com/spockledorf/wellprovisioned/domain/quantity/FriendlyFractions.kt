package com.spockledorf.wellprovisioned.domain.quantity

import kotlin.math.abs
import kotlin.math.floor

/**
 * Kitchen-friendly amounts: whole numbers, optionally plus one of 1/8, 1/4, 1/3, 3/8, 1/2, 5/8,
 * 2/3, 3/4 or 7/8. A value is friendly when the nearest such amount is within 2% of it.
 */
public object FriendlyFractions {

    /** Relative tolerance from the spec: within 2% of the value. */
    public const val TOLERANCE: Double = 0.02

    private val FRACTIONS: List<Pair<Int, Int>> = listOf(
        1 to 8, 1 to 4, 1 to 3, 3 to 8, 1 to 2, 5 to 8, 2 to 3, 3 to 4, 7 to 8,
    )

    /** A friendly amount: [whole] plus [numerator]/[denominator] (0/1 when there is no fraction). */
    public data class Friendly(val whole: Long, val numerator: Int, val denominator: Int) {
        public val value: Double get() = whole + numerator.toDouble() / denominator

        /** "1/2", "4" or the mixed number "1 1/2". */
        override fun toString(): String = when {
            numerator == 0 -> whole.toString()
            whole == 0L -> "$numerator/$denominator"
            else -> "$whole $numerator/$denominator"
        }
    }

    /** The nearest friendly amount within [TOLERANCE] of [value], or null if there is none. */
    public fun nearest(value: Double): Friendly? {
        if (!value.isFinite() || value <= 0.0) return null
        val whole = floor(value).toLong()

        val candidates = buildList {
            if (whole > 0) add(Friendly(whole, 0, 1))
            add(Friendly(whole + 1, 0, 1))
            FRACTIONS.forEach { (n, d) -> add(Friendly(whole, n, d)) }
        }
        val best = candidates.minBy { abs(it.value - value) }
        return best.takeIf { abs(it.value - value) <= TOLERANCE * value }
    }

    public fun isFriendly(value: Double): Boolean = nearest(value) != null
}
