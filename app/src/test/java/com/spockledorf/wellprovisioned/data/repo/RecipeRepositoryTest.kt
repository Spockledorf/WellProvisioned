package com.spockledorf.wellprovisioned.data.repo

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.spockledorf.wellprovisioned.data.db.entity.CategoryEntity
import com.spockledorf.wellprovisioned.domain.SeedUnits.unit
import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.Ingredient
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.RecipeIngredient
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecipeRepositoryTest : RepositoryTest() {

    private val repo by lazy { RoomRecipeRepository(db, clock) }
    private val planRepo by lazy { RoomMealPlanRepository(db, clock) }

    private fun row(name: String, quantity: Double?, unit: UnitDef?, prep: String? = null) =
        RecipeIngredient(id = "", ingredient = Ingredient(id = "", name = name, normalizedName = ""), quantity = quantity, unit = unit, prep = prep)

    private val pizza = Recipe(
        id = "pizza",
        name = "Spinach Feta Pizza",
        servings = 6,
        directions = listOf("Make dough.", "  ", "Bake."),
        tags = listOf("pizza", "Cheese", "cheese"),
        ingredients = listOf(
            row("Salt", 0.5, unit("tsp")),
            row("Garlic", 1.0, unit("clove"), prep = "minced"),
            row("Spinach", 2.0, unit("cup"), prep = "fresh, chopped"),
        ),
    )

    @Test
    fun saveAndLoadARecipe() = runTest {
        assertEquals(Result.success("pizza"), repo.saveRecipe(pizza))
        val loaded = repo.getRecipe("pizza")!!
        assertEquals("Spinach Feta Pizza", loaded.name)
        assertEquals(listOf("Make dough.", "Bake."), loaded.directions)
        assertEquals(listOf("Cheese", "pizza"), loaded.tags)
        assertEquals(listOf("Salt", "Garlic", "Spinach"), loaded.ingredients.map { it.ingredient.name })
        assertEquals(listOf("tsp", "clove", "cup"), loaded.ingredients.map { it.unit?.id })
        assertEquals("minced", loaded.ingredients[1].prep)
        assertTrue(loaded.isComplete)
        assertEquals(1_000L, loaded.createdAt)
    }

    @Test
    fun stubRecipeIsIncomplete() = runTest {
        repo.saveRecipe(Recipe(id = "tacos", name = "Tacos"))
        assertFalse(repo.getRecipe("tacos")!!.isComplete)
    }

    @Test
    fun blankNameFailsAndSavesNothing() = runTest {
        assertTrue(repo.saveRecipe(pizza.copy(name = "  ")).isFailure)
        assertNull(repo.getRecipe("pizza"))
    }

    @Test
    fun blankIdGetsANewId() = runTest {
        val id = repo.saveRecipe(pizza.copy(id = "")).getOrThrow()
        assertTrue(id.isNotBlank())
        assertEquals("Spinach Feta Pizza", repo.getRecipe(id)!!.name)
    }

    @Test
    fun resaveReplacesRowsAndKeepsCreatedAt() = runTest {
        repo.saveRecipe(pizza)
        now = 2_000L
        repo.saveRecipe(pizza.copy(ingredients = listOf(row("Feta cheese", 0.25, unit("cup"))), tags = listOf("feta")))
        val loaded = repo.getRecipe("pizza")!!
        assertEquals(listOf("Feta cheese"), loaded.ingredients.map { it.ingredient.name })
        assertEquals(listOf("feta"), loaded.tags)
        assertEquals(1_000L, loaded.createdAt)
        assertEquals(2_000L, loaded.updatedAt)
    }

    @Test
    fun ingredientsShareTheCatalogByNormalizedName() = runTest {
        repo.saveRecipe(Recipe(id = "a", name = "A", ingredients = listOf(row("Eggs", 2.0, null))))
        repo.saveRecipe(Recipe(id = "b", name = "B", ingredients = listOf(row("egg", 1.0, unit("large")))))
        val a = repo.getRecipe("a")!!.ingredients.single().ingredient
        val b = repo.getRecipe("b")!!.ingredients.single().ingredient
        assertEquals(a.id, b.id)
        assertEquals("egg", a.normalizedName)
        assertEquals("Eggs", b.name) // the first wording is the catalog name
    }

    @Test
    fun unknownUnitOrCategoryIsDroppedNotACrash() = runTest {
        val bogus = UnitDef("smidgen", "smidgen", "smidgens", "smidgen", Dimension.COUNT)
        repo.saveRecipe(pizza.copy(categoryId = "nope", ingredients = listOf(row("Salt", 1.0, bogus))))
        val loaded = repo.getRecipe("pizza")!!
        assertNull(loaded.categoryId)
        assertNull(loaded.ingredients.single().unit)
        assertEquals(1.0, loaded.ingredients.single().quantity!!, 0.0)
    }

    @Test
    fun knownCategoryIsKept() = runTest {
        db.referenceDataDao().insertCategories(listOf(CategoryEntity("main", "Main course", 1, true)))
        repo.saveRecipe(pizza.copy(categoryId = "main"))
        assertEquals("main", repo.getRecipe("pizza")!!.categoryId)
    }

    @Test
    fun summariesAreSortedAndUpdate() = runTest {
        repo.observeRecipeSummaries().test {
            assertEquals(emptyList<String>(), awaitItem().map { it.name })
            repo.saveRecipe(pizza)
            assertEquals(listOf("Spinach Feta Pizza"), awaitItem().map { it.name })
            repo.saveRecipe(Recipe(id = "pancakes", name = "easy Pancakes"))
            val names = awaitItem().map { it.name }
            assertEquals(listOf("easy Pancakes", "Spinach Feta Pizza"), names)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun deleteTurnsPlanEntriesIntoNotes() = runTest {
        repo.saveRecipe(pizza)
        val date = LocalDate.of(2026, 12, 14)
        planRepo.setEntry(MealPlanEntry(date = date, slot = MealSlot.DINNER, type = MealEntryType.RECIPE, recipeId = "pizza")).getOrThrow()
        val deleted = repo.deleteRecipe("pizza")!!
        assertEquals("Spinach Feta Pizza", deleted.recipe.name)
        assertEquals(1, deleted.planEntries.size)
        val entry = planRepo.entries(date, date).single()
        assertEquals(MealEntryType.NOTE, entry.type)
        assertEquals("Spinach Feta Pizza", entry.text)
        assertNull(entry.recipeId)
        assertNull(repo.getRecipe("pizza"))
        assertNull(repo.deleteRecipe("pizza"))
    }

    @Test
    fun undoDeleteRestoresTheRecipeAndItsPlanEntries() = runTest {
        repo.saveRecipe(pizza)
        val monday = LocalDate.of(2026, 12, 14)
        val tuesday = monday.plusDays(1)
        planRepo.setEntry(MealPlanEntry(date = monday, slot = MealSlot.DINNER, type = MealEntryType.RECIPE, recipeId = "pizza", servingsOverride = 3)).getOrThrow()
        planRepo.setEntry(MealPlanEntry(date = tuesday, slot = MealSlot.DINNER, type = MealEntryType.RECIPE, recipeId = "pizza")).getOrThrow()
        val deleted = repo.deleteRecipe("pizza")!!
        // Meanwhile the user plans something else on Tuesday; undo must not overwrite it.
        planRepo.setEntry(MealPlanEntry(date = tuesday, slot = MealSlot.DINNER, type = MealEntryType.EAT_OUT)).getOrThrow()

        assertTrue(repo.restoreRecipe(deleted).isSuccess)
        val restored = repo.getRecipe("pizza")!!
        assertEquals(3, restored.ingredients.size)
        assertEquals(listOf("Cheese", "pizza"), restored.tags)
        val week = planRepo.entries(monday, tuesday)
        assertEquals(listOf(MealEntryType.RECIPE, MealEntryType.EAT_OUT), week.map { it.type })
        assertEquals("pizza", week[0].recipeId)
        assertEquals(3, week[0].servingsOverride)
    }

    @Test
    fun favoriteToggle() = runTest {
        repo.saveRecipe(pizza)
        now = 5_000L
        repo.setFavorite("pizza", true)
        assertTrue(repo.getRecipe("pizza")!!.isFavorite)
        repo.setFavorite("pizza", false)
        assertFalse(repo.getRecipe("pizza")!!.isFavorite)
    }

    @Test
    fun shoppingRecipesMapToTheEngineShape() = runTest {
        repo.saveRecipe(pizza)
        val shopping = repo.shoppingRecipes(listOf("pizza", "missing"))
        assertEquals(setOf("pizza"), shopping.keys)
        val recipe = shopping.getValue("pizza")
        assertEquals(6, recipe.servings)
        assertEquals(listOf("salt", "garlic", "spinach"), recipe.ingredients.map { it.ingredientKey })
        assertEquals(0.5, recipe.ingredients.first().quantity!!, 0.0)
    }
}
