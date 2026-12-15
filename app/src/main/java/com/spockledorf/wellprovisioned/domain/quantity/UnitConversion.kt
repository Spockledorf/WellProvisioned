package com.spockledorf.wellprovisioned.domain.quantity

import com.spockledorf.wellprovisioned.domain.model.UnitDef

/** Conversion within VOLUME (via ml) and within WEIGHT (via g). Never across dimensions. */
public object UnitConversion {

    /** [amount] of [unit] in its base unit (ml or g), or null if [unit] does not convert. */
    public fun toBase(amount: Double, unit: UnitDef): Double? =
        if (unit.isConvertible) amount * unit.toBase!! else null

    /** [amount] of [from] expressed in [to], or null if the two units cannot convert. */
    public fun convert(amount: Double, from: UnitDef, to: UnitDef): Double? {
        if (!from.isConvertible || !to.isConvertible || from.dimension != to.dimension) return null
        return amount * from.toBase!! / to.toBase!!
    }
}
