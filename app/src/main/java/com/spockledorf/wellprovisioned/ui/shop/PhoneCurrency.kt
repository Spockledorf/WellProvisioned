package com.spockledorf.wellprovisioned.ui.shop

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** The phone's currency (docs/PLAN.md, M8: one currency). Prices are whole minor units. */
public object PhoneCurrency {

    private fun currency(): Currency? = runCatching { Currency.getInstance(Locale.getDefault()) }.getOrNull()

    /** Decimals of the phone's currency: 2 for dollars, 0 for yen. */
    public val fractionDigits: Int get() = currency()?.defaultFractionDigits?.takeIf { it >= 0 } ?: 2

    /** "$", or "" when the phone has no currency. */
    public val symbol: String get() = currency()?.symbol.orEmpty()

    /** [cents] as money: "$5.58". */
    public fun format(cents: Long): String {
        val digits = fractionDigits
        return NumberFormat.getCurrencyInstance().apply {
            currency()?.let { currency = it }
            minimumFractionDigits = digits
            maximumFractionDigits = digits
        }.format(BigDecimal.valueOf(cents, digits))
    }
}
