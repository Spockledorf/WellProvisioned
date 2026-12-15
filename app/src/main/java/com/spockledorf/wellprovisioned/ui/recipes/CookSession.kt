package com.spockledorf.wellprovisioned.ui.recipes

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.data.pantry.PantryCook
import com.spockledorf.wellprovisioned.domain.pantry.PantryUse
import com.spockledorf.wellprovisioned.domain.pantry.PantryUseKind
import com.spockledorf.wellprovisioned.domain.pantry.amount
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

public sealed interface CookEvent {
    public data class PantryUpdated(val count: Int) : CookEvent
    public data object Failed : CookEvent
}

/**
 * "Cooked it: update pantry" for one recipe, shared by the recipe page, the Plan tab and cook mode.
 * Lives in a ViewModel and runs in its [scope].
 */
public class CookSession(private val cook: PantryCook, private val scope: CoroutineScope) {

    private val cookState = MutableStateFlow<CookUiState?>(null)

    /** The dialog, or null when it is closed. */
    public val state: StateFlow<CookUiState?> = cookState.asStateFlow()

    private val events = Channel<CookEvent>(Channel.BUFFERED)
    public val eventFlow: Flow<CookEvent> = events.receiveAsFlow()

    private var recipeId: String = ""
    private var uses: List<PantryUse> = emptyList()
    private var previewJob: Job? = null
    private var lastUsed: PantryCook.Used? = null

    /** Opens the dialog for [recipeId] cooked for [servings] (null: the recipe does not say). */
    public fun start(recipeId: String, servings: Int?) {
        this.recipeId = recipeId
        val wanted = servings?.takeIf { it > 0 }
        cookState.value = CookUiState(wanted)
        loadUses(wanted)
    }

    public fun changeServings(delta: Int) {
        val current = cookState.value?.servings ?: return
        val servings = (current + delta).coerceIn(1, MAX_SERVINGS)
        if (servings == current) return
        cookState.update { it?.copy(servings = servings, isLoading = true) }
        loadUses(servings)
    }

    public fun toggle(id: String) {
        cookState.update { state ->
            state?.copy(selected = if (id in state.selected) state.selected - id else state.selected + id)
        }
    }

    public fun cancel() {
        previewJob?.cancel()
        cookState.value = null
    }

    public fun confirm() {
        val state = cookState.value ?: return
        val chosen = uses.filter { it.before.id in state.selected }
        cancel()
        if (chosen.isEmpty()) return
        scope.launch {
            cook.apply(chosen)
                .onSuccess {
                    lastUsed = it
                    events.send(CookEvent.PantryUpdated(it.count))
                }
                .onFailure { events.send(CookEvent.Failed) }
        }
    }

    public fun undo() {
        val used = lastUsed ?: return
        lastUsed = null
        scope.launch { runCatching { cook.undo(used) } }
    }

    private fun loadUses(servings: Int?) {
        previewJob?.cancel()
        previewJob = scope.launch {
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
                    events.send(CookEvent.Failed)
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

    private companion object {
        const val MAX_SERVINGS = 99
    }
}

/** Shows [session]'s dialog and its result as a snackbar with undo. */
@Composable
public fun CookedItHost(session: CookSession, snackbarHostState: SnackbarHostState) {
    val state by session.state.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    LaunchedEffect(session) {
        session.eventFlow.collect { event ->
            when (event) {
                is CookEvent.PantryUpdated -> {
                    val result = snackbarHostState.showSnackbar(
                        resources.getQuantityString(R.plurals.cook_updated, event.count, event.count),
                        actionLabel = resources.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) session.undo()
                }
                CookEvent.Failed -> snackbarHostState.showSnackbar(resources.getString(R.string.cook_failed))
            }
        }
    }
    state?.let { cookState ->
        CookedItDialog(
            state = cookState,
            actions = CookActions(
                onFewer = { session.changeServings(-1) },
                onMore = { session.changeServings(1) },
                onToggle = session::toggle,
                onConfirm = session::confirm,
                onCancel = session::cancel,
            ),
        )
    }
}
