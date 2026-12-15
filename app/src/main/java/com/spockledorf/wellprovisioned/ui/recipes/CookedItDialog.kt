package com.spockledorf.wellprovisioned.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.domain.pantry.PantryUseKind
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme

public object CookTags {
    public fun row(id: String): String = "cook:$id"
}

public data class CookActions(
    val onFewer: () -> Unit = {},
    val onMore: () -> Unit = {},
    val onToggle: (String) -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onCancel: () -> Unit = {},
)

/** "Cooked it: update pantry": what the recipe used, ticked rows change when confirmed. */
@Composable
public fun CookedItDialog(state: CookUiState, actions: CookActions) {
    val nothing = !state.isLoading && state.rows.isEmpty()
    AlertDialog(
        onDismissRequest = actions.onCancel,
        title = { Text(stringResource(R.string.cook_title)) },
        text = {
            // Scrolls on short screens or large fonts, so rows keep 48dp.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                state.servings?.let { servings -> ServingsStepper(servings, actions) }
                when {
                    state.isLoading -> Text(stringResource(R.string.cook_loading))
                    nothing -> Text(stringResource(R.string.cook_nothing))
                    else -> {
                        Text(stringResource(R.string.cook_hint), style = MaterialTheme.typography.bodyMedium)
                        state.rows.forEach { row -> CookRowItem(row, row.id in state.selected, actions) }
                    }
                }
            }
        },
        confirmButton = {
            if (!nothing) {
                TextButton(onClick = actions.onConfirm, enabled = !state.isLoading && state.selected.isNotEmpty()) {
                    Text(stringResource(R.string.cook_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = actions.onCancel) {
                Text(stringResource(if (nothing) R.string.cook_close else R.string.cook_cancel))
            }
        },
    )
}

@Composable
private fun ServingsStepper(servings: Int, actions: CookActions) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.cook_servings, servings),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = actions.onFewer, enabled = servings > 1) {
            Icon(painterResource(R.drawable.ic_remove), contentDescription = stringResource(R.string.cook_fewer))
        }
        IconButton(onClick = actions.onMore) {
            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cook_more))
        }
    }
}

@Composable
private fun CookRowItem(row: CookRow, checked: Boolean, actions: CookActions) {
    val detail = when (row.kind) {
        PantryUseKind.SUBTRACT -> stringResource(R.string.cook_left, row.used.orEmpty(), row.left.orEmpty())
        PantryUseKind.USED_UP -> row.used?.let { stringResource(R.string.cook_used_up_amount, it) }
            ?: stringResource(R.string.cook_used_up)
        PantryUseKind.UNKNOWN -> stringResource(R.string.cook_unknown)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(CookTags.row(row.id))
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { actions.onToggle(row.id) })
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(row.name, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Preview
@Composable
private fun CookedItDialogPreview() {
    WellProvisionedTheme {
        CookedItDialog(
            CookUiState(
                servings = 4,
                isLoading = false,
                rows = listOf(
                    CookRow("f", "All-purpose flour", "1 cup", "2 cups", PantryUseKind.SUBTRACT),
                    CookRow("m", "Milk", "1 cup", null, PantryUseKind.USED_UP),
                    CookRow("o", "Oil", "2 tbsp", null, PantryUseKind.UNKNOWN),
                ),
                selected = setOf("f", "m"),
            ),
            CookActions(),
        )
    }
}
