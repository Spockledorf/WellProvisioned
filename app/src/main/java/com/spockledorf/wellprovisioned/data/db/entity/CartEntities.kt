package com.spockledorf.wellprovisioned.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The last price paid for an item (schema version 3, M8), to fill in next time.
 *
 * Price columns, here and on shopping_items: a total has [priceCents] only; a per-unit price has
 * [unitPriceCents], [priceAmount] and [priceUnitId] (null means each). All null: no price.
 */
@Entity(tableName = "last_prices")
public data class LastPriceEntity(
    /** Normalized item name, as in the pantry. */
    @PrimaryKey val key: String,
    val priceCents: Long?,
    val unitPriceCents: Long?,
    val priceAmount: Double?,
    val priceUnitId: String?,
    val updatedAt: Long,
)
