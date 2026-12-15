package com.spockledorf.wellprovisioned.data.repo

import androidx.room.withTransaction
import com.spockledorf.wellprovisioned.data.db.WellProvisionedDatabase
import com.spockledorf.wellprovisioned.data.db.entity.IngredientEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeIngredientEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeTagCrossRef
import com.spockledorf.wellprovisioned.data.db.entity.TagEntity
import com.spockledorf.wellprovisioned.data.repo.Mappers.toDomain
import com.spockledorf.wellprovisioned.data.repo.Mappers.toEntity
import com.spockledorf.wellprovisioned.data.repo.Mappers.toShoppingRecipe
import com.spockledorf.wellprovisioned.data.repo.Mappers.toSummary
import com.spockledorf.wellprovisioned.domain.model.Ingredient
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.RecipeSummary
import com.spockledorf.wellprovisioned.domain.model.isCompleteRecipe
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.repository.DeletedRecipe
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.shopping.IngredientNames
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingRecipe
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

public class RoomRecipeRepository @Inject constructor(
    private val db: WellProvisionedDatabase,
    private val clock: Clock,
) : RecipeRepository {

    private val recipes = db.recipeDao()
    private val ingredients = db.ingredientDao()
    private val plan = db.mealPlanDao()
    private val reference = db.referenceDataDao()

    override fun observeRecipeSummaries(): Flow<List<RecipeSummary>> =
        recipes.observeWithTags().map { rows -> rows.map { it.toSummary() } }

    override fun observeRecipe(id: String): Flow<Recipe?> = recipes.observeDetails(id).map { it?.toDomain() }

    override suspend fun getRecipe(id: String): Recipe? = recipes.details(id)?.toDomain()

    override suspend fun saveRecipe(recipe: Recipe): Result<String> {
        val name = recipe.name.trim()
        if (name.isEmpty()) return Result.failure(IllegalArgumentException("Recipe name is blank"))
        val id = recipe.id.ifBlank { newId() }

        return catchingSql {
            db.withTransaction {
                val now = clock.millis()
                val existing = recipes.byId(id)
                val knownUnits = reference.units().mapTo(HashSet()) { it.id }
                val knownCategories = reference.categories().mapTo(HashSet()) { it.id }

                recipes.upsert(
                    RecipeEntity(
                        id = id,
                        name = name,
                        categoryId = recipe.categoryId?.takeIf { it in knownCategories },
                        prepMinutes = recipe.prepMinutes?.takeIf { it >= 0 },
                        cookMinutes = recipe.cookMinutes?.takeIf { it >= 0 },
                        servings = recipe.servings?.takeIf { it > 0 },
                        calories = recipe.calories?.takeIf { it >= 0 },
                        directionsJson = Mappers.encodeStrings(recipe.directions.map(String::trim).filter(String::isNotEmpty)),
                        notes = recipe.notes,
                        sourceUrl = recipe.sourceUrl?.trim()?.ifEmpty { null },
                        isFavorite = recipe.isFavorite,
                        isComplete = recipe.copy(name = name).isCompleteRecipe(),
                        createdAt = existing?.createdAt ?: recipe.createdAt.takeIf { it > 0 } ?: now,
                        updatedAt = now,
                    ),
                )

                recipes.deleteIngredients(id)
                recipes.insertIngredients(
                    recipe.ingredients.mapIndexedNotNull { index, row ->
                        val ingredientId = catalogIdFor(row.ingredient) ?: return@mapIndexedNotNull null
                        RecipeIngredientEntity(
                            id = newId(), // rows are replaced as a whole on every save
                            recipeId = id,
                            sortOrder = index,
                            quantity = row.quantity?.takeIf { it.isFinite() && it > 0.0 },
                            unitId = row.unit?.id?.takeIf { it in knownUnits },
                            ingredientId = ingredientId,
                            prep = row.prep?.trim()?.ifEmpty { null },
                        )
                    },
                )

                recipes.deleteTagRefs(id)
                recipes.insertTagRefs(
                    recipe.tags.map(String::trim).filter(String::isNotEmpty)
                        .distinctBy { it.lowercase() }
                        .map { RecipeTagCrossRef(recipeId = id, tagId = tagIdFor(it)) },
                )
                id
            }
        }
    }

    /** The catalog id for this ingredient's name, creating the catalog entry if needed. */
    private suspend fun catalogIdFor(ingredient: Ingredient): String? {
        val displayName = ingredient.name.trim()
        val key = IngredientNames.normalize(displayName)
        if (key.isEmpty()) return null
        ingredients.byNormalizedName(key)?.let { return it.id }
        val created = IngredientEntity(
            id = ingredient.id.ifBlank { newId() }.takeIf { ingredients.byId(it) == null } ?: newId(),
            name = displayName,
            normalizedName = key,
            defaultAisleId = ingredient.defaultAisleId?.takeIf { aisleId -> reference.aisles().any { it.id == aisleId } },
            excludeFromShopping = ingredient.excludeFromShopping,
            isStaple = ingredient.isStaple,
        )
        ingredients.insert(created)
        return created.id
    }

    private suspend fun tagIdFor(name: String): String {
        recipes.tagByName(name)?.let { return it.id }
        val tag = TagEntity(id = newId(), name = name)
        recipes.insertTag(tag)
        return recipes.tagByName(name)?.id ?: tag.id
    }

    override suspend fun setFavorite(id: String, favorite: Boolean) {
        recipes.setFavorite(id, favorite, clock.millis())
    }

    override suspend fun deleteRecipe(id: String): DeletedRecipe? = db.withTransaction {
        val recipe = recipes.details(id)?.toDomain() ?: return@withTransaction null
        val entries = plan.byRecipe(id).map { it.toDomain() }
        plan.convertRecipeEntriesToNotes(id, recipe.name, clock.millis())
        recipes.delete(id)
        DeletedRecipe(recipe, entries)
    }

    override suspend fun restoreRecipe(deleted: DeletedRecipe): Result<Unit> =
        saveRecipe(deleted.recipe).mapCatching {
            db.withTransaction {
                deleted.planEntries.forEach { original ->
                    val current = plan.byId(original.id)
                    if (current != null && current.type == MealEntryType.NOTE) plan.replaceSlot(original.toEntity())
                }
            }
        }

    override suspend fun shoppingRecipes(ids: Collection<String>): Map<String, ShoppingRecipe> =
        ids.distinct().chunked(MAX_IDS_PER_QUERY)
            .flatMap { chunk -> recipes.detailsFor(chunk) }
            .associate { it.recipe.id to it.toShoppingRecipe() }

    private companion object {
        const val MAX_IDS_PER_QUERY = 500
    }
}
