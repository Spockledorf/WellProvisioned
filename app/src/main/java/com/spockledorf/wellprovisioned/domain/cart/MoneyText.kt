package com.spockledorf.wellprovisioned.domain.cart

import java.math.BigDecimal

/** Prices and percentages as people type them, and back for edit fields. */
public object MoneyText {

    /** The largest price accepted, in major units. */
    private val MAX_PRICE = BigDecimal(1_000_000)

    /** The largest sales tax percentage accepted. */
    public const val MAX_TAX_PERCENT: Double = 30.0

    /**
     * [text] in minor units, for a currency with [fractionDigits] decimals; null when it is not a
     * positive price. Accepts "3.49", "$3.49", "3,49" and "1,200.00".
     */
    public fun parse(text: String, fractionDigits: Int): Long? {
        val number = number(text) ?: return null
        if (number.signum() <= 0 || number >= MAX_PRICE || number.scale() > fractionDigits) return null
        return number.movePointRight(fractionDigits).longValueExact()
    }

    /** [cents] as a plain number for an edit field: "3.49". */
    public fun plain(cents: Long, fractionDigits: Int): String =
        BigDecimal.valueOf(cents, fractionDigits).toPlainString()

    /** A sales tax percentage from 0 to [MAX_TAX_PERCENT]: "6", "8.875 %", "7,5". */
    public fun parsePercent(text: String): Double? {
        val number = number(text.replace("%", "")) ?: return null
        return number.toDouble().takeIf { it in 0.0..MAX_TAX_PERCENT }
    }

    private fun number(text: String): BigDecimal? {
        var s = text.trim().filterNot { it.isWhitespace() }.trimStart { !it.isDigit() && it != '.' && it != ',' && it != '-' }
        if (s.isEmpty() || s.any { !it.isDigit() && it != '.' && it != ',' }) return null
        s = when {
            '.' in s -> s.replace(",", "") // "1,200.00": commas group
            s.count { it == ',' } == 1 && s.substringAfter(',').length != 3 -> s.replace(',', '.') // "3,49"
            else -> s.replace(",", "")
        }
        if (s.count { it == '.' } > 1 || s.endsWith('.')) return null
        return s.toBigDecimalOrNull()?.stripTrailingZeros()?.let { if (it.scale() < 0) it.setScale(0) else it }
    }
}
