package com.spockledorf.wellprovisioned.domain.shopping

import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.plan.DateRange

/** Turns plan entries into scaled [IngredientNeed]s (spec section 2). */
public object PlanNeeds {

    /**
     * Needs for every RECIPE entry in [dates] (all entries when null). The same recipe planned
     * twice counts twice. NOTE, LEFTOVERS and EAT_OUT entries, and entries whose recipe is
     * missing from [recipesById], contribute nothing.
     */
    public fun needsFor(
        entries: List<MealPlanEntry>,
        recipesById: Map<String, ShoppingRecipe>,
        dates: DateRange? = null,
    ): List<IngredientNeed> = entries
        .filter { it.type == MealEntryType.RECIPE }
        .filter { dates == null || it.date in dates }
        .flatMap { entry ->
            val recipe = entry.recipeId?.let(recipesById::get) ?: return@flatMap emptyList()
            val factor = scaleFactor(recipe, entry)
            recipe.ingredients.map { ingredient ->
                IngredientNeed(
                    ingredientKey = ingredient.ingredientKey,
                    displayName = ingredient.displayName,
                    quantity = ingredient.quantity?.times(factor),
                    unit = ingredient.unit,
                    sourceRecipeId = recipe.id,
                    excludeFromShopping = ingredient.excludeFromShopping,
                )
            }
        }

    /**
     * What cooking [recipe] once for [servings] uses (all of the recipe when null or when it has
     * no servings). Unlike shopping, ingredients left off the list ("water") count too.
     */
    public fun needsForCooking(recipe: ShoppingRecipe, servings: Int?): List<IngredientNeed> {
        val base = recipe.servings?.takeIf { it > 0 }
        val factor = if (base == null || servings == null || servings <= 0) 1.0 else servings.toDouble() / base
        return recipe.ingredients.map { ingredient ->
            IngredientNeed(
                ingredientKey = ingredient.ingredientKey,
                displayName = ingredient.displayName,
                quantity = ingredient.quantity?.times(factor),
                unit = ingredient.unit,
                sourceRecipeId = recipe.id,
                excludeFromShopping = false,
            )
        }
    }

    /** (override ?: servings) / servings, or 1.0 when the recipe has no usable servings. */
    public fun scaleFactor(recipe: ShoppingRecipe, entry: MealPlanEntry): Double {
        val servings = recipe.servings?.takeIf { it > 0 } ?: return 1.0
        val wanted = entry.servingsOverride?.takeIf { it > 0 } ?: servings
        return wanted.toDouble() / servings
    }
}
