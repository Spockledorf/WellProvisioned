package com.spockledorf.wellprovisioned.domain.shopping

import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine

/** One needed ingredient from one planned meal, already scaled. */
public data class IngredientNeed(
    /** Normalized ingredient name, see [IngredientNames]. */
    val ingredientKey: String,
    val displayName: String,
    /** Null means "to taste" or unspecified. */
    val quantity: Double?,
    /** Null means no unit ("2 eggs"). */
    val unit: UnitDef?,
    val sourceRecipeId: String,
    val excludeFromShopping: Boolean,
)

/** One shopping-list row: an ingredient and the amounts that could not be combined further. */
public data class AggregatedItem(
    val ingredientKey: String,
    val displayName: String,
    /** One line per compatibility class, in display units; empty if no amount was given. */
    val lines: List<QuantityLine>,
    /** True if some recipe gave no amount ("plus some, to taste"). */
    val hasUnspecifiedAmount: Boolean,
    val sourceRecipeIds: Set<String>,
)

/** The parts of a recipe the shopping list needs. The data layer maps recipes into this. */
public data class ShoppingRecipe(
    val id: String,
    /** Null when the recipe does not say; then it is never scaled. */
    val servings: Int?,
    val ingredients: List<ShoppingIngredient>,
)

public data class ShoppingIngredient(
    val ingredientKey: String,
    val displayName: String,
    val quantity: Double?,
    val unit: UnitDef?,
    val excludeFromShopping: Boolean = false,
)
