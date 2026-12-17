package com.spockledorf.wellprovisioned.domain.model

import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.platform.LocalDate

public enum class ShoppingStatus { NEED, HAVE_AT_HOME, BOUGHT }

/** A generated shopping list for a date range. */
public data class ShoppingList(
    val id: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val generatedAt: Long,
)

/**
 * One row on the list. [key] is stable across regeneration: the normalized ingredient name, or
 * `manual:<uuid>` for manual items.
 */
public data class ShoppingItem(
    val id: String,
    val listId: String,
    val key: String,
    val displayName: String,
    val lines: List<QuantityLine> = emptyList(),
    val hasUnspecifiedAmount: Boolean = false,
    val ingredientId: String? = null,
    /** Null when the ingredient has no aisle yet; shown in an "Other" group. */
    val aisleId: String? = null,
    val status: ShoppingStatus = ShoppingStatus.NEED,
    val isManual: Boolean = false,
    val sourceRecipeIds: Set<String> = emptySet(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    /** What it cost, once checked (M8); null when no price was entered. */
    val price: Price? = null,
) {
    public companion object {
        public const val MANUAL_KEY_PREFIX: String = "manual:"
    }
}
