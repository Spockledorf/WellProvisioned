package com.spockledorf.wellprovisioned.ui.shop

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spockledorf.wellprovisioned.data.pantry.PantryStocker
import com.spockledorf.wellprovisioned.data.shopping.ShoppingListGenerator
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingList
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.plan.DateRange
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import com.spockledorf.wellprovisioned.domain.repository.ShoppingListRepository
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingSections
import com.spockledorf.wellprovisioned.domain.shopping.arrangeShoppingList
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

public data class ShopUiState(
    val isLoading: Boolean = true,
    /** The list could not be read; shown instead of it. */
    val loadFailed: Boolean = false,
    val list: ShoppingList? = null,
    val sections: ShoppingSections = ShoppingSections(emptyList(), emptyList()),
    val isGenerating: Boolean = false,
) {
    val isEmpty: Boolean get() = sections.aisles.isEmpty() && sections.haveAtHome.isEmpty()
}

public sealed interface ShopEvent {
    /** [count] items on the list after generating. */
    public data class Generated(val count: Int) : ShopEvent

    public data object GenerateFailed : ShopEvent

    public data class Removed(val name: String) : ShopEvent

    public data class ClearedChecked(val count: Int) : ShopEvent

    public data object AddFailed : ShopEvent

    public data class MovedToPantry(val count: Int) : ShopEvent

    public data object MoveFailed : ShopEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
public class ShopViewModel @Inject constructor(
    private val shopping: ShoppingListRepository,
    private val generator: ShoppingListGenerator,
    private val stocker: PantryStocker,
    private val settings: SettingsRepository,
    referenceData: ReferenceDataRepository,
    private val clock: Clock,
) : ViewModel() {

    private val generating = MutableStateFlow(false)
    private val events = Channel<ShopEvent>(Channel.BUFFERED)
    private var lastRemoved: List<ShoppingItem> = emptyList()
    private var lastMoved: PantryStocker.Moved? = null

    public val eventFlow: Flow<ShopEvent> = events.receiveAsFlow()

    public val uiState: StateFlow<ShopUiState> = shopping.observeCurrentList()
        .flatMapLatest { list ->
            if (list == null) {
                flowOf(null to emptyList())
            } else {
                shopping.observeItems(list.id).map { list to it }
            }
        }
        .let { lists ->
            combine(lists, referenceData.observeAisles(), generating) { (list, items), aisles, busy ->
                ShopUiState(
                    isLoading = false,
                    list = list,
                    sections = arrangeShoppingList(items, aisles),
                    isGenerating = busy,
                )
            }
        }
        .catch { emit(ShopUiState(isLoading = false, loadFailed = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ShopUiState())

    /** Checks an item off, or puts it back on the list. */
    public fun toggleBought(item: ShoppingItem) {
        val next = if (item.status == ShoppingStatus.BOUGHT) ShoppingStatus.NEED else ShoppingStatus.BOUGHT
        viewModelScope.launch { shopping.setStatus(item.id, next) }
    }

    public fun setHaveAtHome(item: ShoppingItem, haveIt: Boolean) {
        viewModelScope.launch {
            shopping.setStatus(item.id, if (haveIt) ShoppingStatus.HAVE_AT_HOME else ShoppingStatus.NEED)
        }
    }

    public fun remove(item: ShoppingItem) {
        viewModelScope.launch {
            shopping.deleteItem(item.id)
            lastRemoved = listOf(item)
            events.send(ShopEvent.Removed(item.displayName))
        }
    }

    public fun clearChecked() {
        val list = uiState.value.list ?: return
        viewModelScope.launch {
            val bought = shopping.items(list.id).filter { it.status == ShoppingStatus.BOUGHT }
            if (bought.isEmpty()) return@launch
            shopping.clearBought(list.id)
            lastRemoved = bought
            events.send(ShopEvent.ClearedChecked(bought.size))
        }
    }

    /** Adds the checked items to the pantry and takes them off the list (docs/PLAN.md, M7). */
    public fun moveCheckedToPantry() {
        val list = uiState.value.list ?: return
        viewModelScope.launch {
            stocker.moveBought(list.id)
                .onSuccess { moved ->
                    if (moved.count == 0) return@onSuccess
                    lastMoved = moved
                    events.send(ShopEvent.MovedToPantry(moved.count))
                }
                .onFailure { events.send(ShopEvent.MoveFailed) }
        }
    }

    public fun undoMove() {
        val moved = lastMoved ?: return
        lastMoved = null
        viewModelScope.launch { stocker.undo(moved) }
    }

    public fun undoRemove() {
        val items = lastRemoved
        lastRemoved = emptyList()
        if (items.isNotEmpty()) viewModelScope.launch { shopping.restoreItems(items) }
    }

    /** Adds a manual item, first making this week's list if there is none yet. */
    public fun addItem(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val listId = uiState.value.list?.id ?: generate(thisWeek())?.listId
            val added = listId?.let { shopping.addManualItem(it, name) }
            if (added == null || added.isFailure) events.send(ShopEvent.AddFailed)
        }
    }

    /** Rebuilds the list for its own dates, keeping check marks and manual items. */
    public fun refresh() {
        val list = uiState.value.list
        viewModelScope.launch {
            generate(list?.let { DateRange(it.startDate, it.endDate) } ?: thisWeek())
                ?.let { events.send(ShopEvent.Generated(it.itemCount)) }
        }
    }

    public fun makeForThisWeek() {
        viewModelScope.launch {
            generate(thisWeek())?.let { events.send(ShopEvent.Generated(it.itemCount)) }
        }
    }

    private suspend fun thisWeek(): DateRange =
        settings.settings.first().weekStart.weekContaining(LocalDate.now(clock))

    private suspend fun generate(range: DateRange): ShoppingListGenerator.Generated? {
        generating.value = true
        val result = generator.generate(range)
        generating.value = false
        return result.getOrElse {
            events.send(ShopEvent.GenerateFailed)
            null
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
