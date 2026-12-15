package com.spockledorf.wellprovisioned.ui.shop

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spockledorf.wellprovisioned.data.pantry.PantryStocker
import com.spockledorf.wellprovisioned.data.shopping.ShoppingListGenerator
import com.spockledorf.wellprovisioned.domain.cart.CartMath
import com.spockledorf.wellprovisioned.domain.cart.CartTotals
import com.spockledorf.wellprovisioned.domain.cart.MoneyText
import com.spockledorf.wellprovisioned.domain.model.Price
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingList
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.plan.DateRange
import com.spockledorf.wellprovisioned.domain.quantity.ParsedQuantity
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.domain.quantity.QuantityParser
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
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

public data class ShopUiState(
    val isLoading: Boolean = true,
    /** The list could not be read; shown instead of it. */
    val loadFailed: Boolean = false,
    val list: ShoppingList? = null,
    val sections: ShoppingSections = ShoppingSections(emptyList(), emptyList()),
    val isGenerating: Boolean = false,
    /** The cart (M8): checked items; null when nothing is checked. */
    val cart: CartTotals? = null,
    val salesTaxPercent: Double = 0.0,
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

    public data object PriceFailed : ShopEvent
}

public enum class PriceMode { TOTAL, PER_UNIT }

/**
 * The price dialog (M8): pricing a checked item, or adding something straight to the cart when
 * [itemId] is null. Amounts are text as typed; the flags mark fields that did not parse.
 */
public data class PriceForm(
    val itemId: String? = null,
    val name: String = "",
    val mode: PriceMode = PriceMode.TOTAL,
    val total: String = "",
    val unitPrice: String = "",
    val amount: String = "",
    val unitId: String = DEFAULT_PRICE_UNIT,
    /** True when the item already has a price, so it can be removed. */
    val hasPrice: Boolean = false,
    val nameMissing: Boolean = false,
    val totalInvalid: Boolean = false,
    val unitPriceInvalid: Boolean = false,
    val amountInvalid: Boolean = false,
) {
    public companion object {
        public const val DEFAULT_PRICE_UNIT: String = "lb"

        /** Units a price can be per, in menu order. */
        public val PRICE_UNIT_IDS: List<String> = listOf("lb", "oz", "kg", "g", "each")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
public class ShopViewModel @Inject constructor(
    private val shopping: ShoppingListRepository,
    private val generator: ShoppingListGenerator,
    private val stocker: PantryStocker,
    private val settings: SettingsRepository,
    private val referenceData: ReferenceDataRepository,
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
            combine(lists, referenceData.observeAisles(), generating, settings.settings) { (list, items), aisles, busy, prefs ->
                val totals = CartMath.totals(items, prefs.salesTaxPercent)
                ShopUiState(
                    isLoading = false,
                    list = list,
                    sections = arrangeShoppingList(items, aisles),
                    isGenerating = busy,
                    cart = totals.takeIf { it.pricedCount + it.unpricedCount > 0 },
                    salesTaxPercent = prefs.salesTaxPercent,
                )
            }
        }
        .catch { emit(ShopUiState(isLoading = false, loadFailed = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ShopUiState())

    private val priceFormState = MutableStateFlow<PriceForm?>(null)

    /** The price dialog, or null when it is closed. */
    public val priceForm: StateFlow<PriceForm?> = priceFormState.asStateFlow()

    private val priceUnitsState = MutableStateFlow<List<UnitDef>>(emptyList())

    /** Units a price can be per: lb, oz, kg, g, each. */
    public val priceUnits: StateFlow<List<UnitDef>> = priceUnitsState.asStateFlow()

    private val digits get() = PhoneCurrency.fractionDigits

    /** Opens the price dialog for a checked item, filled from its price or the last one paid. */
    public fun startPricing(item: ShoppingItem) {
        viewModelScope.launch {
            loadPriceUnits()
            val price = item.price ?: shopping.lastPrice(item.displayName)
            priceFormState.value = formFor(price, item).copy(itemId = item.id, name = item.displayName, hasPrice = item.price != null)
        }
    }

    /** Opens the price dialog for something that was not on the list. */
    public fun startAddingToCart() {
        viewModelScope.launch {
            loadPriceUnits()
            priceFormState.value = PriceForm()
        }
    }

    public fun onPriceFormChange(form: PriceForm) {
        priceFormState.value = form.copy(nameMissing = false, totalInvalid = false, unitPriceInvalid = false, amountInvalid = false)
    }

    /** Fills a new name's last price into an empty "add to cart" form. */
    public fun lookUpLastPrice() {
        val form = priceFormState.value ?: return
        if (form.itemId != null || form.total.isNotBlank() || form.unitPrice.isNotBlank()) return
        viewModelScope.launch {
            val last = shopping.lastPrice(form.name) ?: return@launch
            priceFormState.update { current -> current?.let { formFor(last, null).copy(name = it.name) } }
        }
    }

    public fun cancelPrice() {
        priceFormState.value = null
    }

    public fun removePrice() {
        val itemId = priceFormState.value?.itemId ?: return
        priceFormState.value = null
        viewModelScope.launch { shopping.setPrice(itemId, null).onFailure { events.send(ShopEvent.PriceFailed) } }
    }

    public fun savePrice() {
        val form = priceFormState.value ?: return
        val total = MoneyText.parse(form.total, digits)
        val unitPrice = MoneyText.parse(form.unitPrice, digits)
        val amount = (QuantityParser.parse(form.amount) as? ParsedQuantity.Amount)?.value
        val checked = form.copy(
            nameMissing = form.itemId == null && form.name.isBlank(),
            totalInvalid = form.mode == PriceMode.TOTAL && total == null,
            unitPriceInvalid = form.mode == PriceMode.PER_UNIT && unitPrice == null,
            amountInvalid = form.mode == PriceMode.PER_UNIT && amount == null,
        )
        if (checked.nameMissing || checked.totalInvalid || checked.unitPriceInvalid || checked.amountInvalid) {
            priceFormState.value = checked
            return
        }
        priceFormState.value = null
        viewModelScope.launch {
            val price = when (form.mode) {
                PriceMode.TOTAL -> Price.Total(total!!)
                PriceMode.PER_UNIT -> Price.PerUnit(unitPrice!!, amount!!, referenceData.unitCatalog().byId(form.unitId))
            }
            val result = if (form.itemId != null) {
                shopping.setPrice(form.itemId, price)
            } else {
                val listId = uiState.value.list?.id ?: generate(thisWeek())?.listId
                listId?.let { shopping.addToCart(it, form.name, price).map { } } ?: Result.failure(IllegalStateException("No list"))
            }
            result.onFailure { events.send(ShopEvent.PriceFailed) }
        }
    }

    private suspend fun loadPriceUnits() {
        if (priceUnitsState.value.isNotEmpty()) return
        val catalog = referenceData.unitCatalog()
        priceUnitsState.value = PriceForm.PRICE_UNIT_IDS.mapNotNull(catalog::byId)
    }

    /** A form showing [price]; a per-unit amount starts from the list when the units match. */
    private fun formFor(price: Price?, item: ShoppingItem?): PriceForm = when (price) {
        // Nothing paid before: the amount and unit start from the list ("1.6 lb"), if it has one.
        null -> item?.lines?.firstOrNull { (it.unit?.id ?: "each") in PriceForm.PRICE_UNIT_IDS }
            ?.let { line ->
                PriceForm(
                    amount = QuantityFormatter.formatAmount(line.quantity, useDecimals = true),
                    unitId = line.unit?.id ?: "each",
                )
            }
            ?: PriceForm()
        is Price.Total -> PriceForm(total = MoneyText.plain(price.cents, digits))
        is Price.PerUnit -> {
            val unitId = price.unit?.id ?: "each"
            val fromList = item?.lines?.firstOrNull { it.unit?.id == unitId }?.quantity
            val amount = if (item?.price != null) price.amount else fromList
            PriceForm(
                mode = PriceMode.PER_UNIT,
                unitPrice = MoneyText.plain(price.unitCents, digits),
                amount = amount?.let { QuantityFormatter.formatAmount(it, useDecimals = true) }.orEmpty(),
                unitId = unitId,
            )
        }
    }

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
