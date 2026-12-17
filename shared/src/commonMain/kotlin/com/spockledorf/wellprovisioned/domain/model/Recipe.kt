package com.spockledorf.wellprovisioned.domain.model

/** A full recipe, as shown in the detail view and edited in the editor. */
public data class Recipe(
    val id: String,
    val name: String,
    val categoryId: String? = null,
    val prepMinutes: Int? = null,
    val cookMinutes: Int? = null,
    val servings: Int? = null,
    val calories: Int? = null,
    val directions: List<String> = emptyList(),
    val notes: String = "",
    val sourceUrl: String? = null,
    val isFavorite: Boolean = false,
    val tags: List<String> = emptyList(),
    val ingredients: List<RecipeIngredient> = emptyList(),
    /** Computed on save, see [isCompleteRecipe]. */
    val isComplete: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

/** One ingredient row. [prep] ("minced") is shown but never affects shopping. */
public data class RecipeIngredient(
    val id: String,
    val ingredient: Ingredient,
    /** Null means "to taste" or unspecified. */
    val quantity: Double? = null,
    val unit: UnitDef? = null,
    val prep: String? = null,
)

/** What the recipe list needs: no ingredients or directions. */
public data class RecipeSummary(
    val id: String,
    val name: String,
    val categoryId: String?,
    val isFavorite: Boolean,
    val isComplete: Boolean,
    val tags: List<String>,
)

/** Complete means a name, at least one ingredient and at least one direction step. */
public fun Recipe.isCompleteRecipe(): Boolean =
    name.isNotBlank() && ingredients.isNotEmpty() && directions.any { it.isNotBlank() }
