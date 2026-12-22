package com.spockledorf.wellprovisioned.ui.plan

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.spockledorf.wellprovisioned.HiltTestActivity
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.ui.eventually
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.repository.MealPlanRepository
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M4's "done when": recreate the sample week from seed/sample_week.json through the UI. The week
 * is rolling (the default), so day offsets count from today, as in the spreadsheet.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class PlanFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var recipes: RecipeRepository

    @Inject
    lateinit var plan: MealPlanRepository

    private val today = LocalDate.now()

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    @Before
    fun setUp() {
        hilt.inject()
        runBlocking {
            listOf("Orange Chicken - Costco", "Tortellini", "Tacos", "Easy Pancakes", "Grilled Chicken Marinade")
                .forEach { recipes.saveRecipe(Recipe(id = it, name = it)).getOrThrow() }
        }
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitGone(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
    }

    private fun openSlot(day: Long, slot: MealSlot) {
        // A recipe's line opens the recipe, so its editor is behind the Edit button.
        val date = today.plusDays(day)
        val first = runBlocking { plan.entries(date, date) }.firstOrNull { it.slot == slot }
        val cell = hasTestTag(if (first?.recipeId != null) PlanTags.edit(first.id) else PlanTags.cell(date, slot))
        waitFor(hasTestTag(PlanTags.LIST))
        compose.onNode(hasTestTag(PlanTags.LIST)).performScrollToNode(cell)
        compose.onNode(cell).performClick()
        waitFor(hasTestTag(SlotEditorTags.LIST))
    }

    private fun backOnPlan() = waitGone(hasTestTag(SlotEditorTags.LIST))

    private fun pickType(@StringRes label: Int) {
        compose.onNode(hasText(text(label)) and hasClickAction()).performClick()
    }

    private fun recipe(day: Long, slot: MealSlot, name: String) {
        openSlot(day, slot)
        compose.onNode(hasTestTag(SlotEditorTags.LIST)).performScrollToNode(hasText(name))
        compose.onNode(hasText(name) and hasClickAction()).performClick()
        backOnPlan()
    }

    private fun note(day: Long, slot: MealSlot, value: String) {
        openSlot(day, slot)
        pickType(R.string.slot_type_note)
        compose.onNode(hasTestTag(SlotEditorTags.NOTE) and hasSetTextAction()).performTextInput(value)
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        backOnPlan()
    }

    private fun leftovers(day: Long, fromName: String? = null) {
        openSlot(day, MealSlot.LUNCH)
        pickType(R.string.slot_type_leftovers)
        if (fromName != null) {
            compose.onNode(hasText(fromName, substring = true) and hasClickAction()).performClick()
        }
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        backOnPlan()
    }

    private fun eatOut(day: Long, value: String) {
        openSlot(day, MealSlot.DINNER)
        pickType(R.string.slot_type_eat_out)
        compose.onNode(hasTestTag(SlotEditorTags.EAT_OUT) and hasSetTextAction()).performTextInput(value)
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        backOnPlan()
    }

    @Test
    fun recreateTheSampleWeek() {
        recipe(0, MealSlot.DINNER, "Orange Chicken - Costco")
        note(1, MealSlot.LUNCH, "Chicken Salad")
        recipe(1, MealSlot.DINNER, "Tortellini")
        leftovers(2, fromName = "Tortellini")
        recipe(2, MealSlot.DINNER, "Tacos")
        leftovers(3, fromName = "Tacos")
        recipe(3, MealSlot.DINNER, "Easy Pancakes")
        note(4, MealSlot.LUNCH, "French bread sandwiches")
        note(4, MealSlot.DINNER, "Frozen meal")
        leftovers(5)
        recipe(5, MealSlot.DINNER, "Grilled Chicken Marinade")
        note(6, MealSlot.LUNCH, "PB&J or cup noodles")
        eatOut(6, "Date night, eat out")

        val saved = runBlocking { plan.entries(today, today.plusDays(6)) }
        fun at(day: Long, slot: MealSlot) = saved.single { it.date == today.plusDays(day) && it.slot == slot }
        assertEquals(13, saved.size)
        assertTrue(saved.none { it.slot == MealSlot.BREAKFAST })
        assertEquals("Orange Chicken - Costco", at(0, MealSlot.DINNER).recipeId)
        assertEquals(MealEntryType.NOTE to "Chicken Salad", at(1, MealSlot.LUNCH).let { it.type to it.text })
        assertEquals(at(2, MealSlot.DINNER).id, at(3, MealSlot.LUNCH).leftoversFromEntryId)
        assertEquals(MealEntryType.LEFTOVERS, at(5, MealSlot.LUNCH).type)
        assertEquals(null, at(5, MealSlot.LUNCH).leftoversFromEntryId)
        assertEquals(MealEntryType.EAT_OUT to "Date night, eat out", at(6, MealSlot.DINNER).let { it.type to it.text })

        // The grid reads back what was entered (cells announce slot, day and content).
        val lunch3 = hasTestTag(PlanTags.cell(today.plusDays(3), MealSlot.LUNCH))
        compose.onNode(hasTestTag(PlanTags.LIST)).performScrollToNode(lunch3)
        compose.onNode(lunch3 and hasContentDescription(text(R.string.plan_leftovers_from, "Tacos"), substring = true))
            .assertIsDisplayed()
    }

    @Test
    fun editingAnItemChangesItAndRemoveCanBeUndone() {
        recipe(0, MealSlot.DINNER, "Tacos")
        recipe(0, MealSlot.DINNER, "Tortellini") // opens the first item, Tacos, and changes it
        assertEquals(listOf("Tortellini"), runBlocking { plan.entries(today, today) }.map { it.recipeId })

        openSlot(0, MealSlot.DINNER)
        compose.onNodeWithText(text(R.string.slot_editor_remove)).performClick()
        backOnPlan()
        waitFor(hasText(text(R.string.plan_removed, text(R.string.slot_dinner))))
        compose.eventually { runBlocking { plan.entries(today, today) }.isEmpty() }

        compose.onNodeWithText(text(R.string.action_undo)).performClick()
        compose.eventually { runBlocking { plan.entries(today, today) }.isNotEmpty() }
        assertEquals("Tortellini", runBlocking { plan.entries(today, today) }.single().recipeId)
    }

    /** M12: Chili, Cornbread and a "Salad" note in one dinner; reorder, then remove one with undo. */
    @Test
    fun aMealHoldsSeveralItemsThatCanBeMovedAndRemoved() {
        recipe(0, MealSlot.DINNER, "Tacos")
        fun addToDinner() {
            val add = hasTestTag(PlanTags.add(today, MealSlot.DINNER))
            compose.onNode(hasTestTag(PlanTags.LIST)).performScrollToNode(add)
            compose.onNode(add).performClick()
            waitFor(hasTestTag(SlotEditorTags.LIST))
        }
        addToDinner()
        compose.onNode(hasTestTag(SlotEditorTags.LIST)).performScrollToNode(hasText("Tortellini"))
        compose.onNode(hasText("Tortellini") and hasClickAction()).performClick()
        backOnPlan()
        addToDinner()
        pickType(R.string.slot_type_note)
        compose.onNode(hasTestTag(SlotEditorTags.NOTE) and hasSetTextAction()).performTextInput("Salad")
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        backOnPlan()

        fun dinner() = runBlocking { plan.entries(today, today) }.filter { it.slot == MealSlot.DINNER }
        compose.eventually { dinner().size == 3 }
        assertEquals(listOf("Tacos", "Tortellini", null), dinner().map { it.recipeId })
        val salad = dinner().last()
        // Each item has its own line, read with its meal and day.
        compose.onNode(hasTestTag(PlanTags.item(salad.id)) and hasContentDescription("Salad", substring = true)).assertExists()

        // Move the salad up one place from its editor.
        compose.onNode(hasTestTag(PlanTags.LIST)).performScrollToNode(hasTestTag(PlanTags.item(salad.id)))
        compose.onNode(hasTestTag(PlanTags.item(salad.id))).performClick()
        waitFor(hasText(text(R.string.slot_editor_position, 3, 3)))
        compose.onNodeWithTag(SlotEditorTags.MOVE_UP).performClick()
        waitFor(hasText(text(R.string.slot_editor_position, 2, 3)))
        assertEquals(listOf("Tacos", null, "Tortellini"), dinner().map { it.recipeId })

        // Remove it; undo puts it back in its place.
        compose.onNodeWithText(text(R.string.slot_editor_remove)).performClick()
        backOnPlan()
        compose.eventually { dinner().size == 2 }
        compose.onNodeWithText(text(R.string.action_undo)).performClick()
        compose.eventually { dinner().size == 3 }
        assertEquals(listOf("Tacos", null, "Tortellini"), dinner().map { it.recipeId })
    }

    @Test
    fun noteNeedsText() {
        openSlot(0, MealSlot.LUNCH)
        pickType(R.string.slot_type_note)
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        waitFor(hasText(text(R.string.slot_editor_note_required)))
        assertTrue(runBlocking { plan.entries(today, today) }.isEmpty())
    }

    @Test
    fun copyLastWeekFillsEmptySlotsAndCanBeUndone() {
        runBlocking {
            plan.setEntry(MealPlanEntry(today.minusDays(7), MealSlot.DINNER, MealEntryType.RECIPE, recipeId = "Tacos")).getOrThrow()
            plan.setEntry(MealPlanEntry(today.minusDays(6), MealSlot.LUNCH, MealEntryType.NOTE, text = "Soup")).getOrThrow()
            plan.setEntry(MealPlanEntry(today.plusDays(1), MealSlot.LUNCH, MealEntryType.EAT_OUT)).getOrThrow()
        }
        waitFor(hasTestTag(PlanTags.LIST))
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.plan_copy_last_week)).performClick()

        waitFor(hasText(compose.activity.resources.getQuantityString(R.plurals.plan_copied, 1, 1)))
        val week = runBlocking { plan.entries(today, today.plusDays(6)) }
        assertEquals(listOf(MealEntryType.RECIPE, MealEntryType.EAT_OUT), week.map { it.type })

        compose.onNodeWithText(text(R.string.action_undo)).performClick()
        compose.eventually { runBlocking { plan.entries(today, today.plusDays(6)) }.size == 1 }
    }

    @Test
    fun weekNavigation() {
        val nextWeek = text(R.string.plan_next_week)
        waitFor(hasTestTag(PlanTags.cell(today, MealSlot.DINNER)))
        compose.onNodeWithContentDescription(nextWeek).performClick()
        waitFor(hasTestTag(PlanTags.cell(today.plusDays(7), MealSlot.DINNER)))
        compose.onNodeWithText(text(R.string.plan_this_week)).performClick()
        waitFor(hasTestTag(PlanTags.cell(today, MealSlot.DINNER)))
        compose.onNodeWithContentDescription(text(R.string.plan_previous_week)).performClick()
        waitFor(hasTestTag(PlanTags.cell(today.minusDays(7), MealSlot.DINNER)))
    }

    /** Opens tonight's planned Tacos from the plan. */
    private fun openTacos(servings: Int? = null) {
        runBlocking {
            recipes.saveRecipe(Recipe(id = "Tacos", name = "Tacos", servings = 4, directions = listOf("Fill the shells."))).getOrThrow()
            plan.addEntry(MealPlanEntry(today, MealSlot.DINNER, MealEntryType.RECIPE, recipeId = "Tacos", servingsOverride = servings)).getOrThrow()
        }
        val line = hasTestTag(PlanTags.cell(today, MealSlot.DINNER)) and hasContentDescription("Tacos", substring = true)
        waitFor(line)
        compose.onNode(line).performClick()
        waitFor(hasContentDescription(text(R.string.recipe_edit)))
    }

    private fun tab(@StringRes label: Int) = hasText(text(label)) and isSelectable()

    /** M12: the page belongs to the Plan tab; the Recipes tab still opens the list. */
    @Test
    fun aPlannedRecipeOpensItsPageAndTheTabsStillWork() {
        openTacos()
        compose.onNode(tab(R.string.nav_plan)).assertIsSelected()
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        waitFor(hasTestTag(PlanTags.LIST))

        compose.onNode(hasTestTag(PlanTags.cell(today, MealSlot.DINNER))).performClick()
        waitFor(hasContentDescription(text(R.string.recipe_edit)))
        compose.onNode(tab(R.string.nav_recipes)).performClick()
        waitFor(hasText("Easy Pancakes"))
        compose.onNode(tab(R.string.nav_plan)).performClick()
        waitGone(hasText("Easy Pancakes"))
        // The Plan tab keeps its place; Back goes to the week.
        waitFor(hasContentDescription(text(R.string.recipe_edit)))
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        waitFor(hasTestTag(PlanTags.LIST))
    }

    @Test
    fun cookModeFromAPlannedRecipesPageUsesThePlannedServings() {
        openTacos(servings = 8)
        compose.onNodeWithContentDescription(text(R.string.cook_mode_title)).performClick()
        waitFor(hasText(compose.activity.resources.getQuantityString(R.plurals.cook_mode_servings, 8, 8)))
    }

    @Test
    fun deletingFromAPlannedRecipesPageOffersUndoOnTheRecipeList() {
        openTacos()
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.recipe_delete)).performClick()
        waitFor(hasText(text(R.string.action_undo)))
        compose.onNode(tab(R.string.nav_recipes)).assertIsSelected()
        assertEquals(MealEntryType.NOTE, runBlocking { plan.entries(today, today) }.single().type)
        compose.onNodeWithText(text(R.string.action_undo)).performClick()
        compose.eventually { runBlocking { plan.entries(today, today) }.single().recipeId == "Tacos" }
    }

    @Test
    fun aCopyMadeFromAPlannedRecipesPageStaysOnThePlanTab() {
        openTacos()
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.recipe_duplicate)).performClick()
        waitFor(hasText(text(R.string.action_save)))
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        waitFor(tab(R.string.nav_plan))
        compose.onNode(tab(R.string.nav_plan)).assertIsSelected()
        compose.onNode(tab(R.string.nav_recipes)).performClick()
        waitFor(hasText("Easy Pancakes"))
    }
}
