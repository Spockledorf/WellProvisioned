package com.spockledorf.wellprovisioned.ui.recipes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.domain.model.Category
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.recipes.FieldError
import com.spockledorf.wellprovisioned.domain.recipes.IngredientRowForm
import com.spockledorf.wellprovisioned.domain.recipes.RecipeField
import com.spockledorf.wellprovisioned.domain.recipes.RecipeFilter
import com.spockledorf.wellprovisioned.domain.recipes.RecipeForm
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Stateless screen content with hand-made state. */
@RunWith(AndroidJUnit4::class)
class RecipeScreensTest {

    @get:Rule
    val compose: ComposeContentTestRule = createComposeRule()

    private fun text(id: Int, vararg args: Any): String =
        ApplicationProvider.getApplicationContext<android.content.Context>().getString(id, *args)

    private val listState = RecipeListUiState(
        isLoading = false,
        totalCount = 2,
        recipes = listOf(
            RecipeListItem("p", "Spinach Feta Pizza", "Main course", listOf("pizza"), isFavorite = true, isComplete = true),
            RecipeListItem("t", "Tacos", null, emptyList(), isFavorite = false, isComplete = false),
        ),
        categories = listOf(Category("main", "Main course", 1, true)),
        tags = listOf("pizza"),
    )

    @Test
    fun listShowsRecipesAndPassesActions() {
        val clicks = mutableListOf<String>()
        compose.setContent {
            WellProvisionedTheme {
                RecipeListContent(
                    state = listState,
                    actions = RecipeListActions(
                        onQueryChange = { clicks += "query:$it" },
                        onCategorySelected = { clicks += "category:$it" },
                        onTagToggled = { clicks += "tag:$it" },
                        onFavoritesToggled = { clicks += "favorites" },
                        onRecipeClick = { clicks += "open:$it" },
                    ),
                )
            }
        }
        compose.onNodeWithText(text(R.string.recipes_incomplete)).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.recipes_favorite)).assertIsDisplayed()

        compose.onNode(hasText(text(R.string.recipes_search_hint)) and hasSetTextAction()).performTextInput("piz")
        compose.onNodeWithText(text(R.string.recipes_filter_favorites)).performClick()
        compose.onNodeWithText("#pizza").performClick()
        compose.onNode(hasText("Main course") and androidx.compose.ui.test.hasClickAction() and !hasText("Spinach", substring = true))
            .performClick()
        compose.onNodeWithText("Tacos").performClick()

        assertEquals(listOf("query:piz", "favorites", "tag:pizza", "category:main", "open:t"), clicks)
    }

    @Test
    fun filteredToNothingOffersToClearFilters() {
        var cleared = false
        compose.setContent {
            WellProvisionedTheme {
                RecipeListContent(
                    state = listState.copy(recipes = emptyList(), filter = RecipeFilter(query = "soup")),
                    actions = RecipeListActions(onClearFilters = { cleared = true }),
                )
            }
        }
        compose.onNodeWithText(text(R.string.recipes_no_matches_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.recipes_clear_filters)).performClick()
        assertTrue(cleared)
    }

    @Test
    fun detailForADeletedRecipe() {
        compose.setContent {
            WellProvisionedTheme { RecipeDetailContent(RecipeDetailUiState.NotFound, RecipeDetailActions()) }
        }
        compose.onNodeWithText(text(R.string.recipe_not_found)).assertIsDisplayed()
    }

    @Test
    fun aSourceLinkOpensAndOtherSourcesArePlainText() {
        val opened = mutableListOf<String>()
        var source by mutableStateOf("www.example.com/chili")
        compose.setContent {
            WellProvisionedTheme {
                RecipeDetailContent(
                    state = RecipeDetailUiState.Loaded(Recipe(id = "1", name = "Chili", sourceUrl = source), null, emptyList()),
                    actions = RecipeDetailActions(onOpenLink = { opened += it }),
                )
            }
        }
        compose.onNodeWithText("www.example.com/chili").performScrollTo().performClick()
        assertEquals(listOf("https://www.example.com/chili"), opened)
        source = "Grandma's cookbook"
        compose.onNodeWithText("Grandma's cookbook").assertHasNoClickAction()
    }

    @Test
    fun detailMenuOffersDuplicateWithTheName() {
        var copied: String? = null
        compose.setContent {
            WellProvisionedTheme {
                RecipeDetailContent(
                    RecipeDetailUiState.Loaded(Recipe(id = "t", name = "Tacos"), null, emptyList()),
                    RecipeDetailActions(onDuplicate = { copied = it }),
                )
            }
        }
        compose.onNodeWithText(text(R.string.recipe_no_ingredients)).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.recipe_duplicate)).performClick()
        assertEquals("Tacos", copied)
    }

    @Test
    fun editorShowsFieldErrors() {
        val row = IngredientRowForm(quantity = "lots", name = "Salt")
        compose.setContent {
            WellProvisionedTheme {
                RecipeEditorContent(
                    state = RecipeEditorUiState(
                        isLoading = false,
                        form = RecipeForm(name = "", ingredients = listOf(row)),
                        errors = mapOf(
                            RecipeField.Name to FieldError.REQUIRED,
                            RecipeField.IngredientQuantity(row.key) to FieldError.NOT_AN_AMOUNT,
                        ),
                    ),
                    onFormChange = {},
                    onSave = {},
                    onClose = {},
                )
            }
        }
        compose.onNodeWithText(text(R.string.editor_error_required)).assertIsDisplayed()
        compose.onNode(hasTestTag(EditorTags.LIST)).performScrollToNode(hasText(text(R.string.editor_error_amount)))
        compose.onNodeWithText(text(R.string.editor_error_amount)).assertIsDisplayed()
    }

    @Test
    fun closingWithChangesAsksFirst() {
        var closed = false
        compose.setContent {
            WellProvisionedTheme {
                RecipeEditorContent(
                    state = RecipeEditorUiState(isLoading = false, form = RecipeForm(name = "Soup"), hasChanges = true),
                    onFormChange = {},
                    onSave = {},
                    onClose = { closed = true },
                )
            }
        }
        compose.onNodeWithContentDescription(text(R.string.editor_close)).performClick()
        compose.onNodeWithText(text(R.string.editor_discard_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.editor_keep_editing)).performClick()
        assertTrue(!closed)

        compose.onNodeWithContentDescription(text(R.string.editor_close)).performClick()
        compose.onNodeWithText(text(R.string.editor_discard)).performClick()
        assertTrue(closed)
    }
}
