package com.spockledorf.wellprovisioned.data.repo

import com.spockledorf.wellprovisioned.data.db.entity.AisleEntity
import com.spockledorf.wellprovisioned.data.db.entity.CategoryEntity
import com.spockledorf.wellprovisioned.data.db.entity.IngredientEntity
import com.spockledorf.wellprovisioned.data.db.entity.MealPlanEntryEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeWithDetails
import com.spockledorf.wellprovisioned.data.db.entity.RecipeWithTags
import com.spockledorf.wellprovisioned.data.db.entity.UnitEntity
import com.spockledorf.wellprovisioned.domain.model.Aisle
import com.spockledorf.wellprovisioned.domain.model.Category
import com.spockledorf.wellprovisioned.domain.model.Ingredient
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.RecipeIngredient
import com.spockledorf.wellprovisioned.domain.model.RecipeSummary
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingIngredient
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingRecipe
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Room entities are separate from domain models; they are mapped here, at the repository boundary. */
internal object Mappers {
    val json: Json = Json { ignoreUnknownKeys = true }

    private val stringList = ListSerializer(String.serializer())

    fun encodeStrings(values: Collection<String>): String = json.encodeToString(stringList, values.toList())

    fun decodeStrings(text: String): List<String> =
        runCatching { json.decodeFromString(stringList, text) }.getOrDefault(emptyList())

    fun CategoryEntity.toDomain() = Category(id, name, sortOrder, isBuiltIn)

    fun AisleEntity.toDomain() = Aisle(id, name, sortOrder)

    fun UnitEntity.toDomain() = UnitDef(
        id = id, singular = singular, plural = plural, abbr = abbr, dimension = dimension,
        toBase = toBase, system = system, isBuiltIn = isBuiltIn,
    )

    fun IngredientEntity.toDomain() = Ingredient(
        id = id, name = name, normalizedName = normalizedName, defaultAisleId = defaultAisleId,
        excludeFromShopping = excludeFromShopping, isStaple = isStaple,
    )

    fun Ingredient.toEntity() = IngredientEntity(
        id = id, name = name, normalizedName = normalizedName, defaultAisleId = defaultAisleId,
        excludeFromShopping = excludeFromShopping, isStaple = isStaple,
    )

    fun RecipeWithTags.toSummary() = RecipeSummary(
        id = recipe.id,
        name = recipe.name,
        categoryId = recipe.categoryId,
        isFavorite = recipe.isFavorite,
        isComplete = recipe.isComplete,
        tags = tags.map { it.name }.sortedWith(String.CASE_INSENSITIVE_ORDER),
    )

    fun RecipeWithDetails.toDomain() = Recipe(
        id = recipe.id,
        name = recipe.name,
        categoryId = recipe.categoryId,
        prepMinutes = recipe.prepMinutes,
        cookMinutes = recipe.cookMinutes,
        servings = recipe.servings,
        calories = recipe.calories,
        directions = decodeStrings(recipe.directionsJson),
        notes = recipe.notes,
        sourceUrl = recipe.sourceUrl,
        isFavorite = recipe.isFavorite,
        tags = tags.map { it.name }.sortedWith(String.CASE_INSENSITIVE_ORDER),
        ingredients = ingredients.sortedBy { it.row.sortOrder }.map {
            RecipeIngredient(
                id = it.row.id,
                ingredient = it.ingredient.toDomain(),
                quantity = it.row.quantity,
                unit = it.unit?.toDomain(),
                prep = it.row.prep,
            )
        },
        isComplete = recipe.isComplete,
        createdAt = recipe.createdAt,
        updatedAt = recipe.updatedAt,
    )

    fun RecipeWithDetails.toShoppingRecipe() = ShoppingRecipe(
        id = recipe.id,
        servings = recipe.servings,
        ingredients = ingredients.sortedBy { it.row.sortOrder }.map {
            ShoppingIngredient(
                ingredientKey = it.ingredient.normalizedName,
                displayName = it.ingredient.name,
                quantity = it.row.quantity,
                unit = it.unit?.toDomain(),
                excludeFromShopping = it.ingredient.excludeFromShopping,
            )
        },
    )

    fun MealPlanEntry.toEntity() = MealPlanEntryEntity(
        id = id, date = date, slot = slot, type = type, recipeId = recipeId, text = text,
        leftoversFromEntryId = leftoversFromEntryId, servingsOverride = servingsOverride,
        createdAt = createdAt, updatedAt = updatedAt, position = position,
    )

    fun MealPlanEntryEntity.toDomain() = MealPlanEntry(
        date = date, slot = slot, type = type, recipeId = recipeId, servingsOverride = servingsOverride,
        text = text, leftoversFromEntryId = leftoversFromEntryId, id = id,
        createdAt = createdAt, updatedAt = updatedAt, position = position,
    )
}
