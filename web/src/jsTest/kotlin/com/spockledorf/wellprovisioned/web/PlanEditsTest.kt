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
import com.spockledorf.wellprovisioned.domain.plan.DateRange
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
    private fun BackupFile.dinner(date: String = "2026-12-14") = Edits.meal(this, date, MealSlot.DINNER)

    @Test
    fun a_recipe_fills_an_empty_meal() {
        val planned = Edits.saveItem(data, "2026-12-15", MealSlot.DINNER, null, Edits.Meal(MealEntryType.RECIPE, recipeId = "soup"), now = 50) { "new" }
        val entry = planned.dinner("2026-12-15").single()
        assertEquals(BackupPlanEntry("new", "2026-12-15", MealSlot.DINNER, MealEntryType.RECIPE, recipeId = "soup", createdAt = 50, updatedAt = 50), entry)
        assertEquals(2, planned.mealPlanEntries.size)
    }

    @Test
    fun changing_an_item_keeps_its_id_and_its_servings_only_for_the_same_recipe() {
        val note = Edits.saveItem(data, "2026-12-14", MealSlot.DINNER, "e1", Edits.Meal(MealEntryType.NOTE, text = "  Tacos  "), now = 50)
        val changed = note.dinner().single()
        assertEquals("e1", changed.id)
        assertEquals("Tacos" to null, changed.text to changed.servingsOverride)
        assertEquals(10L to 50L, changed.createdAt to changed.updatedAt)
        val soup = Edits.saveItem(data, "2026-12-14", MealSlot.DINNER, "e1", Edits.Meal(MealEntryType.RECIPE, recipeId = "soup"), now = 50)
        assertNull(soup.dinner().single().servingsOverride)
    }

    @Test
    fun saving_the_same_item_again_changes_nothing() {
        assertSame(data, Edits.saveItem(data, "2026-12-14", MealSlot.DINNER, "e1", chili, now = 50))
    }

    @Test
    fun a_missing_recipe_or_an_empty_note_is_not_saved() {
        assertSame(data, Edits.saveItem(data, "2026-12-15", MealSlot.DINNER, null, Edits.Meal(MealEntryType.RECIPE, recipeId = "gone"), now = 50))
        assertSame(data, Edits.saveItem(data, "2026-12-15", MealSlot.DINNER, null, Edits.Meal(MealEntryType.NOTE, text = "   "), now = 50))
    }

    @Test
    fun only_what_belongs_to_the_kind_is_kept() {
        val out = Edits.saveItem(data, "2026-12-15", MealSlot.LUNCH, null, Edits.Meal(MealEntryType.EAT_OUT, recipeId = "chili", text = " "), now = 50) { "x" }
        assertEquals(BackupPlanEntry("x", "2026-12-15", MealSlot.LUNCH, MealEntryType.EAT_OUT, createdAt = 50, updatedAt = 50), Edits.entry(out, "x"))
        val leftovers = Edits.saveItem(data, "2026-12-15", MealSlot.LUNCH, null, Edits.Meal(MealEntryType.LEFTOVERS, text = "x", leftoversFromEntryId = "e1"), now = 50) { "y" }
        assertEquals(BackupPlanEntry("y", "2026-12-15", MealSlot.LUNCH, MealEntryType.LEFTOVERS, leftoversFromEntryId = "e1", createdAt = 50, updatedAt = 50), Edits.entry(leftovers, "y"))
    }

    /** M12: Chili, then Soup and a "Salad" note added to the same dinner, each after the last. */
    @Test
    fun new_items_go_at_the_end_of_the_meal_and_can_be_moved() {
        var ids = 0
        val full = Edits.saveItem(
            Edits.saveItem(data, "2026-12-14", MealSlot.DINNER, null, Edits.Meal(MealEntryType.RECIPE, recipeId = "soup"), now = 50) { "s" },
            "2026-12-14", MealSlot.DINNER, null, Edits.Meal(MealEntryType.NOTE, text = "Salad"), now = 51,
        ) { "n${ids++}" }
        assertEquals(listOf("e1", "s", "n0"), full.dinner().map { it.id })
        assertEquals(listOf(0, 1, 2), full.dinner().map { it.position })

        val moved = Edits.moveItem(full, "n0", -1, now = 60)
        assertEquals(listOf("e1", "n0", "s"), moved.dinner().map { it.id })
        assertEquals(listOf(0, 1, 2), moved.dinner().map { it.position })
        assertEquals(60L, Edits.entry(moved, "n0")!!.updatedAt)
        assertSame(moved, Edits.moveItem(moved, "e1", -1, now = 70), "already first")
        assertSame(moved, Edits.moveItem(moved, "s", 1, now = 70), "already last")

        // Editing the middle one keeps its place.
        val edited = Edits.saveItem(moved, "2026-12-14", MealSlot.DINNER, "n0", Edits.Meal(MealEntryType.NOTE, text = "Green salad"), now = 80)
        assertEquals(listOf("e1", "n0", "s"), edited.dinner().map { it.id })
        assertEquals("Green salad", Edits.entry(edited, "n0")!!.text)
    }

    @Test
    fun removing_an_item_leaves_the_rest_and_can_be_undone_once() {
        val two = Edits.saveItem(data, "2026-12-14", MealSlot.DINNER, null, Edits.Meal(MealEntryType.NOTE, text = "Bread"), now = 50) { "b" }
        val (one, removed) = Edits.removeItem(two, "e1")
        assertEquals(listOf("b"), one.dinner().map { it.id })
        val back = Edits.restore(one, removed!!, now = 70)
        assertEquals(listOf("e1", "b"), back.dinner().map { it.id })
        assertEquals(70L, Edits.entry(back, "e1")!!.updatedAt)
        assertSame(back, Edits.restore(back, removed, now = 80), "already back")
        assertNull(Edits.removeItem(data, "nothing").second)
        // A recipe deleted since can't come back as a recipe meal.
        val noChili = one.copy(recipes = one.recipes.filterNot { it.id == "chili" })
        assertSame(noChili, Edits.restore(noChili, removed, now = 90))
    }

    @Test
    fun an_item_whose_id_is_gone_is_added_instead() {
        val (empty, _) = Edits.removeItem(data, "e1")
        val saved = Edits.saveItem(empty, "2026-12-14", MealSlot.DINNER, "e1", Edits.Meal(MealEntryType.NOTE, text = "Soup"), now = 50) { "new" }
        assertEquals(listOf("new"), saved.dinner().map { it.id })
    }

    @Test
    fun servings_change_as_on_android() {
        fun servings(file: BackupFile) = Edits.entry(file, "e1")?.servingsOverride
        assertEquals(9, servings(Edits.changeServings(data, "e1", 1, now = 50)))
        // Back to what the recipe makes: no override.
        val six = Edits.changeServings(Edits.changeServings(data, "e1", -1, 50), "e1", -1, 50)
        assertNull(servings(six))
        val one = (1..10).fold(data) { file, _ -> Edits.changeServings(file, "e1", -1, 50) }
        assertEquals(1, servings(one))
        assertSame(one, Edits.changeServings(one, "e1", -1, 50))
        // Pancakes don't say how many they make, so they aren't scaled.
        val pancakes = Edits.saveItem(data, "2026-12-15", MealSlot.LUNCH, null, Edits.Meal(MealEntryType.RECIPE, recipeId = "pancakes"), 50) { "p" }
        assertSame(pancakes, Edits.changeServings(pancakes, "p", 1, 60))
        assertEquals(Views.Servings(null, null), Views.servings(pancakes, Edits.entry(pancakes, "p")!!))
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

    @Test
    fun only_a_recipe_that_still_exists_opens_from_the_plan() {
        val note = Edits.saveItem(data, "2026-12-14", MealSlot.DINNER, null, Edits.Meal(MealEntryType.NOTE, text = "Salad"), now = 50)
        fun opens(file: BackupFile) = Views.planDays(file, DateRange(dateOf(2026, 12, 14), dateOf(2026, 12, 14))).single()
            .cells.single { it.slot == MealSlot.DINNER }.entries.map { Views.recipeToOpen(file, it) }
        assertEquals(listOf("chili", null), opens(note))
        assertEquals(listOf<String?>(null, null), opens(note.copy(recipes = emptyList())))
    }
}
