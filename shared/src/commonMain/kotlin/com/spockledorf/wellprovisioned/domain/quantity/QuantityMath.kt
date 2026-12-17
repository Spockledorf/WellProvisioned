package com.spockledorf.wellprovisioned.domain.quantity

/** Comparing and adding quantity lines across units of the same kind. */
public object QuantityMath {

    /** Unit factors are rounded (1 cup is not exactly 16 tbsp in ml), so allow 0.1%. */
    public const val TOLERANCE: Double = 1e-3

    /**
     * True when [a] and [b] can be compared or added: plain counts with plain counts, convertible
     * units of the same dimension (cups and tbsp, g and lb), otherwise the same unit.
     */
    public fun sameKind(a: QuantityLine, b: QuantityLine): Boolean {
        val ua = a.unit
        val ub = b.unit
        return when {
            ua == null || ua.isPlainCount -> ub == null || ub.isPlainCount
            ub == null || ub.isPlainCount -> false
            ua.isConvertible && ub.isConvertible -> ua.dimension == ub.dimension
            else -> ua.id == ub.id
        }
    }

    /** The amount in the base unit (ml or g) when convertible, otherwise as it is. */
    public fun inBase(line: QuantityLine): Double {
        val unit = line.unit
        return if (unit != null && unit.isConvertible) line.quantity * unit.toBase!! else line.quantity
    }

    /** [baseAmount] expressed in [like]'s unit. */
    public fun fromBase(baseAmount: Double, like: QuantityLine): QuantityLine {
        val unit = like.unit
        val quantity = if (unit != null && unit.isConvertible) baseAmount / unit.toBase!! else baseAmount
        return QuantityLine(quantity, unit)
    }
}
