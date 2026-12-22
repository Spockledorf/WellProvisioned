package com.spockledorf.wellprovisioned.data.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.spockledorf.wellprovisioned.data.db.entity.MealPlanEntryEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeIngredientEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeTagCrossRef
import com.spockledorf.wellprovisioned.data.db.entity.ShoppingItemEntity
import com.spockledorf.wellprovisioned.data.db.entity.ShoppingListEntity
import com.spockledorf.wellprovisioned.data.db.entity.TagEntity
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DaoTest : DatabaseTest() {

    private val day = LocalDate.of(2026, 12, 14)

    private fun entry(id: String, date: LocalDate = day, slot: MealSlot = MealSlot.DINNER, recipeId: String? = null) =
        MealPlanEntryEntity(
            id = id, date = date, slot = slot,
            type = if (recipeId != null) MealEntryType.RECIPE else MealEntryType.NOTE,
            recipeId = recipeId, text = null, leftoversFromEntryId = null, servingsOverride = null,
            createdAt = 1L, updatedAt = 1L,
        )

    private suspend fun recipeWithOneIngredientAndTag() {
        db.ingredientDao().insert(ingredient("salt", "Salt"))
        db.recipeDao().upsert(recipe("pizza"))
        db.recipeDao().insertIngredients(
            listOf(RecipeIngredientEntity("ri1", "pizza", 0, 0.5, null, "salt", null)),
        )
        db.recipeDao().insertTag(TagEntity("t1", "cheese"))
        db.recipeDao().insertTagRefs(listOf(RecipeTagCrossRef("pizza", "t1")))
    }

    @Test
    fun recipeDetailsLoadIngredientsAndTags() = runTest {
        recipeWithOneIngredientAndTag()
        val details = db.recipeDao().details("pizza")!!
        assertEquals("Salt", details.ingredients.single().ingredient.name)
        assertEquals(listOf("cheese"), details.tags.map { it.name })
    }

    @Test
    fun deletingARecipeCascadesToItsIngredientsAndTags() = runTest {
        recipeWithOneIngredientAndTag()
        assertEquals(1, db.recipeDao().delete("pizza"))
        val remaining = db.query("SELECT COUNT(*) FROM recipe_ingredients", null).use { it.moveToFirst(); it.getInt(0) }
        val refs = db.query("SELECT COUNT(*) FROM recipe_tags", null).use { it.moveToFirst(); it.getInt(0) }
        assertEquals(0, remaining)
        assertEquals(0, refs)
        // The catalog ingredient and the tag themselves stay.
        assertEquals("Salt", db.ingredientDao().byId("salt")!!.name)
    }

    @Test
    fun deletingARecipeClearsPlanLinks() = runTest {
        db.recipeDao().upsert(recipe("tacos"))
        db.mealPlanDao().insert(entry("e1", recipeId = "tacos"))
        db.recipeDao().delete("tacos")
        assertNull(db.mealPlanDao().inMeal(day, MealSlot.DINNER).single().recipeId)
    }

    @Test
    fun convertRecipeEntriesToNotes() = runTest {
        db.recipeDao().upsert(recipe("tacos", "Tacos"))
        db.mealPlanDao().insert(entry("e1", recipeId = "tacos"))
        db.mealPlanDao().insert(entry("e2", date = day.plusDays(1), recipeId = "tacos"))
        assertEquals(2, db.mealPlanDao().convertRecipeEntriesToNotes("tacos", "Tacos", now = 5L))
        val entries = db.mealPlanDao().range(day, day.plusDays(1))
        assertTrue(entries.all { it.type == MealEntryType.NOTE && it.text == "Tacos" && it.recipeId == null })
    }

    @Test
    fun aMealHoldsSeveralEntriesInPositionOrder() = runTest {
        db.mealPlanDao().insert(entry("e1").copy(position = 1))
        db.mealPlanDao().insert(entry("e2").copy(position = 0))
        db.mealPlanDao().insert(entry("e3", slot = MealSlot.LUNCH))
        val entries = db.mealPlanDao().range(day, day)
        assertEquals(listOf("e3", "e2", "e1"), entries.map { it.id }) // lunch before dinner, then by position
        assertEquals(listOf("e2", "e1"), db.mealPlanDao().inMeal(day, MealSlot.DINNER).map { it.id })
    }

    @Test
    fun planRangeIsInclusive() = runTest {
        (0..9).forEach { db.mealPlanDao().insert(entry("e$it", date = day.plusDays(it.toLong()))) }
        assertEquals(7, db.mealPlanDao().range(day, day.plusDays(6)).size)
    }

    @Test
    fun observedPlanRangeEmitsChanges() = runTest {
        db.mealPlanDao().observeRange(day, day.plusDays(6)).test {
            assertEquals(0, awaitItem().size)
            db.mealPlanDao().insert(entry("e1"))
            assertEquals(1, awaitItem().size)
            db.mealPlanDao().deleteSlot(day, MealSlot.DINNER)
            assertEquals(0, awaitItem().size)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun ingredientNormalizedNameIsUnique() = runTest {
        assertTrue(db.ingredientDao().insert(ingredient("a", "Egg")) > 0)
        assertEquals(-1L, db.ingredientDao().insert(ingredient("b", "Egg")))
    }

    @Test
    fun ingredientSearchIsCaseInsensitive() = runTest {
        db.ingredientDao().insert(ingredient("a", "Red onion"))
        db.ingredientDao().insert(ingredient("b", "Garlic"))
        assertEquals(listOf("Red onion"), db.ingredientDao().search("%ONION%", 10).map { it.name })
    }

    @Test
    fun tagNamesAreUniqueIgnoringCase() = runTest {
        db.recipeDao().insertTag(TagEntity("t1", "Pizza"))
        assertEquals(-1L, db.recipeDao().insertTag(TagEntity("t2", "pizza")))
        assertEquals("t1", db.recipeDao().tagByName("PIZZA")!!.id)
    }

    @Test
    fun deletingAnAisleClearsIngredientAisles() = runTest {
        db.referenceDataDao().insertAisles(listOf(aisle("produce")))
        db.ingredientDao().insert(ingredient("g", "Garlic", aisleId = "produce"))
        db.openHelper.writableDatabase.execSQL("DELETE FROM aisles")
        assertNull(db.ingredientDao().byId("g")!!.defaultAisleId)
    }

    @Test
    fun shoppingListReplaceStatusAndClearBought() = runTest {
        val list = ShoppingListEntity("l1", day, day.plusDays(6), generatedAt = 10L)
        fun item(id: String, status: ShoppingStatus = ShoppingStatus.NEED) = ShoppingItemEntity(
            id = id, listId = "l1", key = id, ingredientId = null, displayName = id, aisleId = null,
            linesJson = "[]", hasUnspecifiedAmount = false, status = status, isManual = false,
            sourceRecipeIdsJson = "[]", createdAt = 1L, updatedAt = 1L,
        )
        db.shoppingDao().replaceList(list, listOf(item("a"), item("b"), item("c")))
        db.shoppingDao().setStatus("b", ShoppingStatus.BOUGHT, now = 2L)
        assertEquals(1, db.shoppingDao().deleteBought("l1"))
        assertEquals(listOf("a", "c"), db.shoppingDao().items("l1").map { it.id })

        db.shoppingDao().replaceList(list, listOf(item("d")))
        assertEquals(listOf("d"), db.shoppingDao().items("l1").map { it.id })
    }

    @Test
    fun currentListIsTheNewest() = runTest {
        db.shoppingDao().upsertList(ShoppingListEntity("old", day, day, generatedAt = 1L))
        db.shoppingDao().upsertList(ShoppingListEntity("new", day, day, generatedAt = 2L))
        db.shoppingDao().observeCurrentList().test {
            assertEquals("new", awaitItem()!!.id)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
