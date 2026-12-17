package com.spockledorf.wellprovisioned.domain.pantry

import com.spockledorf.wellprovisioned.domain.model.PantryItem
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.quantity.QuantityMath
import com.spockledorf.wellprovisioned.domain.shopping.AggregatedItem

public enum class PantryUseKind {
    /** Some is left: [PantryUse.after] holds the smaller amount. */
    SUBTRACT,

    /** The recipe uses all of it, or more: the item leaves the pantry. */
    USED_UP,

    /** The pantry amount is unknown or cannot be compared; picking it removes the item. */
    UNKNOWN,
}

/**
 * One pantry item a cooked recipe uses.
 *
 * @property used what the recipe calls for, in the recipe's unit; null when it gives no amount.
 * @property after the pantry item once used, or null when it leaves the pantry.
 * @property selectedByDefault false for [PantryUseKind.UNKNOWN]: the user decides.
 */
public data class PantryUse(
    val before: PantryItem,
    val used: QuantityLine?,
    val after: PantryItem?,
    val kind: PantryUseKind,
) {
    val selectedByDefault: Boolean get() = kind != PantryUseKind.UNKNOWN
}

/** "Cooked it": what cooking a recipe takes out of the pantry (docs/PLAN.md, M7). */
public object PantryUsage {

    /**
     * The pantry items [needs] use, in recipe order. "Always have" staples and ingredients not
     * in the pantry are left out.
     */
    public fun plan(needs: List<AggregatedItem>, pantry: List<PantryItem>): List<PantryUse> {
        val byKey = pantry.associateBy { it.key }
        return needs.mapNotNull { need ->
            val stock = byKey[need.ingredientKey]?.takeUnless { it.alwaysHave } ?: return@mapNotNull null
            use(need, stock)
        }
    }

    private fun use(need: AggregatedItem, stock: PantryItem): PantryUse {
        val held = stock.amount()
        val match = held?.let { h -> need.lines.firstOrNull { QuantityMath.sameKind(it, h) } }
        if (held == null || match == null) {
            return PantryUse(stock, need.lines.firstOrNull(), after = null, kind = PantryUseKind.UNKNOWN)
        }
        val heldBase = QuantityMath.inBase(held)
        val left = heldBase - QuantityMath.inBase(match)
        if (left <= heldBase * QuantityMath.TOLERANCE) {
            return PantryUse(stock, match, after = null, kind = PantryUseKind.USED_UP)
        }
        val after = stock.copy(quantity = QuantityMath.fromBase(left, held).quantity)
        return PantryUse(stock, match, after, PantryUseKind.SUBTRACT)
    }
}
