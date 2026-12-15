package com.spockledorf.wellprovisioned.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme

public object CookModeTags {
    public const val STEP: String = "cookMode:step"
    public fun ingredient(id: String): String = "cookMode:ingredient:$id"
}

/** Cook mode (M9). The screen stays on while it is open. */
@Composable
public fun CookModeScreen(onClose: () -> Unit, viewModel: CookModeViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    CookedItHost(viewModel.cooking, snackbarHostState)
    CookModeContent(
        state = state,
        snackbarHostState = snackbarHostState,
        actions = CookModeActions(
            onClose = onClose,
            onToggle = viewModel::toggle,
            onNext = viewModel::next,
            onPrevious = viewModel::previous,
            onCooked = viewModel::finish,
        ),
    )
}

public data class CookModeActions(
    val onClose: () -> Unit = {},
    val onToggle: (String) -> Unit = {},
    val onNext: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onCooked: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun CookModeContent(
    state: CookModeUiState,
    actions: CookModeActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val loaded = state as? CookModeUiState.Loaded
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = actions.onClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cook_mode_close))
                    }
                },
                title = {
                    Column {
                        Text(loaded?.name ?: stringResource(R.string.cook_mode_title))
                        loaded?.servings?.let {
                            Text(
                                pluralStringResource(R.plurals.cook_mode_servings, it, it),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
            )
        },
        bottomBar = { if (loaded != null) CookModeNav(loaded, actions) },
    ) { padding ->
        when (state) {
            CookModeUiState.Loading -> Unit
            CookModeUiState.NotFound -> Text(
                stringResource(R.string.recipe_not_found),
                modifier = Modifier.padding(padding).padding(16.dp),
            )
            is CookModeUiState.Loaded -> Column(Modifier.padding(padding).fillMaxSize()) {
                if (state.steps.isNotEmpty()) {
                    LinearProgressIndicator(
                        progress = { state.page.toFloat() / state.lastPage },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.page == 0) Ingredients(state, actions.onToggle) else Step(state)
            }
        }
    }
}

@Composable
private fun Ingredients(state: CookModeUiState.Loaded, onToggle: (String) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        item {
            Text(
                stringResource(R.string.cook_mode_gather),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        items(state.ingredients, key = { it.id }) { ingredient ->
            val done = ingredient.id in state.checked
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .testTag(CookModeTags.ingredient(ingredient.id))
                    .toggleable(value = done, role = Role.Checkbox, onValueChange = { onToggle(ingredient.id) })
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = done, onCheckedChange = null)
                val line = listOfNotNull(ingredient.amount, ingredient.name).joinToString(" ") +
                    (ingredient.prep?.let { ", $it" } ?: "")
                Text(
                    line,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun Step(state: CookModeUiState.Loaded) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.cook_mode_step, state.page, state.steps.size),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            state.steps[state.page - 1],
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.testTag(CookModeTags.STEP),
        )
    }
}

@Composable
private fun CookModeNav(state: CookModeUiState.Loaded, actions: CookModeActions) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.page > 0) {
                OutlinedButton(onClick = actions.onPrevious, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.cook_mode_back))
                }
            }
            if (state.page < state.lastPage) {
                Button(onClick = actions.onNext, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Text(stringResource(if (state.page == 0) R.string.cook_mode_begin else R.string.cook_mode_next))
                }
            } else {
                Button(onClick = actions.onCooked, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.recipe_cooked_it))
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CookModePreview() {
    WellProvisionedTheme {
        CookModeContent(
            state = CookModeUiState.Loaded(
                name = "Easy Pancakes",
                servings = 8,
                ingredients = listOf(
                    CookModeIngredient("1", "2 cups", "All-purpose flour", null),
                    CookModeIngredient("2", "2", "Eggs", "beaten"),
                ),
                steps = listOf("Whisk the dry ingredients.", "Cook on a hot griddle."),
                page = 1,
                checked = setOf("1"),
            ),
            actions = CookModeActions(),
        )
    }
}
