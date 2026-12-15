package com.spockledorf.wellprovisioned.ui.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.spockledorf.wellprovisioned.HiltTestActivity
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The bottom-bar shell, on Robolectric with Hilt and an in-memory database. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class AppShellTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    private fun text(id: Int): String = compose.activity.getString(id)

    @Before
    fun setUp() {
        hilt.inject()
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
    }

    private fun waitForText(value: String) {
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(value)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun startsOnPlan() {
        // The screen title says "Plan" too; the tab is the selectable one.
        compose.onNode(hasText(text(R.string.nav_plan)) and isSelectable()).assertIsSelected()
        compose.onNodeWithContentDescription(text(R.string.plan_next_week)).assertIsDisplayed()
    }

    @Test
    fun bottomBarSwitchesBetweenTabs() {
        compose.onNodeWithText(text(R.string.nav_recipes)).performClick()
        waitForText(text(R.string.recipes_empty_title))
        // The screen title says "Recipes" too; the tab is the selectable one.
        compose.onNode(hasText(text(R.string.nav_recipes)) and isSelectable()).assertIsSelected()

        compose.onNodeWithText(text(R.string.nav_shop)).performClick()
        waitForText(text(R.string.shop_empty_title))
        compose.onNodeWithText(text(R.string.shop_empty_title)).assertIsDisplayed()

        compose.onNode(hasText(text(R.string.nav_plan)) and isSelectable()).performClick()
        compose.onNodeWithContentDescription(text(R.string.plan_next_week)).assertIsDisplayed()
    }
}
