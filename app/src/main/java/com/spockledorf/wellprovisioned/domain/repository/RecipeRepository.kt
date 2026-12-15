package com.spockledorf.wellprovisioned.domain.repository

import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.RecipeSummary
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingRecipe
import kotlinx.coroutines.flow.Flow

/** A deleted recipe and the plan entries that used it, as they were, for undo. */
public data class DeletedRecipe(
    val recipe: Recipe,
    val planEntries: List<MealPlanEntry>,
)

public interface RecipeRepository {
    /** All recipes, A to Z. */
    public fun observeRecipeSummaries(): Flow<List<RecipeSummary>>

    /** One recipe, or null once it is deleted. */
    public fun observeRecipe(id: String): Flow<Recipe?>

    public suspend fun getRecipe(id: String): Recipe?

    /**
     * Inserts or replaces [recipe] with its ingredients and tags, in one transaction. Ingredients
     * are matched to the catalog by normalized name; `isComplete` is computed here. Fails on a
     * blank name. Returns the saved recipe's id.
     */
    public suspend fun saveRecipe(recipe: Recipe): Result<String>

    /** Marks or unmarks a favorite without touching anything else. */
    public suspend fun setFavorite(id: String, favorite: Boolean)

    /**
     * Deletes the recipe. Plan entries that used it become NOTE entries with the recipe's name,
     * so the plan keeps a record. Returns what [restoreRecipe] needs to undo it, or null if there
     * was no such recipe.
     */
    public suspend fun deleteRecipe(id: String): DeletedRecipe?

    /**
     * Undoes [deleteRecipe]: saves the recipe again under its id and points its plan entries back
     * at it, unless the user has since put something else in those slots.
     */
    public suspend fun restoreRecipe(deleted: DeletedRecipe): Result<Unit>

    /** The given recipes in the shopping-list engine's shape, by id. Missing ids are left out. */
    public suspend fun shoppingRecipes(ids: Collection<String>): Map<String, ShoppingRecipe>
}
