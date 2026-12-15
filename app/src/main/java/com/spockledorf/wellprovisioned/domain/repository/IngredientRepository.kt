package com.spockledorf.wellprovisioned.domain.repository

import com.spockledorf.wellprovisioned.domain.model.Ingredient
import kotlinx.coroutines.flow.Flow

/** The shared ingredient catalog. Identity is the normalized name. */
public interface IngredientRepository {
    public fun observeIngredients(): Flow<List<Ingredient>>

    /** Catalog entries whose name contains [query], for the editor's autocomplete. */
    public suspend fun search(query: String, limit: Int = 20): List<Ingredient>

    /**
     * The catalog entry for [name], created if no ingredient has the same normalized name.
     * Fails on a blank name.
     */
    public suspend fun findOrCreate(name: String): Result<Ingredient>

    /** Sets where the ingredient is shopped; the choice sticks. Fails for an unknown aisle. */
    public suspend fun setDefaultAisle(ingredientId: String, aisleId: String?): Result<Unit>
}
