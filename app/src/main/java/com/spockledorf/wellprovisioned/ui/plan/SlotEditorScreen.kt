package com.spockledorf.wellprovisioned.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.RecipeSummary
import com.spockledorf.wellprovisioned.ui.recipes.CookedItHost
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import java.time.LocalDate

public object SlotEditorTags {
    public const val LIST: String = "slotEditor"
    public const val NOTE: String = "slotEditor:note"
    public const val EAT_OUT: String = "slotEditor:eatOut"
    public const val MOVE_UP: String = "slotEditor:moveUp"
    public const val MOVE_DOWN: String = "slotEditor:moveDown"
}

/**
 * Edits one item of a meal, or adds one (M12). [onRemove] hands the removal to the plan screen so
 * its undo snackbar outlives this screen.
 */
@Composable
public fun SlotEditorScreen(
    onClose: () -> Unit,
    onRemove: (String) -> Unit,
    /** Opens cook mode for a recipe and servings (M9); null hides the button. */
    onCook: ((String, Int?) -> Unit)? = null,
    viewModel: SlotEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                SlotEditorEvent.Saved -> onClose()
                SlotEditorEvent.SaveFailed -> snackbarHostState.showSnackbar(resources.getString(R.string.slot_editor_save_failed))
            }
        }
    }
    CookedItHost(viewModel.cooking, snackbarHostState)
    SlotEditorContent(
        state = state,
        snackbarHostState = snackbarHostState,
        actions = SlotEditorActions(
            onFewer = { viewModel.changeServings(-1) },
            onMore = { viewModel.changeServings(1) },
            onCook = onCook?.let { open -> { state.planned?.let { open(it.recipeId, it.servings) } } },
            onCooked = viewModel::startCooked,
            onClose = onClose,
            onSave = viewModel::save,
            onRemove = { viewModel.entryId?.let(onRemove) },
            onMoveUp = { viewModel.move(-1) },
            onMoveDown = { viewModel.move(1) },
            onTypeChange = viewModel::onTypeChange,
            onQueryChange = viewModel::onQueryChange,
            onRecipePicked = viewModel::onRecipePicked,
            onNoteChange = viewModel::onNoteChange,
            onEatOutChange = viewModel::onEatOutChange,
            onLeftoversFromChange = viewModel::onLeftoversFromChange,
        ),
    )
}

public data class SlotEditorActions(
    val onClose: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onRemove: () -> Unit = {},
    val onMoveUp: () -> Unit = {},
    val onMoveDown: () -> Unit = {},
    val onTypeChange: (MealEntryType) -> Unit = {},
    val onQueryChange: (String) -> Unit = {},
    val onRecipePicked: (String) -> Unit = {},
    val onNoteChange: (String) -> Unit = {},
    val onEatOutChange: (String) -> Unit = {},
    val onLeftoversFromChange: (String?) -> Unit = {},
    val onFewer: () -> Unit = {},
    val onMore: () -> Unit = {},
    val onCook: (() -> Unit)? = null,
    val onCooked: () -> Unit = {},
)

private fun MealEntryType.labelRes(): Int = when (this) {
    MealEntryType.RECIPE -> R.string.slot_type_recipe
    MealEntryType.NOTE -> R.string.slot_type_note
    MealEntryType.LEFTOVERS -> R.string.slot_type_leftovers
    MealEntryType.EAT_OUT -> R.string.slot_type_eat_out
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
public fun SlotEditorContent(
    state: SlotEditorUiState,
    actions: SlotEditorActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val draft = state.draft
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = actions.onClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_back))
                    }
                },
                title = {
                    Column {
                        Text(slotName(state.slot))
                        Text(
                            formatDate(state.date, DAY_LONG),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (state.isFilled) {
                        TextButton(onClick = actions.onRemove) { Text(stringResource(R.string.slot_editor_remove)) }
                    }
                    // A recipe is saved by tapping it.
                    if (draft.type != MealEntryType.RECIPE) {
                        TextButton(onClick = actions.onSave) { Text(stringResource(R.string.action_save)) }
                    }
                },
            )
        },
    ) { padding ->
        if (state.isLoading) return@Scaffold
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .testTag(SlotEditorTags.LIST),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            state.planned?.let { meal -> item(key = "planned") { PlannedMealCard(meal, actions) } }
            if (state.isFilled && state.mealSize > 1) item(key = "order") { OrderRow(state, actions) }
            item(key = "types") {
                FlowRow(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MealEntryType.entries.forEach { type ->
                        FilterChip(
                            selected = draft.type == type,
                            onClick = { actions.onTypeChange(type) },
                            label = { Text(stringResource(type.labelRes())) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
            when (draft.type) {
                MealEntryType.RECIPE -> {
                    item(key = "search") {
                        OutlinedTextField(
                            value = draft.query,
                            onValueChange = actions.onQueryChange,
                            label = { Text(stringResource(R.string.slot_editor_search)) },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (draft.query.isNotEmpty()) {
                                    IconButton(onClick = { actions.onQueryChange("") }) {
                                        Icon(Icons.Filled.Clear, stringResource(R.string.action_clear_search))
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    if (!state.hasAnyRecipes) {
                        item(key = "none") {
                            Text(
                                stringResource(R.string.slot_editor_no_recipes),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                    items(state.recipes, key = { it.id }) { recipe ->
                        RecipeChoice(recipe, selected = recipe.id == draft.recipeId, onClick = { actions.onRecipePicked(recipe.id) })
                    }
                }
                MealEntryType.NOTE -> item(key = "note") {
                    OutlinedTextField(
                        value = draft.note,
                        onValueChange = actions.onNoteChange,
                        label = { Text(stringResource(R.string.slot_editor_note)) },
                        placeholder = { Text(stringResource(R.string.slot_editor_note_hint)) },
                        isError = draft.showNoteError,
                        supportingText = if (draft.showNoteError) {
                            { Text(stringResource(R.string.slot_editor_note_required)) }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag(SlotEditorTags.NOTE),
                    )
                }
                MealEntryType.EAT_OUT -> item(key = "eatOut") {
                    OutlinedTextField(
                        value = draft.eatOut,
                        onValueChange = actions.onEatOutChange,
                        label = { Text(stringResource(R.string.slot_editor_eat_out)) },
                        placeholder = { Text(stringResource(R.string.slot_editor_eat_out_hint)) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag(SlotEditorTags.EAT_OUT),
                    )
                }
                MealEntryType.LEFTOVERS -> {
                    item(key = "leftoversLabel") {
                        Text(
                            stringResource(R.string.slot_editor_leftovers_from),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
                        )
                    }
                    item(key = "leftoversNone") {
                        LeftoverChoice(
                            label = stringResource(R.string.slot_editor_leftovers_unspecified),
                            selected = draft.leftoversFromId == null,
                            onClick = { actions.onLeftoversFromChange(null) },
                        )
                    }
                    items(state.leftoverOptions, key = { it.entryId }) { option ->
                        LeftoverChoice(
                            label = stringResource(
                                R.string.slot_editor_source,
                                option.recipeName,
                                formatDate(option.date, DAY_SHORT),
                                slotName(option.slot),
                            ),
                            selected = draft.leftoversFromId == option.entryId,
                            onClick = { actions.onLeftoversFromChange(option.entryId) },
                        )
                    }
                }
            }
        }
    }
}

/** The recipe in this slot: its servings, cook mode and "Cooked it" (M9). */
@Composable
private fun PlannedMealCard(meal: PlannedMeal, actions: SlotEditorActions) {
    OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(meal.name, style = MaterialTheme.typography.titleMedium)
            val servings = meal.servings
            if (servings != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.slot_servings, servings), style = MaterialTheme.typography.bodyLarge)
                        meal.recipeServings?.takeIf { it != servings }?.let {
                            Text(
                                stringResource(R.string.slot_servings_recipe, it),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(onClick = actions.onFewer, enabled = servings > 1) {
                        Icon(painterResource(R.drawable.ic_remove), contentDescription = stringResource(R.string.cook_fewer))
                    }
                    IconButton(onClick = actions.onMore) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cook_more))
                    }
                }
            } else {
                Text(
                    stringResource(R.string.slot_servings_unknown),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.onCook?.let { cook ->
                    Button(onClick = cook, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.cook_mode_start))
                    }
                }
                OutlinedButton(onClick = actions.onCooked, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.recipe_cooked_it))
                }
            }
        }
    }
}

@Composable
private fun RecipeChoice(recipe: RecipeSummary, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(recipe.name) },
        leadingContent = if (recipe.isFavorite) {
            { Icon(Icons.Filled.Favorite, contentDescription = stringResource(R.string.recipes_favorite), tint = MaterialTheme.colorScheme.primary) }
        } else {
            null
        },
        trailingContent = if (selected) {
            { Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.slot_editor_selected)) }
        } else {
            null
        },
        modifier = Modifier
            .selectable(selected = selected, role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected },
    )
}

@Composable
private fun LeftoverChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 12.dp))
    }
}

/** "Item 2 of 3 in this meal", with move up and down (M12). */
@Composable
private fun OrderRow(state: SlotEditorUiState, actions: SlotEditorActions) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.slot_editor_position, state.position + 1, state.mealSize),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = actions.onMoveUp,
            enabled = state.position > 0,
            modifier = Modifier.testTag(SlotEditorTags.MOVE_UP),
        ) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.slot_editor_move_up))
        }
        IconButton(
            onClick = actions.onMoveDown,
            enabled = state.position < state.mealSize - 1,
            modifier = Modifier.testTag(SlotEditorTags.MOVE_DOWN),
        ) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.slot_editor_move_down))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SlotEditorPreview() {
    WellProvisionedTheme {
        SlotEditorContent(
            state = SlotEditorUiState(
                isLoading = false,
                date = LocalDate.of(2026, 12, 15),
                slot = MealSlot.DINNER,
                recipes = listOf(
                    RecipeSummary("1", "Tacos", null, isFavorite = true, isComplete = true, tags = emptyList()),
                    RecipeSummary("2", "Tortellini", null, isFavorite = false, isComplete = true, tags = emptyList()),
                ),
                hasAnyRecipes = true,
                isFilled = true,
                position = 1,
                mealSize = 3,
            ),
            actions = SlotEditorActions(),
        )
    }
}
