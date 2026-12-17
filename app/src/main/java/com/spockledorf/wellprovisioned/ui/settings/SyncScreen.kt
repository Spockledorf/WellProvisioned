package com.spockledorf.wellprovisioned.ui.settings

import android.content.ClipData
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.data.sync.SyncStatus
import com.spockledorf.wellprovisioned.domain.sync.GistIds
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import kotlinx.coroutines.launch

public object SyncTags {
    public const val TOKEN: String = "sync:token"
    public const val GIST: String = "sync:gist"
    public const val PASSPHRASE: String = "sync:passphrase"
    public const val CONFIRM: String = "sync:confirm"
    public const val SUBMIT: String = "sync:submit"
    public const val PROBLEM: String = "sync:problem"
    public const val STATUS: String = "sync:status"
    public const val GIST_ID: String = "sync:gist-id"
    public const val NEW_TOKEN: String = "sync:new-token"
}

@Composable
public fun SyncScreen(onBack: () -> Unit, viewModel: SyncViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SyncContent(
        state = state,
        actions = SyncActions(
            onBack = onBack,
            onMode = viewModel::setMode,
            onToken = viewModel::setToken,
            onGist = viewModel::setGist,
            onPassphrase = viewModel::setPassphrase,
            onConfirm = viewModel::setConfirm,
            onSubmit = viewModel::submit,
            onSyncNow = viewModel::syncNow,
            onAutoSync = viewModel::setAutoSync,
            onTurnOff = viewModel::turnOff,
            onChangeToken = viewModel::changeToken,
        ),
    )
}

public data class SyncActions(
    val onBack: () -> Unit = {},
    val onMode: (SyncMode) -> Unit = {},
    val onToken: (String) -> Unit = {},
    val onGist: (String) -> Unit = {},
    val onPassphrase: (String) -> Unit = {},
    val onConfirm: (String) -> Unit = {},
    val onSubmit: () -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onAutoSync: (Boolean) -> Unit = {},
    val onTurnOff: () -> Unit = {},
    val onChangeToken: (String) -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun SyncContent(state: SyncUiState, actions: SyncActions, modifier: Modifier = Modifier) {
    val snackbarHostState = remember { SnackbarHostState() }
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sync_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.sync_intro), style = MaterialTheme.typography.bodyMedium)
            if (state.status.isSetUp) {
                SyncOn(state.status, actions, snackbarHostState)
            } else {
                SetupForm(state, actions)
            }
        }
    }
}

@Composable
private fun SetupForm(state: SyncUiState, actions: SyncActions) {
    val form = state.form
    val working = state.status.isSyncing
    Column(Modifier.selectableGroup()) {
        ModeChoice(SyncMode.CREATE, form.mode, R.string.sync_mode_create, R.string.sync_mode_create_summary, actions.onMode)
        ModeChoice(SyncMode.JOIN, form.mode, R.string.sync_mode_join, R.string.sync_mode_join_summary, actions.onMode)
    }
    SecretField(
        value = form.token,
        onChange = actions.onToken,
        label = R.string.sync_token_label,
        help = R.string.sync_token_help,
        tag = SyncTags.TOKEN,
        enabled = !working,
    )
    if (form.mode == SyncMode.JOIN) {
        OutlinedTextField(
            value = form.gist,
            onValueChange = actions.onGist,
            label = { Text(stringResource(R.string.sync_gist_label)) },
            supportingText = { Text(stringResource(R.string.sync_gist_help)) },
            singleLine = true,
            enabled = !working,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false, imeAction = ImeAction.Next),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(SyncTags.GIST),
        )
    }
    SecretField(
        value = form.passphrase,
        onChange = actions.onPassphrase,
        label = R.string.sync_passphrase_label,
        help = R.string.sync_passphrase_help,
        tag = SyncTags.PASSPHRASE,
        enabled = !working,
    )
    if (form.mode == SyncMode.CREATE) {
        SecretField(
            value = form.confirm,
            onChange = actions.onConfirm,
            label = R.string.sync_passphrase_confirm_label,
            help = null,
            tag = SyncTags.CONFIRM,
            enabled = !working,
        )
    }
    val problem = form.problem?.let { formProblemText(it) } ?: state.setupProblem?.let {
        // Nothing syncs until setup succeeds, so "changes sync next time" would mislead here.
        if (it == SyncProblem.NO_CONNECTION) stringResource(R.string.sync_setup_no_connection) else problemText(it)
    }
    if (problem != null) ProblemText(problem)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Button(
            onClick = actions.onSubmit,
            enabled = !working,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag(SyncTags.SUBMIT),
        ) {
            Text(stringResource(if (form.mode == SyncMode.CREATE) R.string.sync_start else R.string.sync_join))
        }
        if (working) CircularProgressIndicator(Modifier.size(24.dp))
    }
}

@Composable
private fun ModeChoice(mode: SyncMode, current: SyncMode, title: Int, summary: Int, onSelect: (SyncMode) -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(summary)) },
        leadingContent = { RadioButton(selected = mode == current, onClick = null) },
        modifier = Modifier
            .heightIn(min = 48.dp)
            .selectable(selected = mode == current, role = Role.RadioButton, onClick = { onSelect(mode) }),
    )
}

@Composable
private fun SecretField(value: String, onChange: (String) -> Unit, label: Int, help: Int?, tag: String, enabled: Boolean) {
    // The passphrase must match on every device, so it can be checked by eye before it is used.
    var shown by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        supportingText = help?.let { { Text(stringResource(it)) } },
        trailingIcon = {
            TextButton(onClick = { shown = !shown }, enabled = enabled) {
                Text(stringResource(if (shown) R.string.sync_hide else R.string.sync_show))
            }
        },
        singleLine = true,
        enabled = enabled,
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Next),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
    )
}

@Composable
private fun SyncOn(status: SyncStatus, actions: SyncActions, snackbarHostState: SnackbarHostState) {
    var confirmOff by rememberSaveable { mutableStateOf(false) }
    var changingToken by rememberSaveable { mutableStateOf(false) }
    if (changingToken) {
        // Not saveable: a token stays out of saved instance state.
        var newToken by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { changingToken = false },
            title = { Text(stringResource(R.string.sync_change_token)) },
            text = {
                SecretField(
                    value = newToken,
                    onChange = { newToken = it },
                    label = R.string.sync_token_label,
                    help = R.string.sync_change_token_help,
                    tag = SyncTags.NEW_TOKEN,
                    enabled = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        changingToken = false
                        actions.onChangeToken(newToken)
                    },
                    enabled = newToken.isNotBlank(),
                ) { Text(stringResource(R.string.sync_change_token_confirm)) }
            },
            dismissButton = { TextButton(onClick = { changingToken = false }) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }
    if (confirmOff) {
        AlertDialog(
            onDismissRequest = { confirmOff = false },
            title = { Text(stringResource(R.string.sync_turn_off_title)) },
            text = { Text(stringResource(R.string.sync_turn_off_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmOff = false
                    actions.onTurnOff()
                }) { Text(stringResource(R.string.sync_turn_off_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmOff = false }) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }
    Text(
        when {
            status.isSyncing -> stringResource(R.string.sync_working)
            status.lastSyncedAt != null -> stringResource(R.string.sync_status_synced, syncTime(status.lastSyncedAt))
            else -> stringResource(R.string.sync_status_never)
        },
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier
            .testTag(SyncTags.STATUS)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
    if (!status.isSyncing) status.problem?.let { ProblemText(problemText(it)) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Button(onClick = actions.onSyncNow, enabled = !status.isSyncing, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.sync_now))
        }
        if (status.isSyncing) CircularProgressIndicator(Modifier.size(24.dp))
    }
    HorizontalDivider()
    ListItem(
        headlineContent = { Text(stringResource(R.string.sync_auto)) },
        supportingContent = { Text(stringResource(R.string.sync_auto_summary)) },
        trailingContent = { Switch(checked = status.autoSync, onCheckedChange = null) },
        modifier = Modifier
            .heightIn(min = 48.dp)
            .toggleable(value = status.autoSync, role = Role.Switch, onValueChange = actions.onAutoSync),
    )
    val gistId = status.gistId.orEmpty()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    ListItem(
        headlineContent = { Text(stringResource(R.string.sync_gist_id)) },
        supportingContent = {
            Column {
                Text(GistIds.grouped(gistId), fontFamily = FontFamily.Monospace)
                Text(stringResource(R.string.sync_gist_id_summary))
            }
        },
        trailingContent = {
            TextButton(
                onClick = {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(resources.getString(R.string.sync_gist_id), gistId)))
                        snackbarHostState.showSnackbar(resources.getString(R.string.sync_copied))
                    }
                },
            ) { Text(stringResource(R.string.sync_copy)) }
        },
        // The list item merges its texts for TalkBack, so the tag goes on the item itself.
        modifier = Modifier.testTag(SyncTags.GIST_ID),
    )
    ListItem(
        headlineContent = { Text(stringResource(R.string.sync_change_token)) },
        supportingContent = { Text(stringResource(R.string.sync_change_token_summary)) },
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = !status.isSyncing, role = Role.Button) { changingToken = true },
    )
    HorizontalDivider()
    OutlinedButton(onClick = { confirmOff = true }, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(R.string.sync_turn_off))
    }
}

@Composable
private fun ProblemText(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .testTag(SyncTags.PROBLEM)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
internal fun syncTime(millis: Long): String = DateUtils.formatDateTime(
    LocalContext.current,
    millis,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
)

@Composable
private fun formProblemText(problem: SyncFormProblem): String = when (problem) {
    SyncFormProblem.NEED_TOKEN -> stringResource(R.string.sync_need_token)
    SyncFormProblem.NEED_GIST -> stringResource(R.string.sync_need_gist)
    SyncFormProblem.SHORT_PASSPHRASE ->
        pluralStringResource(R.plurals.sync_passphrase_short, SyncViewModel.MIN_PASSPHRASE, SyncViewModel.MIN_PASSPHRASE)
    SyncFormProblem.PASSPHRASES_DIFFER -> stringResource(R.string.sync_passphrase_mismatch)
}

@Composable
internal fun problemText(problem: SyncProblem): String = stringResource(
    when (problem) {
        SyncProblem.NO_CONNECTION -> R.string.sync_problem_no_connection
        SyncProblem.TOKEN_REFUSED -> R.string.sync_problem_token
        SyncProblem.GIST_NOT_FOUND -> R.string.sync_problem_gist
        SyncProblem.WRONG_PASSPHRASE -> R.string.sync_problem_passphrase
        SyncProblem.NOT_A_SYNC_FILE -> R.string.sync_problem_not_sync
        SyncProblem.NEWER_VERSION -> R.string.sync_problem_newer
        SyncProblem.NEEDS_SETUP -> R.string.sync_problem_setup
        SyncProblem.FAILED -> R.string.sync_problem_failed
    },
)

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun SyncSetupPreview() {
    WellProvisionedTheme {
        SyncContent(
            state = SyncUiState(form = SyncForm(mode = SyncMode.JOIN, token = "token", passphrase = "secret"), setupProblem = SyncProblem.WRONG_PASSPHRASE),
            actions = SyncActions(),
        )
    }
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun SyncOnPreview() {
    WellProvisionedTheme {
        SyncContent(
            state = SyncUiState(
                status = SyncStatus(isSetUp = true, gistId = "aa5a315d61ae9438b18d", lastSyncedAt = 1_797_400_000_000, problem = SyncProblem.NO_CONNECTION),
            ),
            actions = SyncActions(),
        )
    }
}
