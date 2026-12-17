package com.spockledorf.wellprovisioned.domain.platform

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.util.UUID

// On the JVM these are the exact calls domain/ made before it was shared, so Android's results
// do not change. The JavaScript versions are tested to give the same answers.

public actual fun randomUuid(): String = UUID.randomUUID().toString()

public actual fun multiplyRoundHalfUp(whole: Long, factor: Double, divisor: Long): Long = BigDecimal.valueOf(whole)
    .multiply(BigDecimal.valueOf(factor))
    .divide(BigDecimal.valueOf(divisor))
    .setScale(0, RoundingMode.HALF_UP)
    .toLong()

public actual fun plainDecimal(value: Double, decimals: Int): String {
    if (!value.isFinite()) return "0"
    val rounded = BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros()
    // stripTrailingZeros turns 750 into 7.5E+2; keep a plain scale of at least 0.
    return (if (rounded.scale() < 0) rounded.setScale(0) else rounded).toPlainString()
}

public actual fun isoDurationMinutes(iso: String): Long? = runCatching { Duration.parse(iso).toMinutes() }.getOrNull()
