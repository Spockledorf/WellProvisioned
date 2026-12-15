package com.spockledorf.wellprovisioned.ui.recipes

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.spockledorf.wellprovisioned.HiltTestActivity
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.data.seed.ReferenceDataSeeder
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M3's "done when": enter the Spinach Feta Pizza recipe by hand, then see it in the list and
 * the detail view. Runs the real app shell, ViewModels and an in-memory database on Robolectric.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class RecipeFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var seeder: ReferenceDataSeeder

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    @Before
    fun setUp() {
        hilt.inject()
        runBlocking { seeder.seedIfNeeded() }
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
        compose.onNodeWithText(text(R.string.nav_recipes)).performClick()
    }

    private fun waitFor(matcher: SemanticsMatcher, useUnmergedTree: Boolean = false) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher, useUnmergedTree).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Also checks the button's label reaches accessibility services (merged tree). */
    private fun addRecipe() {
        waitFor(hasText(text(R.string.recipes_add)) and hasClickAction())
        compose.onNode(hasText(text(R.string.recipes_add)) and hasClickAction()).performClick()
    }

    private fun editor(): SemanticsNodeInteraction = compose.onNode(hasTestTag(EditorTags.LIST))

    /** Scrolls the editor to the field and types into it. */
    private fun type(field: SemanticsMatcher, value: String) {
        editor().performScrollToNode(field)
        compose.onNode(field).performTextInput(value)
    }

    private fun field(label: String) = hasText(label) and hasSetTextAction()

    private fun tagged(tag: String) = hasTestTag(tag) and hasSetTextAction()

    private fun pickUnit(row: Int, menuLabel: String) {
        editor().performScrollToNode(hasTestTag(EditorTags.unit(row)))
        compose.onNode(hasTestTag(EditorTags.unit(row))).performClick()
        // The closed field can show the same label; the open menu's item is the last match.
        compose.onAllNodesWithText(menuLabel).onLast().performScrollTo().performClick()
    }

    private fun detailShows(matcher: SemanticsMatcher) {
        compose.onNode(hasScrollAction()).performScrollToNode(matcher)
        compose.onNode(matcher).assertIsDisplayed()
    }

    private fun clickInEditor(label: String) {
        editor().performScrollToNode(hasText(label))
        compose.onNodeWithText(label).performClick()
    }

    @Test
    fun enterSpinachFetaPizzaByHand() {
        waitFor(hasText(text(R.string.recipes_empty_title)))
        addRecipe()

        // Saving with no name shows the error instead of saving.
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        waitFor(hasText(text(R.string.editor_error_required)))

        type(field(text(R.string.editor_name)), "Spinach Feta Pizza")
        type(field(text(R.string.editor_prep_minutes)), "45")
        type(field(text(R.string.editor_cook_minutes)), "15")
        type(field(text(R.string.editor_servings)), "6")
        type(field(text(R.string.editor_tags)), "pizza, feta")

        type(tagged(EditorTags.amount(0)), "1/2")
        pickUnit(0, "teaspoon (tsp)")
        type(tagged(EditorTags.ingredient(0)), "Salt")

        clickInEditor(text(R.string.editor_add_ingredient))
        type(tagged(EditorTags.amount(1)), "1")
        pickUnit(1, "clove")
        type(tagged(EditorTags.ingredient(1)), "Garlic")
        type(tagged(EditorTags.prep(1)), "minced")

        clickInEditor(text(R.string.editor_add_ingredient))
        type(tagged(EditorTags.amount(2)), "2")
        pickUnit(2, "cup")
        type(tagged(EditorTags.ingredient(2)), "Fresh spinach")

        type(tagged(EditorTags.step(0)), "Make the dough and let it rise.")
        clickInEditor(text(R.string.editor_add_step))
        type(tagged(EditorTags.step(1)), "Top with spinach and feta; bake 35 to 40 minutes.")

        compose.onNodeWithText(text(R.string.action_save)).performClick()

        // Detail view.
        waitFor(hasText("Spinach Feta Pizza"))
        detailShows(hasText("Prep 45 min · Cook 15 min · Serves 6"))
        detailShows(hasText("1/2 tsp"))
        detailShows(hasText("Salt"))
        detailShows(hasText("Garlic, minced"))
        detailShows(hasText("2 cups"))
        detailShows(hasText("Fresh spinach"))
        detailShows(
            hasContentDescription(
                text(R.string.recipe_step_description, 2, "Top with spinach and feta; bake 35 to 40 minutes."),
            ),
        )

        // Back to the list.
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        waitFor(hasText(text(R.string.recipes_search_hint)))
        compose.onNodeWithText("Spinach Feta Pizza").assertIsDisplayed()
        compose.onNodeWithText("#pizza").assertIsDisplayed()
    }

    @Test
    fun deleteThenUndo() {
        addRecipe()
        type(field(text(R.string.editor_name)), "Tacos")
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        waitFor(hasText(text(R.string.recipe_incomplete_hint)))

        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.recipe_delete)).performClick()

        waitFor(hasText(text(R.string.recipes_deleted, "Tacos")))
        waitFor(hasText(text(R.string.recipes_empty_title)))
        compose.onNodeWithText(text(R.string.action_undo)).performClick()
        waitFor(hasText("Tacos"))
    }

    @Test
    fun duplicateOpensAnUnsavedCopy() {
        addRecipe()
        type(field(text(R.string.editor_name)), "Tacos")
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        waitFor(hasText(text(R.string.recipe_incomplete_hint)))

        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.recipe_duplicate)).performClick()
        waitFor(hasText("Tacos (copy)"))
        compose.onNodeWithText(text(R.string.editor_new_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        waitFor(hasText(text(R.string.recipe_incomplete_hint)))
        compose.onNodeWithText("Tacos (copy)").assertIsDisplayed()
    }
}
