package com.spockledorf.wellprovisioned.domain.repository

import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.RecipeSummary
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingRecipe
import kotlinx.coroutines.flow.Flow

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

    /**
     * Deletes the recipe. Plan entries that used it become NOTE entries with the recipe's name,
     * so the plan keeps a record. Returns false if there was no such recipe.
     */
    public suspend fun deleteRecipe(id: String): Boolean

    /** The given recipes in the shopping-list engine's shape, by id. Missing ids are left out. */
    public suspend fun shoppingRecipes(ids: Collection<String>): Map<String, ShoppingRecipe>
}
