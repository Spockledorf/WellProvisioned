package com.spockledorf.wellprovisioned.ui.plan

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.ui.components.EmptyState
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme

/** Plan tab. Placeholder until its milestone lands. */
@Composable
public fun PlanScreen(modifier: Modifier = Modifier) {
    EmptyState(
        title = stringResource(R.string.plan_empty_title),
        message = stringResource(R.string.plan_empty_message),
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun PlanScreenPreview() {
    WellProvisionedTheme {
        PlanScreen()
    }
}
