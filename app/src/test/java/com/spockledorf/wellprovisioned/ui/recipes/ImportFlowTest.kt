package com.spockledorf.wellprovisioned.ui.recipes

import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.spockledorf.wellprovisioned.HiltTestActivity
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.data.importer.FetchResult
import com.spockledorf.wellprovisioned.data.importer.RecipeFetcher
import com.spockledorf.wellprovisioned.data.seed.ReferenceDataSeeder
import com.spockledorf.wellprovisioned.di.NetworkModule
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.ui.eventually
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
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

/**
 * M9's import "done when": pasted text and a saved recipe page (a fixture: no network here) both
 * become a reviewable recipe; with no connection the link import fails gracefully.
 */
@HiltAndroidTest
@UninstallModules(NetworkModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class ImportFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    /** Stands in for the network: the saved page, or no connection. */
    private class FakeFetcher : RecipeFetcher {
        var online = true
        val asked = mutableListOf<String>()

        override suspend fun fetch(link: String): FetchResult {
            asked += link
            if (!online) return FetchResult.NoConnection
            val html = checkNotNull(javaClass.getResource("/import/recipe_page.html")).readText()
            return FetchResult.Page(html, link)
        }
    }

    @BindValue
    @JvmField
    val fetcher: RecipeFetcher = FakeFetcher()

    @Inject lateinit var recipes: RecipeRepository
    @Inject lateinit var seeder: ReferenceDataSeeder

    private val fake get() = fetcher as FakeFetcher

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun ingredient(index: Int): SemanticsNodeInteraction {
        compose.onNodeWithTag(EditorTags.LIST).performScrollToNode(hasTestTag(EditorTags.ingredient(index)))
        return compose.onNodeWithTag(EditorTags.ingredient(index))
    }

    private fun recipeNames() = runBlocking { recipes.observeRecipeSummaries().first().map { it.name } }

    @Before
    fun setUp() {
        hilt.inject()
        // The app seeds its units at launch; the test application does not.
        runBlocking { seeder.seedIfNeeded() }
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
        waitFor(hasText(text(R.string.nav_recipes)) and isSelectable())
        compose.onNode(hasText(text(R.string.nav_recipes)) and isSelectable()).performClick()
        waitFor(hasText(text(R.string.recipes_title)))
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.import_title)).performClick()
        waitFor(hasText(text(R.string.import_text_heading)))
    }

    @Test
    fun pastedTextBecomesARecipeToReviewAndSave() {
        compose.onNodeWithTag(ImportTags.TEXT).performTextInput(
            "Banana Bread\nServes 8\nIngredients\n3 ripe bananas, mashed\n1 1/2 cups flour\nDirections\n1. Mix.\n2. Bake 1 hour.",
        )
        compose.onNodeWithText(text(R.string.import_text_button)).performScrollTo().performClick()

        // The editor opens with the draft; nothing is saved until Save.
        waitFor(hasText("Banana Bread") and hasSetTextAction())
        assertEquals(emptyList<String>(), recipeNames())
        ingredient(0).assertTextContains("ripe bananas")
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        compose.eventually { recipeNames() == listOf("Banana Bread") }
        val saved = runBlocking { recipes.getRecipe(recipes.observeRecipeSummaries().first().single().id)!! }
        assertEquals(8, saved.servings)
        assertEquals(listOf("Mix.", "Bake 1 hour."), saved.directions)
        assertEquals(listOf<String>(), fake.asked) // pasting never touches the network
    }

    @Test
    fun aRecipePageLinkBecomesARecipeToReview() {
        compose.onNodeWithTag(ImportTags.LINK).performScrollTo().performTextInput("https://example.com/chili")
        compose.onNodeWithText(text(R.string.import_link_button)).performScrollTo().performClick()
        waitFor(hasText("Weeknight Chili & Cornbread") and hasSetTextAction())
        assertEquals(listOf("https://example.com/chili"), fake.asked)
        ingredient(0).assertTextContains("ground beef")
        ingredient(0).assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("ground beef")))
    }

    @Test
    fun withoutAConnectionTheLinkImportSaysSoAndSuggestsPasting() {
        fake.online = false
        compose.onNodeWithTag(ImportTags.LINK).performScrollTo().performTextInput("https://example.com/chili")
        compose.onNodeWithText(text(R.string.import_link_button)).performScrollTo().performClick()
        waitFor(hasText(text(R.string.import_no_connection)))
        // Still on the import screen, with the link kept; nothing was saved.
        compose.onNode(hasText("https://example.com/chili") and hasSetTextAction()).assertExists()
        assertEquals(emptyList<String>(), recipeNames())

        // Pasting still works offline.
        compose.onNodeWithTag(ImportTags.TEXT).performScrollTo().performTextInput("Toast\nIngredients\n2 slices bread\nSteps\nToast it.")
        compose.onNodeWithText(text(R.string.import_text_button)).performScrollTo().performClick()
        waitFor(hasText("Toast") and hasSetTextAction())
    }
}
