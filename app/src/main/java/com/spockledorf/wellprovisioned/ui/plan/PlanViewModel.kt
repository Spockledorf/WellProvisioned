package com.spockledorf.wellprovisioned.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spockledorf.wellprovisioned.data.shopping.ShoppingListGenerator
import com.spockledorf.wellprovisioned.domain.model.AppSettings
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.plan.DateRange
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import com.spockledorf.wellprovisioned.domain.plan.buildWeek
import com.spockledorf.wellprovisioned.domain.plan.copyEntries
import com.spockledorf.wellprovisioned.domain.repository.MealPlanRepository
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What a filled slot shows. */
public sealed interface SlotContent {
    /** [servings] when planned for other than the recipe's own (M9). */
    public data class Recipe(val name: String, val servings: Int? = null) : SlotContent

    /** A RECIPE entry whose recipe is gone (should be rare: deleting converts to a note). */
    public data object MissingRecipe : SlotContent

    public data class Note(val text: String) : SlotContent

    /** [fromName] is the recipe the leftovers come from, if known. */
    public data class Leftovers(val fromName: String?) : SlotContent

    public data class EatOut(val text: String?) : SlotContent
}

/** One item of a meal. [recipeId] is the recipe its line opens, null when there is none to open. */
public data class PlanItemUi(val id: String, val content: SlotContent, val recipeId: String? = null)

/** One meal of a day: its items in order (M12: any number), empty when nothing is planned. */
public data class PlanCellUi(val slot: MealSlot, val items: List<PlanItemUi> = emptyList())

public data class PlanDayUi(val date: LocalDate, val isToday: Boolean, val cells: List<PlanCellUi>)

public data class PlanUiState(
    val isLoading: Boolean = true,
    /** The plan could not be read; shown instead of the week. */
    val loadFailed: Boolean = false,
    val week: DateRange? = null,
    val isCurrentWeek: Boolean = true,
    val days: List<PlanDayUi> = emptyList(),
    val weekStart: WeekStart = WeekStart.Today,
    val visibleSlots: Set<MealSlot> = AppSettings.DEFAULT_VISIBLE_SLOTS,
)

public sealed interface PlanEvent {
    public data class Copied(val count: Int) : PlanEvent

    public data object NothingToCopy : PlanEvent

    /** One item was removed from a meal (M12); undo puts it back. */
    public data class Removed(val slot: MealSlot) : PlanEvent

    public data object UndoFailed : PlanEvent

    /** The shopping list for the shown week is ready; the screen opens the Shop tab. */
    public data object ShoppingListMade : PlanEvent

    public data object ShoppingListFailed : PlanEvent
}

/** Turns an entry into what its slot shows. */
internal fun describe(
    entry: MealPlanEntry,
    recipeNames: Map<String, String>,
    entriesById: Map<String, MealPlanEntry>,
): SlotContent = when (entry.type) {
    MealEntryType.RECIPE -> entry.recipeId?.let(recipeNames::get)
        ?.let { SlotContent.Recipe(it, entry.servingsOverride?.takeIf { s -> s > 0 }) }
        ?: SlotContent.MissingRecipe
    MealEntryType.NOTE -> SlotContent.Note(entry.text.orEmpty())
    MealEntryType.LEFTOVERS -> SlotContent.Leftovers(
        entry.leftoversFromEntryId?.let(entriesById::get)?.recipeId?.let(recipeNames::get),
    )
    MealEntryType.EAT_OUT -> SlotContent.EatOut(entry.text?.takeIf { it.isNotBlank() })
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
public class PlanViewModel @Inject constructor(
    private val plan: MealPlanRepository,
    recipes: RecipeRepository,
    private val settings: SettingsRepository,
    private val shoppingList: ShoppingListGenerator,
    clock: Clock,
) : ViewModel() {

    private val today: LocalDate = LocalDate.now(clock)
    private val weekOffset = MutableStateFlow(0L)
    private val events = Channel<PlanEvent>(Channel.BUFFERED)
    private var lastCopied: List<String> = emptyList()
    private var lastRemoved: List<MealPlanEntry> = emptyList()

    public val eventFlow: Flow<PlanEvent> = events.receiveAsFlow()

    public val uiState: StateFlow<PlanUiState> = combine(settings.settings, weekOffset, ::Pair)
        .flatMapLatest { (appSettings, offset) ->
            val week = appSettings.weekStart.weekContaining(today).shiftedWeeks(offset)
            // A week earlier too, so leftovers can name a meal from the previous week.
            combine(
                plan.observeEntries(week.start.minusDays(DAYS_BEFORE), week.end),
                recipes.observeRecipeSummaries(),
            ) { entries, summaries ->
                val recipeNames = summaries.associate { it.id to it.name }
                val byId = entries.associateBy { it.id }
                PlanUiState(
                    isLoading = false,
                    week = week,
                    isCurrentWeek = offset == 0L,
                    days = buildWeek(week, entries, appSettings.visibleSlots).map { day ->
                        PlanDayUi(
                            date = day.date,
                            isToday = day.date == today,
                            cells = day.cells.map { cell ->
                                PlanCellUi(cell.slot, cell.entries.map { entry ->
                                    PlanItemUi(
                                        id = entry.id,
                                        content = describe(entry, recipeNames, byId),
                                        recipeId = entry.recipeId?.takeIf { entry.type == MealEntryType.RECIPE && it in recipeNames },
                                    )
                                })
                            },
                        )
                    },
                    weekStart = appSettings.weekStart,
                    visibleSlots = appSettings.visibleSlots,
                )
            }
        }
        .catch { emit(PlanUiState(isLoading = false, loadFailed = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PlanUiState())

    public fun previousWeek() {
        weekOffset.value -= 1
    }

    public fun nextWeek() {
        weekOffset.value += 1
    }

    public fun thisWeek() {
        weekOffset.value = 0
    }

    public fun setWeekStart(weekStart: WeekStart) {
        weekOffset.value = 0
        viewModelScope.launch { settings.setWeekStart(weekStart) }
    }

    public fun setVisibleSlots(slots: Set<MealSlot>) {
        viewModelScope.launch { settings.setVisibleSlots(slots) }
    }

    /** Copies the previous week's meals into this week's empty slots. */
    public fun copyLastWeek() {
        val week = uiState.value.week ?: return
        viewModelScope.launch {
            val lastWeek = week.shiftedWeeks(-1)
            val occupied = plan.entries(week.start, week.end).mapTo(HashSet()) { it.date to it.slot }
            val copies = copyEntries(plan.entries(lastWeek.start, lastWeek.end), DAYS_IN_WEEK, occupied)
            val added = plan.addEntries(copies)
            if (added.isEmpty()) {
                events.send(PlanEvent.NothingToCopy)
            } else {
                lastCopied = added.map { it.id }
                events.send(PlanEvent.Copied(added.size))
            }
        }
    }

    public fun undoCopy() {
        val ids = lastCopied
        lastCopied = emptyList()
        if (ids.isNotEmpty()) viewModelScope.launch { plan.deleteEntries(ids) }
    }

    /** Makes (or updates) the shopping list for the week on screen. */
    public fun makeShoppingList() {
        val week = uiState.value.week ?: return
        viewModelScope.launch {
            shoppingList.generate(week)
                .onSuccess { events.send(PlanEvent.ShoppingListMade) }
                .onFailure { events.send(PlanEvent.ShoppingListFailed) }
        }
    }

    /** Removes one item of a meal and offers undo. The slot editor asks for this through navigation. */
    public fun removeEntry(id: String) {
        viewModelScope.launch {
            val removed = plan.removeEntry(id) ?: return@launch
            lastRemoved = listOf(removed)
            events.send(PlanEvent.Removed(removed.slot))
        }
    }

    public fun undoRemove() {
        val entries = lastRemoved
        lastRemoved = emptyList()
        if (entries.isEmpty()) return
        viewModelScope.launch {
            if (plan.restoreEntries(entries) < entries.size) events.send(PlanEvent.UndoFailed)
        }
    }

    public companion object {
        /** Saved-state key on the plan's back-stack entry: the id of a meal item to remove. */
        public const val REMOVE_REQUEST_KEY: String = "removeEntry"
        private const val DAYS_IN_WEEK = 7L
        private const val DAYS_BEFORE = 7L
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
