package com.spockledorf.wellprovisioned.domain.sync

import com.spockledorf.wellprovisioned.domain.backup.BackupAisle
import com.spockledorf.wellprovisioned.domain.backup.BackupChecks
import com.spockledorf.wellprovisioned.domain.backup.BackupCodec
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupIngredient
import com.spockledorf.wellprovisioned.domain.backup.BackupPantryItem
import com.spockledorf.wellprovisioned.domain.backup.BackupPlanEntry
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipe
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeIngredient
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeTag
import com.spockledorf.wellprovisioned.domain.backup.BackupSettings
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingItem
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingList
import com.spockledorf.wellprovisioned.domain.backup.BackupTag
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** docs/SYNC_SPEC.md sections 3 to 7, on whole data sets. Example numbers match the spec. */
class SyncMergeTest {

    private val settings = BackupSettings("TODAY", listOf(MealSlot.BREAKFAST, MealSlot.LUNCH, MealSlot.DINNER), "US", "SYSTEM", 6.0)

    private fun file(
        settings: BackupSettings = this.settings,
        aisles: List<BackupAisle> = emptyList(),
        tags: List<BackupTag> = emptyList(),
        ingredients: List<BackupIngredient> = emptyList(),
        recipes: List<BackupRecipe> = emptyList(),
        recipeTags: List<BackupRecipeTag> = emptyList(),
        rows: List<BackupRecipeIngredient> = emptyList(),
        entries: List<BackupPlanEntry> = emptyList(),
        lists: List<BackupShoppingList> = emptyList(),
        items: List<BackupShoppingItem> = emptyList(),
        pantry: List<BackupPantryItem> = emptyList(),
    ) = BackupFile(
        format = BackupCodec.FORMAT,
        schemaVersion = BackupCodec.SCHEMA_VERSION,
        exportedAt = 0,
        settings = settings,
        aisles = aisles,
        tags = tags,
        ingredients = ingredients,
        recipes = recipes,
        recipeTags = recipeTags,
        recipeIngredients = rows,
        mealPlanEntries = entries,
        shoppingLists = lists,
        shoppingItems = items,
        pantryItems = pantry,
    )

    private fun ingredient(id: String, name: String) = BackupIngredient(id, name, name.lowercase())
    private fun recipe(id: String, name: String, updatedAt: Long = 100) = BackupRecipe(id = id, name = name, createdAt = 1, updatedAt = updatedAt)
    private fun row(id: String, recipeId: String, ingredientId: String, order: Int = 0, quantity: Double? = 1.0) =
        BackupRecipeIngredient(id, recipeId, order, quantity, null, ingredientId)
    private fun entry(id: String, date: String, recipeId: String? = null, updatedAt: Long = 100, slot: MealSlot = MealSlot.DINNER, leftoversFrom: String? = null) =
        BackupPlanEntry(id, date, slot, if (leftoversFrom != null) MealEntryType.LEFTOVERS else MealEntryType.RECIPE, recipeId, null, leftoversFrom, null, 1, updatedAt)
    private val list = BackupShoppingList("list", "2026-12-14", "2026-12-20", 1)
    private fun item(id: String, key: String, status: ShoppingStatus = ShoppingStatus.NEED, updatedAt: Long = 100, ingredientId: String? = null) =
        BackupShoppingItem(id = id, listId = "list", key = key, ingredientId = ingredientId, displayName = key, status = status, createdAt = 1, updatedAt = updatedAt)
    private fun pantry(id: String, key: String, quantity: Double?, updatedAt: Long, ingredientId: String? = null) =
        BackupPantryItem(id, key, key, ingredientId, null, quantity, null, false, updatedAt)

    private fun merge(base: BackupFile?, local: BackupFile, remote: BackupFile): BackupFile =
        SyncMerge.merge(base, local, remote).also { assertTrue(BackupChecks.isConsistent(it), "merged data must restore cleanly") }

    @Test
    fun example14_themeAndUnitsStayPerDeviceOtherSettingsMerge() {
        val base = file()
        val local = file(settings = settings.copy(themeMode = "DARK", unitPreference = "METRIC", salesTaxPercent = 7.0))
        val remote = file(settings = settings.copy(themeMode = "LIGHT", weekStart = "MONDAY"))
        val merged = merge(base, local, remote).settings
        assertEquals("DARK", merged.themeMode)
        assertEquals("METRIC", merged.unitPreference)
        assertEquals("MONDAY", merged.weekStart)
        assertEquals(7.0, merged.salesTaxPercent)
    }

    @Test
    fun example15_aRecipeEditedOnBothSidesTheNewerSaveWinsWhole() {
        val flour = ingredient("i-flour", "Flour")
        val milk = ingredient("i-milk", "Milk")
        val base = file(ingredients = listOf(flour, milk), recipes = listOf(recipe("r", "Pancakes")), rows = listOf(row("x1", "r", "i-flour")))
        // Here: milk added (saved at 300). There: renamed (saved at 400).
        val local = base.copy(recipes = listOf(recipe("r", "Pancakes", 300)), recipeIngredients = listOf(row("y1", "r", "i-flour"), row("y2", "r", "i-milk", 1)))
        val remote = base.copy(recipes = listOf(recipe("r", "Fluffy pancakes", 400)), recipeIngredients = listOf(row("z1", "r", "i-flour")))
        val merged = merge(base, local, remote)
        assertEquals("Fluffy pancakes", merged.recipes.single().name)
        assertEquals(listOf("z1"), merged.recipeIngredients.map { it.id })
    }

    @Test
    fun example16_ingredientRowIdsAreIgnoredWhenComparing() {
        val flour = ingredient("i-flour", "Flour")
        val base = file(ingredients = listOf(flour), recipes = listOf(recipe("r", "Pancakes")), rows = listOf(row("x1", "r", "i-flour")))
        // The same content saved again here gets new row ids: not a change.
        val local = base.copy(recipeIngredients = listOf(row("x9", "r", "i-flour")))
        val remote = base.copy(recipes = listOf(recipe("r", "Crepes", 50)))
        assertEquals("Crepes", merge(base, local, remote).recipes.single().name)
    }

    @Test
    fun example17_duplicateIngredientsAreJoinedAndEverythingRepointed() {
        val local = file(
            ingredients = listOf(ingredient("i-z", "Garlic")),
            recipes = listOf(recipe("r-a", "Soup")),
            rows = listOf(row("a1", "r-a", "i-z")),
            pantry = listOf(pantry("p1", "garlic", 2.0, 100, ingredientId = "i-z")),
        )
        val remote = file(
            ingredients = listOf(ingredient("i-m", "garlic")),
            recipes = listOf(recipe("r-b", "Stir fry")),
            rows = listOf(row("b1", "r-b", "i-m")),
            lists = listOf(list),
            items = listOf(item("s1", "garlic", ingredientId = "i-m")),
        )
        val merged = merge(null, local, remote)
        assertEquals(listOf("i-m"), merged.ingredients.map { it.id })
        assertEquals(setOf("i-m"), merged.recipeIngredients.map { it.ingredientId }.toSet())
        assertEquals("i-m", merged.pantryItems.single().ingredientId)
        assertEquals("i-m", merged.shoppingItems.single().ingredientId)
    }

    @Test
    fun example18_duplicateTagsAreJoined() {
        val local = file(tags = listOf(BackupTag("t-b", "Quick")), recipes = listOf(recipe("r1", "A")), recipeTags = listOf(BackupRecipeTag("r1", "t-b")))
        val remote = file(tags = listOf(BackupTag("t-a", "quick")), recipes = listOf(recipe("r2", "B")), recipeTags = listOf(BackupRecipeTag("r2", "t-a")))
        val merged = merge(null, local, remote)
        assertEquals(listOf("t-a"), merged.tags.map { it.id })
        assertEquals(listOf(BackupRecipeTag("r1", "t-a"), BackupRecipeTag("r2", "t-a")), merged.recipeTags)
    }

    @Test
    fun example20_differentThingsAddedToTheSameMealOnBothDevicesAreBothKept() {
        val base = file(recipes = listOf(recipe("r", "Soup"), recipe("c", "Cornbread")))
        // Both devices added to Monday dinner while apart (M12: a meal holds several items).
        val local = base.copy(mealPlanEntries = listOf(entry("e-here", "2026-12-14", "r", 300)))
        val remote = base.copy(
            mealPlanEntries = listOf(
                entry("e-there", "2026-12-14", "c", 250),
                entry("e-left", "2026-12-15", updatedAt = 250, leftoversFrom = "e-there"),
            ),
        )
        val merged = merge(base, local, remote)
        assertEquals(listOf("e-here", "e-left", "e-there"), merged.mealPlanEntries.map { it.id })
        assertEquals("e-there", merged.mealPlanEntries.single { it.id == "e-left" }.leftoversFromEntryId, "leftovers keep their own meal")
    }

    @Test
    fun example20b_theSameThingAddedToTheSameMealOnBothDevicesIsKeptOnce() {
        val soup = recipe("r", "Soup")
        val base = file(recipes = listOf(soup))
        // Both devices planned Soup for Monday dinner while apart (as when both load the sample week).
        val local = base.copy(mealPlanEntries = listOf(entry("e-here", "2026-12-14", "r", 300)))
        val remote = base.copy(
            mealPlanEntries = listOf(
                entry("e-there", "2026-12-14", "r", 250),
                entry("e-left", "2026-12-15", updatedAt = 250, leftoversFrom = "e-there"),
            ),
        )
        val merged = merge(base, local, remote)
        assertEquals(listOf("e-here", "e-left"), merged.mealPlanEntries.map { it.id })
        assertEquals("e-here", merged.mealPlanEntries.single { it.id == "e-left" }.leftoversFromEntryId, "leftovers follow the kept meal")
    }

    @Test
    fun example21_aRecipeDeletedHereButPlannedThereComesBack() {
        val flour = ingredient("i-flour", "Flour")
        val base = file(ingredients = listOf(flour), recipes = listOf(recipe("r", "Pancakes")), rows = listOf(row("x1", "r", "i-flour")))
        val local = file(ingredients = listOf(flour))
        val remote = base.copy(mealPlanEntries = listOf(entry("e", "2026-12-14", "r", 200)))
        val merged = merge(base, local, remote)
        assertEquals(listOf("r"), merged.recipes.map { it.id })
        assertEquals(listOf("x1"), merged.recipeIngredients.map { it.id })
        assertEquals("r", merged.mealPlanEntries.single().recipeId)
    }

    @Test
    fun example22_anIngredientDeletedHereButUsedThereComesBack() {
        val saffron = ingredient("i-saffron", "Saffron")
        val base = file(ingredients = listOf(saffron))
        val local = file()
        val remote = base.copy(recipes = listOf(recipe("r", "Paella", 200)), recipeIngredients = listOf(row("p1", "r", "i-saffron")))
        val merged = merge(base, local, remote)
        assertEquals(listOf("i-saffron"), merged.ingredients.map { it.id })
        assertEquals(listOf("p1"), merged.recipeIngredients.map { it.id })
    }

    @Test
    fun example23_aClearedListStaysClearedEvenIfTheOtherDeviceTickedItems() {
        val base = file(lists = listOf(list), items = listOf(item("s1", "milk"), item("s2", "eggs")))
        val local = file()
        val remote = base.copy(shoppingItems = listOf(item("s1", "milk", ShoppingStatus.BOUGHT, 200), item("s2", "eggs")))
        val merged = merge(base, local, remote)
        assertTrue(merged.shoppingLists.isEmpty())
        assertTrue(merged.shoppingItems.isEmpty())
    }

    @Test
    fun example24_firstSyncCombinesBothDataSets() {
        val local = file(recipes = listOf(recipe("r-1", "Tacos")), entries = listOf(entry("e1", "2026-12-14", "r-1")))
        val remote = file(recipes = listOf(recipe("r-2", "Chili")), entries = listOf(entry("e2", "2026-12-15", "r-2")))
        val merged = merge(null, local, remote)
        assertEquals(listOf("Tacos", "Chili"), merged.recipes.map { it.name })
        assertEquals(listOf("e1", "e2"), merged.mealPlanEntries.map { it.id })
    }

    @Test
    fun example25_twoListsBecomeTheNewerOneHoldingBothSetsOfItems() {
        val older = BackupShoppingList("list-a", "2026-12-07", "2026-12-13", 100)
        val newer = BackupShoppingList("list-b", "2026-12-14", "2026-12-20", 200)
        val local = file(
            lists = listOf(older),
            items = listOf(item("a1", "milk").copy(listId = "list-a"), item("a2", "eggs", updatedAt = 300).copy(listId = "list-a")),
        )
        val remote = file(
            lists = listOf(newer),
            items = listOf(item("b1", "eggs").copy(listId = "list-b"), item("b2", "bread").copy(listId = "list-b")),
        )
        val merged = merge(null, local, remote)
        assertEquals(listOf("list-b"), merged.shoppingLists.map { it.id })
        assertEquals(listOf("a1", "a2", "b2"), merged.shoppingItems.map { it.id })
        assertTrue(merged.shoppingItems.all { it.listId == "list-b" })
    }

    @Test
    fun aTickHereAndANewItemThereBothSurvive() {
        val base = file(lists = listOf(list), items = listOf(item("s1", "milk")))
        val local = base.copy(shoppingItems = listOf(item("s1", "milk", ShoppingStatus.BOUGHT, 200)))
        val remote = base.copy(shoppingItems = listOf(item("s1", "milk"), item("s2", "eggs", updatedAt = 150)))
        val merged = merge(base, local, remote)
        assertEquals(ShoppingStatus.BOUGHT, merged.shoppingItems.single { it.id == "s1" }.status)
        assertEquals(listOf("s1", "s2"), merged.shoppingItems.map { it.id })
    }

    @Test
    fun duplicatePantryItemsKeepTheNewer() {
        val local = file(pantry = listOf(pantry("p-a", "rice", 1.0, 100)))
        val remote = file(pantry = listOf(pantry("p-b", "rice", 3.0, 200)))
        assertEquals(listOf("p-b"), merge(null, local, remote).pantryItems.map { it.id })
    }

    @Test
    fun nothingChangedGivesTheSameData() {
        val data = file(
            ingredients = listOf(ingredient("i", "Flour")),
            recipes = listOf(recipe("r", "Bread")),
            rows = listOf(row("x", "r", "i")),
            lists = listOf(list),
            items = listOf(item("s", "flour")),
        )
        assertEquals(SyncMerge.normalized(data), SyncMerge.normalized(merge(data, data, data)))
    }
}
