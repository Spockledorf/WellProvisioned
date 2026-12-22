package com.spockledorf.wellprovisioned.data.repo

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spockledorf.wellprovisioned.domain.SeedUnits.unit
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingList
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OtherRepositoriesTest : RepositoryTest() {

    private val ingredients by lazy { RoomIngredientRepository(db.ingredientDao()) }
    private val plan by lazy { RoomMealPlanRepository(db, clock) }
    private val reference by lazy { RoomReferenceDataRepository(db.referenceDataDao()) }
    private val shopping by lazy { RoomShoppingListRepository(db, reference, clock) }
    private val day = LocalDate.of(2026, 12, 14)

    @Test
    fun findOrCreateReusesTheNormalizedName() = runTest {
        val first = ingredients.findOrCreate("  Red   Onions ").getOrThrow()
        val second = ingredients.findOrCreate("red onion").getOrThrow()
        assertEquals(first.id, second.id)
        assertEquals("Red Onions", first.name)
        assertTrue(ingredients.findOrCreate("  ").isFailure)
    }

    @Test
    fun searchTreatsWildcardsLiterally() = runTest {
        ingredients.findOrCreate("100% juice").getOrThrow()
        ingredients.findOrCreate("Juice").getOrThrow()
        assertEquals(listOf("100% juice"), ingredients.search("0%").map { it.name })
        assertEquals(2, ingredients.search("juice").size)
        assertTrue(ingredients.search("  ").isEmpty())
    }

    @Test
    fun defaultAisleMustExist() = runTest {
        val garlic = ingredients.findOrCreate("Garlic").getOrThrow()
        assertTrue(ingredients.setDefaultAisle(garlic.id, "nope").isFailure)
        db.referenceDataDao().insertAisles(listOf(aisle("produce")))
        assertTrue(ingredients.setDefaultAisle(garlic.id, "produce").isSuccess)
        assertEquals("produce", db.ingredientDao().byId(garlic.id)!!.defaultAisleId)
    }

    @Test
    fun planEntryReplacesTheSlotAndValidatesRecipes() = runTest {
        RoomRecipeRepository(db, clock).saveRecipe(Recipe(id = "tacos", name = "Tacos"))
        val note = MealPlanEntry(date = day, slot = MealSlot.LUNCH, type = MealEntryType.NOTE, text = " Chicken salad ")
        assertTrue(plan.setEntry(note).isSuccess)
        assertTrue(plan.setEntry(MealPlanEntry(date = day, slot = MealSlot.LUNCH, type = MealEntryType.LEFTOVERS)).isSuccess)
        assertTrue(plan.setEntry(MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.RECIPE, recipeId = "tacos", servingsOverride = 8)).isSuccess)
        assertTrue(plan.setEntry(MealPlanEntry(date = day, slot = MealSlot.BREAKFAST, type = MealEntryType.RECIPE)).isFailure)
        assertTrue(plan.setEntry(MealPlanEntry(date = day, slot = MealSlot.BREAKFAST, type = MealEntryType.RECIPE, recipeId = "gone")).isFailure)

        val entries = plan.entries(day, day)
        assertEquals(listOf(MealSlot.LUNCH, MealSlot.DINNER), entries.map { it.slot })
        assertEquals(MealEntryType.LEFTOVERS, entries[0].type)
        assertEquals(8, entries[1].servingsOverride)

        plan.clearSlot(day, MealSlot.LUNCH)
        assertEquals(listOf(MealSlot.DINNER), plan.entries(day, day).map { it.slot })
    }

    @Test
    fun addEntriesFillsOnlyEmptySlotsAndCanBeUndone() = runTest {
        RoomRecipeRepository(db, clock).saveRecipe(Recipe(id = "tacos", name = "Tacos"))
        plan.setEntry(MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.EAT_OUT)).getOrThrow()
        now = 7_000L
        val added = plan.addEntries(
            listOf(
                MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.RECIPE, recipeId = "tacos"),
                MealPlanEntry(date = day, slot = MealSlot.LUNCH, type = MealEntryType.RECIPE, recipeId = "tacos"),
                MealPlanEntry(date = day, slot = MealSlot.BREAKFAST, type = MealEntryType.RECIPE, recipeId = "gone"),
                MealPlanEntry(date = day.plusDays(1), slot = MealSlot.LUNCH, type = MealEntryType.LEFTOVERS),
            ),
        )
        assertEquals(listOf(MealSlot.LUNCH, MealSlot.LUNCH), added.map { it.slot })
        assertEquals(7_000L, added.first().createdAt)
        assertEquals(3, plan.entries(day, day.plusDays(1)).size)
        assertEquals(MealEntryType.EAT_OUT, plan.entries(day, day).single { it.slot == MealSlot.DINNER }.type)

        plan.deleteEntries(added.map { it.id })
        assertEquals(listOf(MealSlot.DINNER), plan.entries(day, day.plusDays(1)).map { it.slot })
    }

    @Test
    fun aMealHoldsSeveralItemsThatCanBeAddedMovedAndRemoved() = runTest {
        RoomRecipeRepository(db, clock).saveRecipe(Recipe(id = "chili", name = "Chili"))
        RoomRecipeRepository(db, clock).saveRecipe(Recipe(id = "cornbread", name = "Cornbread"))
        val chili = plan.addEntry(MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.RECIPE, recipeId = "chili")).getOrThrow()
        val bread = plan.addEntry(MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.RECIPE, recipeId = "cornbread", servingsOverride = 8)).getOrThrow()
        val salad = plan.addEntry(MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.NOTE, text = " Salad ")).getOrThrow()
        assertTrue(plan.addEntry(MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.RECIPE, recipeId = "gone")).isFailure)
        assertEquals(listOf(0, 1, 2), listOf(chili, bread, salad).map { it.position })
        assertEquals("Salad", salad.text)
        assertEquals(listOf(chili.id, bread.id, salad.id), plan.entries(day, day).map { it.id })

        plan.moveEntry(salad.id, -1)
        assertEquals(listOf(chili.id, salad.id, bread.id), plan.entries(day, day).map { it.id })
        plan.moveEntry(chili.id, -1) // already first
        plan.moveEntry(bread.id, +1) // already last
        assertEquals(listOf(chili.id, salad.id, bread.id), plan.entries(day, day).map { it.id })

        // Editing one item by id leaves the others and its place.
        plan.setEntry(bread.copy(servingsOverride = 6)).getOrThrow()
        assertEquals(listOf(chili.id, salad.id, bread.id), plan.entries(day, day).map { it.id })
        assertEquals(6, plan.entries(day, day).last().servingsOverride)

        val removed = plan.removeEntry(salad.id)!!
        assertEquals(listOf(chili.id, bread.id), plan.entries(day, day).map { it.id })
        assertEquals(1, plan.restoreEntries(listOf(removed)))
        assertEquals(listOf(chili.id, salad.id, bread.id), plan.entries(day, day).map { it.id })
        assertNull(plan.removeEntry("nothing"))
    }

    @Test
    fun setEntryWithANewIdReplacesOnlyTheFirstItem() = runTest {
        val first = plan.addEntry(MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.NOTE, text = "Soup")).getOrThrow()
        val second = plan.addEntry(MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.NOTE, text = "Bread")).getOrThrow()
        plan.setEntry(MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.EAT_OUT, id = "new")).getOrThrow()
        assertEquals(listOf("new", second.id), plan.entries(day, day).map { it.id })
        // Putting the first back (an undo) replaces what took its place.
        plan.setEntry(first).getOrThrow()
        assertEquals(listOf(first.id, second.id), plan.entries(day, day).map { it.id })
    }

    @Test
    fun clearingAMealRemovesAllItsItemsAndUndoBringsThemBack() = runTest {
        RoomRecipeRepository(db, clock).saveRecipe(Recipe(id = "chili", name = "Chili"))
        val chili = plan.addEntry(MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.RECIPE, recipeId = "chili")).getOrThrow()
        plan.addEntry(MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.NOTE, text = "Salad")).getOrThrow()
        val leftovers = plan.addEntry(MealPlanEntry(date = day.plusDays(1), slot = MealSlot.LUNCH, type = MealEntryType.LEFTOVERS, leftoversFromEntryId = chili.id)).getOrThrow()
        val cleared = plan.clearSlot(day, MealSlot.DINNER)
        assertEquals(2, cleared.size)
        assertEquals(listOf(leftovers.id), plan.entries(day, day.plusDays(1)).map { it.id })
        assertEquals(2, plan.restoreEntries(cleared))
        assertEquals(listOf(chili.id, cleared[1].id), plan.entries(day, day).map { it.id })
        assertEquals("already back", 0, plan.restoreEntries(cleared))
    }

    @Test
    fun copyingAWholeMealAddsAllItsItems() = runTest {
        val added = plan.addEntries(
            listOf(
                MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.NOTE, text = "Soup", position = 0),
                MealPlanEntry(date = day, slot = MealSlot.DINNER, type = MealEntryType.NOTE, text = "Bread", position = 1),
            ),
        )
        assertEquals(2, added.size)
        assertEquals(listOf("Soup", "Bread"), plan.entries(day, day).map { it.text })
    }

    @Test
    fun noteTextIsTrimmedAndServingsOnlyApplyToRecipes() = runTest {
        plan.setEntry(MealPlanEntry(date = day, slot = MealSlot.LUNCH, type = MealEntryType.NOTE, text = " Chicken salad ", servingsOverride = 4)).getOrThrow()
        val entry = plan.entries(day, day).single()
        assertEquals("Chicken salad", entry.text)
        assertNull(entry.servingsOverride)
    }

    @Test
    fun clearedAndDeletedShoppingItemsCanBeRestored() = runTest {
        shopping.replaceList(
            ShoppingList("l1", day, day, generatedAt = 5L),
            listOf(
                ShoppingItem(id = "a", listId = "l1", key = "milk", displayName = "Milk", status = ShoppingStatus.BOUGHT),
                ShoppingItem(id = "b", listId = "l1", key = "egg", displayName = "Egg"),
            ),
        )
        val bought = shopping.items("l1").filter { it.status == ShoppingStatus.BOUGHT }
        assertEquals(1, shopping.clearBought("l1"))
        val egg = shopping.items("l1").single()
        shopping.deleteItem(egg.id)
        assertTrue(shopping.items("l1").isEmpty())

        shopping.restoreItems(bought + egg)
        shopping.restoreItems(bought) // already back: no duplicate, no crash
        assertEquals(listOf("Egg", "Milk"), shopping.items("l1").map { it.displayName })
        assertEquals(ShoppingStatus.BOUGHT, shopping.items("l1").single { it.id == "a" }.status)

        // An item from a list that is no longer current is not restored.
        shopping.restoreItems(listOf(egg.copy(id = "c", listId = "old")))
        assertEquals(2, shopping.items("l1").size)
    }

    @Test
    fun shoppingListRoundTripsLinesStatusAndManualItems() = runTest {
        val list = ShoppingList("l1", day, day.plusDays(6), generatedAt = 5L)
        shopping.replaceList(
            list,
            listOf(
                ShoppingItem(
                    id = "i1", listId = "ignored", key = "milk", displayName = "Milk",
                    lines = listOf(QuantityLine(1.0, unit("cup")), QuantityLine(8.0, unit("oz"))),
                    hasUnspecifiedAmount = true, sourceRecipeIds = setOf("pancakes", "pizza"),
                ),
                ShoppingItem(id = "i2", listId = "l1", key = "egg", displayName = "Egg", lines = listOf(QuantityLine(2.0, null))),
            ),
        )
        val manual = shopping.addManualItem("l1", "  Paper towels ").getOrThrow()
        assertTrue(manual.key.startsWith(ShoppingItem.MANUAL_KEY_PREFIX))
        assertTrue(shopping.addManualItem("l1", " ").isFailure)
        assertTrue(shopping.addManualItem("no-such-list", "Soap").isFailure)

        shopping.setStatus("i2", ShoppingStatus.BOUGHT)
        val items = shopping.items("l1").associateBy { it.displayName }
        val milk = items.getValue("Milk")
        assertEquals("l1", milk.listId)
        assertEquals(listOf("1 cup", "8 oz"), milk.lines.map(QuantityFormatter::format))
        assertTrue(milk.hasUnspecifiedAmount)
        assertEquals(setOf("pancakes", "pizza"), milk.sourceRecipeIds)
        assertEquals(ShoppingStatus.BOUGHT, items.getValue("Egg").status)
        assertTrue(items.getValue("Paper towels").isManual)

        assertEquals(1, shopping.clearBought("l1"))
        assertEquals(setOf("Milk", "Paper towels"), shopping.items("l1").map { it.displayName }.toSet())
    }

    @Test
    fun unitCatalogComesFromTheDatabase() = runTest {
        assertEquals("tablespoon", reference.unitCatalog().byId("tbsp")!!.singular)
    }
}
