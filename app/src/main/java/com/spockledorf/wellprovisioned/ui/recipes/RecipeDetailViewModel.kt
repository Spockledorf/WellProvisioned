package com.spockledorf.wellprovisioned.ui.recipes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.spockledorf.wellprovisioned.data.pantry.PantryCook
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import com.spockledorf.wellprovisioned.domain.pantry.PantryUse
import com.spockledorf.wellprovisioned.domain.pantry.PantryUseKind
import com.spockledorf.wellprovisioned.domain.pantry.amount
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.repository.MealPlanRepository
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingListAggregator
import com.spockledorf.wellprovisioned.ui.navigation.RecipeDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One ingredient as shown: "1/2 tsp" "Salt" "minced". */
public data class IngredientLine(
    val amount: String?,
    val name: String,
    val prep: String?,
)

public sealed interface RecipeDetailUiState {
    public data object Loading : RecipeDetailUiState

    /** Deleted, or a stale link. */
    public data object NotFound : RecipeDetailUiState

    /** The recipe could not be read. */
    public data object Failed : RecipeDetailUiState

    public data class Loaded(
        val recipe: Recipe,
        val categoryName: String?,
        val ingredients: List<IngredientLine>,
    ) : RecipeDetailUiState
}

@HiltViewModel
public class RecipeDetailViewModel @Inject constructor(
    private val recipes: RecipeRepository,
    private val referenceData: ReferenceDataRepository,
    private val settings: SettingsRepository,
    private val cook: PantryCook,
    plan: MealPlanRepository,
    clock: Clock,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    public val recipeId: String = savedStateHandle.toRoute<RecipeDetailRoute>().recipeId

    public val uiState: StateFlow<RecipeDetailUiState> = combine(
        recipes.observeRecipe(recipeId),
        referenceData.observeCategories(),
        settings.settings,
    ) { recipe, categories, prefs ->
        // Amounts in the units chosen in Settings (M9): metric converts US volume and weight.
        val units = ShoppingListAggregator(referenceData.unitCatalog(), preferMetric = prefs.unitPreference == UnitPreference.METRIC)
        if (recipe == null) {
            RecipeDetailUiState.NotFound
        } else {
            RecipeDetailUiState.Loaded(
                recipe = recipe,
                categoryName = categories.firstOrNull { it.id == recipe.categoryId }?.name,
                ingredients = recipe.ingredients.map {
                    IngredientLine(
                        amount = it.quantity?.let { quantity -> QuantityFormatter.format(units.inPreferredUnits(QuantityLine(quantity, it.unit))) },
                        name = it.ingredient.name,
                        prep = it.prep,
                    )
                },
            )
        }
    }
        .catch { emit(RecipeDetailUiState.Failed) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(RecipeListViewModel.STOP_TIMEOUT_MS), RecipeDetailUiState.Loading)

    /** "Cooked it: update pantry" (M7). */
    public val cooking: CookSession = CookSession(cook, viewModelScope)

    /** "Add to plan" (M9). */
    public val planning: AddToPlanSession = AddToPlanSession(plan, recipes, settings, clock, viewModelScope)

    public fun startPlanning() {
        val loaded = uiState.value as? RecipeDetailUiState.Loaded ?: return
        planning.start(recipeId, loaded.recipe.servings)
    }

    public fun startCooking() {
        val loaded = uiState.value as? RecipeDetailUiState.Loaded ?: return
        cooking.start(recipeId, loaded.recipe.servings)
    }

    public fun toggleFavorite() {
        val loaded = uiState.value as? RecipeDetailUiState.Loaded ?: return
        viewModelScope.launch { recipes.setFavorite(recipeId, !loaded.recipe.isFavorite) }
    }
}
