package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupAisle
import com.spockledorf.wellprovisioned.domain.backup.BackupCodec
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupPlanEntry
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipe
import com.spockledorf.wellprovisioned.domain.backup.BackupSettings
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingItem
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingList
import com.spockledorf.wellprovisioned.domain.backup.BackupUnit
import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.platform.dateOf
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingListText
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the plan and list screens show, from synced data. */
class ViewsTest {

    private fun entry(id: String, date: String, slot: MealSlot, type: MealEntryType, recipeId: String? = null, text: String? = null, from: String? = null) =
        BackupPlanEntry(id, date, slot, type, recipeId, text, from, null, 1, 1)

    private val data = BackupFile(
        format = BackupCodec.FORMAT,
        schemaVersion = BackupCodec.SCHEMA_VERSION,
        exportedAt = 0,
        settings = BackupSettings("MONDAY", listOf(MealSlot.LUNCH, MealSlot.DINNER), "US", "SYSTEM", 6.0),
        units = listOf(BackupUnit("cup", "cup", "cups", "cup", Dimension.VOLUME, 236.6, "ml", null, true)),
        aisles = listOf(BackupAisle("produce", "Produce", 1), BackupAisle("dairy", "Dairy", 2)),
        recipes = listOf(BackupRecipe(id = "chili", name = "Chili", createdAt = 1, updatedAt = 1)),
        mealPlanEntries = listOf(
            entry("e1", "2026-12-14", MealSlot.DINNER, MealEntryType.RECIPE, recipeId = "chili"),
            entry("e2", "2026-12-15", MealSlot.LUNCH, MealEntryType.LEFTOVERS, from = "e1"),
            entry("e3", "2026-12-16", MealSlot.DINNER, MealEntryType.EAT_OUT, text = "Date night"),
            entry("e4", "2026-12-17", MealSlot.DINNER, MealEntryType.NOTE, text = "Chicken salad"),
            entry("e5", "2026-12-18", MealSlot.BREAKFAST, MealEntryType.NOTE, text = "hidden slot"),
        ),
        shoppingLists = listOf(BackupShoppingList("old", "2026-12-07", "2026-12-13", 1), BackupShoppingList("list", "2026-12-14", "2026-12-20", 2)),
        shoppingItems = listOf(
            BackupShoppingItem(id = "i1", listId = "list", key = "milk", displayName = "Milk", aisleId = "dairy", linesJson = """[{"q":1.5,"unit":"cup"}]""", status = ShoppingStatus.NEED, createdAt = 1, updatedAt = 1),
            BackupShoppingItem(id = "i2", listId = "list", key = "onion", displayName = "Onion", aisleId = "produce", linesJson = """[{"q":2.0}]""", status = ShoppingStatus.BOUGHT, createdAt = 1, updatedAt = 1),
            BackupShoppingItem(id = "i3", listId = "list", key = "manual:x", displayName = "Foil", status = ShoppingStatus.NEED, isManual = true, createdAt = 1, updatedAt = 1),
            BackupShoppingItem(id = "i4", listId = "list", key = "salt", displayName = "Salt", status = ShoppingStatus.HAVE_AT_HOME, createdAt = 1, updatedAt = 1),
            BackupShoppingItem(id = "i5", listId = "old", key = "eggs", displayName = "Eggs", status = ShoppingStatus.NEED, createdAt = 1, updatedAt = 1),
        ),
    )

    @Test
    fun the_week_follows_the_synced_week_start() {
        val range = Views.week(data, dateOf(2026, 12, 16), 0)
        assertEquals("2026-12-14", range.start.toString())
        assertEquals("2026-12-20", range.end.toString())
        assertEquals("2026-12-21", Views.week(data, dateOf(2026, 12, 16), 1).start.toString())
    }

    @Test
    fun days_show_the_visible_meals_with_android_wording() {
        val days = Views.planDays(data, Views.week(data, dateOf(2026, 12, 16), 0))
        assertEquals(7, days.size)
        val shown = days.map { day -> day.cells.map { cell -> cell.slot to cell.entry?.let { Views.entryText(data, it) } } }
        assertEquals(listOf(MealSlot.LUNCH to null, MealSlot.DINNER to "Chili"), shown[0])
        assertEquals(MealSlot.LUNCH to "Leftovers: Chili", shown[1][0])
        assertEquals(MealSlot.DINNER to "Eating out: Date night", shown[2][1])
        assertEquals(MealSlot.DINNER to "Chicken salad", shown[3][1])
        // Breakfast is hidden, but a hidden meal with something planned still shows (the shared rule).
        assertEquals(listOf(MealSlot.BREAKFAST to "hidden slot", MealSlot.LUNCH to null, MealSlot.DINNER to null), shown[4])
        assertEquals(listOf(MealSlot.LUNCH, MealSlot.DINNER), days[5].cells.map { it.slot })
    }

    @Test
    fun the_list_is_the_newest_one_by_aisle_with_amounts() {
        val sections = Views.shopping(data)
        assertEquals(listOf("Produce", "Dairy", null), sections.aisles.map { it.aisle?.name })
        val text = sections.aisles.map { s -> s.items.map { ShoppingListText.itemText(it, Strings.PLUS_SOME) } }
        assertEquals(listOf(listOf("Onion: 2"), listOf("Milk: 1 1/2 cups"), listOf("Foil")), text)
        assertEquals(listOf("Salt"), sections.haveAtHome.map { it.displayName })
        assertEquals(2, sections.remainingCount)
    }

    @Test
    fun an_unknown_week_start_falls_back_to_today() {
        val odd = data.copy(settings = data.settings.copy(weekStart = "SOMEDAY"))
        assertEquals("2026-12-16", Views.week(odd, dateOf(2026, 12, 16), 0).start.toString())
    }
}
