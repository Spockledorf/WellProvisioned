package com.spockledorf.wellprovisioned.ui.recipes

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.repository.MealPlanRepository
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import com.spockledorf.wellprovisioned.ui.plan.DAY_LONG
import com.spockledorf.wellprovisioned.ui.plan.DAY_SHORT
import com.spockledorf.wellprovisioned.ui.plan.formatDate
import com.spockledorf.wellprovisioned.ui.plan.labelRes
import com.spockledorf.wellprovisioned.ui.plan.slotName
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the meal already holds; the recipe is added after it (M12). */
public sealed interface PlannedNow {
    public data class Recipe(val name: String) : PlannedNow
    public data class Note(val text: String) : PlannedNow
    public data object Leftovers : PlannedNow
    public data object EatOut : PlannedNow
    public data object MissingRecipe : PlannedNow
}

/** The "Add to plan" dialog (M9). [servings] is null when the recipe does not say. */
public data class AddToPlanState(
    val days: List<LocalDate>,
    val day: LocalDate,
    val slots: List<MealSlot>,
    val slot: MealSlot,
    val servings: Int?,
    val recipeServings: Int?,
    val entries: List<MealPlanEntry> = emptyList(),
    val alreadyPlanned: List<PlannedNow> = emptyList(),
)

public sealed interface AddToPlanEvent {
    public data class Planned(val date: LocalDate, val slot: MealSlot) : AddToPlanEvent
    public data object Failed : AddToPlanEvent
}

/** "Add to plan" from a recipe page: a day in the next two weeks, a meal and servings. */
public class AddToPlanSession(
    private val plan: MealPlanRepository,
    private val recipes: RecipeRepository,
    private val settings: SettingsRepository,
    private val clock: Clock,
    private val scope: CoroutineScope,
) {
    private val dialog = MutableStateFlow<AddToPlanState?>(null)
    public val state: StateFlow<AddToPlanState?> = dialog.asStateFlow()

    private val events = Channel<AddToPlanEvent>(Channel.BUFFERED)
    public val eventFlow: Flow<AddToPlanEvent> = events.receiveAsFlow()

    private var recipeId: String = ""
    private var added: MealPlanEntry? = null
    private var recipeNames: Map<String, String> = emptyMap()

    public fun start(recipeId: String, recipeServings: Int?) {
        this.recipeId = recipeId
        scope.launch {
            val today = LocalDate.now(clock)
            val days = (0 until DAYS_AHEAD).map { today.plusDays(it.toLong()) }
            val slots = settings.settings.first().visibleSlots.sorted().ifEmpty { MealSlot.entries.toList() }
            val slot = if (MealSlot.DINNER in slots) MealSlot.DINNER else slots.first()
            val entries = plan.entries(days.first(), days.last())
            recipeNames = recipes.observeRecipeSummaries().first().associate { it.id to it.name }
            // The first day whose dinner is still empty (adding to a meal is fine, but an empty one is likelier).
            val day = days.firstOrNull { d -> entries.none { it.date == d && it.slot == slot } } ?: today
            val own = recipeServings?.takeIf { it > 0 }
            dialog.value = AddToPlanState(days, day, slots, slot, own, own, entries).withPlanned()
        }
    }

    public fun changeDay(delta: Int) {
        dialog.update { state ->
            state ?: return@update null
            val index = (state.days.indexOf(state.day) + delta).coerceIn(0, state.days.lastIndex)
            state.copy(day = state.days[index]).withPlanned()
        }
    }

    public fun pickSlot(slot: MealSlot) {
        dialog.update { it?.copy(slot = slot)?.withPlanned() }
    }

    public fun changeServings(delta: Int) {
        dialog.update { state ->
            val current = state?.servings ?: return@update state
            state.copy(servings = (current + delta).coerceIn(1, MAX_SERVINGS))
        }
    }

    public fun cancel() {
        dialog.value = null
    }

    public fun confirm() {
        val state = dialog.value ?: return
        dialog.value = null
        val entry = MealPlanEntry(
            date = state.day,
            slot = state.slot,
            type = MealEntryType.RECIPE,
            recipeId = recipeId,
            servingsOverride = state.servings?.takeIf { it != state.recipeServings },
            id = newId(),
        )
        scope.launch {
            plan.addEntry(entry)
                .onSuccess { saved ->
                    added = saved
                    events.send(AddToPlanEvent.Planned(entry.date, entry.slot))
                }
                .onFailure { events.send(AddToPlanEvent.Failed) }
        }
    }

    /** Takes the added recipe off the meal again; whatever else the meal held stays. */
    public fun undo() {
        val entry = added ?: return
        added = null
        scope.launch { plan.removeEntry(entry.id) }
    }

    private fun AddToPlanState.withPlanned(): AddToPlanState = copy(
        alreadyPlanned = entries.filter { it.date == day && it.slot == slot }.map { now ->
            when (now.type) {
                MealEntryType.RECIPE -> now.recipeId?.let(recipeNames::get)?.let(PlannedNow::Recipe) ?: PlannedNow.MissingRecipe
                MealEntryType.NOTE -> PlannedNow.Note(now.text.orEmpty())
                MealEntryType.LEFTOVERS -> PlannedNow.Leftovers
                MealEntryType.EAT_OUT -> PlannedNow.EatOut
            }
        },
    )

    private companion object {
        const val DAYS_AHEAD = 14
        const val MAX_SERVINGS = 99
    }
}

public object AddToPlanTags {
    public const val DAY: String = "addToPlan:day"
}

/** Shows [session]'s dialog and the result as a snackbar with undo. */
@Composable
public fun AddToPlanHost(session: AddToPlanSession, snackbarHostState: SnackbarHostState) {
    val state by session.state.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    LaunchedEffect(session) {
        session.eventFlow.collect { event ->
            when (event) {
                is AddToPlanEvent.Planned -> {
                    val day = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, DAY_SHORT), locale)
                        .format(event.date)
                    val slot = resources.getString(event.slot.labelRes())
                    val result = snackbarHostState.showSnackbar(
                        resources.getString(R.string.add_to_plan_done, slot, day),
                        actionLabel = resources.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) session.undo()
                }
                AddToPlanEvent.Failed -> snackbarHostState.showSnackbar(resources.getString(R.string.add_to_plan_failed))
            }
        }
    }
    state?.let {
        AddToPlanDialog(
            state = it,
            onDay = session::changeDay,
            onSlot = session::pickSlot,
            onServings = session::changeServings,
            onConfirm = session::confirm,
            onDismiss = session::cancel,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddToPlanDialog(
    state: AddToPlanState,
    onDay: (Int) -> Unit,
    onSlot: (MealSlot) -> Unit,
    onServings: (Int) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_to_plan)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onDay(-1) }, enabled = state.day != state.days.first()) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.add_to_plan_earlier))
                    }
                    Text(
                        formatDate(state.day, DAY_LONG),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(AddToPlanTags.DAY),
                    )
                    IconButton(onClick = { onDay(1) }, enabled = state.day != state.days.last()) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.add_to_plan_later))
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.slots.forEach { slot ->
                        FilterChip(
                            selected = slot == state.slot,
                            onClick = { onSlot(slot) },
                            label = { Text(slotName(slot)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                state.servings?.let { servings ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.slot_servings, servings), modifier = Modifier.weight(1f))
                        IconButton(onClick = { onServings(-1) }, enabled = servings > 1) {
                            Icon(painterResource(R.drawable.ic_remove), contentDescription = stringResource(R.string.cook_fewer))
                        }
                        IconButton(onClick = { onServings(1) }) {
                            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cook_more))
                        }
                    }
                }
                if (state.alreadyPlanned.isNotEmpty()) {
                    val names = state.alreadyPlanned.map { now ->
                        when (now) {
                            is PlannedNow.Recipe -> now.name
                            is PlannedNow.Note -> now.text
                            PlannedNow.Leftovers -> stringResource(R.string.plan_leftovers)
                            PlannedNow.EatOut -> stringResource(R.string.plan_eat_out)
                            PlannedNow.MissingRecipe -> stringResource(R.string.plan_missing_recipe)
                        }
                    }
                    Text(
                        stringResource(R.string.add_to_plan_already, names.joinToString(", ")),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.add_to_plan_add))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cook_cancel)) } },
    )
}
