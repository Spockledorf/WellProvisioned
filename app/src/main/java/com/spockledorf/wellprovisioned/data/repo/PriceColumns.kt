package com.spockledorf.wellprovisioned.data.repo

import com.spockledorf.wellprovisioned.data.db.entity.LastPriceEntity
import com.spockledorf.wellprovisioned.domain.model.Price
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog

/**
 * A [Price] as stored in four columns (see LastPriceEntity): a total has [priceCents] only; a
 * per-unit price has the other three. Anything else reads back as no price.
 */
internal data class PriceColumns(
    val priceCents: Long?,
    val unitPriceCents: Long?,
    val priceAmount: Double?,
    val priceUnitId: String?,
) {
    /** A unit that no longer exists reads back as each. */
    fun toPrice(catalog: UnitCatalog): Price? = when {
        priceCents != null && priceCents > 0 -> Price.Total(priceCents)
        unitPriceCents != null && unitPriceCents > 0 && priceAmount != null && priceAmount > 0 && priceAmount.isFinite() ->
            Price.PerUnit(unitPriceCents, priceAmount, priceUnitId?.let(catalog::byId))
        else -> null
    }

    fun toLastPrice(key: String, now: Long) = LastPriceEntity(key, priceCents, unitPriceCents, priceAmount, priceUnitId, now)

    companion object {
        fun of(price: Price?): PriceColumns = when (price) {
            null -> PriceColumns(null, null, null, null)
            is Price.Total -> PriceColumns(price.cents, null, null, null)
            is Price.PerUnit -> PriceColumns(null, price.unitCents, price.amount, price.unit?.id)
        }
    }
}
