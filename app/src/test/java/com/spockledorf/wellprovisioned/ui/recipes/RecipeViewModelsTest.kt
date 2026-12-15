package com.spockledorf.wellprovisioned.ui.recipes

import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.spockledorf.wellprovisioned.data.importer.RecipeImporter
import com.spockledorf.wellprovisioned.data.repo.RepositoryTest
import com.spockledorf.wellprovisioned.data.repo.RoomRecipeRepository
import com.spockledorf.wellprovisioned.data.repo.RoomReferenceDataRepository
import com.spockledorf.wellprovisioned.domain.SeedUnits
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.RecipeSummary
import com.spockledorf.wellprovisioned.domain.recipes.RecipeField
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class RecipeViewModelsTest : RepositoryTest() {

    private val recipes by lazy { RoomRecipeRepository(db, clock) }
    private val reference by lazy { RoomReferenceDataRepository(db.referenceDataDao()) }

    @Before
    fun mainDispatcher() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    private fun editor(vararg args: Pair<String, Any?>) =
        RecipeEditorViewModel(recipes, reference, importer, SavedStateHandle(mapOf(*args)))

    /** These tests never import, so the network is never asked. */
    private val importer by lazy { RecipeImporter(reference) { error("no network in this test") } }

    /** Waits for the editor to finish loading its recipe. */
    private suspend fun RecipeEditorViewModel.loaded() = uiState.first { !it.isLoading }

    @Test
    fun editingKeepsTheIdAndSaves() = runTest {
        recipes.saveRecipe(Recipe(id = "tacos", name = "Tacos", servings = 4)).getOrThrow()
        val vm = editor("recipeId" to "tacos")
        val start = vm.loaded()
        assertFalse(start.isNew)
        assertEquals("4", start.form.servings)
        assertFalse(start.hasChanges)

        vm.onFormChange { it.copy(servings = "6") }
        assertTrue(vm.uiState.value.hasChanges)
        vm.eventFlow.test {
            vm.save()
            assertEquals(RecipeEditorEvent.Saved("tacos", wasNew = false), awaitItem())
        }
        assertEquals(6, recipes.getRecipe("tacos")!!.servings)
    }

    @Test
    fun errorsShowAfterSaveAndClearAsTheUserFixesThem() = runTest {
        val vm = editor()
        vm.loaded()
        vm.onFormChange { it.copy(servings = "two") }
        assertTrue(vm.uiState.value.errors.isEmpty()) // not before the first save

        vm.eventFlow.test {
            vm.save()
            assertEquals(RecipeEditorEvent.FixErrors, awaitItem())
        }
        assertEquals(setOf(RecipeField.Name, RecipeField.Servings), vm.uiState.value.errors.keys)

        vm.onFormChange { it.copy(name = "Soup") }
        assertEquals(setOf(RecipeField.Servings), vm.uiState.value.errors.keys)
    }

    @Test
    fun copyStartsAsANewRecipe() = runTest {
        recipes.saveRecipe(Recipe(id = "tacos", name = "Tacos", directions = listOf("Fry."))).getOrThrow()
        val vm = editor("copyOfId" to "tacos", "copyName" to "Tacos (copy)")
        val start = vm.loaded()
        assertTrue(start.isNew)
        assertEquals("Tacos (copy)", start.form.name)

        vm.eventFlow.test {
            vm.save()
            val saved = awaitItem() as RecipeEditorEvent.Saved
            assertTrue(saved.wasNew)
            assertTrue(saved.recipeId != "tacos")
        }
        assertEquals(2, recipes.observeRecipeSummaries().first().size)
    }

    @Test
    fun pickerUnitsAreOrderedAndLeaveOutPlainCounts() {
        val ids = RecipeEditorViewModel.pickerUnits(SeedUnits.catalog.all.shuffled()).map { it.id }
        assertEquals(
            listOf(
                "tsp", "tbsp", "floz", "cup", "ml", "l",
                "oz", "lb", "g", "kg",
                "box", "bunch", "can", "clove", "pkg", "pinch", "sprig",
                "small", "medium", "large",
            ),
            ids,
        )
    }

    @Test
    fun listFiltersAndUndoesDeletes() = runTest {
        recipes.saveRecipe(Recipe(id = "tacos", name = "Tacos")).getOrThrow()
        recipes.saveRecipe(Recipe(id = "pizza", name = "Pizza", tags = listOf("cheese"))).getOrThrow()
        val vm = RecipeListViewModel(recipes, reference)

        vm.uiState.test {
            assertEquals(listOf("Pizza", "Tacos"), awaitLoaded().recipes.map { it.name })
            vm.onTagToggled("CHEESE")
            assertEquals(listOf("Pizza"), awaitItem().recipes.map { it.name })
            vm.onClearFilters()
            assertEquals(2, awaitItem().recipes.size)
            cancelAndIgnoreRemainingEvents()
        }

        vm.eventFlow.test {
            vm.delete("tacos")
            assertEquals(RecipeListEvent.Deleted("Tacos"), awaitItem())
        }
        assertEquals(null, recipes.getRecipe("tacos"))
        vm.undoDelete()
        assertEquals("Tacos", recipes.observeRecipe("tacos").first { it != null }!!.name)
    }

    @Test
    fun aReadFailureShowsTheErrorState() = runTest {
        val broken = object : RecipeRepository by recipes {
            override fun observeRecipeSummaries(): Flow<List<RecipeSummary>> = flow { throw IOException("disk") }
        }
        val state = RecipeListViewModel(broken, reference).uiState.first { !it.isLoading }
        assertTrue(state.loadFailed)
    }

    private suspend fun app.cash.turbine.ReceiveTurbine<RecipeListUiState>.awaitLoaded(): RecipeListUiState {
        var item = awaitItem()
        while (item.isLoading) item = awaitItem()
        return item
    }
}
