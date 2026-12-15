package com.spockledorf.wellprovisioned.domain.recipes

import com.spockledorf.wellprovisioned.domain.SeedUnits
import com.spockledorf.wellprovisioned.domain.SeedUnits.unit
import com.spockledorf.wellprovisioned.domain.model.Ingredient
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.RecipeIngredient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeFormTest {

    private val units = SeedUnits.catalog

    private fun valid(form: RecipeForm): Recipe {
        val result = form.validate(units)
        assertTrue("expected valid, got $result", result is RecipeFormResult.Valid)
        return (result as RecipeFormResult.Valid).recipe
    }

    private fun errors(form: RecipeForm): Map<RecipeField, FieldError> {
        val result = form.validate(units)
        assertTrue("expected errors, got $result", result is RecipeFormResult.Invalid)
        return (result as RecipeFormResult.Invalid).errors
    }

    @Test
    fun newFormStartsWithOneBlankIngredientAndStep() {
        val form = RecipeForm()
        assertEquals(1, form.ingredients.size)
        assertEquals(1, form.directions.size)
        assertEquals("", form.id)
    }

    @Test
    fun nameIsRequired() {
        assertEquals(mapOf<RecipeField, FieldError>(RecipeField.Name to FieldError.REQUIRED), errors(RecipeForm(name = "  ")))
    }

    @Test
    fun nameOnlyIsAValidStub() {
        val recipe = valid(RecipeForm(name = "  Tacos "))
        assertEquals("Tacos", recipe.name)
        assertEquals(emptyList<RecipeIngredient>(), recipe.ingredients)
        assertEquals(emptyList<String>(), recipe.directions)
        assertNull(recipe.servings)
    }

    @Test
    fun wholeNumberFields() {
        val recipe = valid(RecipeForm(name = "Pizza", prepMinutes = "45", cookMinutes = " 15 ", servings = "6", calories = "287"))
        assertEquals(45, recipe.prepMinutes)
        assertEquals(15, recipe.cookMinutes)
        assertEquals(6, recipe.servings)
        assertEquals(287, recipe.calories)

        assertEquals(
            mapOf(
                RecipeField.PrepMinutes to FieldError.NOT_A_WHOLE_NUMBER,
                RecipeField.CookMinutes to FieldError.NOT_A_WHOLE_NUMBER,
                RecipeField.Servings to FieldError.OUT_OF_RANGE,
                RecipeField.Calories to FieldError.OUT_OF_RANGE,
            ),
            errors(RecipeForm(name = "Pizza", prepMinutes = "1.5", cookMinutes = "ten", servings = "0", calories = "1000000")),
        )
    }

    @Test
    fun zeroMinutesIsAllowed() {
        assertEquals(0, valid(RecipeForm(name = "Salad", cookMinutes = "0")).cookMinutes)
    }

    @Test
    fun ingredientRowsParseFriendlyAmounts() {
        val form = RecipeForm(
            name = "Pizza",
            ingredients = listOf(
                IngredientRowForm(quantity = "1/2", unitId = "tsp", name = " Salt "),
                IngredientRowForm(quantity = "1 ½", unitId = "cup", name = "Spinach", prep = " fresh, chopped "),
                IngredientRowForm(quantity = "", unitId = null, name = "Pepper", prep = "to taste"),
            ),
        )
        val rows = valid(form).ingredients
        assertEquals(listOf("Salt", "Spinach", "Pepper"), rows.map { it.ingredient.name })
        assertEquals(listOf(0.5, 1.5, null), rows.map { it.quantity })
        assertEquals(listOf(unit("tsp"), unit("cup"), null), rows.map { it.unit })
        assertEquals(listOf(null, "fresh, chopped", "to taste"), rows.map { it.prep })
    }

    @Test
    fun blankIngredientRowsAndStepsAreDropped() {
        val recipe = valid(
            RecipeForm(
                name = "Pizza",
                ingredients = listOf(IngredientRowForm(), IngredientRowForm(name = "Salt"), IngredientRowForm(quantity = " ")),
                directions = listOf(DirectionForm(text = " "), DirectionForm(text = " Bake. ")),
            ),
        )
        assertEquals(listOf("Salt"), recipe.ingredients.map { it.ingredient.name })
        assertEquals(listOf("Bake."), recipe.directions)
    }

    @Test
    fun badRowsAreReportedByRow() {
        val noName = IngredientRowForm(quantity = "2", unitId = "cup")
        val badAmount = IngredientRowForm(quantity = "1-2", name = "Eggs")
        val zero = IngredientRowForm(quantity = "0", name = "Salt")
        assertEquals(
            mapOf(
                RecipeField.IngredientName(noName.key) to FieldError.REQUIRED,
                RecipeField.IngredientQuantity(badAmount.key) to FieldError.NOT_AN_AMOUNT,
                RecipeField.IngredientQuantity(zero.key) to FieldError.NOT_AN_AMOUNT,
            ),
            errors(RecipeForm(name = "Pizza", ingredients = listOf(noName, badAmount, zero))),
        )
    }

    @Test
    fun unknownUnitIsDropped() {
        val recipe = valid(RecipeForm(name = "Pizza", ingredients = listOf(IngredientRowForm(quantity = "1", unitId = "smidgen", name = "Salt"))))
        assertNull(recipe.ingredients.single().unit)
    }

    @Test
    fun tagsSplitOnCommasWithoutDuplicates() {
        assertEquals(listOf("pizza", "Cheese"), valid(RecipeForm(name = "P", tags = " pizza, Cheese,,cheese , ")).tags)
    }

    @Test
    fun otherFieldsAreKept() {
        val recipe = valid(
            RecipeForm(
                id = "r1", name = "P", categoryId = "main", notes = "Family favourite",
                sourceUrl = "  ", isFavorite = true, createdAt = 42L,
            ),
        )
        assertEquals("r1", recipe.id)
        assertEquals("main", recipe.categoryId)
        assertEquals("Family favourite", recipe.notes)
        assertNull(recipe.sourceUrl)
        assertTrue(recipe.isFavorite)
        assertEquals(42L, recipe.createdAt)
    }

    @Test
    fun recipeRoundTripsThroughTheForm() {
        val recipe = Recipe(
            id = "pizza", name = "Spinach Feta Pizza", categoryId = "main", prepMinutes = 45, cookMinutes = 15,
            servings = 6, calories = 287, directions = listOf("Make dough.", "Bake."), notes = "Yum",
            sourceUrl = "https://example.com/p", isFavorite = true, tags = listOf("pizza", "cheese"),
            ingredients = listOf(
                RecipeIngredient("i1", Ingredient("g", "Salt", "salt"), 0.5, unit("tsp")),
                RecipeIngredient("i2", Ingredient("g2", "Garlic", "garlic"), 1.5, unit("clove"), "minced"),
                RecipeIngredient("i3", Ingredient("g3", "Pepper", "pepper"), null, null, "to taste"),
            ),
            createdAt = 7L,
        )
        val form = recipe.toForm()
        assertEquals(listOf("1/2", "1 1/2", ""), form.ingredients.map { it.quantity })
        assertEquals("45", form.prepMinutes)
        assertEquals("pizza, cheese", form.tags)

        val back = valid(form)
        assertEquals(recipe.name, back.name)
        assertEquals(recipe.directions, back.directions)
        assertEquals(recipe.tags, back.tags)
        assertEquals(recipe.ingredients.map { it.quantity }, back.ingredients.map { it.quantity })
        assertEquals(recipe.ingredients.map { it.unit }, back.ingredients.map { it.unit })
        assertEquals(recipe.ingredients.map { it.prep }, back.ingredients.map { it.prep })
        assertEquals(recipe.createdAt, back.createdAt)
        assertEquals(recipe.sourceUrl, back.sourceUrl)
    }

    @Test
    fun emptyRecipeFormStillOffersABlankRowAndStep() {
        val form = Recipe(id = "t", name = "Tacos").toForm()
        assertEquals(1, form.ingredients.size)
        assertEquals(1, form.directions.size)
    }

    @Test
    fun copyIsANewUnsavedRecipe() {
        val recipe = Recipe(id = "pizza", name = "Pizza", isFavorite = true, createdAt = 7L, directions = listOf("Bake."))
        val copy = recipe.toCopyForm("Pizza (copy)")
        assertEquals("", copy.id)
        assertEquals("Pizza (copy)", copy.name)
        assertEquals(0L, copy.createdAt)
        assertEquals(listOf("Bake."), copy.directions.map { it.text })
    }

    @Test
    fun editingHelpersKeepRowsStable() {
        val a = IngredientRowForm(name = "a")
        val b = IngredientRowForm(name = "b")
        val c = IngredientRowForm(name = "c")
        val form = RecipeForm(ingredients = listOf(a, b, c))
        assertEquals(listOf("b", "a", "c"), form.moveIngredient(b.key, -1).ingredients.map { it.name })
        assertEquals(listOf("a", "b", "c"), form.moveIngredient(a.key, -1).ingredients.map { it.name })
        assertEquals(listOf("a", "c", "b"), form.moveIngredient(b.key, 1).ingredients.map { it.name })
        assertEquals(listOf("a", "c"), form.removeIngredient(b.key).ingredients.map { it.name })
        assertEquals(1, RecipeForm(ingredients = listOf(a)).removeIngredient(a.key).ingredients.size) // keeps one row
        assertEquals("B!", form.updateIngredient(b.key) { it.copy(name = "B!") }.ingredients[1].name)
        assertEquals(4, form.addIngredient().ingredients.size)

        val s1 = DirectionForm(text = "1")
        val s2 = DirectionForm(text = "2")
        val steps = RecipeForm(directions = listOf(s1, s2))
        assertEquals(listOf("2", "1"), steps.moveDirection(s2.key, -1).directions.map { it.text })
        assertEquals(listOf("2"), steps.removeDirection(s1.key).directions.map { it.text })
        assertEquals("x", steps.updateDirection(s1.key, "x").directions[0].text)
        assertEquals(3, steps.addDirection().directions.size)
    }
}
