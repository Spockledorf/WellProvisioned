package com.spockledorf.wellprovisioned.domain.shopping

import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingFixtures.aggregator
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingFixtures.dinner
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingFixtures.formatted
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingFixtures.ingredient
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingFixtures.need
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The 20 worked examples in docs/SHOPPING_LIST_SPEC.md section 5, numbered as in the table. */
class ShoppingListSpecExamplesTest {

    private fun single(vararg needs: IngredientNeed): AggregatedItem =
        aggregator().aggregate(needs.toList()).single()

    private fun assertLines(expected: List<String>, vararg needs: IngredientNeed) =
        assertEquals(expected, single(*needs).formatted())

    @Test
    fun example01_saltHalfTeaspoonFromTwoRecipes() {
        val item = single(
            need("Salt", 0.5, "tsp", recipeId = "pizza"),
            need("Salt", 0.5, "tsp", recipeId = "pancakes"),
        )
        assertEquals(listOf("1 tsp"), item.formatted())
        assertEquals(setOf("pizza", "pancakes"), item.sourceRecipeIds)
    }

    @Test
    fun example02_eggOneLargeTwice() =
        assertLines(listOf("2 large"), need("Egg", 1.0, "large"), need("Egg", 1.0, "large"))

    @Test
    fun example03_garlicCloves() =
        assertLines(listOf("3 cloves"), need("Garlic", 1.0, "clove"), need("Garlic", 2.0, "clove"))

    @Test
    fun example04_bakingPowderThreeTeaspoonsIsOneTablespoon() =
        assertLines(
            listOf("1 tbsp"),
            need("Baking powder", 2.0, "tsp"),
            need("Baking powder", 1.0, "tsp"),
        )

    @Test
    fun example05_oilTwoTablespoonsPlusQuarterCup() =
        assertLines(listOf("3/8 cup"), need("Oil", 2.0, "tbsp"), need("Oil", 0.25, "cup"))

    @Test
    fun example06_saltThreeAmounts() =
        assertLines(
            listOf("2 tsp"),
            need("Salt", 0.5, "tsp"),
            need("Salt", 0.5, "tsp"),
            need("Salt", 1.0, "tsp"),
        )

    @Test
    fun example07_flourStaysInCups() =
        assertLines(listOf("4 cups"), *Array(4) { need("Flour", 1.0, "cup") })

    @Test
    fun example08_milkVolumeAndWeightNeverCombine() =
        assertLines(listOf("1 cup", "8 oz"), need("Milk", 1.0, "cup"), need("Milk", 8.0, "oz"))

    @Test
    fun example09_redOnionSizesStaySeparate() =
        assertLines(
            listOf("2 small", "1 large"),
            need("Red onion", 1.0, "small"),
            need("Red onion", 1.0, "small"),
            need("Red onion", 1.0, "large"),
        )

    @Test
    fun example10_butterSixteenOuncesIsOnePound() =
        assertLines(listOf("1 lb"), need("Butter", 8.0, "oz"), need("Butter", 8.0, "oz"))

    @Test
    fun example11_spinachScaledByOneAndAHalf() {
        val pizza = ShoppingRecipe(
            id = "pizza",
            servings = 6,
            ingredients = listOf(ingredient("Spinach", 2.0, "cup")),
        )
        val needs = PlanNeeds.needsFor(listOf(dinner(0, recipeId = "pizza", servings = 9)), mapOf("pizza" to pizza))
        assertEquals(listOf("3 cups"), aggregator().aggregate(needs).single().formatted())
    }

    @Test
    fun example12_fetaScaledToThreeEighthsCup() {
        val pizza = ShoppingRecipe(
            id = "pizza",
            servings = 6,
            ingredients = listOf(ingredient("Feta cheese", 0.25, "cup")),
        )
        val needs = PlanNeeds.needsFor(listOf(dinner(0, recipeId = "pizza", servings = 9)), mapOf("pizza" to pizza))
        assertEquals(0.375, needs.single().quantity!!, 1e-9)
        assertEquals(listOf("3/8 cup"), aggregator().aggregate(needs).single().formatted())
    }

    @Test
    fun example13_cinnamonToTastePlusAnAmount() {
        val item = single(
            need("Cinnamon", null, "tsp", recipeId = "a"),
            need("Cinnamon", 0.5, "tsp", recipeId = "b"),
        )
        assertEquals(listOf("1/2 tsp"), item.formatted())
        assertTrue(item.hasUnspecifiedAmount)
        assertEquals(setOf("a", "b"), item.sourceRecipeIds)
    }

    @Test
    fun example14_cinnamonToTasteOnlyShowsTheName() {
        val item = single(need("Cinnamon", null, null))
        assertEquals("Cinnamon", item.displayName)
        assertTrue(item.lines.isEmpty())
        assertTrue(item.hasUnspecifiedAmount)
    }

    @Test
    fun example15_waterIsExcluded() {
        val result = aggregator().aggregate(listOf(need("Water", 0.75, "cup", exclude = true)))
        assertTrue(result.isEmpty())
    }

    @Test
    fun example16_tacosOnTwoDaysCountTwice() {
        val tacos = ShoppingRecipe(
            id = "tacos",
            servings = 4,
            ingredients = listOf(
                ingredient("Ground beef", 1.0, "lb"),
                ingredient("Taco shells", 12.0, null),
            ),
        )
        val plan = listOf(dinner(2, recipeId = "tacos"), dinner(5, recipeId = "tacos"))
        val items = aggregator().aggregate(PlanNeeds.needsFor(plan, mapOf("tacos" to tacos)))
            .associate { it.displayName to it.formatted() }
        assertEquals(mapOf("Ground beef" to listOf("2 lb"), "Taco shells" to listOf("24")), items)
    }

    @Test
    fun example17_eatOutNoteAndLeftoversContributeNothing() {
        val tacos = ShoppingRecipe("tacos", 4, listOf(ingredient("Ground beef", 1.0, "lb")))
        val plan = listOf(
            dinner(0, MealEntryType.EAT_OUT, recipeId = "tacos"),
            dinner(1, MealEntryType.NOTE, recipeId = "tacos"),
            dinner(2, MealEntryType.LEFTOVERS, recipeId = "tacos"),
        )
        assertTrue(PlanNeeds.needsFor(plan, mapOf("tacos" to tacos)).isEmpty())
    }

    @Test
    fun example18_metricOnlyFlourInGrams() =
        assertLines(listOf("750 g"), need("Flour", 250.0, "g"), need("Flour", 500.0, "g"))

    @Test
    fun example19_metricOnlyMilkBecomesLiters() =
        assertLines(listOf("1.2 l"), need("Milk", 600.0, "ml"), need("Milk", 600.0, "ml"))

    @Test
    fun example20_sevenTablespoonsFallsBackFromCups() {
        val item = single(need("Oil", 4.0, "tbsp"), need("Oil", 3.0, "tbsp"))
        assertEquals(listOf("7 tbsp"), item.formatted())
        assertFalse(item.hasUnspecifiedAmount)
    }
}
