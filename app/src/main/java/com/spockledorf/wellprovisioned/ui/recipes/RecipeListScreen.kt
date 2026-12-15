package com.spockledorf.wellprovisioned.ui.recipes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.domain.model.Category
import com.spockledorf.wellprovisioned.domain.recipes.RecipeFilter
import com.spockledorf.wellprovisioned.ui.components.EmptyState
import com.spockledorf.wellprovisioned.ui.components.LoadErrorState
import com.spockledorf.wellprovisioned.ui.components.LoadingState
import com.spockledorf.wellprovisioned.ui.components.MenuEntry
import com.spockledorf.wellprovisioned.ui.components.OverflowMenu
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme

/** The Recipes tab: search, filter chips, the list, and undo after a delete. */
@Composable
public fun RecipeListScreen(
    onRecipeClick: (String) -> Unit,
    onAddRecipe: () -> Unit,
    onOpenSettings: () -> Unit,
    onImport: () -> Unit = {},
    viewModel: RecipeListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is RecipeListEvent.Deleted -> {
                    val result = snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.recipes_deleted, event.name),
                        actionLabel = resources.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete()
                }
                RecipeListEvent.RestoreFailed ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.recipes_restore_failed))
            }
        }
    }

    RecipeListContent(
        state = state,
        snackbarHostState = snackbarHostState,
        actions = RecipeListActions(
            onOpenSettings = onOpenSettings,
            onImport = onImport,
            onQueryChange = viewModel::onQueryChange,
            onCategorySelected = viewModel::onCategorySelected,
            onTagToggled = viewModel::onTagToggled,
            onFavoritesToggled = viewModel::onFavoritesToggled,
            onClearFilters = viewModel::onClearFilters,
            onRecipeClick = onRecipeClick,
            onAddRecipe = onAddRecipe,
        ),
    )
}

public data class RecipeListActions(
    val onQueryChange: (String) -> Unit = {},
    val onCategorySelected: (String) -> Unit = {},
    val onTagToggled: (String) -> Unit = {},
    val onFavoritesToggled: () -> Unit = {},
    val onClearFilters: () -> Unit = {},
    val onRecipeClick: (String) -> Unit = {},
    val onAddRecipe: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onImport: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun RecipeListContent(
    state: RecipeListUiState,
    actions: RecipeListActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recipes_title)) },
                actions = {
                    OverflowMenu(
                        listOf(
                            MenuEntry(stringResource(R.string.import_title), onClick = actions.onImport),
                            MenuEntry(stringResource(R.string.settings_open), onClick = actions.onOpenSettings),
                        ),
                    )
                },
            )
        },
        floatingActionButton = {
            // The content-slot form keeps the label in the accessibility tree.
            ExtendedFloatingActionButton(onClick = actions.onAddRecipe) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text(stringResource(R.string.recipes_add), modifier = Modifier.padding(start = 12.dp))
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        when {
            state.loadFailed -> LoadErrorState(Modifier.padding(padding))
            state.isLoading -> LoadingState(Modifier.padding(padding))
            state.totalCount == 0 -> EmptyState(
                title = stringResource(R.string.recipes_empty_title),
                message = stringResource(R.string.recipes_empty_message),
                modifier = Modifier.padding(padding),
            )
            else -> Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize(),
            ) {
                SearchField(state.filter.query, actions.onQueryChange)
                FilterChips(state, actions)
                if (state.recipes.isEmpty()) {
                    NoMatches(actions.onClearFilters)
                } else {
                    LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                        items(state.recipes, key = { it.id }) { recipe ->
                            RecipeRow(recipe, onClick = { actions.onRecipeClick(recipe.id) })
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        placeholder = { Text(stringResource(R.string.recipes_search_hint)) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.action_clear_search))
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    )
}

@Composable
private fun FilterChips(state: RecipeListUiState, actions: RecipeListActions) {
    val filter = state.filter
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "favorites") {
            FilterChip(
                selected = filter.favoritesOnly,
                onClick = actions.onFavoritesToggled,
                label = { Text(stringResource(R.string.recipes_filter_favorites)) },
                leadingIcon = { Icon(Icons.Filled.Favorite, contentDescription = null) },
            )
        }
        items(state.categories, key = { "category:${it.id}" }) { category ->
            FilterChip(
                selected = filter.categoryId == category.id,
                onClick = { actions.onCategorySelected(category.id) },
                label = { Text(category.name) },
            )
        }
        items(state.tags, key = { "tag:${it.lowercase()}" }) { tag ->
            FilterChip(
                selected = filter.tags.any { it.equals(tag, ignoreCase = true) },
                onClick = { actions.onTagToggled(tag) },
                label = { Text("#$tag") },
            )
        }
    }
}

@Composable
private fun NoMatches(onClearFilters: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.recipes_no_matches_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.recipes_no_matches_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onClearFilters) { Text(stringResource(R.string.recipes_clear_filters)) }
    }
}

@Composable
private fun RecipeRow(recipe: RecipeListItem, onClick: () -> Unit) {
    val supporting = listOfNotNull(recipe.categoryName, recipe.tags.takeIf { it.isNotEmpty() }?.joinToString(", "))
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(recipe.name) },
        supportingContent = if (supporting.isEmpty() && recipe.isComplete) {
            null
        } else {
            {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!recipe.isComplete) {
                        Text(
                            stringResource(R.string.recipes_incomplete),
                            color = MaterialTheme.colorScheme.tertiary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    if (supporting.isNotEmpty()) Text(supporting.joinToString(" · "))
                }
            }
        },
        trailingContent = if (recipe.isFavorite) {
            {
                Icon(
                    Icons.Filled.Favorite,
                    contentDescription = stringResource(R.string.recipes_favorite),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        } else {
            null
        },
    )
}

@Preview(showBackground = true)
@Composable
private fun RecipeListPreview() {
    WellProvisionedTheme {
        RecipeListContent(
            state = RecipeListUiState(
                isLoading = false,
                totalCount = 3,
                recipes = listOf(
                    RecipeListItem("1", "Spinach Feta Pizza", "Main course", listOf("pizza", "cheese"), true, true),
                    RecipeListItem("2", "Easy Pancakes", "Main course", emptyList(), false, false),
                    RecipeListItem("3", "Tacos", null, emptyList(), false, false),
                ),
                categories = listOf(Category("main", "Main course", 1, true)),
                tags = listOf("cheese", "pizza"),
                filter = RecipeFilter(favoritesOnly = true),
            ),
            actions = RecipeListActions(),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun RecipeListEmptyPreview() {
    WellProvisionedTheme {
        RecipeListContent(state = RecipeListUiState(isLoading = false), actions = RecipeListActions())
    }
}
