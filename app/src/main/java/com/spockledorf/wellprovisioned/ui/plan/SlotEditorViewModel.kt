package com.spockledorf.wellprovisioned.ui.plan

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.spockledorf.wellprovisioned.data.pantry.PantryCook
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.RecipeSummary
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.plan.leftoverSources
import com.spockledorf.wellprovisioned.domain.recipes.RecipeFilter
import com.spockledorf.wellprovisioned.domain.recipes.filterBy
import com.spockledorf.wellprovisioned.domain.repository.MealPlanRepository
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.ui.navigation.SlotEditorRoute
import com.spockledorf.wellprovisioned.ui.recipes.CookSession
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** An earlier recipe meal that leftovers can come from. */
public data class LeftoverOption(val entryId: String, val date: LocalDate, val slot: MealSlot, val recipeName: String)

/** What the user is entering; kept apart from loaded data so switching type keeps their text. */
public data class SlotDraft(
    val type: MealEntryType = MealEntryType.RECIPE,
    val recipeId: String? = null,
    val query: String = "",
    val note: String = "",
    val eatOut: String = "",
    val leftoversFromId: String? = null,
    val showNoteError: Boolean = false,
)

/**
 * The recipe already planned in this slot (M9). [servings] is what is planned: the override, or
 * the recipe's own; null when the recipe does not say.
 */
public data class PlannedMeal(
    val recipeId: String,
    val name: String,
    val recipeServings: Int?,
    val servings: Int?,
)

public data class SlotEditorUiState(
    val isLoading: Boolean = true,
    val date: LocalDate,
    val slot: MealSlot,
    val draft: SlotDraft = SlotDraft(),
    /** Recipes matching the search, favorites first. */
    val recipes: List<RecipeSummary> = emptyList(),
    val hasAnyRecipes: Boolean = false,
    val leftoverOptions: List<LeftoverOption> = emptyList(),
    /** Whether this item is already in the plan (so Remove makes sense); false when adding one. */
    val isFilled: Boolean = false,
    /** This item's place in its meal, from 0, and how many items the meal has (M12: move up and down). */
    val position: Int = 0,
    val mealSize: Int = 0,
    val planned: PlannedMeal? = null,
)

public sealed interface SlotEditorEvent {
    public data object Saved : SlotEditorEvent

    public data object SaveFailed : SlotEditorEvent
}

@HiltViewModel
public class SlotEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val plan: MealPlanRepository,
    private val recipes: RecipeRepository,
    cook: PantryCook,
) : ViewModel() {

    /** "Cooked it: update pantry" for the planned recipe (M9). */
    public val cooking: CookSession = CookSession(cook, viewModelScope)

    private val route = savedStateHandle.toRoute<SlotEditorRoute>()
    public val date: LocalDate = LocalDate.ofEpochDay(route.epochDay)
    public val slot: MealSlot = MealSlot.valueOf(route.slot)

    /** The item being edited; null when adding one to the meal. */
    public val entryId: String? = route.entryId

    private val draft = MutableStateFlow(SlotDraft())
    private val loaded = MutableStateFlow<Loaded?>(null)
    private val planned = MutableStateFlow<PlannedMeal?>(null)
    private val events = Channel<SlotEditorEvent>(Channel.BUFFERED)
    private var existing: MealPlanEntry? = null

    public val eventFlow: Flow<SlotEditorEvent> = events.receiveAsFlow()

    public val uiState: StateFlow<SlotEditorUiState> =
        combine(draft, loaded, recipes.observeRecipeSummaries(), planned) { draft, loaded, summaries, meal ->
            val names = summaries.associate { it.id to it.name }
            SlotEditorUiState(
                isLoading = loaded == null,
                date = date,
                slot = slot,
                draft = draft,
                recipes = summaries.filterBy(RecipeFilter(query = draft.query))
                    .sortedWith(compareByDescending<RecipeSummary> { it.isFavorite }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }),
                hasAnyRecipes = summaries.isNotEmpty(),
                leftoverOptions = loaded?.sources.orEmpty().mapNotNull { entry ->
                    entry.recipeId?.let(names::get)?.let { LeftoverOption(entry.id, entry.date, entry.slot, it) }
                },
                isFilled = loaded?.existing != null,
                position = loaded?.position ?: 0,
                mealSize = loaded?.mealSize ?: 0,
                planned = meal,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SlotEditorUiState(date = date, slot = slot))

    init {
        viewModelScope.launch {
            load(firstLoad = true)
        }
    }

    /** Reads this item and its meal; the first time, the draft too. */
    private suspend fun load(firstLoad: Boolean) {
        val nearby = plan.entries(date.minusDays(LEFTOVER_LOOKBACK_DAYS), date)
        val meal = nearby.filter { it.date == date && it.slot == slot }
        val current = route.entryId?.let { id -> meal.firstOrNull { it.id == id } }
        if (firstLoad) {
            existing = current
            if (current != null) draft.value = current.toDraft()
            planned.value = current?.toPlanned()
        }
        loaded.value = Loaded(
            existing = current,
            // Earlier meals only: never this meal, so never this item or its neighbours.
            sources = leftoverSources(nearby, date, slot),
            position = meal.indexOfFirst { it.id == current?.id }.coerceAtLeast(0),
            mealSize = meal.size,
        )
    }

    /** Moves this item up (-1) or down (+1) in its meal, straight away (M12). */
    public fun move(by: Int) {
        val id = existing?.id ?: return
        viewModelScope.launch {
            plan.moveEntry(id, by)
            load(firstLoad = false)
        }
    }

    /** Changes the planned servings straight away; the shopping list scales with them. */
    public fun changeServings(delta: Int) {
        val meal = planned.value ?: return
        val entry = existing ?: return
        val current = meal.servings ?: return
        val servings = (current + delta).coerceIn(1, MAX_SERVINGS)
        if (servings == current) return
        val updated = entry.copy(servingsOverride = servings.takeIf { it != meal.recipeServings })
        existing = updated
        planned.value = meal.copy(servings = servings)
        viewModelScope.launch {
            plan.setEntry(updated).onFailure { events.send(SlotEditorEvent.SaveFailed) }
        }
    }

    public fun startCooked() {
        val meal = planned.value ?: return
        cooking.start(meal.recipeId, meal.servings)
    }

    private suspend fun MealPlanEntry.toPlanned(): PlannedMeal? {
        if (type != MealEntryType.RECIPE) return null
        val recipe = recipeId?.let { recipes.getRecipe(it) } ?: return null
        val own = recipe.servings?.takeIf { it > 0 }
        return PlannedMeal(recipe.id, recipe.name, own, servingsOverride?.takeIf { it > 0 } ?: own)
    }

    public fun onTypeChange(type: MealEntryType) {
        draft.update { it.copy(type = type, showNoteError = false) }
    }

    public fun onQueryChange(query: String) {
        draft.update { it.copy(query = query) }
    }

    public fun onNoteChange(note: String) {
        draft.update { it.copy(note = note, showNoteError = it.showNoteError && note.isBlank()) }
    }

    public fun onEatOutChange(text: String) {
        draft.update { it.copy(eatOut = text) }
    }

    public fun onLeftoversFromChange(entryId: String?) {
        draft.update { it.copy(leftoversFromId = entryId) }
    }

    /** Picking a recipe fills the slot straight away. */
    public fun onRecipePicked(recipeId: String) {
        draft.update { it.copy(type = MealEntryType.RECIPE, recipeId = recipeId) }
        save()
    }

    public fun save() {
        val d = draft.value
        val base = MealPlanEntry(date = date, slot = slot, type = d.type, id = existing?.id ?: newId())
        val entry = when (d.type) {
            MealEntryType.RECIPE -> base.copy(
                recipeId = d.recipeId ?: return,
                servingsOverride = existing?.servingsOverride?.takeIf { existing?.recipeId == d.recipeId },
            )
            MealEntryType.NOTE -> {
                if (d.note.isBlank()) {
                    draft.update { it.copy(showNoteError = true) }
                    return
                }
                base.copy(text = d.note.trim())
            }
            MealEntryType.LEFTOVERS -> base.copy(leftoversFromEntryId = d.leftoversFromId)
            MealEntryType.EAT_OUT -> base.copy(text = d.eatOut.trim().ifEmpty { null })
        }
        viewModelScope.launch {
            // An item already in the plan changes in place; a new one goes at the end of the meal.
            val result = if (existing != null) plan.setEntry(entry) else plan.addEntry(entry).map { }
            result
                .onSuccess { events.send(SlotEditorEvent.Saved) }
                .onFailure { events.send(SlotEditorEvent.SaveFailed) }
        }
    }

    private data class Loaded(
        val existing: MealPlanEntry?,
        val sources: List<MealPlanEntry>,
        val position: Int,
        val mealSize: Int,
    )

    private fun MealPlanEntry.toDraft(): SlotDraft = SlotDraft(
        type = type,
        recipeId = recipeId,
        note = if (type == MealEntryType.NOTE) text.orEmpty() else "",
        eatOut = if (type == MealEntryType.EAT_OUT) text.orEmpty() else "",
        leftoversFromId = leftoversFromEntryId,
    )

    private companion object {
        /** Leftovers usually come from the last few days; two weeks is plenty. */
        const val LEFTOVER_LOOKBACK_DAYS = 14L
        const val STOP_TIMEOUT_MS = 5_000L
        const val MAX_SERVINGS = 99
    }
}
