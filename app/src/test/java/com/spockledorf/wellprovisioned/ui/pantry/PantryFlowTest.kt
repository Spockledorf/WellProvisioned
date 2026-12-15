package com.spockledorf.wellprovisioned.ui.pantry

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.spockledorf.wellprovisioned.HiltTestActivity
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.data.seed.SampleDataLoader
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import com.spockledorf.wellprovisioned.domain.repository.PantryRepository
import com.spockledorf.wellprovisioned.ui.eventually
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
// Robolectric's default screen size: at the phone size the other flow tests use (w411dp-h891dp),
// Robolectric never settles a dialog holding a text field or a switch (the app is fine on a device).
@Config(application = HiltTestApplication::class)
class PantryFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    @Inject lateinit var sampleData: SampleDataLoader
    @Inject lateinit var pantry: PantryRepository

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun inDialog(label: String) = hasText(label) and hasAnyAncestor(isDialog())

    @Before
    fun setUp() {
        hilt.inject()
        // Reference data (units, aisles) and ingredients with their aisles.
        runBlocking { sampleData.load(WeekStart.Today.weekContaining(LocalDate.now()).start) }
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
        waitFor(hasText(text(R.string.nav_pantry)) and isSelectable())
        compose.onNode(hasText(text(R.string.nav_pantry)) and isSelectable()).performClick()
        waitFor(hasText(text(R.string.pantry_empty_title)))
    }

    @Test
    fun addEditAndDeleteAPantryItem() {
        // Add: a bad amount is caught, then 1 1/2 cups.
        compose.onNodeWithText(text(R.string.pantry_add)).performClick()
        waitFor(inDialog(text(R.string.pantry_name)))
        compose.onNode(inDialog(text(R.string.pantry_name))).performTextInput("All-purpose flour")
        compose.onNode(inDialog(text(R.string.pantry_amount))).performTextInput("lots")
        compose.onNodeWithText(text(R.string.pantry_save)).performClick()
        compose.onNodeWithText(text(R.string.pantry_amount_invalid)).assertExists()
        compose.onNode(inDialog(text(R.string.pantry_amount))).performTextReplacement("1 1/2")
        compose.onNodeWithText(text(R.string.pantry_unit_button, text(R.string.editor_unit_none))).performScrollTo().performClick()
        waitFor(hasText("cup"))
        compose.onAllNodesWithText("cup").onLast().performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.pantry_save)).performClick()

        // Grouped under the ingredient's aisle, with its amount.
        waitFor(hasText("1 1/2 cups"))
        compose.onNodeWithText("Baking & Spices").assertExists()
        compose.eventually { runBlocking { pantry.items() }.singleOrNull()?.quantity == 1.5 }

        // Edit: make it a staple.
        compose.onNodeWithTag(PantryTags.item("all purpose flour")).performClick()
        waitFor(hasText(text(R.string.pantry_dialog_edit)))
        compose.onNode(inDialog(text(R.string.pantry_always_have))).performClick()
        compose.onNodeWithText(text(R.string.pantry_save)).performClick()
        waitFor(hasText(text(R.string.pantry_always_have)))
        compose.eventually { runBlocking { pantry.items() }.single().alwaysHave }

        // Delete, then undo.
        compose.onNodeWithContentDescription(text(R.string.pantry_delete, "All-purpose flour")).performClick()
        waitFor(hasText(text(R.string.pantry_deleted, "All-purpose flour")))
        compose.eventually { runBlocking { pantry.items() }.isEmpty() }
        compose.onNodeWithText(text(R.string.action_undo)).performClick()
        waitFor(hasText("All-purpose flour"))
        compose.eventually { runBlocking { pantry.items() }.size == 1 }
        assertEquals("All-purpose flour", runBlocking { pantry.items() }.single().displayName)
    }
}
