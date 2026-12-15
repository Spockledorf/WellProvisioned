package com.spockledorf.wellprovisioned.domain.quantity

import com.spockledorf.wellprovisioned.domain.model.UnitDef

/** An amount in one unit. [unit] is null for a plain count ("2 eggs"). */
public data class QuantityLine(val quantity: Double, val unit: UnitDef?)
