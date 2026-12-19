package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupCodec
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupPlanEntry
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipe
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeTag
import com.spockledorf.wellprovisioned.domain.backup.BackupSettings
import com.spockledorf.wellprovisioned.domain.backup.BackupTag
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.platform.dateOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** Planning on the phone: the slot editor's changes, by Android's rules, and what it offers. */
class PlanEditsTest {

    private fun recipe(id: String, servings: Int? = null, favorite: Boolean = false) =
        BackupRecipe(id = id, name = id.replaceFirstChar { it.uppercase() }, servings = servings, isFavorite = favorite, createdAt = 1, updatedAt = 1)

    private val data = BackupFile(
        BackupCodec.FORMAT, BackupCodec.SCHEMA_VERSION, 0,
        BackupSettings("MONDAY", listOf(MealSlot.LUNCH, MealSlot.DINNER), "US", "SYSTEM", 6.0),
        tags = listOf(BackupTag("t1", "Weeknight")),
        recipes = listOf(recipe("chili", servings = 6), recipe("pancakes", favorite = true), recipe("soup", servings = 4)),
        recipeTags = listOf(BackupRecipeTag("soup", "t1")),
        mealPlanEntries = listOf(
            BackupPlanEntry("e1", "2026-12-14", MealSlot.DINNER, MealEntryType.RECIPE, recipeId = "chili", servingsOverride = 8, createdAt = 10, updatedAt = 10),
        ),
    )

    private val chili = Edits.Meal(MealEntryType.RECIPE, recipeId = "chili")
    private fun BackupFile.at(date: String, slot: MealSlot) = Edits.entryIn(this, date, slot)

    @Test
    fun a_recipe_fills_an_empty_slot() {
        val planned = Edits.setMeal(data, "2026-12-15", MealSlot.DINNER, Edits.Meal(MealEntryType.RECIPE, recipeId = "soup"), now = 50) { "new" }
        assertEquals(
            BackupPlanEntry("new", "2026-12-15", MealSlot.DINNER, MealEntryType.RECIPE, recipeId = "soup", createdAt = 50, updatedAt = 50),
            planned.at("2026-12-15", MealSlot.DINNER),
        )
        assertEquals(2, planned.mealPlanEntries.size)
    }

    @Test
    fun changing_a_meal_keeps_its_id_and_its_servings_only_for_the_same_recipe() {
        val note = Edits.setMeal(data, "2026-12-14", MealSlot.DINNER, Edits.Meal(MealEntryType.NOTE, text = "  Tacos  "), now = 50)
        assertEquals(
            BackupPlanEntry("e1", "2026-12-14", MealSlot.DINNER, MealEntryType.NOTE, text = "Tacos", createdAt = 10, updatedAt = 50),
            note.at("2026-12-14", MealSlot.DINNER),
        )
        assertEquals(1, note.mealPlanEntries.size, "the slot is replaced, not added to")
        val soup = Edits.setMeal(data, "2026-12-14", MealSlot.DINNER, Edits.Meal(MealEntryType.RECIPE, recipeId = "soup"), now = 50)
        assertNull(soup.at("2026-12-14", MealSlot.DINNER)?.servingsOverride)
    }

    @Test
    fun saving_the_same_meal_again_changes_nothing() {
        assertSame(data, Edits.setMeal(data, "2026-12-14", MealSlot.DINNER, chili, now = 50))
    }

    @Test
    fun a_missing_recipe_or_an_empty_note_is_not_saved() {
        assertSame(data, Edits.setMeal(data, "2026-12-15", MealSlot.DINNER, Edits.Meal(MealEntryType.RECIPE, recipeId = "gone"), now = 50))
        assertSame(data, Edits.setMeal(data, "2026-12-15", MealSlot.DINNER, Edits.Meal(MealEntryType.NOTE, text = "   "), now = 50))
    }

    @Test
    fun only_what_belongs_to_the_kind_is_kept() {
        val out = Edits.setMeal(data, "2026-12-15", MealSlot.LUNCH, Edits.Meal(MealEntryType.EAT_OUT, recipeId = "chili", text = " "), now = 50) { "x" }
        assertEquals(BackupPlanEntry("x", "2026-12-15", MealSlot.LUNCH, MealEntryType.EAT_OUT, createdAt = 50, updatedAt = 50), out.at("2026-12-15", MealSlot.LUNCH))
        val leftovers = Edits.setMeal(data, "2026-12-15", MealSlot.LUNCH, Edits.Meal(MealEntryType.LEFTOVERS, text = "x", leftoversFromEntryId = "e1"), now = 50) { "y" }
        assertEquals(BackupPlanEntry("y", "2026-12-15", MealSlot.LUNCH, MealEntryType.LEFTOVERS, leftoversFromEntryId = "e1", createdAt = 50, updatedAt = 50), leftovers.at("2026-12-15", MealSlot.LUNCH))
    }

    @Test
    fun clearing_can_be_undone_unless_the_slot_was_filled_since() {
        val (empty, removed) = Edits.clearSlot(data, "2026-12-14", MealSlot.DINNER)
        assertEquals(emptyList(), empty.mealPlanEntries)
        assertEquals(data.mealPlanEntries.single().copy(updatedAt = 70), Edits.restore(empty, removed!!, now = 70).mealPlanEntries.single())
        val refilled = Edits.setMeal(empty, "2026-12-14", MealSlot.DINNER, Edits.Meal(MealEntryType.NOTE, text = "Pizza"), now = 60)
        assertSame(refilled, Edits.restore(refilled, removed, now = 70))
        assertNull(Edits.clearSlot(data, "2026-12-15", MealSlot.DINNER).second)
    }

    @Test
    fun servings_change_as_on_android() {
        fun servings(file: BackupFile) = file.at("2026-12-14", MealSlot.DINNER)?.servingsOverride
        assertEquals(9, servings(Edits.changeServings(data, "2026-12-14", MealSlot.DINNER, 1, now = 50)))
        // Back to what the recipe makes: no override.
        val six = Edits.changeServings(Edits.changeServings(data, "2026-12-14", MealSlot.DINNER, -1, 50), "2026-12-14", MealSlot.DINNER, -1, 50)
        assertNull(servings(six))
        assertEquals(50, six.at("2026-12-14", MealSlot.DINNER)?.updatedAt)
        val one = data.copy(mealPlanEntries = data.mealPlanEntries.map { it.copy(servingsOverride = 1) })
        assertSame(one, Edits.changeServings(one, "2026-12-14", MealSlot.DINNER, -1, 50))
        // A recipe that doesn't say how many it serves isn't scaled.
        val pancakes = Edits.setMeal(data, "2026-12-15", MealSlot.LUNCH, Edits.Meal(MealEntryType.RECIPE, recipeId = "pancakes"), 50)
        assertSame(pancakes, Edits.changeServings(pancakes, "2026-12-15", MealSlot.LUNCH, 1, 60))
        assertEquals(Views.Servings(null, null), Views.servings(pancakes, pancakes.at("2026-12-15", MealSlot.LUNCH)!!))
        assertEquals(Views.Servings(6, 8), Views.servings(data, data.mealPlanEntries.single()))
    }

    @Test
    fun recipes_to_pick_put_favorites_first_and_search_names_and_tags() {
        assertEquals(listOf("Pancakes", "Chili", "Soup"), Views.recipeChoices(data, "").map { it.name })
        assertEquals(listOf("Soup"), Views.recipeChoices(data, "weeknight").map { it.name })
        assertEquals(listOf("Chili"), Views.recipeChoices(data, "CHI").map { it.name })
    }

    @Test
    fun leftovers_come_from_earlier_recipe_meals_in_the_last_two_weeks() {
        val plan = data.copy(
            mealPlanEntries = listOf(
                BackupPlanEntry("old", "2026-11-30", MealSlot.DINNER, MealEntryType.RECIPE, recipeId = "soup", createdAt = 1, updatedAt = 1),
                BackupPlanEntry("a", "2026-12-01", MealSlot.DINNER, MealEntryType.RECIPE, recipeId = "soup", createdAt = 1, updatedAt = 1),
                BackupPlanEntry("b", "2026-12-14", MealSlot.LUNCH, MealEntryType.RECIPE, recipeId = "chili", createdAt = 1, updatedAt = 1),
                BackupPlanEntry("c", "2026-12-14", MealSlot.DINNER, MealEntryType.RECIPE, recipeId = "pancakes", createdAt = 1, updatedAt = 1),
                BackupPlanEntry("d", "2026-12-13", MealSlot.DINNER, MealEntryType.NOTE, text = "Tacos", createdAt = 1, updatedAt = 1),
            ),
        )
        val choices = Views.leftoverChoices(plan, dateOf(2026, 12, 15), MealSlot.LUNCH)
        assertEquals(listOf("c" to "Pancakes", "b" to "Chili", "a" to "Soup"), choices.map { it.entryId to it.recipeName })
        // Two weeks before the 14th reaches back to the 30th; the meal in the same slot isn't offered.
        assertEquals(listOf("b", "a", "old"), Views.leftoverChoices(plan, dateOf(2026, 12, 14), MealSlot.DINNER).map { it.entryId })
    }

    @Test
    fun the_plan_shows_planned_servings_as_android_does() {
        assertEquals("Chili · 8 servings", Views.entryText(data, Views.planDays(data, Views.week(data, dateOf(2026, 12, 14), 0)).first().cells.last().entry!!))
    }
}
