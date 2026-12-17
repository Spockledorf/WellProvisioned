package com.spockledorf.wellprovisioned.domain.shopping

import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.quantity.FriendlyFractions
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
import kotlin.math.roundToLong

/**
 * Combines ingredient needs into shopping-list items, per docs/SHOPPING_LIST_SPEC.md sections 3
 * and 4.
 *
 * @param units the known units; the display ladders (tsp, tbsp, cup, oz, lb, ml, l, g, kg) are
 *   looked up here.
 * @param preferMetric show volume and weight in metric even when the inputs are US.
 */
public class ShoppingListAggregator(
    private val units: UnitCatalog,
    private val preferMetric: Boolean = false,
) {

    public fun aggregate(needs: List<IngredientNeed>): List<AggregatedItem> = needs
        .filterNot { it.excludeFromShopping }
        .groupBy { it.ingredientKey }
        .map { (key, group) -> aggregateGroup(key, group) }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })

    private fun aggregateGroup(key: String, group: List<IngredientNeed>): AggregatedItem {
        val numeric = group.filter { need ->
            val q = need.quantity
            q != null && q.isFinite() && q > 0.0
        }
        val lines = numeric
            .groupBy { compatibilityClass(it.unit) }
            .entries
            .sortedBy { it.key.order } // stable: first appearance within the same class
            .map { (cls, members) -> combine(cls, members) }

        return AggregatedItem(
            ingredientKey = key,
            displayName = group.first().displayName,
            lines = lines,
            hasUnspecifiedAmount = group.any { it.quantity == null },
            sourceRecipeIds = group.mapTo(LinkedHashSet()) { it.sourceRecipeId },
        )
    }

    /**
     * [line] for display on a recipe (M9): with metric preferred, US volume and weight convert
     * to ml/l or g/kg; otherwise, and for counts and sizes, it stays as written.
     */
    public fun inPreferredUnits(line: QuantityLine): QuantityLine {
        val unit = line.unit ?: return line
        if (!preferMetric || unit.isMetric) return line
        val cls = compatibilityClass(unit)
        if (cls != CompatibilityClass.Volume && cls != CompatibilityClass.Weight) return line
        return combine(cls, listOf(IngredientNeed("", "", line.quantity, unit, "", excludeFromShopping = false)))
    }

    /** Lines combine only within the same class (spec section 3, step 3). */
    private sealed class CompatibilityClass(val order: Int) {
        data object NoUnit : CompatibilityClass(0)
        data class Size(val unitId: String) : CompatibilityClass(1)
        data class Count(val unitId: String) : CompatibilityClass(2)
        data object Volume : CompatibilityClass(3)
        data object Weight : CompatibilityClass(4)
    }

    private fun compatibilityClass(unit: UnitDef?): CompatibilityClass = when {
        unit == null || unit.isPlainCount -> CompatibilityClass.NoUnit
        unit.dimension == Dimension.SIZE -> CompatibilityClass.Size(unit.id)
        unit.isConvertible && unit.dimension == Dimension.VOLUME -> CompatibilityClass.Volume
        unit.isConvertible && unit.dimension == Dimension.WEIGHT -> CompatibilityClass.Weight
        // COUNT units, and volume or weight units without a factor, need the identical unit.
        else -> CompatibilityClass.Count(unit.id)
    }

    private fun combine(cls: CompatibilityClass, members: List<IngredientNeed>): QuantityLine {
        val first = members.first()
        if (cls != CompatibilityClass.Volume && cls != CompatibilityClass.Weight) {
            return QuantityLine(members.sumOf { it.quantity!! }, first.unit?.takeUnless { it.isPlainCount })
        }
        val baseTotal = members.sumOf { it.quantity!! * it.unit!!.toBase!! }
        val metric = preferMetric || members.all { it.unit!!.isMetric }
        val ladder = ladderFor(if (cls == CompatibilityClass.Volume) Dimension.VOLUME else Dimension.WEIGHT, metric)
        if (ladder.isEmpty()) {
            val unit = first.unit!!
            return QuantityLine(baseTotal / unit.toBase!!, unit)
        }
        val shown = chooseDisplay(baseTotal, ladder)
        val converted = members.any { !it.unit!!.isMetric }
        return if (converted && shown.unit?.isMetric == true) roundConverted(shown) else shown
    }

    /** Spec section 4: a US amount shown in metric rounds to a kitchen step. */
    private fun roundConverted(line: QuantityLine): QuantityLine {
        val amount = line.quantity
        val large = line.unit!!.toBase!! >= LARGE_METRIC_BASE // l and kg
        val step = when {
            large -> 0.05
            amount < 10.0 -> 0.5
            amount < 100.0 -> 1.0
            else -> 5.0
        }
        val rounded = ((amount / step).roundToLong() * step).coerceAtLeast(step)
        return QuantityLine(rounded, line.unit)
    }

    /** A ladder rung: show in [unit] once the amount reaches [minimum] of it. */
    private data class Rung(val unit: UnitDef, val minimum: Double)

    private fun ladderFor(dimension: Dimension, metric: Boolean): List<Rung> {
        val spec = when {
            dimension == Dimension.VOLUME && !metric -> US_VOLUME
            dimension == Dimension.VOLUME -> METRIC_VOLUME
            !metric -> US_WEIGHT
            else -> METRIC_WEIGHT
        }
        return spec.mapNotNull { (id, minimum) ->
            units.byId(id)?.takeIf { it.isConvertible && it.dimension == dimension }?.let { Rung(it, minimum) }
        }
    }

    /**
     * Highest rung the total reaches (with a 0.5% epsilon). If that amount is not friendly, try
     * the next smaller rung; if that is not friendly either, keep the first choice (formatted as a
     * decimal). Metric amounts are never checked for friendliness.
     */
    private fun chooseDisplay(baseTotal: Double, ladder: List<Rung>): QuantityLine {
        fun amountIn(rung: Rung) = baseTotal / rung.unit.toBase!!

        val index = ladder.indexOfLast { amountIn(it) >= it.minimum * (1 - EPSILON) }.coerceAtLeast(0)
        val chosen = ladder[index]
        val chosenAmount = amountIn(chosen)
        if (chosen.unit.isMetric || FriendlyFractions.isFriendly(chosenAmount)) {
            return QuantityLine(chosenAmount, chosen.unit)
        }
        if (index > 0) {
            val smaller = ladder[index - 1]
            val smallerAmount = amountIn(smaller)
            if (FriendlyFractions.isFriendly(smallerAmount)) return QuantityLine(smallerAmount, smaller.unit)
        }
        return QuantityLine(chosenAmount, chosen.unit)
    }

    private companion object {
        /** Spec section 4: compare with a 0.5% epsilon, since 3 tsp is 0.99999 tbsp. */
        const val EPSILON = 0.005

        /** l and kg are 1000 ml or g; their amounts round to 0.05. */
        const val LARGE_METRIC_BASE = 1000.0

        // Unit id to the minimum amount of that unit before the ladder moves up to it.
        val US_VOLUME = listOf("tsp" to 0.0, "tbsp" to 1.0, "cup" to 0.25) // 3 tsp; 4 tbsp
        val US_WEIGHT = listOf("oz" to 0.0, "lb" to 1.0) // 16 oz
        val METRIC_VOLUME = listOf("ml" to 0.0, "l" to 1.0) // 1000 ml
        val METRIC_WEIGHT = listOf("g" to 0.0, "kg" to 1.0) // 1000 g
    }
}
