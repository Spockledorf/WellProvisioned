package com.spockledorf.wellprovisioned.domain.importer

import com.spockledorf.wellprovisioned.domain.SeedUnits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecipeTextParserTest {

    private val parser = RecipeTextParser(SeedUnits.catalog)

    @Test
    fun sectionsBecomeIngredientsAndSteps() {
        val form = parser.parse(
            """
            Banana Bread
            Serves 8

            Ingredients:
            3 ripe bananas, mashed
            1/3 cup melted butter
            1 tsp baking soda
            1 1/2 cups flour

            Directions
            1. Preheat the oven to 350°F.
            2) Mix the butter into the bananas.
            Step 3: Stir in the flour and bake 1 hour.

            Notes
            Freezes well.
            """.trimIndent(),
        )
        assertEquals("Banana Bread", form.name)
        assertEquals("8", form.servings)
        assertEquals(listOf("bananas", "melted butter", "baking soda", "flour").size, form.ingredients.size)
        assertEquals("ripe bananas", form.ingredients[0].name)
        assertEquals("mashed", form.ingredients[0].prep)
        assertEquals("cup", form.ingredients[1].unitId)
        assertEquals(
            listOf("Preheat the oven to 350°F.", "Mix the butter into the bananas.", "Stir in the flour and bake 1 hour."),
            form.directions.map { it.text },
        )
        assertEquals("Freezes well.", form.notes)
    }

    @Test
    fun otherHeadingsAndYieldWork() {
        val form = parser.parse("Tea\nYield: 4 servings\nINGREDIENTS\n4 cups water\nMethod:\nBoil the water.")
        assertEquals("Tea", form.name)
        assertEquals("4", form.servings)
        assertEquals("water", form.ingredients.single().name)
        assertEquals("Boil the water.", form.directions.single().text)
    }

    @Test
    fun withoutHeadingsAmountsAreIngredientsAndTheRestAreSteps() {
        val form = parser.parse("Quick Salad\n2 cups lettuce\n1 tomato, sliced\nToss everything with dressing.")
        assertEquals("Quick Salad", form.name)
        assertEquals(listOf("lettuce", "tomato"), form.ingredients.map { it.name })
        assertEquals(listOf("Toss everything with dressing."), form.directions.map { it.text })
    }

    @Test
    fun aSharedLinkInTheTextIsTheSource() {
        val form = parser.parse("Look at this! https://example.com/recipes/stew\nStew\nIngredients\n1 lb beef\nSteps\nSimmer.")
        assertEquals("https://example.com/recipes/stew", form.sourceUrl)
        assertEquals("Stew", form.name)
    }

    @Test
    fun blankTextGivesAnEmptyDraft() {
        val form = parser.parse("   \n  ")
        assertEquals("", form.name)
        assertNull(form.ingredients.firstOrNull { !it.isBlank })
    }
}
