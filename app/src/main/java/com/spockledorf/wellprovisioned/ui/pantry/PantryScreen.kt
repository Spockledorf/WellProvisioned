package com.spockledorf.wellprovisioned.ui.pantry

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.spockledorf.wellprovisioned.domain.model.Aisle
import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.PantryItem
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.pantry.PantrySection
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.ui.components.EmptyState
import com.spockledorf.wellprovisioned.ui.components.LoadErrorState
import com.spockledorf.wellprovisioned.ui.components.LoadingState
import com.spockledorf.wellprovisioned.ui.components.MenuEntry
import com.spockledorf.wellprovisioned.ui.components.OverflowMenu
import com.spockledorf.wellprovisioned.ui.components.menuLabel
import com.spockledorf.wellprovisioned.ui.components.shortLabel
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme

public object PantryTags {
    public const val LIST: String = "pantry"
    public fun item(key: String): String = "pantry:$key"
}

@Composable
public fun PantryScreen(onOpenSettings: () -> Unit, viewModel: PantryViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is PantryEvent.Deleted -> {
                    val result = snackbarHostState.showSnackbar(
                        resources.getString(R.string.pantry_deleted, event.name),
                        actionLabel = resources.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete()
                }
                PantryEvent.SaveFailed -> snackbarHostState.showSnackbar(resources.getString(R.string.pantry_save_failed))
            }
        }
    }

    PantryContent(
        state = state,
        snackbarHostState = snackbarHostState,
        actions = PantryActions(
            onAdd = viewModel::startAdding,
            onEdit = viewModel::startEditing,
            onDelete = viewModel::delete,
            onFormChange = viewModel::onFormChange,
            onSave = viewModel::save,
            onCancel = viewModel::cancel,
            onOpenSettings = onOpenSettings,
        ),
    )
}

public data class PantryActions(
    val onAdd: () -> Unit = {},
    val onEdit: (String) -> Unit = {},
    val onDelete: (String) -> Unit = {},
    val onFormChange: ((PantryForm) -> PantryForm) -> Unit = {},
    val onSave: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun PantryContent(
    state: PantryUiState,
    actions: PantryActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    state.form?.let { PantryItemDialog(it, state.units, actions) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pantry_title)) },
                actions = {
                    OverflowMenu(listOf(MenuEntry(stringResource(R.string.settings_open), onClick = actions.onOpenSettings)))
                },
            )
        },
        floatingActionButton = {
            if (!state.isLoading && !state.loadFailed) {
                // The content-slot form keeps the label in the accessibility tree.
                ExtendedFloatingActionButton(onClick = actions.onAdd) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text(stringResource(R.string.pantry_add), modifier = Modifier.padding(start = 12.dp))
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        when {
            state.loadFailed -> LoadErrorState(Modifier.padding(padding))
            state.isLoading -> LoadingState(Modifier.padding(padding))
            state.isEmpty -> EmptyState(
                title = stringResource(R.string.pantry_empty_title),
                message = stringResource(R.string.pantry_empty_message),
                modifier = Modifier.padding(padding),
            )
            else -> LazyColumn(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .testTag(PantryTags.LIST),
                // Room for the button over the last row.
                contentPadding = PaddingValues(bottom = 88.dp),
            ) {
                state.sections.forEach { section ->
                    item(key = "aisle:${section.aisle?.id}") { AisleHeader(section.aisle) }
                    items(section.items, key = { it.id }) { item ->
                        PantryRow(item, onEdit = { actions.onEdit(item.id) }, onDelete = { actions.onDelete(item.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun AisleHeader(aisle: Aisle?) {
    Column {
        HorizontalDivider()
        Text(
            aisle?.name ?: stringResource(R.string.pantry_other_aisle),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
                .semantics { heading() },
        )
    }
}

@Composable
private fun PantryRow(item: PantryItem, onEdit: () -> Unit, onDelete: () -> Unit) {
    ListItem(
        headlineContent = { Text(item.displayName) },
        supportingContent = { Text(amountText(item)) },
        trailingContent = {
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.pantry_delete, item.displayName))
            }
        },
        modifier = Modifier
            .testTag(PantryTags.item(item.key))
            .clickable(role = Role.Button, onClick = onEdit),
    )
}

@Composable
private fun amountText(item: PantryItem): String = when {
    item.alwaysHave -> stringResource(R.string.pantry_always_have)
    item.quantity != null -> QuantityFormatter.format(QuantityLine(item.quantity, item.unit))
    else -> stringResource(R.string.pantry_some)
}

@Composable
private fun PantryItemDialog(form: PantryForm, units: List<UnitDef>, actions: PantryActions) {
    AlertDialog(
        onDismissRequest = actions.onCancel,
        title = { Text(stringResource(if (form.id == null) R.string.pantry_dialog_add else R.string.pantry_dialog_edit)) },
        text = {
            // Scrolls on short screens or large fonts, so nothing is squeezed below 48dp.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = form.name,
                    onValueChange = { name -> actions.onFormChange { it.copy(name = name) } },
                    label = { Text(stringResource(R.string.pantry_name)) },
                    isError = form.nameMissing,
                    supportingText = if (form.nameMissing) {
                        { Text(stringResource(R.string.pantry_name_missing)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = form.alwaysHave,
                            role = Role.Switch,
                            onValueChange = { on -> actions.onFormChange { it.copy(alwaysHave = on) } },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.pantry_always_have), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.pantry_always_have_summary),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = form.alwaysHave, onCheckedChange = null)
                }
                if (!form.alwaysHave) {
                    OutlinedTextField(
                        value = form.amount,
                        onValueChange = { amount -> actions.onFormChange { it.copy(amount = amount) } },
                        label = { Text(stringResource(R.string.pantry_amount)) },
                        placeholder = { Text(stringResource(R.string.pantry_amount_hint)) },
                        isError = form.amountInvalid,
                        supportingText = if (form.amountInvalid) {
                            { Text(stringResource(R.string.pantry_amount_invalid)) }
                        } else {
                            null
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    UnitMenu(
                        selectedId = form.unitId,
                        units = units,
                        onSelected = { unitId -> actions.onFormChange { it.copy(unitId = unitId) } },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = actions.onSave) { Text(stringResource(R.string.pantry_save)) } },
        dismissButton = { TextButton(onClick = actions.onCancel) { Text(stringResource(R.string.pantry_cancel)) } },
    )
}

/**
 * The unit as a button that opens a menu. A plain menu rather than the editor's exposed dropdown
 * field, which measures itself against the window and does not settle inside a dialog.
 */
@Composable
private fun UnitMenu(selectedId: String?, units: List<UnitDef>, onSelected: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val none = stringResource(R.string.editor_unit_none)
    val selected = units.firstOrNull { it.id == selectedId }?.shortLabel() ?: none
    val label = stringResource(R.string.pantry_unit_button, selected)
    Box {
        OutlinedButton(
            onClick = { open = true },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            Text(label, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (listOf<Pair<String?, String>>(null to none) + units.map { it.id to it.menuLabel() }).forEach { (id, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        open = false
                        onSelected(id)
                    },
                )
            }
        }
    }
}

private val previewCup = UnitDef("cup", "cup", "cups", "cup", Dimension.VOLUME, 236.588)

private val previewState = PantryUiState(
    isLoading = false,
    sections = listOf(
        PantrySection(
            Aisle("baking", "Baking & Spices", 1),
            listOf(
                PantryItem("1", "all purpose flour", "All-purpose flour", quantity = 2.0, unit = previewCup),
                PantryItem("2", "salt", "Salt", alwaysHave = true),
            ),
        ),
        PantrySection(null, listOf(PantryItem("3", "rice", "Rice"))),
    ),
)

@Preview(showBackground = true, heightDp = 640)
@Composable
private fun PantryPreview() {
    WellProvisionedTheme { PantryContent(state = previewState, actions = PantryActions()) }
}

@Preview(showBackground = true, heightDp = 640)
@Composable
private fun PantryDialogPreview() {
    WellProvisionedTheme {
        PantryContent(
            state = previewState.copy(form = PantryForm(name = "Flour", amount = "2", unitId = "cup"), units = listOf(previewCup)),
            actions = PantryActions(),
        )
    }
}
