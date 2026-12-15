package com.spockledorf.wellprovisioned.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme

/** A read-only dropdown field (recipe editor, pantry). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> Picker(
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

internal fun UnitDef.shortLabel(): String = abbr.ifBlank { singular }

internal fun UnitDef.menuLabel(): String =
    if (abbr.isBlank() || abbr == singular) singular else "$singular ($abbr)"

@Composable
internal fun UnitPicker(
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

@Preview(showBackground = true)
@Composable
private fun UnitPickerPreview() {
    WellProvisionedTheme {
        UnitPicker("cup", listOf(UnitDef("cup", "cup", "cups", "cup", Dimension.VOLUME, 236.588)), onSelected = {})
    }
}
