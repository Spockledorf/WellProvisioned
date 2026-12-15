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
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingListAggregator
import com.spockledorf.wellprovisioned.ui.navigation.RecipeDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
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

/** One pantry item in the "Cooked it" dialog. Amounts are formatted; null when there is none. */
public data class CookRow(
    val id: String,
    val name: String,
    val used: String?,
    val left: String?,
    val kind: PantryUseKind,
)

/** The "Cooked it: update pantry" dialog. [servings] is null when the recipe does not say. */
public data class CookUiState(
    val servings: Int?,
    val isLoading: Boolean = true,
    val rows: List<CookRow> = emptyList(),
    val selected: Set<String> = emptySet(),
)

public sealed interface RecipeDetailEvent {
    public data class PantryUpdated(val count: Int) : RecipeDetailEvent
    public data object CookFailed : RecipeDetailEvent
}

@HiltViewModel
public class RecipeDetailViewModel @Inject constructor(
    private val recipes: RecipeRepository,
    private val referenceData: ReferenceDataRepository,
    settings: SettingsRepository,
    private val cook: PantryCook,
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

    private val cookState = MutableStateFlow<CookUiState?>(null)

    /** The "Cooked it" dialog, or null when it is closed. */
    public val cookUiState: StateFlow<CookUiState?> = cookState.asStateFlow()

    private val events = Channel<RecipeDetailEvent>(Channel.BUFFERED)
    public val eventFlow: Flow<RecipeDetailEvent> = events.receiveAsFlow()

    private var uses: List<PantryUse> = emptyList()
    private var previewJob: Job? = null
    private var lastUsed: PantryCook.Used? = null

    public fun startCooking() {
        val loaded = uiState.value as? RecipeDetailUiState.Loaded ?: return
        val servings = loaded.recipe.servings?.takeIf { it > 0 }
        cookState.value = CookUiState(servings)
        loadUses(servings)
    }

    public fun changeServings(delta: Int) {
        val current = cookState.value?.servings ?: return
        val servings = (current + delta).coerceIn(1, MAX_SERVINGS)
        if (servings == current) return
        cookState.update { it?.copy(servings = servings, isLoading = true) }
        loadUses(servings)
    }

    public fun toggleCookRow(id: String) {
        cookState.update { state ->
            state?.copy(selected = if (id in state.selected) state.selected - id else state.selected + id)
        }
    }

    public fun cancelCooking() {
        previewJob?.cancel()
        cookState.value = null
    }

    public fun confirmCooking() {
        val state = cookState.value ?: return
        val chosen = uses.filter { it.before.id in state.selected }
        cancelCooking()
        if (chosen.isEmpty()) return
        viewModelScope.launch {
            cook.apply(chosen)
                .onSuccess {
                    lastUsed = it
                    events.send(RecipeDetailEvent.PantryUpdated(it.count))
                }
                .onFailure { events.send(RecipeDetailEvent.CookFailed) }
        }
    }

    public fun undoCooking() {
        val used = lastUsed ?: return
        lastUsed = null
        viewModelScope.launch { runCatching { cook.undo(used) } }
    }

    private fun loadUses(servings: Int?) {
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            cook.preview(recipeId, servings)
                .onSuccess { found ->
                    uses = found
                    cookState.update { state ->
                        state?.copy(
                            isLoading = false,
                            rows = found.map { it.toRow() },
                            selected = found.filter { it.selectedByDefault }.map { it.before.id }.toSet(),
                        )
                    }
                }
                .onFailure { error ->
                    // A newer servings count cancelled this lookup: not a failure.
                    if (error is CancellationException) throw error
                    cookState.value = null
                    events.send(RecipeDetailEvent.CookFailed)
                }
        }
    }

    private fun PantryUse.toRow() = CookRow(
        id = before.id,
        name = before.displayName,
        used = used?.let(QuantityFormatter::format),
        left = after?.amount()?.let(QuantityFormatter::format),
        kind = kind,
    )

    public fun toggleFavorite() {
        val loaded = uiState.value as? RecipeDetailUiState.Loaded ?: return
        viewModelScope.launch { recipes.setFavorite(recipeId, !loaded.recipe.isFavorite) }
    }

    private companion object {
        const val MAX_SERVINGS = 99
    }
}
