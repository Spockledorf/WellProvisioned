package com.spockledorf.wellprovisioned.domain.shopping

import com.spockledorf.wellprovisioned.domain.model.Aisle
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine

/** Where a generated item belongs: its catalog ingredient and default aisle, if known. */
public data class IngredientPlacement(val ingredientId: String?, val aisleId: String?)

/** Regeneration (SHOPPING_LIST_SPEC.md section 7). */
public object ShoppingListMerge {

    /** Unit factors are rounded (1 cup is not exactly 16 tbsp in ml), so allow 0.1%. */
    private const val TOLERANCE = 1e-3

    /**
     * Merges freshly [aggregated] items into the [existing] list:
     * generated items are matched by key and keep their id and status; items no longer needed
     * are dropped unless BOUGHT; manual items are left alone; a BOUGHT item that now needs more
     * goes back to NEED.
     */
    public fun merge(
        existing: List<ShoppingItem>,
        aggregated: List<AggregatedItem>,
        listId: String,
        placement: (String) -> IngredientPlacement?,
        newId: () -> String = ::newId,
    ): List<ShoppingItem> {
        val manual = existing.filter { it.isManual }
        val generated = existing.filterNot { it.isManual }.associateBy { it.key }
        val freshKeys = aggregated.mapTo(HashSet()) { it.ingredientKey }

        val updated = aggregated.map { fresh ->
            val old = generated[fresh.ingredientKey]
            val place = placement(fresh.ingredientKey)
            val status = when {
                old == null -> ShoppingStatus.NEED
                old.status == ShoppingStatus.BOUGHT &&
                    needsMore(old.lines, fresh.lines) -> ShoppingStatus.NEED
                else -> old.status
            }
            ShoppingItem(
                id = old?.id ?: newId(),
                listId = listId,
                key = fresh.ingredientKey,
                displayName = fresh.displayName,
                lines = fresh.lines,
                hasUnspecifiedAmount = fresh.hasUnspecifiedAmount,
                ingredientId = place?.ingredientId ?: old?.ingredientId,
                aisleId = place?.aisleId ?: old?.aisleId,
                status = status,
                isManual = false,
                sourceRecipeIds = fresh.sourceRecipeIds,
                createdAt = old?.createdAt ?: 0L,
            )
        }
        val keptBought = generated.values.filter {
            it.key !in freshKeys && it.status == ShoppingStatus.BOUGHT
        }
        return updated + keptBought + manual
    }

    /**
     * True when [new] asks for more than was bought: a larger amount of a kind already bought, or
     * an amount of a new kind. Kept simple, as the spec allows: when unsure, it says more.
     */
    public fun needsMore(old: List<QuantityLine>, new: List<QuantityLine>): Boolean =
        new.any { line ->
            val match = old.firstOrNull { sameKind(it, line) }
            when {
                match != null -> amountInBase(line) > amountInBase(match) * (1 + TOLERANCE)
                // Bought "to taste" with no amount: any amount now is a new ask.
                else -> true
            }
        }

    private fun sameKind(a: QuantityLine, b: QuantityLine): Boolean {
        val ua = a.unit
        val ub = b.unit
        return when {
            ua == null || ua.isPlainCount -> ub == null || ub.isPlainCount
            ub == null || ub.isPlainCount -> false
            ua.isConvertible && ub.isConvertible -> ua.dimension == ub.dimension
            else -> ua.id == ub.id
        }
    }

    private fun amountInBase(line: QuantityLine): Double {
        val unit = line.unit
        return if (unit != null && unit.isConvertible) line.quantity * unit.toBase!! else line.quantity
    }
}

/** One aisle's items; [aisle] is null for the "Other" group. */
public data class AisleSection(val aisle: Aisle?, val items: List<ShoppingItem>)

public data class ShoppingSections(
    val aisles: List<AisleSection>,
    /** HAVE_AT_HOME items, shown in a collapsed "Already have" section. */
    val haveAtHome: List<ShoppingItem>,
) {
    val remainingCount: Int get() = aisles.sumOf { s -> s.items.count { it.status == ShoppingStatus.NEED } }
    val boughtCount: Int get() = aisles.sumOf { s -> s.items.count { it.status == ShoppingStatus.BOUGHT } }
}

/**
 * Sorting (spec section 8): aisles by sort order, then "Other" (no aisle, an unknown aisle, or a
 * manual item); names A to Z within an aisle, BOUGHT items at the bottom.
 */
public fun arrangeShoppingList(items: List<ShoppingItem>, aisles: List<Aisle>): ShoppingSections {
    val known = aisles.associateBy { it.id }
    val (atHome, onList) = items.partition { it.status == ShoppingStatus.HAVE_AT_HOME }
    val byName = compareBy<ShoppingItem, String>(String.CASE_INSENSITIVE_ORDER) { it.displayName }
    val withinAisle = compareBy<ShoppingItem> { it.status == ShoppingStatus.BOUGHT }.then(byName)
    val grouped = onList.groupBy { item -> item.aisleId?.let(known::get) }
    val sections = grouped.entries
        .sortedWith(compareBy<Map.Entry<Aisle?, List<ShoppingItem>>> { it.key == null }.thenBy { it.key?.sortOrder ?: 0 })
        .map { (aisle, group) -> AisleSection(aisle, group.sortedWith(withinAisle)) }
    return ShoppingSections(sections, atHome.sortedWith(byName))
}

/** Sharing as text (spec section 9): one heading per aisle, unchecked items only. */
public object ShoppingListText {
    public fun format(title: String, sections: ShoppingSections, otherAisleName: String, plusSome: String): String =
        buildString {
            append(title)
            sections.aisles.forEach { section ->
                val needed = section.items.filter { it.status == ShoppingStatus.NEED }
                if (needed.isEmpty()) return@forEach
                append("\n\n").append((section.aisle?.name ?: otherAisleName).uppercase())
                needed.forEach { item -> append("\n[ ] ").append(itemText(item, plusSome)) }
            }
        }

    /** "Milk: 1 cup, 8 oz, plus some", or just the name when there is no amount. */
    public fun itemText(item: ShoppingItem, plusSome: String): String {
        val amounts = item.lines.map(QuantityFormatter::format) +
            listOfNotNull(plusSome.takeIf { item.hasUnspecifiedAmount && item.lines.isNotEmpty() })
        return if (amounts.isEmpty()) item.displayName else "${item.displayName}: ${amounts.joinToString(", ")}"
    }
}
