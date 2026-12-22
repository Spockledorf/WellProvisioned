package com.spockledorf.wellprovisioned.ui.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.plan.DateRange
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import com.spockledorf.wellprovisioned.ui.components.LoadErrorState
import com.spockledorf.wellprovisioned.ui.components.LoadingState
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle

/** Test tags for the plan grid. */
public object PlanTags {
    public const val LIST: String = "plan"
    /** A meal's first row: its first item, or "Add" when it is empty. */
    public fun cell(date: LocalDate, slot: MealSlot): String = "cell:${date.toEpochDay()}:${slot.name}"

    /** Any item of a meal, by its id. */
    public fun item(id: String): String = "item:$id"

    /** A planned recipe's Edit button; its line opens the recipe (M12). */
    public fun edit(id: String): String = "edit:$id"

    /** The "Add another" button of a meal that has something (M12). */
    public fun add(date: LocalDate, slot: MealSlot): String = "add:${date.toEpochDay()}:${slot.name}"
}

@Composable
public fun PlanScreen(
    /** Opens the editor for one item, or for a new item of the meal when the id is null. */
    onEditItem: (LocalDate, MealSlot, String?) -> Unit,
    /** Opens a planned recipe's page, with the servings planned if not the recipe's own (M12). */
    onOpenRecipe: (String, Int?) -> Unit,
    onOpenShop: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: PlanViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is PlanEvent.Copied -> {
                    val result = snackbarHostState.showSnackbar(
                        message = resources.getQuantityString(R.plurals.plan_copied, event.count, event.count),
                        actionLabel = resources.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoCopy()
                }
                PlanEvent.NothingToCopy ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.plan_nothing_to_copy))
                is PlanEvent.Removed -> {
                    val result = snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.plan_removed, resources.getString(event.slot.labelRes())),
                        actionLabel = resources.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoRemove()
                }
                PlanEvent.UndoFailed -> snackbarHostState.showSnackbar(resources.getString(R.string.plan_restore_failed))
                PlanEvent.ShoppingListMade -> onOpenShop()
                PlanEvent.ShoppingListFailed ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.shop_generate_failed))
            }
        }
    }

    PlanContent(
        state = state,
        snackbarHostState = snackbarHostState,
        actions = PlanActions(
            onPreviousWeek = viewModel::previousWeek,
            onNextWeek = viewModel::nextWeek,
            onThisWeek = viewModel::thisWeek,
            onCopyLastWeek = viewModel::copyLastWeek,
            onMakeShoppingList = viewModel::makeShoppingList,
            onOpenSettings = onOpenSettings,
            onWeekStartChange = viewModel::setWeekStart,
            onVisibleSlotsChange = viewModel::setVisibleSlots,
            onEditItem = onEditItem,
            onOpenRecipe = onOpenRecipe,
        ),
    )
}

public data class PlanActions(
    val onPreviousWeek: () -> Unit = {},
    val onNextWeek: () -> Unit = {},
    val onThisWeek: () -> Unit = {},
    val onCopyLastWeek: () -> Unit = {},
    val onMakeShoppingList: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onWeekStartChange: (WeekStart) -> Unit = {},
    val onVisibleSlotsChange: (Set<MealSlot>) -> Unit = {},
    val onEditItem: (LocalDate, MealSlot, String?) -> Unit = { _, _, _ -> },
    val onOpenRecipe: (String, Int?) -> Unit = { _, _ -> },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun PlanContent(
    state: PlanUiState,
    actions: PlanActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    var dialog by rememberSaveable { mutableStateOf(PlanDialog.NONE) }
    when (dialog) {
        PlanDialog.WEEK_START -> WeekStartDialog(
            current = state.weekStart,
            onSelect = {
                actions.onWeekStartChange(it)
                dialog = PlanDialog.NONE
            },
            onDismiss = { dialog = PlanDialog.NONE },
        )
        PlanDialog.MEALS -> MealsShownDialog(
            visible = state.visibleSlots,
            onChange = actions.onVisibleSlotsChange,
            onDismiss = { dialog = PlanDialog.NONE },
        )
        PlanDialog.NONE -> Unit
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.plan_title))
                        state.week?.let { week ->
                            Text(
                                stringResource(
                                    R.string.plan_week_range,
                                    formatDate(week.start, MONTH_DAY),
                                    formatDate(week.end, MONTH_DAY),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    if (!state.isCurrentWeek) {
                        TextButton(onClick = actions.onThisWeek) { Text(stringResource(R.string.plan_this_week)) }
                    }
                    IconButton(onClick = actions.onPreviousWeek) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.plan_previous_week))
                    }
                    IconButton(onClick = actions.onNextWeek) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.plan_next_week))
                    }
                    OverflowMenu(
                        onMakeShoppingList = actions.onMakeShoppingList,
                        onCopyLastWeek = actions.onCopyLastWeek,
                        onWeekStart = { dialog = PlanDialog.WEEK_START },
                        onMeals = { dialog = PlanDialog.MEALS },
                        onSettings = actions.onOpenSettings,
                    )
                },
            )
        },
    ) { padding ->
        when {
            state.loadFailed -> LoadErrorState(Modifier.padding(padding))
            state.isLoading -> LoadingState(Modifier.padding(padding))
        }
        if (!state.isLoading && !state.loadFailed) {
            LazyColumn(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .testTag(PlanTags.LIST),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.days, key = { it.date.toEpochDay() }) { day ->
                    DayCard(day, onEditItem = actions.onEditItem, onOpenRecipe = actions.onOpenRecipe)
                }
            }
        }
    }
}

private enum class PlanDialog { NONE, WEEK_START, MEALS }

@Composable
private fun OverflowMenu(
    onMakeShoppingList: () -> Unit,
    onCopyLastWeek: () -> Unit,
    onWeekStart: () -> Unit,
    onMeals: () -> Unit,
    onSettings: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf(
                R.string.plan_make_shopping_list to onMakeShoppingList,
                R.string.plan_copy_last_week to onCopyLastWeek,
                R.string.plan_week_starts_on to onWeekStart,
                R.string.plan_meals_shown to onMeals,
                R.string.settings_open to onSettings,
            ).forEach { (label, action) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    onClick = {
                        open = false
                        action()
                    },
                )
            }
        }
    }
}

@Composable
private fun DayCard(
    day: PlanDayUi,
    onEditItem: (LocalDate, MealSlot, String?) -> Unit,
    onOpenRecipe: (String, Int?) -> Unit,
) {
    val colors = if (day.isToday) {
        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    } else {
        CardDefaults.cardColors()
    }
    Card(colors = colors, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
                .semantics(mergeDescendants = true) { heading() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(formatDate(day.date, DAY_LONG), style = MaterialTheme.typography.titleMedium)
            if (day.isToday) {
                Text(
                    stringResource(R.string.plan_today),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        day.cells.forEachIndexed { index, cell ->
            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            SlotRow(day.date, cell, onEditItem = { id -> onEditItem(day.date, cell.slot, id) }, onOpenRecipe = onOpenRecipe)
        }
    }
}

/**
 * One meal: its label, then each item on its own line (M12). A recipe's line opens the recipe,
 * with an Edit button beside it; any other item's line opens its editor. An empty meal is one
 * "Add" row; a meal with something has an Add button for another item.
 */
@Composable
private fun SlotRow(
    date: LocalDate,
    cell: PlanCellUi,
    onEditItem: (String?) -> Unit,
    onOpenRecipe: (String, Int?) -> Unit,
) {
    val slot = slotName(cell.slot)
    val day = formatDate(date, DAY_LONG)
    if (cell.items.isEmpty()) {
        MealLine(
            description = stringResource(R.string.plan_cell_description, slot, day, stringResource(R.string.plan_cell_empty)),
            actionLabel = stringResource(R.string.plan_cell_action),
            tag = PlanTags.cell(date, cell.slot),
            onClick = { onEditItem(null) },
        ) {
            SlotLabel(slot)
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    stringResource(R.string.plan_add_meal),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
        return
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            cell.items.forEachIndexed { index, item ->
                val text = contentText(item.content)
                val recipeId = item.recipeId
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MealLine(
                        description = stringResource(R.string.plan_cell_description, slot, day, text),
                        actionLabel = stringResource(if (recipeId != null) R.string.plan_open_recipe else R.string.plan_cell_action),
                        tag = if (index == 0) PlanTags.cell(date, cell.slot) else PlanTags.item(item.id),
                        onClick = {
                            if (recipeId != null) {
                                onOpenRecipe(recipeId, (item.content as? SlotContent.Recipe)?.servings)
                            } else {
                                onEditItem(item.id)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        // The label once, beside the first item; the rest line up under it.
                        if (index == 0) SlotLabel(slot) else Box(Modifier.width(SLOT_LABEL_WIDTH))
                        Text(
                            text,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (item.content is SlotContent.Recipe) FontWeight.Medium else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (recipeId != null) {
                        IconButton(onClick = { onEditItem(item.id) }, modifier = Modifier.testTag(PlanTags.edit(item.id))) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = stringResource(R.string.plan_edit_item, text, slot, day),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        IconButton(
            onClick = { onEditItem(null) },
            modifier = Modifier.testTag(PlanTags.add(date, cell.slot)),
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = stringResource(R.string.plan_add_to_meal, slot, day),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun SlotLabel(slot: String) {
    Text(
        slot,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.width(SLOT_LABEL_WIDTH),
    )
}

/** A tappable line of the plan, read by TalkBack as one sentence. */
@Composable
private fun MealLine(
    description: String,
    actionLabel: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            // Before clearAndSetSemantics, which would clear it.
            .testTag(tag)
            .clickable(onClickLabel = actionLabel, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                onClick(label = actionLabel) {
                    onClick()
                    true
                }
            }
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

private val SLOT_LABEL_WIDTH = 80.dp

@Composable
internal fun WeekStartDialog(current: WeekStart, onSelect: (WeekStart) -> Unit, onDismiss: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val options = listOf<Pair<WeekStart, String>>(WeekStart.Today to stringResource(R.string.plan_week_start_rolling)) +
        DayOfWeek.entries.map { WeekStart.On(it) to it.getDisplayName(TextStyle.FULL, locale) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plan_week_starts_on)) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = value == current, role = Role.RadioButton, onClick = { onSelect(value) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = value == current, onClick = null)
                        Text(label, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.plan_dialog_done)) } },
    )
}

@Composable
internal fun MealsShownDialog(visible: Set<MealSlot>, onChange: (Set<MealSlot>) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plan_meals_shown)) },
        text = {
            Column {
                MealSlot.entries.forEach { slot ->
                    val checked = slot in visible
                    // At least one meal stays shown.
                    val enabled = !checked || visible.size > 1
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = checked,
                                enabled = enabled,
                                role = Role.Checkbox,
                                onValueChange = { onChange(if (it) visible + slot else visible - slot) },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
                        Text(slotName(slot), modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.plan_dialog_done)) } },
    )
}

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun PlanPreview() {
    val monday = LocalDate.of(2026, 12, 14)
    WellProvisionedTheme {
        PlanContent(
            state = PlanUiState(
                isLoading = false,
                week = DateRange(monday, monday.plusDays(6)),
                days = listOf(
                    PlanDayUi(
                        monday, isToday = true,
                        cells = listOf(
                            PlanCellUi(MealSlot.BREAKFAST),
                            PlanCellUi(MealSlot.LUNCH, listOf(PlanItemUi("a", SlotContent.Note("Chicken Salad")))),
                            PlanCellUi(
                                MealSlot.DINNER,
                                listOf(
                                    PlanItemUi("b", SlotContent.Recipe("Chili"), recipeId = "chili"),
                                    PlanItemUi("c", SlotContent.Recipe("Cornbread"), recipeId = "cornbread"),
                                    PlanItemUi("d", SlotContent.Note("Salad")),
                                ),
                            ),
                        ),
                    ),
                    PlanDayUi(
                        monday.plusDays(1), isToday = false,
                        cells = listOf(
                            PlanCellUi(MealSlot.BREAKFAST),
                            PlanCellUi(MealSlot.LUNCH, listOf(PlanItemUi("e", SlotContent.Leftovers("Chili")))),
                            PlanCellUi(MealSlot.DINNER, listOf(PlanItemUi("f", SlotContent.EatOut("Date night")))),
                        ),
                    ),
                ),
            ),
            actions = PlanActions(),
        )
    }
}
