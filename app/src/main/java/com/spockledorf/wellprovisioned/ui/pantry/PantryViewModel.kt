package com.spockledorf.wellprovisioned.ui.pantry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spockledorf.wellprovisioned.domain.model.PantryItem
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.pantry.PantrySection
import com.spockledorf.wellprovisioned.domain.pantry.arrangePantry
import com.spockledorf.wellprovisioned.domain.quantity.ParsedQuantity
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.domain.quantity.QuantityParser
import com.spockledorf.wellprovisioned.domain.repository.PantryRepository
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The add or edit dialog. [id] is null when adding. */
public data class PantryForm(
    val id: String? = null,
    val name: String = "",
    /** As typed: "2", "1 1/2", "0.5", or blank for "some". */
    val amount: String = "",
    val unitId: String? = null,
    val alwaysHave: Boolean = false,
    val nameMissing: Boolean = false,
    val amountInvalid: Boolean = false,
)

public data class PantryUiState(
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val sections: List<PantrySection> = emptyList(),
    val units: List<UnitDef> = emptyList(),
    /** The open dialog, or null. */
    val form: PantryForm? = null,
) {
    val isEmpty: Boolean get() = sections.isEmpty()
}

public sealed interface PantryEvent {
    public data class Deleted(val name: String) : PantryEvent

    public data object SaveFailed : PantryEvent
}

@HiltViewModel
public class PantryViewModel @Inject constructor(
    private val pantry: PantryRepository,
    referenceData: ReferenceDataRepository,
) : ViewModel() {

    private val form = MutableStateFlow<PantryForm?>(null)
    private val events = Channel<PantryEvent>(Channel.BUFFERED)
    private var lastDeleted: PantryItem? = null

    public val eventFlow: Flow<PantryEvent> = events.receiveAsFlow()

    public val uiState: StateFlow<PantryUiState> =
        combine(pantry.observePantry(), referenceData.observeAisles(), referenceData.observeUnits(), form) { items, aisles, units, open ->
            PantryUiState(isLoading = false, sections = arrangePantry(items, aisles), units = units, form = open)
        }
            .catch { emit(PantryUiState(isLoading = false, loadFailed = true)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PantryUiState())

    public fun startAdding() {
        form.value = PantryForm()
    }

    public fun startEditing(id: String) {
        val item = uiState.value.sections.flatMap { it.items }.firstOrNull { it.id == id } ?: return
        form.value = PantryForm(
            id = item.id,
            name = item.displayName,
            amount = item.quantity?.let { QuantityFormatter.formatAmount(it) }.orEmpty(),
            unitId = item.unit?.id,
            alwaysHave = item.alwaysHave,
        )
    }

    public fun onFormChange(change: (PantryForm) -> PantryForm) {
        form.update { current -> current?.let(change)?.copy(nameMissing = false, amountInvalid = false) }
    }

    public fun cancel() {
        form.value = null
    }

    /** Checks the dialog and saves it; on a problem the dialog stays open and says what. */
    public fun save() {
        val current = form.value ?: return
        val parsed = QuantityParser.parse(current.amount)
        val quantity = when (parsed) {
            is ParsedQuantity.Amount -> parsed.value
            else -> null
        }
        val problems = current.copy(
            nameMissing = current.name.isBlank(),
            amountInvalid = !current.alwaysHave && parsed is ParsedQuantity.Invalid,
        )
        if (problems.nameMissing || problems.amountInvalid) {
            form.value = problems
            return
        }
        viewModelScope.launch {
            val existing = current.id?.let { pantry.item(it) }
            val item = PantryItem(
                id = existing?.id ?: newId(),
                key = existing?.key.orEmpty(),
                displayName = current.name,
                quantity = quantity.takeUnless { current.alwaysHave },
                unit = uiState.value.units.firstOrNull { it.id == current.unitId }.takeUnless { current.alwaysHave },
                alwaysHave = current.alwaysHave,
                ingredientId = existing?.ingredientId,
                aisleId = existing?.aisleId,
            )
            pantry.save(item)
                .onSuccess { form.value = null }
                .onFailure { events.send(PantryEvent.SaveFailed) }
        }
    }

    public fun delete(id: String) {
        viewModelScope.launch {
            val item = pantry.item(id) ?: return@launch
            pantry.delete(listOf(id))
            lastDeleted = item
            events.send(PantryEvent.Deleted(item.displayName))
        }
    }

    public fun undoDelete() {
        val item = lastDeleted ?: return
        lastDeleted = null
        viewModelScope.launch { pantry.saveAll(listOf(item)) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
