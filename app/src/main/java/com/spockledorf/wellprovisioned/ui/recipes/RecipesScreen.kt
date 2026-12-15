package com.spockledorf.wellprovisioned.ui.recipes

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.ui.components.EmptyState
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme

/** Recipes tab. Placeholder until its milestone lands. */
@Composable
public fun RecipesScreen(modifier: Modifier = Modifier) {
    EmptyState(
        title = stringResource(R.string.recipes_empty_title),
        message = stringResource(R.string.recipes_empty_message),
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun RecipesScreenPreview() {
    WellProvisionedTheme {
        RecipesScreen()
    }
}
