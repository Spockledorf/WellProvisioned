package com.spockledorf.wellprovisioned.ui.shop

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.domain.model.Aisle
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingList
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.domain.shopping.AisleSection
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingListText
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingSections
import com.spockledorf.wellprovisioned.domain.shopping.arrangeShoppingList
import com.spockledorf.wellprovisioned.ui.components.EmptyState
import com.spockledorf.wellprovisioned.ui.components.LoadErrorState
import com.spockledorf.wellprovisioned.ui.components.LoadingState
import com.spockledorf.wellprovisioned.ui.components.MenuEntry
import com.spockledorf.wellprovisioned.ui.components.OverflowMenu
import com.spockledorf.wellprovisioned.ui.plan.MONTH_DAY
import com.spockledorf.wellprovisioned.ui.plan.formatDate
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import java.time.LocalDate

public object ShopTags {
    public const val LIST: String = "shop"
    public const val ADD_FIELD: String = "shop:add"
    public fun item(key: String): String = "shop:item:$key"

    public const val CART: String = "shop:cart"

    public fun price(key: String): String = "shop:price:$key"
}

private const val AT_HOME_KEY = "atHome"

@Composable
public fun ShopScreen(onOpenSettings: () -> Unit, viewModel: ShopViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is ShopEvent.Generated -> snackbarHostState.showSnackbar(
                    if (event.count == 0) {
                        resources.getString(R.string.shop_generated_none)
                    } else {
                        resources.getQuantityString(R.plurals.shop_generated, event.count, event.count)
                    },
                )
                ShopEvent.GenerateFailed -> snackbarHostState.showSnackbar(resources.getString(R.string.shop_generate_failed))
                ShopEvent.AddFailed -> snackbarHostState.showSnackbar(resources.getString(R.string.shop_add_failed))
                ShopEvent.MoveFailed -> snackbarHostState.showSnackbar(resources.getString(R.string.shop_move_failed))
                ShopEvent.PriceFailed -> snackbarHostState.showSnackbar(resources.getString(R.string.cart_price_failed))
                is ShopEvent.MovedToPantry -> {
                    val result = snackbarHostState.showSnackbar(
                        resources.getQuantityString(R.plurals.shop_moved_to_pantry, event.count, event.count),
                        actionLabel = resources.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoMove()
                }
                is ShopEvent.Removed -> {
                    val result = snackbarHostState.showSnackbar(
                        resources.getString(R.string.shop_removed, event.name),
                        actionLabel = resources.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoRemove()
                }
                is ShopEvent.ClearedChecked -> {
                    val result = snackbarHostState.showSnackbar(
                        resources.getQuantityString(R.plurals.shop_cleared, event.count, event.count),
                        actionLabel = resources.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoRemove()
                }
            }
        }
    }

    val shareTitle = state.list?.let {
        stringResource(R.string.shop_share_title, formatDate(it.startDate, MONTH_DAY), formatDate(it.endDate, MONTH_DAY))
    }
    val otherAisle = stringResource(R.string.shop_other_aisle)
    val plusSome = stringResource(R.string.shop_plus_some)
    val shareChooserTitle = stringResource(R.string.shop_share)

    val priceForm by viewModel.priceForm.collectAsStateWithLifecycle()
    val priceUnits by viewModel.priceUnits.collectAsStateWithLifecycle()
    priceForm?.let { form ->
        PriceDialog(
            form = form,
            units = priceUnits,
            actions = PriceActions(
                onChange = viewModel::onPriceFormChange,
                onNameDone = viewModel::lookUpLastPrice,
                onSave = viewModel::savePrice,
                onRemove = viewModel::removePrice,
                onCancel = viewModel::cancelPrice,
            ),
        )
    }

    ShopContent(
        state = state,
        snackbarHostState = snackbarHostState,
        actions = ShopActions(
            onPrice = viewModel::startPricing,
            onAddToCart = viewModel::startAddingToCart,
            onToggleBought = viewModel::toggleBought,
            onHaveAtHome = viewModel::setHaveAtHome,
            onRemove = viewModel::remove,
            onAddItem = viewModel::addItem,
            onRefresh = viewModel::refresh,
            onMakeForThisWeek = viewModel::makeForThisWeek,
            onClearChecked = viewModel::clearChecked,
            onMoveToPantry = viewModel::moveCheckedToPantry,
            onOpenSettings = onOpenSettings,
            onShare = {
                val text = ShoppingListText.format(shareTitle.orEmpty(), state.sections, otherAisle, plusSome)
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(send, shareChooserTitle))
            },
        ),
    )
}

public data class ShopActions(
    val onToggleBought: (ShoppingItem) -> Unit = {},
    val onHaveAtHome: (ShoppingItem, Boolean) -> Unit = { _, _ -> },
    val onRemove: (ShoppingItem) -> Unit = {},
    val onAddItem: (String) -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onMakeForThisWeek: () -> Unit = {},
    val onClearChecked: () -> Unit = {},
    val onMoveToPantry: () -> Unit = {},
    /** Opens the price dialog for a checked item (M8). */
    val onPrice: (ShoppingItem) -> Unit = {},
    val onAddToCart: () -> Unit = {},
    val onShare: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun ShopContent(
    state: ShopUiState,
    actions: ShopActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    // Aisle ids (or "other" / AT_HOME_KEY) the user has collapsed; "Already have" starts collapsed.
    var collapsed by rememberSaveable { mutableStateOf(setOf(AT_HOME_KEY)) }
    fun toggle(key: String) {
        collapsed = if (key in collapsed) collapsed - key else collapsed + key
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = { state.cart?.let { CartBar(it, state.salesTaxPercent) } },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.shop_title))
                        state.list?.let { list -> Subtitle(list, state.sections) }
                    }
                },
                actions = {
                    if (state.list != null) {
                        IconButton(onClick = actions.onShare, enabled = state.sections.remainingCount > 0) {
                            Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.shop_share))
                        }
                        IconButton(onClick = actions.onRefresh, enabled = !state.isGenerating) {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.shop_refresh))
                        }
                    }
                    OverflowMenu(
                        listOfNotNull(
                            MenuEntry(stringResource(R.string.cart_add_menu), onClick = actions.onAddToCart),
                            MenuEntry(
                                stringResource(R.string.shop_move_to_pantry),
                                enabled = state.sections.boughtCount > 0,
                                onClick = actions.onMoveToPantry,
                            ).takeIf { state.list != null },
                            MenuEntry(
                                stringResource(R.string.shop_clear_checked),
                                enabled = state.sections.boughtCount > 0,
                                onClick = actions.onClearChecked,
                            ).takeIf { state.list != null },
                            MenuEntry(stringResource(R.string.shop_make_list), onClick = actions.onMakeForThisWeek)
                                .takeIf { state.list != null },
                            MenuEntry(stringResource(R.string.settings_open), onClick = actions.onOpenSettings),
                        ),
                    )
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.isGenerating) LinearProgressIndicator(Modifier.fillMaxWidth())
            when {
                state.loadFailed -> LoadErrorState()
                state.isLoading -> LoadingState()
                state.list == null -> Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    EmptyState(
                        title = stringResource(R.string.shop_empty_title),
                        message = stringResource(R.string.shop_empty_message),
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Button(
                        onClick = actions.onMakeForThisWeek,
                        enabled = !state.isGenerating,
                        modifier = Modifier.padding(16.dp),
                    ) { Text(stringResource(R.string.shop_make_list)) }
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag(ShopTags.LIST),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    item(key = "add") { AddItemField(onAdd = actions.onAddItem) }
                    state.sections.aisles.forEach { section ->
                        val key = section.aisle?.id ?: "other"
                        aisleSection(
                            key = key,
                            title = section.aisle?.name ?: "",
                            section = section,
                            expanded = key !in collapsed,
                            onToggle = { toggle(key) },
                            actions = actions,
                        )
                    }
                    if (state.sections.haveAtHome.isNotEmpty()) {
                        aisleSection(
                            key = AT_HOME_KEY,
                            title = null,
                            section = AisleSection(null, state.sections.haveAtHome),
                            expanded = AT_HOME_KEY !in collapsed,
                            onToggle = { toggle(AT_HOME_KEY) },
                            actions = actions,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Subtitle(list: ShoppingList, sections: ShoppingSections) {
    val left = sections.remainingCount
    val start = formatDate(list.startDate, MONTH_DAY)
    val end = formatDate(list.endDate, MONTH_DAY)
    Text(
        when {
            left > 0 -> stringResource(R.string.shop_subtitle, start, end, pluralStringResource(R.plurals.shop_left, left, left))
            sections.boughtCount > 0 -> stringResource(R.string.shop_subtitle, start, end, stringResource(R.string.shop_all_done))
            // Nothing on the list yet: just the dates.
            else -> stringResource(R.string.plan_week_range, start, end)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun AddItemField(onAdd: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val submit = {
        if (text.isNotBlank()) {
            onAdd(text)
            text = ""
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text(stringResource(R.string.shop_add_item)) },
        singleLine = true,
        trailingIcon = {
            IconButton(onClick = submit, enabled = text.isNotBlank()) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.shop_add))
            }
        },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(ShopTags.ADD_FIELD),
    )
}

/** [title] null means the "Already have" section. */
private fun LazyListScope.aisleSection(
    key: String,
    title: String?,
    section: AisleSection,
    expanded: Boolean,
    onToggle: () -> Unit,
    actions: ShopActions,
) {
    item(key = "header:$key") {
        val label = when {
            title == null -> stringResource(R.string.shop_already_have, section.items.size)
            title.isEmpty() -> stringResource(R.string.shop_other_aisle)
            else -> title
        }
        val state = stringResource(if (expanded) R.string.shop_expanded else R.string.shop_collapsed)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClick = onToggle)
                .semantics {
                    heading()
                    stateDescription = state
                }
                .padding(start = 16.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
            )
        }
    }
    if (expanded) {
        items(section.items, key = { "item:${it.id}" }) { item -> ItemRow(item, actions) }
    }
    item(key = "divider:$key") { HorizontalDivider(Modifier.padding(top = 4.dp)) }
}

@Composable
private fun ItemRow(item: ShoppingItem, actions: ShopActions) {
    val bought = item.status == ShoppingStatus.BOUGHT
    val atHome = item.status == ShoppingStatus.HAVE_AT_HOME
    val amounts = amountText(item)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 56.dp)
                .then(
                    if (atHome) {
                        Modifier
                    } else {
                        Modifier.toggleable(value = bought, role = Role.Checkbox, onValueChange = { actions.onToggleBought(item) })
                    },
                )
                .testTag(ShopTags.item(item.key))
                .padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!atHome) {
                Checkbox(checked = bought, onCheckedChange = null, modifier = Modifier.padding(12.dp))
            } else {
                Box(Modifier.padding(start = 16.dp))
            }
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                val decoration = if (bought) TextDecoration.LineThrough else null
                val color = if (bought || atHome) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                Text(item.displayName, style = MaterialTheme.typography.bodyLarge, textDecoration = decoration, color = color)
                if (amounts.isNotEmpty()) {
                    Text(
                        amounts,
                        style = MaterialTheme.typography.bodyMedium,
                        textDecoration = decoration,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (bought) PriceButton(item, actions)
        ItemMenu(item, atHome, actions)
    }
}

/** On a checked item: its price, or "Add price". Opens the price dialog. */
@Composable
private fun PriceButton(item: ShoppingItem, actions: ShopActions) {
    val price = item.price
    val description = if (price == null) {
        stringResource(R.string.cart_add_price_for, item.displayName)
    } else {
        stringResource(R.string.cart_price_for, item.displayName, priceText(price, detailed = true))
    }
    TextButton(
        onClick = { actions.onPrice(item) },
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(ShopTags.price(item.key))
            .semantics { contentDescription = description },
    ) {
        Text(if (price == null) stringResource(R.string.cart_add_price) else priceText(price, detailed = false))
    }
}

@Composable
private fun amountText(item: ShoppingItem): String {
    val parts = item.lines.map(QuantityFormatter::format)
    return when {
        parts.isEmpty() && item.hasUnspecifiedAmount -> stringResource(R.string.shop_some)
        item.hasUnspecifiedAmount -> (parts + stringResource(R.string.shop_plus_some)).joinToString(", ")
        else -> parts.joinToString(", ")
    }
}

@Composable
private fun ItemMenu(item: ShoppingItem, atHome: Boolean, actions: ShopActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.shop_item_options, item.displayName))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(if (atHome) R.string.shop_need_it else R.string.shop_have_it)) },
                onClick = {
                    open = false
                    actions.onHaveAtHome(item, !atHome)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.shop_delete)) },
                onClick = {
                    open = false
                    actions.onRemove(item)
                },
            )
        }
    }
}

@Preview(showBackground = true, heightDp = 700)
@Composable
private fun ShopPreview() {
    val monday = LocalDate.of(2026, 12, 14)
    fun item(name: String, aisle: String?, status: ShoppingStatus = ShoppingStatus.NEED) =
        ShoppingItem(id = name, listId = "l", key = name, displayName = name, aisleId = aisle, status = status)
    val aisles = listOf(Aisle("produce", "Produce", 1), Aisle("dairy", "Dairy & Eggs", 2))
    WellProvisionedTheme {
        ShopContent(
            state = ShopUiState(
                isLoading = false,
                list = ShoppingList("l", monday, monday.plusDays(6), 0L),
                sections = arrangeShoppingList(
                    listOf(
                        item("Garlic", "produce"),
                        item("Onion", "produce", ShoppingStatus.BOUGHT),
                        item("Milk", "dairy"),
                        item("Butter", "dairy", ShoppingStatus.HAVE_AT_HOME),
                        item("Paper towels", null),
                    ),
                    aisles,
                ),
            ),
            actions = ShopActions(),
        )
    }
}
