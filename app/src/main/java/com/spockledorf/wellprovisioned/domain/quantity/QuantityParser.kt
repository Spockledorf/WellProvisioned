package com.spockledorf.wellprovisioned.domain.quantity

/** Result of parsing a quantity the user typed or the seed data holds. */
public sealed interface ParsedQuantity {
    /** Blank input: "to taste" or unspecified. Stored as a null quantity. */
    public data object Unspecified : ParsedQuantity

    public data class Amount(val value: Double) : ParsedQuantity

    /** Not a quantity. The editor shows an error instead of saving. */
    public data class Invalid(val input: String) : ParsedQuantity
}

/**
 * Parses friendly quantity text into a positive number.
 *
 * Accepts whole numbers (`2`), decimals (`0.5`, `.5`), fractions (`1/2`, `3/2`), mixed numbers
 * (`1 1/2`), unicode fractions (`½`, `1½`, `1 ½`) and the fraction slash (`1⁄2`). Rejects zero,
 * negatives, ranges (`1-2`), exponents and anything else.
 */
public object QuantityParser {

    private val UNICODE_FRACTIONS: Map<Char, String> = mapOf(
        '½' to "1/2", '⅓' to "1/3", '⅔' to "2/3", '¼' to "1/4", '¾' to "3/4",
        '⅕' to "1/5", '⅖' to "2/5", '⅗' to "3/5", '⅘' to "4/5", '⅙' to "1/6",
        '⅚' to "5/6", '⅐' to "1/7", '⅛' to "1/8", '⅜' to "3/8", '⅝' to "5/8",
        '⅞' to "7/8", '⅑' to "1/9", '⅒' to "1/10",
    )

    private val WHOLE = Regex("""\d+""")
    private val DECIMAL = Regex("""\d+\.\d*|\.\d+""")
    private val FRACTION = Regex("""(\d+)/(\d+)""")
    private val WHITESPACE = Regex("""\s+""")

    public fun parse(input: String): ParsedQuantity {
        if (input.isBlank()) return ParsedQuantity.Unspecified

        val expanded = buildString {
            input.replace('⁄', '/').forEach { c ->
                val fraction = UNICODE_FRACTIONS[c]
                if (fraction != null) append(' ').append(fraction).append(' ') else append(c)
            }
        }
        val tokens = expanded.trim().split(WHITESPACE)

        val value = when (tokens.size) {
            1 -> single(tokens[0])
            2 -> mixed(tokens[0], tokens[1])
            else -> null
        }
        return if (value != null && value.isFinite() && value > 0.0) {
            ParsedQuantity.Amount(value)
        } else {
            ParsedQuantity.Invalid(input)
        }
    }

    private fun single(token: String): Double? = when {
        WHOLE.matches(token) || DECIMAL.matches(token) -> token.toDoubleOrNull()
        else -> fraction(token)
    }

    /** "1 1/2": a whole number followed by a proper fraction. */
    private fun mixed(whole: String, fractionToken: String): Double? {
        if (!WHOLE.matches(whole)) return null
        val match = FRACTION.matchEntire(fractionToken) ?: return null
        val (numerator, denominator) = match.destructured
        val n = numerator.toLongOrNull() ?: return null
        val d = denominator.toLongOrNull() ?: return null
        if (d == 0L || n == 0L || n >= d) return null
        return whole.toDouble() + n.toDouble() / d
    }

    private fun fraction(token: String): Double? {
        val match = FRACTION.matchEntire(token) ?: return null
        val (numerator, denominator) = match.destructured
        val d = denominator.toLongOrNull() ?: return null
        if (d == 0L) return null
        return (numerator.toLongOrNull() ?: return null).toDouble() / d
    }
}
