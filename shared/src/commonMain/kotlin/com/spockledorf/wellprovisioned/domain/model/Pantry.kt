package com.spockledorf.wellprovisioned.domain.model

/**
 * Something kept at home. [key] is the normalized ingredient name, the same key the shopping list
 * uses, so the two match up.
 *
 * @property quantity how much is at home; null means "some", amount unknown.
 * @property alwaysHave a staple (salt, oil) that never goes on the shopping list.
 */
public data class PantryItem(
    val id: String,
    val key: String,
    val displayName: String,
    val quantity: Double? = null,
    val unit: UnitDef? = null,
    val alwaysHave: Boolean = false,
    val ingredientId: String? = null,
    /** Null when the ingredient has no aisle yet; shown in an "Other" group. */
    val aisleId: String? = null,
    val updatedAt: Long = 0L,
)
