package com.spockledorf.wellprovisioned.domain.platform

// JavaScript versions of the JVM calls in Platform.jvm.kt. Exact decimal arithmetic uses the
// engine's BigInt (every browser the web app supports has it), so results match BigDecimal.

public actual fun randomUuid(): String = js("crypto.randomUUID()") as String

private fun big(value: Any): dynamic = js("BigInt")(value)

private val BIG_ZERO: dynamic = big(0)

private fun pow10(n: Int): dynamic {
    var p: dynamic = big(1)
    val ten: dynamic = big(10)
    repeat(n) { p *= ten }
    return p
}

/**
 * The decimal [value] prints as, like `BigDecimal.valueOf(double)`: the shortest digits that read
 * back as the same double. Returns the unscaled integer (as BigInt) and the scale (decimals).
 */
private fun decimalOf(value: Double): Pair<dynamic, Int> {
    val text = js("String")(value) as String // shortest round-trip form, e.g. "8.875", "1e-7", "1.5e+21"
    val negative = text.startsWith("-")
    val body = text.removePrefix("-")
    val mantissa = body.substringBefore('e')
    val exponent = body.substringAfter('e', "0").toInt()
    val digits = mantissa.replace(".", "")
    var scale = (if ('.' in mantissa) mantissa.substringAfter('.').length else 0) - exponent
    var unscaled = digits
    if (scale < 0) {
        unscaled += "0".repeat(-scale)
        scale = 0
    }
    val n: dynamic = big(unscaled)
    // Pair(...) explicitly: "a to b" on a dynamic value would call a JavaScript method "to".
    return Pair(if (negative) -n else n, scale)
}

/** [n] ÷ [d] (d > 0) rounded half up, away from zero on a tie. */
private fun divideHalfUp(n: dynamic, d: dynamic): dynamic {
    var q: dynamic = n / d
    val r: dynamic = n % d
    val twice: dynamic = (if (r < BIG_ZERO) -r else r) * big(2)
    if (twice >= d) q += if (n < BIG_ZERO) big(-1) else big(1)
    return q
}

public actual fun multiplyRoundHalfUp(whole: Long, factor: Double, divisor: Long): Long {
    val (unscaled, scale) = decimalOf(factor)
    val result: dynamic = divideHalfUp(big(whole.toString()) * unscaled, pow10(scale) * big(divisor.toString()))
    return (js("String")(result) as String).toLong()
}

public actual fun plainDecimal(value: Double, decimals: Int): String {
    if (!value.isFinite()) return "0"
    var (unscaled, scale) = decimalOf(value)
    if (scale > decimals) {
        unscaled = divideHalfUp(unscaled, pow10(scale - decimals))
        scale = decimals
    }
    val negative = unscaled < BIG_ZERO
    var digits = js("String")(if (negative) -unscaled else unscaled) as String
    // Strip trailing zeros from the fraction, never past the decimal point.
    while (scale > 0 && digits.length > 1 && digits.endsWith("0")) {
        digits = digits.dropLast(1)
        scale--
    }
    if (digits == "0") return "0"
    val text = if (scale == 0) {
        digits
    } else {
        val padded = digits.padStart(scale + 1, '0')
        padded.dropLast(scale) + "." + padded.takeLast(scale)
    }
    return if (negative) "-$text" else text
}

// java.time.Duration.parse's grammar: PnDTnHnMn.nS, case-insensitive, each number may be signed.
private val DURATION = Regex(
    """([-+]?)P(?:([-+]?[0-9]+)D)?(T(?:([-+]?[0-9]+)H)?(?:([-+]?[0-9]+)M)?(?:([-+]?[0-9]+)(?:[.,]([0-9]{0,9}))?S)?)?""",
    RegexOption.IGNORE_CASE,
)

public actual fun isoDurationMinutes(iso: String): Long? {
    val m = DURATION.matchEntire(iso) ?: return null
    val (sign, days, t, hours, minutes, seconds, fraction) = m.destructured
    if (t.equals("T", ignoreCase = true)) return null // "PT" with nothing after it
    if (days.isEmpty() && hours.isEmpty() && minutes.isEmpty() && seconds.isEmpty()) return null
    fun part(s: String): Long = if (s.isEmpty()) 0L else s.removePrefix("+").toLong()
    val wholeSeconds = part(days) * 86_400 + part(hours) * 3_600 + part(minutes) * 60 + part(seconds)
    // A fraction takes the sign of its seconds; Duration then floors to whole seconds.
    val fractionNegative = seconds.startsWith("-")
    var total = wholeSeconds
    if (fraction.trimEnd('0').isNotEmpty() && fractionNegative) total -= 1
    if (sign == "-") {
        total = -wholeSeconds - (if (fraction.trimEnd('0').isNotEmpty() && !fractionNegative) 1 else 0)
    }
    return total / 60
}
