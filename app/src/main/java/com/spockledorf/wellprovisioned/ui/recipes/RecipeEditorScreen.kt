package com.spockledorf.wellprovisioned.ui.recipes

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.domain.model.Category
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.recipes.DirectionForm
import com.spockledorf.wellprovisioned.domain.recipes.FieldError
import com.spockledorf.wellprovisioned.domain.recipes.IngredientRowForm
import com.spockledorf.wellprovisioned.domain.recipes.RecipeField
import com.spockledorf.wellprovisioned.domain.recipes.RecipeForm
import com.spockledorf.wellprovisioned.domain.recipes.addDirection
import com.spockledorf.wellprovisioned.domain.recipes.addIngredient
import com.spockledorf.wellprovisioned.domain.recipes.moveDirection
import com.spockledorf.wellprovisioned.domain.recipes.moveIngredient
import com.spockledorf.wellprovisioned.domain.recipes.removeDirection
import com.spockledorf.wellprovisioned.domain.recipes.removeIngredient
import com.spockledorf.wellprovisioned.domain.recipes.updateDirection
import com.spockledorf.wellprovisioned.domain.recipes.updateIngredient
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme

/** Test tags for fields that repeat per row (0-based row index). */
public object EditorTags {
    public const val LIST: String = "editor"
    public fun amount(index: Int): String = "amount:$index"
    public fun unit(index: Int): String = "unit:$index"
    public fun ingredient(index: Int): String = "ingredient:$index"
    public fun prep(index: Int): String = "prep:$index"
    public fun step(index: Int): String = "step:$index"
}

@Composable
public fun RecipeEditorScreen(
    onClose: () -> Unit,
    /** The saved recipe's id, and whether it was new. */
    onSaved: (String, Boolean) -> Unit,
    viewModel: RecipeEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is RecipeEditorEvent.Saved -> onSaved(event.recipeId, event.wasNew)
                RecipeEditorEvent.FixErrors ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.editor_fix_errors))
                RecipeEditorEvent.SaveFailed ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.editor_save_failed))
            }
        }
    }

    RecipeEditorContent(
        state = state,
        onFormChange = viewModel::onFormChange,
        onSave = viewModel::save,
        onClose = onClose,
        snackbarHostState = snackbarHostState,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun RecipeEditorContent(
    state: RecipeEditorUiState,
    onFormChange: ((RecipeForm) -> RecipeForm) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val close = { if (state.hasChanges) confirmDiscard = true else onClose() }
    BackHandler(enabled = state.hasChanges) { confirmDiscard = true }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.editor_discard_title)) },
            text = { Text(stringResource(R.string.editor_discard_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onClose()
                }) { Text(stringResource(R.string.editor_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) {
                    Text(stringResource(R.string.editor_keep_editing))
                }
            },
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (state.isNew) R.string.editor_new_title else R.string.editor_edit_title))
                },
                navigationIcon = {
                    IconButton(onClick = close) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.editor_close))
                    }
                },
                actions = {
                    TextButton(onClick = onSave, enabled = !state.isLoading && !state.isSaving) {
                        Text(stringResource(R.string.action_save))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        if (!state.isLoading) {
            EditorFields(
                state = state,
                onFormChange = onFormChange,
                modifier = Modifier
                    .padding(padding)
                    .imePadding(),
            )
        }
    }
}

@Composable
private fun EditorFields(
    state: RecipeEditorUiState,
    onFormChange: ((RecipeForm) -> RecipeForm) -> Unit,
    modifier: Modifier = Modifier,
) {
    val form = state.form
    val errors = state.errors
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag(EditorTags.LIST),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "name") {
            TextInput(
                value = form.name,
                onValueChange = { text -> onFormChange { it.copy(name = text) } },
                label = stringResource(R.string.editor_name),
                error = errors[RecipeField.Name],
                capitalization = KeyboardCapitalization.Words,
            )
        }
        item(key = "category") {
            CategoryPicker(form.categoryId, state.categories) { id -> onFormChange { it.copy(categoryId = id) } }
        }
        item(key = "times") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberInput(
                    form.prepMinutes, R.string.editor_prep_minutes, errors[RecipeField.PrepMinutes], Modifier.weight(1f),
                ) { text -> onFormChange { it.copy(prepMinutes = text) } }
                NumberInput(
                    form.cookMinutes, R.string.editor_cook_minutes, errors[RecipeField.CookMinutes], Modifier.weight(1f),
                ) { text -> onFormChange { it.copy(cookMinutes = text) } }
            }
        }
        item(key = "servings") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberInput(
                    form.servings, R.string.editor_servings, errors[RecipeField.Servings], Modifier.weight(1f),
                ) { text -> onFormChange { it.copy(servings = text) } }
                NumberInput(
                    form.calories, R.string.editor_calories, errors[RecipeField.Calories], Modifier.weight(1f),
                ) { text -> onFormChange { it.copy(calories = text) } }
            }
        }
        item(key = "tags") {
            TextInput(
                value = form.tags,
                onValueChange = { text -> onFormChange { it.copy(tags = text) } },
                label = stringResource(R.string.editor_tags),
                supporting = stringResource(R.string.editor_tags_hint),
                capitalization = KeyboardCapitalization.None,
            )
        }

        item(key = "ingredients-title") { SectionTitle(stringResource(R.string.editor_ingredients)) }
        itemsIndexed(form.ingredients, key = { _, row -> row.key }) { index, row ->
            IngredientRowEditor(
                index = index,
                row = row,
                isLast = index == form.ingredients.lastIndex,
                units = state.units,
                quantityError = errors[RecipeField.IngredientQuantity(row.key)],
                nameError = errors[RecipeField.IngredientName(row.key)],
                onChange = { change -> onFormChange { it.updateIngredient(row.key, change) } },
                onMove = { by -> onFormChange { it.moveIngredient(row.key, by) } },
                onRemove = { onFormChange { it.removeIngredient(row.key) } },
            )
        }
        item(key = "add-ingredient") {
            AddButton(stringResource(R.string.editor_add_ingredient)) { onFormChange { it.addIngredient() } }
        }

        item(key = "directions-title") { SectionTitle(stringResource(R.string.editor_directions)) }
        itemsIndexed(form.directions, key = { _, step -> step.key }) { index, step ->
            StepEditor(
                index = index,
                step = step,
                isLast = index == form.directions.lastIndex,
                onChange = { text -> onFormChange { it.updateDirection(step.key, text) } },
                onMove = { by -> onFormChange { it.moveDirection(step.key, by) } },
                onRemove = { onFormChange { it.removeDirection(step.key) } },
            )
        }
        item(key = "add-step") {
            AddButton(stringResource(R.string.editor_add_step)) { onFormChange { it.addDirection() } }
        }

        item(key = "notes") {
            TextInput(
                value = form.notes,
                onValueChange = { text -> onFormChange { it.copy(notes = text) } },
                label = stringResource(R.string.editor_notes),
                singleLine = false,
            )
        }
        item(key = "source") {
            TextInput(
                value = form.sourceUrl,
                onValueChange = { text -> onFormChange { it.copy(sourceUrl = text) } },
                label = stringResource(R.string.editor_source),
                keyboardType = KeyboardType.Uri,
                capitalization = KeyboardCapitalization.None,
            )
        }
        item(key = "hint") {
            Text(
                stringResource(R.string.editor_complete_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier
            .padding(top = 8.dp)
            .semantics { heading() },
    )
}

@Composable
private fun AddButton(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) {
        Icon(Icons.Filled.Add, contentDescription = null)
        Text(label, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun errorText(error: FieldError?): String? = when (error) {
    null -> null
    FieldError.REQUIRED -> stringResource(R.string.editor_error_required)
    FieldError.NOT_A_WHOLE_NUMBER -> stringResource(R.string.editor_error_whole_number)
    FieldError.OUT_OF_RANGE -> stringResource(R.string.editor_error_out_of_range)
    FieldError.NOT_AN_AMOUNT -> stringResource(R.string.editor_error_amount)
}

@Composable
private fun TextInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: FieldError? = null,
    errorMessage: String? = errorText(error),
    supporting: String? = null,
    placeholder: String? = null,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
) {
    val supportingText = errorMessage ?: supporting
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        isError = errorMessage != null,
        supportingText = supportingText?.let { { Text(it) } },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        keyboardOptions = KeyboardOptions(
            capitalization = capitalization,
            keyboardType = keyboardType,
            imeAction = if (singleLine) ImeAction.Next else ImeAction.Default,
        ),
    )
}

@Composable
private fun NumberInput(
    value: String,
    @StringRes labelRes: Int,
    error: FieldError?,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit,
) {
    TextInput(
        value = value,
        onValueChange = onValueChange,
        label = stringResource(labelRes),
        error = error,
        keyboardType = KeyboardType.Number,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Picker(
    label: String,
    selectedLabel: String,
    options: List<Pair<T, String>>,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.exposedDropdownSize(),
        ) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        expanded = false
                        onSelected(value)
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

@Composable
private fun CategoryPicker(selectedId: String?, categories: List<Category>, onSelected: (String?) -> Unit) {
    val none = stringResource(R.string.editor_category_none)
    Picker(
        label = stringResource(R.string.editor_category),
        selectedLabel = categories.firstOrNull { it.id == selectedId }?.name ?: none,
        options = listOf<Pair<String?, String>>(null to none) + categories.map { it.id to it.name },
        onSelected = onSelected,
    )
}

private fun UnitDef.shortLabel(): String = abbr.ifBlank { singular }

private fun UnitDef.menuLabel(): String =
    if (abbr.isBlank() || abbr == singular) singular else "$singular ($abbr)"

@Composable
private fun UnitPicker(
    selectedId: String?,
    units: List<UnitDef>,
    onSelected: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val none = stringResource(R.string.editor_unit_none)
    Picker(
        label = stringResource(R.string.editor_unit),
        selectedLabel = units.firstOrNull { it.id == selectedId }?.shortLabel() ?: none,
        options = listOf<Pair<String?, String>>(null to none) + units.map { it.id to it.menuLabel() },
        onSelected = onSelected,
        modifier = modifier,
    )
}

@Composable
private fun RowControls(
    label: String,
    isFirst: Boolean,
    isLast: Boolean,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        IconButton(onClick = { onMove(-1) }, enabled = !isFirst) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.editor_move_up, label))
        }
        IconButton(onClick = { onMove(1) }, enabled = !isLast) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.editor_move_down, label))
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.editor_remove, label))
        }
    }
}

@Composable
private fun IngredientRowEditor(
    index: Int,
    row: IngredientRowForm,
    isLast: Boolean,
    units: List<UnitDef>,
    quantityError: FieldError?,
    nameError: FieldError?,
    onChange: ((IngredientRowForm) -> IngredientRowForm) -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    val label = row.name.trim().ifEmpty { stringResource(R.string.editor_ingredient_row, index + 1) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                TextInput(
                    value = row.quantity,
                    onValueChange = { text -> onChange { it.copy(quantity = text) } },
                    label = stringResource(R.string.editor_amount),
                    placeholder = stringResource(R.string.editor_amount_hint),
                    error = quantityError,
                    capitalization = KeyboardCapitalization.None,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(EditorTags.amount(index)),
                )
                UnitPicker(
                    selectedId = row.unitId,
                    units = units,
                    onSelected = { id -> onChange { it.copy(unitId = id) } },
                    modifier = Modifier
                        .weight(1.2f)
                        .testTag(EditorTags.unit(index)),
                )
            }
            TextInput(
                value = row.name,
                onValueChange = { text -> onChange { it.copy(name = text) } },
                label = stringResource(R.string.editor_ingredient),
                errorMessage = if (nameError != null) stringResource(R.string.editor_error_ingredient_name) else null,
                modifier = Modifier.testTag(EditorTags.ingredient(index)),
            )
            TextInput(
                value = row.prep,
                onValueChange = { text -> onChange { it.copy(prep = text) } },
                label = stringResource(R.string.editor_prep_note),
                placeholder = stringResource(R.string.editor_prep_note_hint),
                capitalization = KeyboardCapitalization.None,
                modifier = Modifier.testTag(EditorTags.prep(index)),
            )
            RowControls(label, isFirst = index == 0, isLast = isLast, onMove = onMove, onRemove = onRemove)
        }
    }
}

@Composable
private fun StepEditor(
    index: Int,
    step: DirectionForm,
    isLast: Boolean,
    onChange: (String) -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    Column {
        TextInput(
            value = step.text,
            onValueChange = onChange,
            label = stringResource(R.string.editor_step, index + 1),
            singleLine = false,
            modifier = Modifier.testTag(EditorTags.step(index)),
        )
        RowControls(
            stringResource(R.string.editor_step_row, index + 1),
            isFirst = index == 0,
            isLast = isLast,
            onMove = onMove,
            onRemove = onRemove,
        )
    }
}

@Preview(showBackground = true, heightDp = 1400)
@Composable
private fun RecipeEditorPreview() {
    WellProvisionedTheme {
        RecipeEditorContent(
            state = RecipeEditorUiState(
                isLoading = false,
                form = RecipeForm(
                    name = "Spinach Feta Pizza",
                    prepMinutes = "4.5",
                    ingredients = listOf(
                        IngredientRowForm(quantity = "1/2", unitId = "tsp", name = "Salt"),
                        IngredientRowForm(quantity = "x"),
                    ),
                    directions = listOf(DirectionForm(text = "Make the dough.")),
                ),
                errors = mapOf(RecipeField.PrepMinutes to FieldError.NOT_A_WHOLE_NUMBER),
            ),
            onFormChange = {},
            onSave = {},
            onClose = {},
        )
    }
}
