package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupCategory
import com.spockledorf.wellprovisioned.domain.backup.BackupCodec
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupIngredient
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipe
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeIngredient
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeTag
import com.spockledorf.wellprovisioned.domain.backup.BackupSettings
import com.spockledorf.wellprovisioned.domain.backup.BackupTag
import com.spockledorf.wellprovisioned.domain.backup.BackupUnit
import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.UnitSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The Recipes tab and a recipe page, from synced data, as Android shows them. */
class RecipeViewsTest {

    private val data = BackupFile(
        BackupCodec.FORMAT, BackupCodec.SCHEMA_VERSION, 0,
        BackupSettings("MONDAY", listOf(MealSlot.DINNER), "US", "SYSTEM", 6.0),
        categories = listOf(BackupCategory("dinner", "Dinner", 1)),
        units = listOf(
            BackupUnit("cup", "cup", "cups", "cup", Dimension.VOLUME, 236.588, "ml", UnitSystem.US, true),
            BackupUnit("ml", "milliliter", "milliliters", "ml", Dimension.VOLUME, 1.0, "ml", UnitSystem.METRIC, true),
            BackupUnit("tsp", "teaspoon", "teaspoons", "tsp", Dimension.VOLUME, 4.929, "ml", UnitSystem.US, true),
        ),
        tags = listOf(BackupTag("t1", "Weeknight"), BackupTag("t2", "Batch")),
        ingredients = listOf(BackupIngredient("beans", "Black beans", "black bean"), BackupIngredient("salt", "Salt", "salt"), BackupIngredient("broth", "Broth", "broth")),
        recipes = listOf(
            BackupRecipe(
                id = "chili", name = "Chili", categoryId = "dinner", prepMinutes = 15, cookMinutes = 60, servings = 6,
                directionsJson = """["Brown the onions.","  ","Simmer an hour."]""", notes = "Better the next day.",
                sourceUrl = "https://example.com/chili", isFavorite = true, isComplete = true, createdAt = 1, updatedAt = 1,
            ),
            BackupRecipe(id = "apple", name = "apple crumble", createdAt = 1, updatedAt = 1),
            BackupRecipe(id = "soup", name = "Soup", isComplete = true, createdAt = 1, updatedAt = 1),
        ),
        recipeTags = listOf(BackupRecipeTag("chili", "t1"), BackupRecipeTag("chili", "t2")),
        recipeIngredients = listOf(
            BackupRecipeIngredient("r2", "chili", 2, 0.5, "tsp", "salt"),
            BackupRecipeIngredient("r1", "chili", 1, 2.0, "cup", "beans", "rinsed"),
            BackupRecipeIngredient("r3", "chili", 3, null, null, "broth", " "),
        ),
    )

    @Test
    fun the_list_is_by_name_and_searches_names_and_tags() {
        assertEquals(listOf("apple crumble", "Chili", "Soup"), Views.recipeList(data, "", favoritesOnly = false).map { it.name })
        assertEquals(listOf("Chili"), Views.recipeList(data, "batch", favoritesOnly = false).map { it.name })
        assertEquals(listOf("Chili"), Views.recipeList(data, "", favoritesOnly = true).map { it.name })
        val chili = Views.recipeList(data, "chili", favoritesOnly = false).single()
        assertEquals(Views.RecipeRow("chili", "Chili", "Dinner", listOf("Batch", "Weeknight"), isFavorite = true, isComplete = true), chili)
        assertFalse(Views.recipeList(data, "apple", false).single().isComplete)
    }

    @Test
    fun a_recipe_page_shows_what_android_shows() {
        val page = Views.recipePage(data, "chili")!!
        assertEquals("Dinner", page.categoryName)
        assertEquals(listOf(15, 60, 6), listOf(page.prepMinutes, page.cookMinutes, page.servings))
        assertEquals(listOf("Batch", "Weeknight"), page.tags)
        assertEquals(
            listOf(
                Views.IngredientLine("2 cups", "Black beans", "rinsed"),
                Views.IngredientLine("1/2 tsp", "Salt", null),
                Views.IngredientLine(null, "Broth", null),
            ),
            page.ingredients,
        )
        assertEquals(listOf("Brown the onions.", "Simmer an hour."), page.directions, "blank steps are left out")
        assertEquals("https://example.com/chili", page.sourceUrl)
        assertNull(Views.recipePage(data, "gone"))
    }

    @Test
    fun amounts_follow_the_metric_setting() {
        val metric = data.copy(settings = data.settings.copy(unitPreference = "METRIC"))
        assertEquals("475 ml", Views.recipePage(metric, "chili")!!.ingredients.first().amount)
    }

    @Test
    fun the_heart_adds_and_removes_a_favorite() {
        val off = Edits.setFavorite(data, "chili", favorite = false, now = 50)
        val chili = off.recipes.single { it.id == "chili" }
        assertFalse(chili.isFavorite)
        assertEquals(50, chili.updatedAt)
        assertTrue(Edits.setFavorite(off, "chili", true, 60).recipes.single { it.id == "chili" }.isFavorite)
        assertSame(data, Edits.setFavorite(data, "chili", true, 60))
        assertSame(data, Edits.setFavorite(data, "gone", true, 60))
    }
}
