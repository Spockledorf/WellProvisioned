package com.spockledorf.wellprovisioned.domain.quantity

import com.spockledorf.wellprovisioned.domain.model.UnitDef
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Formats amounts for display: friendly fractions where possible, otherwise up to 2 decimals.
 * Metric units always use decimals.
 *
 * Unit labels: a unit with a real abbreviation shows it unchanged ("2 tsp", "8 oz"). A unit whose
 * abbreviation is the word itself pluralizes: singular up to 1 ("1/2 cup"), plural above
 * ("4 cups", "3 cloves"). Plain counts show the number alone.
 */
public object QuantityFormatter {

    /** "1/2 cup", "3 cloves", "1.2 l", "2". */
    public fun format(line: QuantityLine): String {
        val unit = line.unit
        val (text, shown) = amount(line.quantity, useDecimals = unit?.isMetric == true)
        if (unit == null || unit.isPlainCount) return text
        return "$text ${unitLabel(unit, shown)}"
    }

    /** The amount alone: "1 1/2", or "1.5" with [useDecimals]. */
    public fun formatAmount(value: Double, useDecimals: Boolean = false): String =
        amount(value, useDecimals).first

    /** Label for [unit] next to the displayed amount [shownAmount]. */
    public fun unitLabel(unit: UnitDef, shownAmount: Double): String = when {
        unit.abbr != unit.singular -> unit.abbr
        shownAmount <= 1.0 -> unit.singular
        else -> unit.plural
    }

    /** Display text and the value it shows (which decides singular or plural). */
    private fun amount(value: Double, useDecimals: Boolean): Pair<String, Double> {
        if (!useDecimals) {
            FriendlyFractions.nearest(value)?.let { return it.toString() to it.value }
        }
        val rounded = decimal(value)
        return rounded.toPlainString() to rounded.toDouble()
    }

    private fun decimal(value: Double): BigDecimal {
        if (!value.isFinite()) return BigDecimal.ZERO
        val rounded = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
        // stripTrailingZeros turns 750 into 7.5E+2; keep a plain scale of at least 0.
        return if (rounded.scale() < 0) rounded.setScale(0) else rounded
    }
}
