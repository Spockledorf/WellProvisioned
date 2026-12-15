package com.spockledorf.wellprovisioned.ui.shop

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.ui.components.EmptyState
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme

/** Shop tab. Placeholder until its milestone lands. */
@Composable
public fun ShopScreen(modifier: Modifier = Modifier) {
    EmptyState(
        title = stringResource(R.string.shop_empty_title),
        message = stringResource(R.string.shop_empty_message),
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun ShopScreenPreview() {
    WellProvisionedTheme {
        ShopScreen()
    }
}
