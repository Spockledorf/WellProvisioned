package com.spockledorf.wellprovisioned.ui.components

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.ui.plan.PlanActions
import com.spockledorf.wellprovisioned.ui.plan.PlanContent
import com.spockledorf.wellprovisioned.ui.plan.PlanUiState
import com.spockledorf.wellprovisioned.ui.recipes.RecipeListActions
import com.spockledorf.wellprovisioned.ui.recipes.RecipeListContent
import com.spockledorf.wellprovisioned.ui.recipes.RecipeListUiState
import com.spockledorf.wellprovisioned.ui.shop.ShopActions
import com.spockledorf.wellprovisioned.ui.shop.ShopContent
import com.spockledorf.wellprovisioned.ui.shop.ShopUiState
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LoadStatesTest {

    @get:Rule
    val compose: ComposeContentTestRule = createComposeRule()

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<android.content.Context>().getString(id)

    @Test
    fun spinnerWaitsBeforeShowing() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WellProvisionedTheme { RecipeListContent(state = RecipeListUiState(), actions = RecipeListActions()) }
        }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithTag(LoadStateTags.LOADING).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithContentDescription(text(R.string.state_loading)).assertExists()
    }

    @Test
    fun recipesShowTheErrorState() {
        compose.setContent {
            WellProvisionedTheme {
                RecipeListContent(state = RecipeListUiState(isLoading = false, loadFailed = true), actions = RecipeListActions())
            }
        }
        compose.onNodeWithText(text(R.string.state_error_title)).assertExists()
        compose.onNodeWithText(text(R.string.recipes_empty_title)).assertDoesNotExist()
    }

    @Test
    fun planShowsTheErrorState() {
        compose.setContent {
            WellProvisionedTheme { PlanContent(state = PlanUiState(isLoading = false, loadFailed = true), actions = PlanActions()) }
        }
        compose.onNodeWithText(text(R.string.state_error_title)).assertExists()
    }

    @Test
    fun shopShowsTheErrorState() {
        compose.setContent {
            WellProvisionedTheme { ShopContent(state = ShopUiState(isLoading = false, loadFailed = true), actions = ShopActions()) }
        }
        compose.onNodeWithText(text(R.string.state_error_title)).assertExists()
        compose.onNodeWithText(text(R.string.shop_empty_title)).assertDoesNotExist()
    }
}
