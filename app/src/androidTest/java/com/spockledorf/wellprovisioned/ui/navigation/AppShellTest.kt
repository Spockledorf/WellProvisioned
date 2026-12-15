package com.spockledorf.wellprovisioned.ui.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
public class AppShellTest {

    @get:Rule
    public val composeRule: ComposeContentTestRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun text(id: Int): String = context.getString(id)

    @Before
    public fun setUp() {
        composeRule.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
    }

    @Test
    public fun startsOnPlan() {
        composeRule.onNodeWithText(text(R.string.nav_plan)).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.plan_empty_title)).assertIsDisplayed()
    }

    @Test
    public fun bottomBarSwitchesBetweenTabs() {
        composeRule.onNodeWithText(text(R.string.nav_recipes)).performClick()
        composeRule.onNodeWithText(text(R.string.recipes_empty_title)).assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.nav_shop)).performClick()
        composeRule.onNodeWithText(text(R.string.shop_empty_title)).assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.nav_plan)).performClick()
        composeRule.onNodeWithText(text(R.string.plan_empty_title)).assertIsDisplayed()
    }
}
