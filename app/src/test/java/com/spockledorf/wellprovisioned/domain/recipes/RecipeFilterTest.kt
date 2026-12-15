package com.spockledorf.wellprovisioned.domain.recipes

import com.spockledorf.wellprovisioned.domain.model.RecipeSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeFilterTest {

    private fun summary(
        name: String,
        category: String? = null,
        tags: List<String> = emptyList(),
        favorite: Boolean = false,
    ) = RecipeSummary(name.lowercase(), name, category, favorite, isComplete = true, tags = tags)

    private val recipes = listOf(
        summary("Spinach Feta Pizza", "main", listOf("pizza", "Cheese"), favorite = true),
        summary("Easy Pancakes", "breakfast", listOf("quick")),
        summary("Grilled Chicken Parmesan", "main", listOf("chicken", "cheese")),
        summary("Tacos"),
    )

    private fun names(filter: RecipeFilter) = recipes.filterBy(filter).map { it.name }

    @Test
    fun noFilterKeepsEverythingInOrder() {
        assertEquals(recipes.map { it.name }, names(RecipeFilter()))
        assertFalse(RecipeFilter().isActive)
    }

    @Test
    fun queryMatchesEveryWordIgnoringCaseAndOrder() {
        assertEquals(listOf("Spinach Feta Pizza"), names(RecipeFilter(query = "pizza FETA")))
        assertEquals(listOf("Grilled Chicken Parmesan"), names(RecipeFilter(query = " parm  chick ")))
        assertEquals(emptyList<String>(), names(RecipeFilter(query = "pizza chicken")))
        assertTrue(RecipeFilter(query = "x").isActive)
        assertFalse(RecipeFilter(query = "   ").isActive)
    }

    @Test
    fun queryAlsoMatchesTags() {
        assertEquals(listOf("Easy Pancakes"), names(RecipeFilter(query = "quick")))
    }

    @Test
    fun categoryFilter() {
        assertEquals(listOf("Spinach Feta Pizza", "Grilled Chicken Parmesan"), names(RecipeFilter(categoryId = "main")))
    }

    @Test
    fun tagsMustAllMatchIgnoringCase() {
        assertEquals(
            listOf("Spinach Feta Pizza", "Grilled Chicken Parmesan"),
            names(RecipeFilter(tags = setOf("CHEESE"))),
        )
        assertEquals(listOf("Grilled Chicken Parmesan"), names(RecipeFilter(tags = setOf("cheese", "chicken"))))
    }

    @Test
    fun favoritesOnly() {
        assertEquals(listOf("Spinach Feta Pizza"), names(RecipeFilter(favoritesOnly = true)))
    }

    @Test
    fun filtersCombine() {
        assertEquals(
            listOf("Grilled Chicken Parmesan"),
            names(RecipeFilter(query = "grilled", categoryId = "main", tags = setOf("cheese"))),
        )
    }

    @Test
    fun allTagsAreDistinctIgnoringCaseAndSorted() {
        assertEquals(listOf("Cheese", "chicken", "pizza", "quick"), recipes.allTags())
    }
}
