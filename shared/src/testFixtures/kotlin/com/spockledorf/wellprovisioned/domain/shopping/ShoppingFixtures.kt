package com.spockledorf.wellprovisioned.domain.shopping

import com.spockledorf.wellprovisioned.domain.SeedUnits
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.platform.LocalDate
import com.spockledorf.wellprovisioned.domain.platform.dateOf
import com.spockledorf.wellprovisioned.domain.platform.plusDays
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter

/** Builders shared by the shopping-list tests. Units come from the seed data. */
object ShoppingFixtures {

    fun need(
        name: String,
        quantity: Double?,
        unitId: String?,
        recipeId: String = "recipe",
        exclude: Boolean = false,
    ): IngredientNeed = IngredientNeed(
        ingredientKey = IngredientNames.normalize(name),
        displayName = name,
        quantity = quantity,
        unit = unitId?.let(SeedUnits::unit),
        sourceRecipeId = recipeId,
        excludeFromShopping = exclude,
    )

    fun ingredient(
        name: String,
        quantity: Double?,
        unitId: String?,
        exclude: Boolean = false,
    ): ShoppingIngredient = ShoppingIngredient(
        ingredientKey = IngredientNames.normalize(name),
        displayName = name,
        quantity = quantity,
        unit = unitId?.let(SeedUnits::unit),
        excludeFromShopping = exclude,
    )

    val MONDAY: LocalDate = dateOf(2026, 12, 14)

    fun dinner(
        day: Int,
        type: MealEntryType = MealEntryType.RECIPE,
        recipeId: String? = null,
        servings: Int? = null,
    ): MealPlanEntry = MealPlanEntry(
        date = MONDAY.plusDays(day.toLong()),
        slot = MealSlot.DINNER,
        type = type,
        recipeId = recipeId,
        servingsOverride = servings,
    )

    fun aggregator(preferMetric: Boolean = false): ShoppingListAggregator =
        ShoppingListAggregator(SeedUnits.catalog, preferMetric)

    fun AggregatedItem.formatted(): List<String> = lines.map(QuantityFormatter::format)
}
