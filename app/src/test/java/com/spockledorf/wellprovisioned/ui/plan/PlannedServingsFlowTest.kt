package com.spockledorf.wellprovisioned.ui.plan

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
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
import com.spockledorf.wellprovisioned.domain.repository.ShoppingListRepository
import com.spockledorf.wellprovisioned.ui.eventually
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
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

/** M9: servings per planned meal, set in the slot editor; the list scales with them. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp")
class PlannedServingsFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    @Inject lateinit var sampleData: SampleDataLoader
    @Inject lateinit var plan: MealPlanRepository
    @Inject lateinit var generator: ShoppingListGenerator
    @Inject lateinit var shopping: ShoppingListRepository

    private val today = LocalDate.now()

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun breakfast() = runBlocking { plan.entries(today, today).first { it.slot == MealSlot.BREAKFAST } }

    @Before
    fun setUp() {
        hilt.inject()
        runBlocking {
            sampleData.load(today)
            plan.clearSlot(today, MealSlot.BREAKFAST)
            plan.setEntry(MealPlanEntry(today, MealSlot.BREAKFAST, MealEntryType.RECIPE, recipeId = SampleDataLoader.recipeId("Easy Pancakes")))
                .getOrThrow()
        }
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
        waitFor(hasText(text(R.string.plan_title)))
    }

    @Test
    fun cookingForEightDoublesTheList() {
        waitFor(hasTestTag(PlanTags.cell(today, MealSlot.BREAKFAST)))
        compose.onNodeWithTag(PlanTags.cell(today, MealSlot.BREAKFAST)).performScrollTo().performClick()
        waitFor(hasText(text(R.string.slot_servings, 4)))
        repeat(4) { compose.onNodeWithContentDescription(text(R.string.cook_more)).performClick() }
        waitFor(hasText(text(R.string.slot_servings, 8)))
        compose.onNodeWithText(text(R.string.slot_servings_recipe, 4)).assertExists()
        compose.eventually { breakfast().servingsOverride == 8 }

        // The plan shows the servings.
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        waitFor(hasContentDescription(compose.activity.resources.getQuantityString(R.plurals.plan_recipe_servings, 8, "Easy Pancakes", 8), substring = true))

        // Pancakes use 1 cup of flour for 4; for 8 the list asks for 2 cups (unless other
        // meals this week use flour too, so compare with the same week planned for 4).
        val week = DateRange(today, today.plusDays(6))
        fun flour(): String = runBlocking {
            generator.generate(week).getOrThrow()
            val list = shopping.observeCurrentList().first()!!
            shopping.items(list.id).first { it.displayName == "All-purpose flour" }.lines.joinToString { QuantityFormatter.format(it) }
        }
        val forEight = flour()
        runBlocking { plan.setEntry(breakfast().copy(servingsOverride = null)).getOrThrow() }
        val forFour = flour()
        val cups = { s: String -> s.substringBefore(" cup").let { n -> n.split(" ").sumOf { part -> if ("/" in part) part.split("/").let { it[0].toDouble() / it[1].toDouble() } else part.toDouble() } } }
        assertEquals("for 4: $forFour, for 8: $forEight", cups(forFour) + 1.0, cups(forEight), 1e-6)
    }
}
