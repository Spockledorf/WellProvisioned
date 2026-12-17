package com.spockledorf.wellprovisioned.domain.shopping

import com.spockledorf.wellprovisioned.domain.plan.DateRange
import com.spockledorf.wellprovisioned.domain.platform.plusDays
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingFixtures.MONDAY
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingFixtures.dinner
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingFixtures.ingredient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlanNeedsTest {

    private val pancakes = ShoppingRecipe(
        id = "pancakes",
        servings = 4,
        ingredients = listOf(
            ingredient("Flour", 1.0, "cup"),
            ingredient("Cinnamon", null, null),
            ingredient("Water", 0.75, "cup", exclude = true),
        ),
    )
    private val recipes = mapOf("pancakes" to pancakes)

    @Test
    fun noOverrideMeansFactorOne() {
        val needs = PlanNeeds.needsFor(listOf(dinner(0, recipeId = "pancakes")), recipes)
        assertEquals(1.0, needs.first { it.ingredientKey == "flour" }.quantity!!, 1e-9)
    }

    @Test
    fun overrideScalesAndNullQuantitiesStayNull() {
        val needs = PlanNeeds.needsFor(listOf(dinner(0, recipeId = "pancakes", servings = 2)), recipes)
        assertEquals(0.5, needs.first { it.ingredientKey == "flour" }.quantity!!, 1e-9)
        assertEquals(null, needs.first { it.ingredientKey == "cinnamon" }.quantity)
    }

    @Test
    fun recipeWithoutServingsIsNotScaled() {
        val noServings = pancakes.copy(servings = null)
        val needs = PlanNeeds.needsFor(listOf(dinner(0, recipeId = "pancakes", servings = 8)), mapOf("pancakes" to noServings))
        assertEquals(1.0, needs.first { it.ingredientKey == "flour" }.quantity!!, 1e-9)
    }

    @Test
    fun needsCarryTheSourceRecipeAndExcludeFlag() {
        val needs = PlanNeeds.needsFor(listOf(dinner(0, recipeId = "pancakes")), recipes)
        assertEquals(3, needs.size)
        assertTrue(needs.all { it.sourceRecipeId == "pancakes" })
        assertTrue(needs.single { it.ingredientKey == "water" }.excludeFromShopping)
    }

    @Test
    fun missingRecipeOrRecipeIdIsSkipped() {
        val plan = listOf(dinner(0, recipeId = "deleted"), dinner(1, recipeId = null))
        assertTrue(PlanNeeds.needsFor(plan, recipes).isEmpty())
    }

    @Test
    fun onlyEntriesInsideTheDateRangeCount() {
        val plan = (0..6).map { dinner(it, recipeId = "pancakes") }
        val range = DateRange(MONDAY.plusDays(2), MONDAY.plusDays(4))
        val needs = PlanNeeds.needsFor(plan, recipes, range)
        assertEquals(3, needs.count { it.ingredientKey == "flour" })
    }
}
