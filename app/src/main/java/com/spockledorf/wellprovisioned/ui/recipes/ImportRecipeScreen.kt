package com.spockledorf.wellprovisioned.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme

public object ImportTags {
    public const val TEXT: String = "import:text"
    public const val LINK: String = "import:link"
    public const val PROBLEM: String = "import:problem"
}

/** "Import recipe" (M9): from pasted text, offline, or from a link, with one request. */
@Composable
public fun ImportRecipeScreen(
    onBack: () -> Unit,
    onDraftReady: () -> Unit,
    viewModel: ImportRecipeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                ImportEvent.OpenEditor -> onDraftReady()
            }
        }
    }
    ImportRecipeContent(
        state = state,
        actions = ImportActions(
            onBack = onBack,
            onTextChange = viewModel::onTextChange,
            onLinkChange = viewModel::onLinkChange,
            onImportText = viewModel::importText,
            onImportLink = viewModel::importLink,
        ),
    )
}

public data class ImportActions(
    val onBack: () -> Unit = {},
    val onTextChange: (String) -> Unit = {},
    val onLinkChange: (String) -> Unit = {},
    val onImportText: () -> Unit = {},
    val onImportLink: () -> Unit = {},
)

private fun ImportProblem.messageRes(): Int = when (this) {
    ImportProblem.NO_CONNECTION -> R.string.import_no_connection
    ImportProblem.NO_RECIPE_ON_PAGE -> R.string.import_no_recipe_on_page
    ImportProblem.NO_RECIPE_IN_TEXT -> R.string.import_no_recipe_in_text
    ImportProblem.NOT_A_LINK -> R.string.import_not_a_link
    ImportProblem.SITE_FAILED -> R.string.import_site_failed
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun ImportRecipeContent(state: ImportUiState, actions: ImportActions, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                title = { Text(stringResource(R.string.import_title)) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.problem?.let { problem ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(problem.messageRes()),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .padding(16.dp)
                            .testTag(ImportTags.PROBLEM)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }

            Text(stringResource(R.string.import_text_heading), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.import_text_help),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = state.text,
                onValueChange = actions.onTextChange,
                label = { Text(stringResource(R.string.import_text_label)) },
                minLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ImportTags.TEXT),
            )
            Button(
                onClick = actions.onImportText,
                enabled = state.text.isNotBlank(),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.import_text_button)) }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Text(stringResource(R.string.import_link_heading), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.import_link_help),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = state.link,
                onValueChange = actions.onLinkChange,
                label = { Text(stringResource(R.string.import_link_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { actions.onImportLink() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ImportTags.LINK),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = actions.onImportLink,
                    enabled = state.link.isNotBlank() && !state.isFetching,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.import_link_button)) }
                if (state.isFetching) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Text(stringResource(R.string.import_fetching), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ImportRecipePreview() {
    WellProvisionedTheme {
        ImportRecipeContent(
            state = ImportUiState(link = "https://example.com/chili", problem = ImportProblem.NO_CONNECTION),
            actions = ImportActions(),
        )
    }
}
