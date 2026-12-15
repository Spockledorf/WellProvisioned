package com.spockledorf.wellprovisioned.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeTest {

    private val salt = Ingredient(id = "i1", name = "Salt", normalizedName = "salt")
    private val complete = Recipe(
        id = "r1",
        name = "Pizza",
        directions = listOf("Bake."),
        ingredients = listOf(RecipeIngredient(id = "ri1", ingredient = salt, quantity = 0.5)),
    )

    @Test
    fun nameIngredientAndDirectionMakeItComplete() = assertTrue(complete.isCompleteRecipe())

    @Test
    fun blankNameIsIncomplete() = assertFalse(complete.copy(name = "  ").isCompleteRecipe())

    @Test
    fun noIngredientsIsIncomplete() = assertFalse(complete.copy(ingredients = emptyList()).isCompleteRecipe())

    @Test
    fun noOrBlankDirectionsIsIncomplete() {
        assertFalse(complete.copy(directions = emptyList()).isCompleteRecipe())
        assertFalse(complete.copy(directions = listOf(" ")).isCompleteRecipe())
    }

    @Test
    fun stubFromTheSeedIsIncomplete() = assertFalse(Recipe(id = "r2", name = "Tacos").isCompleteRecipe())
}
