package com.spockledorf.wellprovisioned.domain.recipes

import com.spockledorf.wellprovisioned.domain.model.Ingredient
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.RecipeIngredient
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.quantity.ParsedQuantity
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.domain.quantity.QuantityParser
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog

/** One ingredient row as typed. [key] keeps the row's identity while it is edited and moved. */
public data class IngredientRowForm(
    val key: String = newId(),
    val quantity: String = "",
    val unitId: String? = null,
    val name: String = "",
    val prep: String = "",
) {
    val isBlank: Boolean
        get() = quantity.isBlank() && unitId == null && name.isBlank() && prep.isBlank()
}

/** One direction step as typed. */
public data class DirectionForm(
    val key: String = newId(),
    val text: String = "",
)

/** The recipe editor's contents: text exactly as typed, checked by [validate] on save. */
public data class RecipeForm(
    /** Blank for a recipe that has not been saved yet. */
    val id: String = "",
    val name: String = "",
    val categoryId: String? = null,
    val prepMinutes: String = "",
    val cookMinutes: String = "",
    val servings: String = "",
    val calories: String = "",
    /** Comma-separated. */
    val tags: String = "",
    val ingredients: List<IngredientRowForm> = listOf(IngredientRowForm()),
    val directions: List<DirectionForm> = listOf(DirectionForm()),
    val notes: String = "",
    val sourceUrl: String = "",
    val isFavorite: Boolean = false,
    val createdAt: Long = 0L,
)

/** A field that can have an error. Ingredient fields are identified by their row key. */
public sealed interface RecipeField {
    public data object Name : RecipeField
    public data object PrepMinutes : RecipeField
    public data object CookMinutes : RecipeField
    public data object Servings : RecipeField
    public data object Calories : RecipeField
    public data class IngredientQuantity(val rowKey: String) : RecipeField
    public data class IngredientName(val rowKey: String) : RecipeField
}

public enum class FieldError {
    REQUIRED,
    NOT_A_WHOLE_NUMBER,
    OUT_OF_RANGE,
    NOT_AN_AMOUNT,
}

public sealed interface RecipeFormResult {
    public data class Valid(val recipe: Recipe) : RecipeFormResult

    public data class Invalid(val errors: Map<RecipeField, FieldError>) : RecipeFormResult
}

private const val MAX_MINUTES = 10_000
private const val MAX_SERVINGS = 1_000
private const val MAX_CALORIES = 100_000

/**
 * Checks the form and builds the recipe. Blank ingredient rows and steps are dropped; a row
 * with anything typed needs a name; amounts use [QuantityParser]; unknown units are dropped.
 */
public fun RecipeForm.validate(units: UnitCatalog): RecipeFormResult {
    val errors = LinkedHashMap<RecipeField, FieldError>()
    if (name.isBlank()) errors[RecipeField.Name] = FieldError.REQUIRED

    fun whole(field: RecipeField, text: String, range: IntRange): Int? {
        if (text.isBlank()) return null
        val value = text.trim().takeIf { it.all(Char::isDigit) }?.toIntOrNull()
        when {
            value == null && text.trim().all(Char::isDigit) -> errors[field] = FieldError.OUT_OF_RANGE
            value == null -> errors[field] = FieldError.NOT_A_WHOLE_NUMBER
            value !in range -> errors[field] = FieldError.OUT_OF_RANGE
        }
        return value?.takeIf { it in range }
    }

    val prep = whole(RecipeField.PrepMinutes, prepMinutes, 0..MAX_MINUTES)
    val cook = whole(RecipeField.CookMinutes, cookMinutes, 0..MAX_MINUTES)
    val serves = whole(RecipeField.Servings, servings, 1..MAX_SERVINGS)
    val kcal = whole(RecipeField.Calories, calories, 0..MAX_CALORIES)

    val rows = ingredients.filterNot { it.isBlank }.mapNotNull { row ->
        val ingredientName = row.name.trim()
        if (ingredientName.isEmpty()) errors[RecipeField.IngredientName(row.key)] = FieldError.REQUIRED
        val quantity = when (val parsed = QuantityParser.parse(row.quantity)) {
            is ParsedQuantity.Amount -> parsed.value
            ParsedQuantity.Unspecified -> null
            is ParsedQuantity.Invalid -> {
                errors[RecipeField.IngredientQuantity(row.key)] = FieldError.NOT_AN_AMOUNT
                null
            }
        }
        if (ingredientName.isEmpty()) return@mapNotNull null
        RecipeIngredient(
            id = row.key,
            ingredient = Ingredient(id = "", name = ingredientName, normalizedName = ""),
            quantity = quantity,
            unit = row.unitId?.let(units::byId),
            prep = row.prep.trim().ifEmpty { null },
        )
    }

    if (errors.isNotEmpty()) return RecipeFormResult.Invalid(errors)
    return RecipeFormResult.Valid(
        Recipe(
            id = id,
            name = name.trim(),
            categoryId = categoryId,
            prepMinutes = prep,
            cookMinutes = cook,
            servings = serves,
            calories = kcal,
            directions = directions.map { it.text.trim() }.filter(String::isNotEmpty),
            notes = notes.trim(),
            sourceUrl = sourceUrl.trim().ifEmpty { null },
            isFavorite = isFavorite,
            tags = tags.split(',').map(String::trim).filter(String::isNotEmpty).distinctBy { it.lowercase() },
            ingredients = rows,
            createdAt = createdAt,
        ),
    )
}

/** The editor's starting point for an existing recipe. Amounts show as friendly fractions. */
public fun Recipe.toForm(): RecipeForm = RecipeForm(
    id = id,
    name = name,
    categoryId = categoryId,
    prepMinutes = prepMinutes?.toString().orEmpty(),
    cookMinutes = cookMinutes?.toString().orEmpty(),
    servings = servings?.toString().orEmpty(),
    calories = calories?.toString().orEmpty(),
    tags = tags.joinToString(", "),
    ingredients = ingredients.map {
        IngredientRowForm(
            quantity = it.quantity?.let(QuantityFormatter::formatAmount).orEmpty(),
            unitId = it.unit?.id,
            name = it.ingredient.name,
            prep = it.prep.orEmpty(),
        )
    }.ifEmpty { listOf(IngredientRowForm()) },
    directions = directions.map { DirectionForm(text = it) }.ifEmpty { listOf(DirectionForm()) },
    notes = notes,
    sourceUrl = sourceUrl.orEmpty(),
    isFavorite = isFavorite,
    createdAt = createdAt,
)

/** A copy to edit and save as a new recipe. */
public fun Recipe.toCopyForm(copyName: String): RecipeForm =
    toForm().copy(id = "", name = copyName, createdAt = 0L)

public fun RecipeForm.addIngredient(): RecipeForm = copy(ingredients = ingredients + IngredientRowForm())

public fun RecipeForm.updateIngredient(key: String, change: (IngredientRowForm) -> IngredientRowForm): RecipeForm =
    copy(ingredients = ingredients.map { if (it.key == key) change(it) else it })

/** Removes a row; the last row is cleared instead, so there is always one to type in. */
public fun RecipeForm.removeIngredient(key: String): RecipeForm =
    copy(ingredients = ingredients.filterNot { it.key == key }.ifEmpty { listOf(IngredientRowForm()) })

/** Moves a row up (-1) or down (+1); does nothing at the ends. */
public fun RecipeForm.moveIngredient(key: String, by: Int): RecipeForm =
    copy(ingredients = ingredients.moved(ingredients.indexOfFirst { it.key == key }, by))

public fun RecipeForm.addDirection(): RecipeForm = copy(directions = directions + DirectionForm())

public fun RecipeForm.updateDirection(key: String, text: String): RecipeForm =
    copy(directions = directions.map { if (it.key == key) it.copy(text = text) else it })

public fun RecipeForm.removeDirection(key: String): RecipeForm =
    copy(directions = directions.filterNot { it.key == key }.ifEmpty { listOf(DirectionForm()) })

public fun RecipeForm.moveDirection(key: String, by: Int): RecipeForm =
    copy(directions = directions.moved(directions.indexOfFirst { it.key == key }, by))

private fun <T> List<T>.moved(index: Int, by: Int): List<T> {
    val target = index + by
    if (index !in indices || target !in indices) return this
    return toMutableList().apply { add(target, removeAt(index)) }
}
