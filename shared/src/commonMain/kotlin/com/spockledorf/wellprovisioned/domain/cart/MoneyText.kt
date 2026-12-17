package com.spockledorf.wellprovisioned.domain.cart

/** Prices and percentages as people type them, and back for edit fields. */
public object MoneyText {

    /** The largest price accepted, in major units (exclusive). */
    private const val MAX_PRICE = 1_000_000L

    /** Whole parts longer than this are certainly over [MAX_PRICE] and the tax limit. */
    private const val MAX_WHOLE_DIGITS = 12

    /** The largest sales tax percentage accepted. */
    public const val MAX_TAX_PERCENT: Double = 30.0

    /**
     * [text] in minor units, for a currency with [fractionDigits] decimals; null when it is not a
     * positive price. Accepts "3.49", "$3.49", "3,49" and "1,200.00".
     */
    public fun parse(text: String, fractionDigits: Int): Long? {
        val number = number(text) ?: return null
        if (number.isZero || number.whole >= MAX_PRICE || number.fraction.length > fractionDigits) return null
        return (number.whole.toString() + number.fraction.padEnd(fractionDigits, '0')).toLong()
    }

    /** [cents] as a plain number for an edit field: "3.49". */
    public fun plain(cents: Long, fractionDigits: Int): String {
        if (fractionDigits == 0) return cents.toString()
        val digits = (if (cents < 0) -cents else cents).toString().padStart(fractionDigits + 1, '0')
        val text = digits.dropLast(fractionDigits) + "." + digits.takeLast(fractionDigits)
        return if (cents < 0) "-$text" else text
    }

    /** A sales tax percentage from 0 to [MAX_TAX_PERCENT]: "6", "8.875 %", "7,5". */
    public fun parsePercent(text: String): Double? {
        val number = number(text.replace("%", "")) ?: return null
        return number.toDouble().takeIf { it in 0.0..MAX_TAX_PERCENT }
    }

    /**
     * A non-negative decimal exactly as typed: the [whole] part and the [fraction] digits after the
     * point, trailing zeros removed ("3.50" is 3 and "5").
     */
    private class Decimal(val whole: Long, val fraction: String) {
        val isZero: Boolean get() = whole == 0L && fraction.isEmpty()

        fun toDouble(): Double = "$whole.${fraction.ifEmpty { "0" }}".toDouble()
    }

    private val DIGITS = Regex("""\d*(\.\d+)?""")

    private fun number(text: String): Decimal? {
        var s = text.trim().filterNot { it.isWhitespace() }.trimStart { !it.isDigit() && it != '.' && it != ',' && it != '-' }
        if (s.isEmpty() || s.any { !it.isDigit() && it != '.' && it != ',' }) return null
        s = when {
            '.' in s -> s.replace(",", "") // "1,200.00": commas group
            s.count { it == ',' } == 1 && s.substringAfter(',').length != 3 -> s.replace(',', '.') // "3,49"
            else -> s.replace(",", "")
        }
        if (s.isEmpty() || s.endsWith('.') || !DIGITS.matches(s)) return null
        val whole = s.substringBefore('.').trimStart('0')
        if (whole.length > MAX_WHOLE_DIGITS) return Decimal(MAX_PRICE, "") // too large either way
        return Decimal(whole.ifEmpty { "0" }.toLong(), s.substringAfter('.', "").trimEnd('0'))
    }
}
