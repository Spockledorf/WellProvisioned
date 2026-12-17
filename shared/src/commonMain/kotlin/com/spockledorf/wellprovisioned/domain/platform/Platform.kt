package com.spockledorf.wellprovisioned.domain.platform

/** A new random UUID, as text. */
public expect fun randomUuid(): String

/**
 * [whole] × [factor] ÷ [divisor], rounded half up (away from zero) to a whole number. [factor]
 * counts as the decimal it prints as, like `BigDecimal.valueOf(double)`: 0.1 is exactly a tenth,
 * so 1,307 cents × 6 % is 78.42 and rounds to 78, with no floating-point error.
 */
public expect fun multiplyRoundHalfUp(whole: Long, factor: Double, divisor: Long): Long

/**
 * [value] rounded half up to at most [decimals] places, as plain text with no trailing zeros and
 * no exponent: "7.5", "750", "0.33", "-1.25". "0" for NaN and infinities.
 */
public expect fun plainDecimal(value: Double, decimals: Int): String

/** Whole minutes in an ISO 8601 duration such as "PT1H30M" (the `java.time.Duration` subset); null if it is not one. */
public expect fun isoDurationMinutes(iso: String): Long?
