package com.spockledorf.wellprovisioned.ui.recipes

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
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
import com.spockledorf.wellprovisioned.domain.model.PantryItem
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import com.spockledorf.wellprovisioned.domain.repository.PantryRepository
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import com.spockledorf.wellprovisioned.ui.eventually
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Recipe page: "Cooked it: update pantry" (docs/PLAN.md, M7). */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
// Robolectric's default size, as for the other pantry dialog (see PantryFlowTest).
@Config(application = HiltTestApplication::class)
class CookedItFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    @Inject lateinit var sampleData: SampleDataLoader
    @Inject lateinit var pantry: PantryRepository
    @Inject lateinit var referenceData: ReferenceDataRepository

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun amount(name: String): Double? = runBlocking { pantry.items().firstOrNull { it.displayName == name }?.quantity }

    private fun near(expected: Double, actual: Double?) = actual != null && abs(expected - actual) < 1e-3

    @Before
    fun setUp() {
        hilt.inject()
        runBlocking {
            sampleData.load(WeekStart.Today.weekContaining(LocalDate.now()).start)
            val cup = referenceData.unitCatalog().byId("cup")
            pantry.save(PantryItem(id = "flour", key = "", displayName = "All-purpose flour", quantity = 3.0, unit = cup)).getOrThrow()
            pantry.save(PantryItem(id = "milk", key = "", displayName = "Milk", quantity = 1.0, unit = cup)).getOrThrow()
            pantry.save(PantryItem(id = "oil", key = "", displayName = "Oil")).getOrThrow()
        }
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
        waitFor(hasText(text(R.string.nav_recipes)) and isSelectable())
        compose.onNode(hasText(text(R.string.nav_recipes)) and isSelectable()).performClick()
        waitFor(hasText("Easy Pancakes"))
        compose.onNodeWithText("Easy Pancakes").performScrollTo().performClick()
        waitFor(hasText(text(R.string.recipe_ingredients)))
    }

    @Test
    fun cookingTakesWhatWasUsedOutOfThePantryWithUndo() {
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.recipe_cooked_it)).performClick()
        waitFor(hasText(text(R.string.cook_left, "1 cup", "2 cups")))

        // Pancakes serve 4; cooking 8 uses 2 cups of flour and all the milk.
        compose.onNodeWithText(text(R.string.cook_servings, 4)).assertExists()
        repeat(4) { compose.onNodeWithContentDescription(text(R.string.cook_more)).performClick() }
        waitFor(hasText(text(R.string.cook_left, "2 cups", "1 cup")))
        compose.onNodeWithText(text(R.string.cook_used_up_amount, "2 cups")).assertExists()
        // Oil's amount is unknown: offered, not ticked.
        compose.onNodeWithTag(CookTags.row("oil")).performScrollTo().assertIsOff()
        compose.onNodeWithTag(CookTags.row("flour")).assertIsOn()

        // The title and the button both say "Update pantry".
        compose.onNode(hasText(text(R.string.cook_confirm)) and hasClickAction()).performClick()
        compose.eventually { near(1.0, amount("All-purpose flour")) && amount("Milk") == null }
        compose.eventually { runBlocking { pantry.items().any { it.displayName == "Oil" } } }

        waitFor(hasText(compose.activity.resources.getQuantityString(R.plurals.cook_updated, 2, 2)))
        compose.onNodeWithText(text(R.string.action_undo)).performClick()
        compose.eventually { near(3.0, amount("All-purpose flour")) && near(1.0, amount("Milk")) }
    }
}
