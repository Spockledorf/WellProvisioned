package com.spockledorf.wellprovisioned.ui.recipes

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextEquals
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
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.repository.MealPlanRepository
import com.spockledorf.wellprovisioned.ui.eventually
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** M9: "Add to plan" from a recipe page, replacing a planned meal with undo. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class AddToPlanFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    @Inject lateinit var sampleData: SampleDataLoader
    @Inject lateinit var plan: MealPlanRepository

    private val today = LocalDate.now()
    private val tacos = SampleDataLoader.recipeId("Tacos")
    private val pancakes = SampleDataLoader.recipeId("Easy Pancakes")

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun dinnersToday(): List<MealPlanEntry> = runBlocking {
        plan.entries(today, today).filter { it.slot == MealSlot.DINNER }
    }

    private fun dayLabel(date: LocalDate): String {
        val locale = Locale.getDefault()
        return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEMMMd"), locale).format(date)
    }

    @Before
    fun setUp() {
        hilt.inject()
        runBlocking {
            sampleData.load(today)
            // Only tonight's dinner is planned, so the dialog suggests tomorrow.
            plan.deleteEntries(plan.entries(today, today.plusDays(13)).map { it.id })
            plan.setEntry(MealPlanEntry(today, MealSlot.DINNER, MealEntryType.RECIPE, recipeId = tacos)).getOrThrow()
        }
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
        waitFor(hasText(text(R.string.nav_recipes)) and isSelectable())
        compose.onNode(hasText(text(R.string.nav_recipes)) and isSelectable()).performClick()
        waitFor(hasText("Easy Pancakes"))
        compose.onNodeWithText("Easy Pancakes").performScrollTo().performClick()
        waitFor(hasText(text(R.string.recipe_ingredients)))
    }

    @Test
    fun addingToTonightsDinnerKeepsWhatIsThereAndCanBeUndone() {
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.add_to_plan)).performClick()
        waitFor(hasText(dayLabel(today.plusDays(1))))

        compose.onNodeWithContentDescription(text(R.string.add_to_plan_earlier)).performClick()
        compose.onNodeWithTag(AddToPlanTags.DAY).assertTextEquals(dayLabel(today))
        compose.onNodeWithText(text(R.string.add_to_plan_already, "Tacos")).assertExists()
        compose.onNodeWithContentDescription(text(R.string.cook_more)).performClick()
        compose.onNodeWithText(text(R.string.slot_servings, 5)).assertExists()
        compose.onNodeWithText(text(R.string.add_to_plan_add)).performClick()

        // Added after the tacos (M12), at 5 servings.
        compose.eventually { dinnersToday().map { it.recipeId to it.servingsOverride } == listOf(tacos to null, pancakes to 5) }
        waitFor(hasText(text(R.string.action_undo)))
        compose.onNodeWithText(text(R.string.action_undo)).performClick()
        compose.eventually { dinnersToday().map { it.recipeId } == listOf(tacos) }
    }

    @Test
    fun addingToAnEmptyDayUsesTheRecipesServings() {
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.add_to_plan)).performClick()
        waitFor(hasText(dayLabel(today.plusDays(1))))
        compose.onNodeWithText(text(R.string.slot_breakfast)).performClick()
        compose.onNodeWithText(text(R.string.add_to_plan_add)).performClick()
        compose.eventually {
            runBlocking { plan.entries(today.plusDays(1), today.plusDays(1)) }
                .any { it.slot == MealSlot.BREAKFAST && it.recipeId == pancakes && it.servingsOverride == null }
        }
    }
}
