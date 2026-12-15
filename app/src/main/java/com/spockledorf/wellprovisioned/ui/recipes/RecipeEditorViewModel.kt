package com.spockledorf.wellprovisioned.ui.recipes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.spockledorf.wellprovisioned.data.importer.RecipeImporter
import com.spockledorf.wellprovisioned.domain.model.Category
import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
import com.spockledorf.wellprovisioned.domain.recipes.FieldError
import com.spockledorf.wellprovisioned.domain.recipes.RecipeField
import com.spockledorf.wellprovisioned.domain.recipes.RecipeForm
import com.spockledorf.wellprovisioned.domain.recipes.RecipeFormResult
import com.spockledorf.wellprovisioned.domain.recipes.toCopyForm
import com.spockledorf.wellprovisioned.domain.recipes.toForm
import com.spockledorf.wellprovisioned.domain.recipes.validate
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import com.spockledorf.wellprovisioned.ui.navigation.RecipeEditorRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

public data class RecipeEditorUiState(
    val isLoading: Boolean = true,
    /** False when editing a saved recipe; a copy is new. */
    val isNew: Boolean = true,
    val form: RecipeForm = RecipeForm(),
    /** Shown only after the first save attempt, then kept up to date as the user types. */
    val errors: Map<RecipeField, FieldError> = emptyMap(),
    val units: List<UnitDef> = emptyList(),
    val categories: List<Category> = emptyList(),
    val isSaving: Boolean = false,
    val hasChanges: Boolean = false,
)

public sealed interface RecipeEditorEvent {
    public data class Saved(val recipeId: String, val wasNew: Boolean) : RecipeEditorEvent

    public data object FixErrors : RecipeEditorEvent

    public data object SaveFailed : RecipeEditorEvent
}

@HiltViewModel
public class RecipeEditorViewModel @Inject constructor(
    private val recipes: RecipeRepository,
    private val referenceData: ReferenceDataRepository,
    private val importer: RecipeImporter,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<RecipeEditorRoute>()
    private val state = MutableStateFlow(RecipeEditorUiState())
    private val events = Channel<RecipeEditorEvent>(Channel.BUFFERED)
    private var initialForm = RecipeForm()
    private var showErrors = false
    private var catalog: UnitCatalog? = null

    public val uiState: StateFlow<RecipeEditorUiState> = state.asStateFlow()
    public val eventFlow: Flow<RecipeEditorEvent> = events.receiveAsFlow()

    init {
        viewModelScope.launch {
            val form = when {
                route.recipeId != null -> recipes.getRecipe(route.recipeId)?.toForm()
                route.copyOfId != null ->
                    recipes.getRecipe(route.copyOfId)?.let { it.toCopyForm(route.copyName ?: it.name) }
                route.fromImport -> importer.takeDraft()
                else -> null
            } ?: RecipeForm()
            // An imported draft counts as unsaved changes, so leaving asks first.
            initialForm = if (route.fromImport) RecipeForm() else form
            catalog = referenceData.unitCatalog()
            state.update { it.copy(isLoading = false, isNew = form.id.isBlank(), form = form, hasChanges = form != initialForm) }
        }
        viewModelScope.launch {
            combine(referenceData.observeUnits(), referenceData.observeCategories(), ::Pair)
                .collect { (units, categories) ->
                    state.update { it.copy(units = pickerUnits(units), categories = categories) }
                }
        }
    }

    /** Applies an edit, such as a typed character or a moved row. */
    public fun onFormChange(change: (RecipeForm) -> RecipeForm) {
        state.update { current ->
            val form = change(current.form)
            current.copy(form = form, hasChanges = form != initialForm, errors = errorsFor(form))
        }
    }

    public fun save() {
        val current = state.value
        if (current.isLoading || current.isSaving) return
        viewModelScope.launch {
            val units = catalog ?: referenceData.unitCatalog().also { catalog = it }
            when (val result = current.form.validate(units)) {
                is RecipeFormResult.Invalid -> {
                    showErrors = true
                    state.update { it.copy(errors = result.errors) }
                    events.send(RecipeEditorEvent.FixErrors)
                }
                is RecipeFormResult.Valid -> {
                    state.update { it.copy(isSaving = true, errors = emptyMap()) }
                    recipes.saveRecipe(result.recipe)
                        .onSuccess { id ->
                            initialForm = state.value.form
                            state.update { it.copy(isSaving = false, hasChanges = false) }
                            events.send(RecipeEditorEvent.Saved(id, wasNew = current.isNew))
                        }
                        .onFailure {
                            state.update { it.copy(isSaving = false) }
                            events.send(RecipeEditorEvent.SaveFailed)
                        }
                }
            }
        }
    }

    internal companion object {
        private val DIMENSION_ORDER = listOf(Dimension.VOLUME, Dimension.WEIGHT, Dimension.COUNT, Dimension.SIZE)
        private val SIZE_ORDER = listOf("small", "medium", "large")

        /**
         * Units for the picker: volume, then weight (US before metric, small to large), then
         * counts A to Z, then sizes. Plain counts ("each") are left out: "No unit" means that.
         */
        fun pickerUnits(units: List<UnitDef>): List<UnitDef> = units
            .filterNot { it.isPlainCount }
            .sortedWith(
                compareBy<UnitDef> { DIMENSION_ORDER.indexOf(it.dimension) }
                    .thenBy { if (it.isMetric) 1 else 0 }
                    .thenBy { it.toBase ?: 0.0 }
                    .thenBy { SIZE_ORDER.indexOf(it.id) }
                    .thenBy { it.singular.lowercase() },
            )
    }

    private fun errorsFor(form: RecipeForm): Map<RecipeField, FieldError> {
        val units = catalog
        if (!showErrors || units == null) return emptyMap()
        return (form.validate(units) as? RecipeFormResult.Invalid)?.errors.orEmpty()
    }
}
