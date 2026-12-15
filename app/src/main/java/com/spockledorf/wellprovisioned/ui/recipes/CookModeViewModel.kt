package com.spockledorf.wellprovisioned.ui.recipes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.spockledorf.wellprovisioned.data.pantry.PantryCook
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingListAggregator
import com.spockledorf.wellprovisioned.ui.navigation.CookModeRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** One ingredient in cook mode, scaled to the servings being cooked. */
public data class CookModeIngredient(val id: String, val amount: String?, val name: String, val prep: String?)

public sealed interface CookModeUiState {
    public data object Loading : CookModeUiState
    public data object NotFound : CookModeUiState

    /**
     * Page 0 is the ingredient checklist; pages 1 to [steps].size are the steps, one at a time.
     * [servings] is null when the recipe does not say how many it serves (nothing is scaled).
     */
    public data class Loaded(
        val name: String,
        val servings: Int?,
        val ingredients: List<CookModeIngredient>,
        val steps: List<String>,
        val page: Int,
        val checked: Set<String>,
    ) : CookModeUiState {
        val lastPage: Int get() = steps.size
    }
}

/** Cook mode (M9): ingredients scaled and ticked off, then the steps one at a time. */
@HiltViewModel
public class CookModeViewModel @Inject constructor(
    recipes: RecipeRepository,
    referenceData: ReferenceDataRepository,
    settings: SettingsRepository,
    cook: PantryCook,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<CookModeRoute>()
    public val recipeId: String = route.recipeId

    private val page = MutableStateFlow(0)
    private val checked = MutableStateFlow<Set<String>>(emptySet())
    private var servings: Int? = null

    /** "Cooked it: update pantry" at the end. */
    public val cooking: CookSession = CookSession(cook, viewModelScope)

    public val uiState: StateFlow<CookModeUiState> = combine(
        recipes.observeRecipe(recipeId),
        settings.settings,
        page,
        checked,
    ) { recipe, prefs, page, checked ->
        if (recipe == null) return@combine CookModeUiState.NotFound
        val own = recipe.servings?.takeIf { it > 0 }
        val wanted = route.servings.takeIf { it > 0 } ?: own
        servings = wanted
        val factor = if (own != null && wanted != null) wanted.toDouble() / own else 1.0
        val units = ShoppingListAggregator(referenceData.unitCatalog(), preferMetric = prefs.unitPreference == UnitPreference.METRIC)
        val steps = recipe.directions.filter { it.isNotBlank() }
        CookModeUiState.Loaded(
            name = recipe.name,
            servings = wanted,
            ingredients = recipe.ingredients.map {
                CookModeIngredient(
                    id = it.id,
                    amount = it.quantity?.let { q -> QuantityFormatter.format(units.inPreferredUnits(QuantityLine(q * factor, it.unit))) },
                    name = it.ingredient.name,
                    prep = it.prep,
                )
            },
            steps = steps,
            page = page.coerceIn(0, steps.size),
            checked = checked,
        )
    }
        .catch { emit(CookModeUiState.NotFound) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(RecipeListViewModel.STOP_TIMEOUT_MS), CookModeUiState.Loading)

    public fun toggle(id: String) {
        checked.update { if (id in it) it - id else it + id }
    }

    public fun next() {
        val loaded = uiState.value as? CookModeUiState.Loaded ?: return
        page.value = (loaded.page + 1).coerceAtMost(loaded.lastPage)
    }

    public fun previous() {
        page.update { (it - 1).coerceAtLeast(0) }
    }

    public fun finish() {
        cooking.start(recipeId, servings)
    }
}
