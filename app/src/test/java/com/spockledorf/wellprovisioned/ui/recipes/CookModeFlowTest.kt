package com.spockledorf.wellprovisioned.ui.recipes

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.spockledorf.wellprovisioned.HiltTestActivity
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.data.seed.SampleDataLoader
import com.spockledorf.wellprovisioned.data.shopping.ShoppingListGenerator
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.plan.DateRange
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.domain.repository.MealPlanRepository
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.repository.ShoppingListRepository
import com.spockledorf.wellprovisioned.ui.eventually
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.plan.PlanTags
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** M9: cook mode from the Plan tab, scaled to the meal's servings, ending in "Cooked it". */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class CookModeFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    @Inject lateinit var sampleData: SampleDataLoader
    @Inject lateinit var plan: MealPlanRepository
    @Inject lateinit var recipes: RecipeRepository

    private val today = LocalDate.now()

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    @Before
    fun setUp() {
        hilt.inject()
        runBlocking {
            sampleData.load(today)
            // The sample pancakes have no directions; give them two steps.
            val pancakes = recipes.getRecipe(SampleDataLoader.recipeId("Easy Pancakes"))!!
            recipes.saveRecipe(pancakes.copy(directions = listOf("Whisk everything together.", "Cook on a hot griddle."))).getOrThrow()
            plan.clearSlot(today, MealSlot.BREAKFAST)
            plan.setEntry(
                MealPlanEntry(
                    today,
                    MealSlot.BREAKFAST,
                    MealEntryType.RECIPE,
                    recipeId = SampleDataLoader.recipeId("Easy Pancakes"),
                    servingsOverride = 8,
                ),
            ).getOrThrow()
        }
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
        waitFor(hasText(text(R.string.plan_title)))
    }

    @Test
    fun cookModeFromThePlanScalesAndEndsInCookedIt() {
        val edit = PlanTags.edit(runBlocking { plan.entries(today, today).first { it.slot == MealSlot.BREAKFAST } }.id)
        waitFor(hasTestTag(edit))
        compose.onNodeWithTag(edit).performScrollTo().performClick()
        waitFor(hasText(text(R.string.cook_mode_start)) and hasClickAction())
        compose.onNode(hasText(text(R.string.cook_mode_start)) and hasClickAction()).performClick()

        // Pancakes use 1 cup of flour for 4; cook mode shows 2 cups for 8.
        waitFor(hasText(text(R.string.cook_mode_gather)))
        val servings = compose.activity.resources.getQuantityString(R.plurals.cook_mode_servings, 8, 8)
        compose.onNodeWithText(servings).assertExists()
        compose.onNodeWithText("2 cups All-purpose flour", substring = true).performClick()
        // The check goes through the view model, so it shows a moment after the tap.
        waitFor(hasText("2 cups All-purpose flour", substring = true) and isToggleable() and isOn())
        compose.onNode(hasText("2 cups All-purpose flour", substring = true) and isToggleable()).assertIsOn()

        compose.onNodeWithText(text(R.string.cook_mode_begin)).performClick()
        waitFor(hasTestTag(CookModeTags.STEP))
        compose.onNodeWithText(text(R.string.cook_mode_step, 1, 2)).assertExists()
        compose.onNodeWithText("Whisk everything together.").assertExists()
        compose.onNodeWithText(text(R.string.cook_mode_next)).performClick()
        waitFor(hasText(text(R.string.cook_mode_step, 2, 2)))
        compose.onNodeWithText("Cook on a hot griddle.").assertExists()
        // Back goes to step 1; then forward to the end.
        compose.onNodeWithText(text(R.string.cook_mode_back)).performClick()
        waitFor(hasText(text(R.string.cook_mode_step, 1, 2)))
        compose.onNodeWithText(text(R.string.cook_mode_next)).performClick()
        waitFor(hasText(text(R.string.cook_mode_step, 2, 2)))
        compose.onNode(hasText(text(R.string.recipe_cooked_it)) and hasClickAction()).performClick()
        // The "Cooked it" dialog opens for the planned 8 servings.
        waitFor(hasText(text(R.string.cook_servings, 8)))
    }
}
