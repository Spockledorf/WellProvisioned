package com.spockledorf.wellprovisioned.ui.recipes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.recipes.webLink
import com.spockledorf.wellprovisioned.ui.components.LoadErrorState
import com.spockledorf.wellprovisioned.ui.components.LoadingState
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import kotlinx.coroutines.launch

@Composable
public fun RecipeDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    /** Recipe id and the name for the copy. */
    onDuplicate: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    /** Opens cook mode for the recipe (M9). */
    onCook: (String) -> Unit = {},
    viewModel: RecipeDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    CookedItHost(viewModel.cooking, snackbarHostState)
    AddToPlanHost(viewModel.planning, snackbarHostState)

    RecipeDetailContent(
        state = state,
        snackbarHostState = snackbarHostState,
        actions = RecipeDetailActions(
            onCooked = viewModel::startCooking,
            onAddToPlan = viewModel::startPlanning,
            onCook = { onCook(viewModel.recipeId) },
            onOpenLink = { link ->
                // Throws when nothing on the phone opens web pages.
                runCatching { uriHandler.openUri(link) }.onFailure {
                    scope.launch { snackbarHostState.showSnackbar(resources.getString(R.string.recipe_source_failed)) }
                }
            },
            onBack = onBack,
            onEdit = { onEdit(viewModel.recipeId) },
            onToggleFavorite = viewModel::toggleFavorite,
            onDuplicate = { name -> onDuplicate(viewModel.recipeId, resources.getString(R.string.recipe_copy_name, name)) },
            onDelete = { onDelete(viewModel.recipeId) },
        ),
    )
}

public data class RecipeDetailActions(
    val onBack: () -> Unit = {},
    val onEdit: () -> Unit = {},
    val onToggleFavorite: () -> Unit = {},
    /** Gets the recipe's name. */
    val onDuplicate: (String) -> Unit = {},
    val onDelete: () -> Unit = {},
    /** "Cooked it: update pantry". */
    val onCooked: () -> Unit = {},
    val onAddToPlan: () -> Unit = {},
    val onCook: () -> Unit = {},
    /** Opens the recipe's source page in the browser (M12). */
    val onOpenLink: (String) -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun RecipeDetailContent(
    state: RecipeDetailUiState,
    actions: RecipeDetailActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val loaded = state as? RecipeDetailUiState.Loaded
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = { if (loaded != null) DetailActions(loaded.recipe, actions) },
            )
        },
    ) { padding ->
        when (state) {
            RecipeDetailUiState.Loading -> LoadingState(Modifier.padding(padding))
            RecipeDetailUiState.Failed -> LoadErrorState(Modifier.padding(padding))
            RecipeDetailUiState.NotFound -> Box(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.recipe_not_found)) }
            is RecipeDetailUiState.Loaded -> RecipeBody(state, actions.onOpenLink, Modifier.padding(padding))
        }
    }
}

@Composable
private fun DetailActions(recipe: Recipe, actions: RecipeDetailActions) {
    var menuOpen by remember { mutableStateOf(false) }
    IconButton(onClick = actions.onCook) {
        Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.cook_mode_title))
    }
    IconButton(onClick = actions.onToggleFavorite) {
        if (recipe.isFavorite) {
            Icon(Icons.Filled.Favorite, stringResource(R.string.recipe_remove_favorite), tint = MaterialTheme.colorScheme.primary)
        } else {
            Icon(Icons.Filled.FavoriteBorder, stringResource(R.string.recipe_add_favorite))
        }
    }
    IconButton(onClick = actions.onEdit) {
        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.recipe_edit))
    }
    Box {
        IconButton(onClick = { menuOpen = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.add_to_plan)) },
                onClick = {
                    menuOpen = false
                    actions.onAddToPlan()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.recipe_cooked_it)) },
                onClick = {
                    menuOpen = false
                    actions.onCooked()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.recipe_duplicate)) },
                onClick = {
                    menuOpen = false
                    actions.onDuplicate(recipe.name)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.recipe_delete)) },
                onClick = {
                    menuOpen = false
                    actions.onDelete()
                },
            )
        }
    }
}

@Composable
private fun RecipeBody(state: RecipeDetailUiState.Loaded, onOpenLink: (String) -> Unit, modifier: Modifier = Modifier) {
    val recipe = state.recipe
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header") { Header(state) }
        item(key = "ingredients") { SectionTitle(stringResource(R.string.recipe_ingredients)) }
        if (state.ingredients.isEmpty()) {
            item(key = "no-ingredients") { Muted(stringResource(R.string.recipe_no_ingredients)) }
        }
        itemsIndexed(state.ingredients, key = { index, _ -> "ingredient:$index" }) { _, line -> IngredientRow(line) }
        item(key = "directions") { SectionTitle(stringResource(R.string.recipe_directions)) }
        if (recipe.directions.isEmpty()) {
            item(key = "no-directions") { Muted(stringResource(R.string.recipe_no_directions)) }
        }
        itemsIndexed(recipe.directions, key = { index, _ -> "step:$index" }) { index, step -> StepRow(index + 1, step) }
        if (recipe.notes.isNotBlank()) {
            item(key = "notes") {
                SectionTitle(stringResource(R.string.recipe_notes))
                Text(recipe.notes, style = MaterialTheme.typography.bodyLarge)
            }
        }
        recipe.sourceUrl?.let { url ->
            item(key = "source") {
                SectionTitle(stringResource(R.string.recipe_source))
                val link = webLink(url)
                if (link == null) {
                    Text(url, style = MaterialTheme.typography.bodyMedium)
                } else {
                    // The phone's browser opens the page; the app itself asks nothing of the network.
                    Text(
                        url,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable(
                                onClickLabel = stringResource(R.string.recipe_source_open),
                                role = Role.Button,
                                onClick = { onOpenLink(link) },
                            )
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .wrapContentHeight(Alignment.CenterVertically),
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(state: RecipeDetailUiState.Loaded) {
    val recipe = state.recipe
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            recipe.name,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        state.categoryName?.let { Muted(it) }
        val facts = listOfNotNull(
            recipe.prepMinutes?.let { stringResource(R.string.recipe_prep_minutes, it) },
            recipe.cookMinutes?.let { stringResource(R.string.recipe_cook_minutes, it) },
            recipe.servings?.let { pluralStringResource(R.plurals.recipe_servings, it, it) },
            recipe.calories?.let { pluralStringResource(R.plurals.recipe_calories, it, it) },
        )
        if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodyLarge)
        if (recipe.tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                recipe.tags.forEach { AssistChip(onClick = {}, label = { Text("#$it") }) }
            }
        }
        if (!recipe.isComplete) {
            Text(
                stringResource(R.string.recipe_incomplete_hint),
                color = MaterialTheme.colorScheme.tertiary,
                style = MaterialTheme.typography.bodyMedium,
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
            .padding(top = 16.dp)
            .semantics { heading() },
    )
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun IngredientRow(line: IngredientLine) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            line.amount.orEmpty(),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(88.dp),
        )
        Text(
            listOfNotNull(line.name, line.prep).joinToString(", "),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StepRow(number: Int, text: String) {
    val description = stringResource(R.string.recipe_step_description, number, text)
    Row(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.recipe_step_number, number),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

@Preview(showBackground = true)
@Composable
private fun RecipeDetailPreview() {
    WellProvisionedTheme {
        RecipeDetailContent(
            state = RecipeDetailUiState.Loaded(
                recipe = Recipe(
                    id = "p", name = "Spinach Feta Pizza", prepMinutes = 45, cookMinutes = 15, servings = 6,
                    calories = 287, tags = listOf("pizza", "cheese"), isFavorite = true, isComplete = true,
                    directions = listOf("Make the dough.", "Top and bake for 35 to 40 minutes."),
                    notes = "Family enjoyed this recipe.",
                ),
                categoryName = "Main course",
                ingredients = listOf(
                    IngredientLine("1/2 tsp", "Salt", null),
                    IngredientLine("1 clove", "Garlic", "minced"),
                    IngredientLine(null, "Pepper", "to taste"),
                ),
            ),
            actions = RecipeDetailActions(),
        )
    }
}
