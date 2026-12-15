package com.spockledorf.wellprovisioned.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import kotlinx.coroutines.delay

public object LoadStateTags {
    public const val LOADING: String = "loading"
}

/**
 * A centered spinner for a screen whose data has not arrived. It appears only after a short
 * delay, so the usual near-instant local load does not flash it.
 */
@Composable
public fun LoadingState(modifier: Modifier = Modifier, showAfterMillis: Long = SHOW_AFTER_MILLIS) {
    var visible by remember { mutableStateOf(showAfterMillis <= 0) }
    LaunchedEffect(Unit) {
        delay(showAfterMillis)
        visible = true
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (visible) {
            val label = stringResource(R.string.state_loading)
            CircularProgressIndicator(
                Modifier
                    .testTag(LoadStateTags.LOADING)
                    .semantics { contentDescription = label },
            )
        }
    }
}

/** Shown when a screen's data could not be read. Data is on the device, so there is no retry. */
@Composable
public fun LoadErrorState(modifier: Modifier = Modifier) {
    EmptyState(
        title = stringResource(R.string.state_error_title),
        message = stringResource(R.string.state_error_message),
        modifier = modifier,
    )
}

private const val SHOW_AFTER_MILLIS = 300L

@Preview(showBackground = true)
@Composable
private fun LoadingStatePreview() {
    WellProvisionedTheme { LoadingState(showAfterMillis = 0) }
}

@Preview(showBackground = true)
@Composable
private fun LoadErrorStatePreview() {
    WellProvisionedTheme { LoadErrorState() }
}
