package com.spockledorf.wellprovisioned.domain.pantry

import com.spockledorf.wellprovisioned.domain.model.PantryItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.quantity.QuantityMath
import com.spockledorf.wellprovisioned.domain.shopping.AggregatedItem

/**
 * What the plan needs once the pantry is taken off.
 *
 * @property haveSomeKeys items still on the list that the pantry has some of, in an amount that
 *   is unknown or cannot be compared; they start under "Already have" for the user to judge.
 */
public data class PantryResult(val items: List<AggregatedItem>, val haveSomeKeys: Set<String>)

/** Takes what is at home off what the plan needs (docs/PLAN.md, M7). */
public object PantryDeduction {

    public fun apply(aggregated: List<AggregatedItem>, pantry: List<PantryItem>): PantryResult {
        val byKey = pantry.associateBy { it.key }
        val haveSome = HashSet<String>()
        val items = aggregated.mapNotNull { need ->
            val stock = byKey[need.ingredientKey]
            val amount = stock?.amount()
            when {
                stock == null -> need
                stock.alwaysHave -> null
                amount == null -> need.also { haveSome += it.ingredientKey }
                else -> subtract(need, amount, onNoMatch = { haveSome += need.ingredientKey })
            }
        }
        return PantryResult(items, haveSome)
    }

    /** Null when the pantry covers everything [need] asks for. */
    private fun subtract(need: AggregatedItem, stock: QuantityLine, onNoMatch: () -> Unit): AggregatedItem? {
        val match = need.lines.firstOrNull { QuantityMath.sameKind(it, stock) }
        if (match == null && need.lines.isNotEmpty()) {
            onNoMatch()
            return need
        }
        var leftAtHome = QuantityMath.inBase(stock)
        val lines = need.lines.mapNotNull { line ->
            if (line !== match) return@mapNotNull line
            val needed = QuantityMath.inBase(line)
            val missing = needed - leftAtHome
            leftAtHome = (leftAtHome - needed).coerceAtLeast(0.0)
            if (missing <= needed * QuantityMath.TOLERANCE) null else QuantityMath.fromBase(missing, line)
        }
        // "Plus some, to taste" is covered by whatever is left over.
        val unspecified = need.hasUnspecifiedAmount && leftAtHome <= 0.0
        return if (lines.isEmpty() && !unspecified) null else need.copy(lines = lines, hasUnspecifiedAmount = unspecified)
    }
}

/** Puts bought items into the pantry (docs/PLAN.md, M7). */
public object PantryRestock {

    /**
     * [existing] with [bought] added: amounts of the same kind add up in the pantry's unit; an
     * amount of another kind, or into "some", replaces it. "Always have" items are unchanged.
     */
    public fun add(existing: PantryItem?, bought: ShoppingItem, now: Long, newId: () -> String = ::newId): PantryItem {
        if (existing?.alwaysHave == true) return existing
        val start = existing ?: PantryItem(
            id = newId(),
            key = bought.key,
            displayName = bought.displayName,
            ingredientId = bought.ingredientId,
            aisleId = bought.aisleId,
        )
        val before = start.amount()
        val amount = bought.lines.fold(before) { held, line ->
            when {
                held == null -> line
                QuantityMath.sameKind(held, line) -> QuantityMath.fromBase(QuantityMath.inBase(held) + QuantityMath.inBase(line), held)
                // Several kinds bought at once: the first one counts.
                held !== before -> held
                else -> line
            }
        }
        return start.copy(
            quantity = amount?.quantity,
            unit = amount?.unit,
            ingredientId = start.ingredientId ?: bought.ingredientId,
            aisleId = start.aisleId ?: bought.aisleId,
            updatedAt = now,
        )
    }
}

/** The pantry amount as a quantity line, or null for "some". */
public fun PantryItem.amount(): QuantityLine? = quantity?.let { QuantityLine(it, unit) }
