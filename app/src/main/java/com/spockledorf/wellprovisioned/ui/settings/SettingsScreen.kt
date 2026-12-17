package com.spockledorf.wellprovisioned.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.data.sync.SyncStatus
import com.spockledorf.wellprovisioned.domain.backup.BackupException
import com.spockledorf.wellprovisioned.domain.cart.MoneyText
import com.spockledorf.wellprovisioned.domain.model.AppSettings
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ThemeMode
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import com.spockledorf.wellprovisioned.ui.plan.MealsShownDialog
import com.spockledorf.wellprovisioned.ui.plan.WeekStartDialog
import com.spockledorf.wellprovisioned.ui.plan.slotName
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import java.text.NumberFormat
import java.time.format.TextStyle

public object SettingsTags {
    public const val LIST: String = "settings"
}

@Composable
public fun SettingsScreen(onBack: () -> Unit, onOpenSync: () -> Unit = {}, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(JSON_MIME)) { uri ->
        uri?.let(viewModel::backUpTo)
    }
    // Some file managers label JSON as text or as a generic file, so accept those too.
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::askToRestore)
    }

    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            val message = when (event) {
                SettingsEvent.BackedUp -> resources.getString(R.string.settings_backed_up)
                SettingsEvent.BackupFailed -> resources.getString(R.string.settings_backup_failed)
                is SettingsEvent.Restored -> resources.getString(R.string.settings_restored, event.recipes, event.planEntries)
                is SettingsEvent.RestoreFailed -> resources.getString(
                    when (event.reason) {
                        BackupException.Reason.NOT_A_BACKUP -> R.string.settings_restore_not_backup
                        BackupException.Reason.NEWER_VERSION -> R.string.settings_restore_newer
                        BackupException.Reason.DAMAGED -> R.string.settings_restore_damaged
                        null -> R.string.settings_restore_unreadable
                    },
                )
                is SettingsEvent.SampleLoaded -> resources.getString(
                    if (event.hadProblems) R.string.settings_sample_partial else R.string.settings_sample_loaded,
                    event.recipes,
                    event.planEntries,
                )
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    SettingsContent(
        state = state,
        snackbarHostState = snackbarHostState,
        actions = SettingsActions(
            onBack = onBack,
            onWeekStartChange = viewModel::setWeekStart,
            onVisibleSlotsChange = viewModel::setVisibleSlots,
            onThemeChange = viewModel::setThemeMode,
            onSalesTaxChange = viewModel::setSalesTaxPercent,
            onUnitsChange = viewModel::setUnitPreference,
            onBackUp = { createBackup.launch(viewModel.backupFileName()) },
            onRestore = { openBackup.launch(arrayOf(JSON_MIME, "text/plain", "application/octet-stream")) },
            onConfirmRestore = viewModel::confirmRestore,
            onCancelRestore = viewModel::cancelRestore,
            onLoadSample = viewModel::loadSampleData,
            onOpenSync = onOpenSync,
        ),
    )
}

private const val JSON_MIME = "application/json"

public data class SettingsActions(
    val onBack: () -> Unit = {},
    val onWeekStartChange: (WeekStart) -> Unit = {},
    val onVisibleSlotsChange: (Set<MealSlot>) -> Unit = {},
    val onThemeChange: (ThemeMode) -> Unit = {},
    val onSalesTaxChange: (Double) -> Unit = {},
    val onUnitsChange: (UnitPreference) -> Unit = {},
    val onBackUp: () -> Unit = {},
    val onRestore: () -> Unit = {},
    val onConfirmRestore: () -> Unit = {},
    val onCancelRestore: () -> Unit = {},
    val onLoadSample: () -> Unit = {},
    val onOpenSync: () -> Unit = {},
)

private enum class SettingsDialog { NONE, WEEK_START, MEALS, UNITS, THEME, SALES_TAX, SAMPLE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun SettingsContent(
    state: SettingsUiState,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    var dialog by rememberSaveable { mutableStateOf(SettingsDialog.NONE) }
    val close = { dialog = SettingsDialog.NONE }
    val settings = state.settings

    when (dialog) {
        SettingsDialog.WEEK_START -> WeekStartDialog(
            current = settings.weekStart,
            onSelect = {
                actions.onWeekStartChange(it)
                close()
            },
            onDismiss = close,
        )
        SettingsDialog.MEALS -> MealsShownDialog(settings.visibleSlots, actions.onVisibleSlotsChange, onDismiss = close)
        SettingsDialog.THEME -> ThemeDialog(
            current = settings.themeMode,
            onSelect = {
                actions.onThemeChange(it)
                close()
            },
            onDismiss = close,
        )
        SettingsDialog.UNITS -> ChoiceDialog(
            title = stringResource(R.string.settings_units),
            choices = UnitPreference.entries.map { it to stringResource(it.labelRes()) },
            current = settings.unitPreference,
            onSelect = {
                actions.onUnitsChange(it)
                close()
            },
            onDismiss = close,
        )
        SettingsDialog.SALES_TAX -> SalesTaxDialog(
            current = settings.salesTaxPercent,
            onSave = {
                actions.onSalesTaxChange(it)
                close()
            },
            onDismiss = close,
        )
        SettingsDialog.SAMPLE -> ConfirmDialog(
            title = stringResource(R.string.settings_sample_confirm_title),
            message = stringResource(R.string.settings_sample_confirm_message),
            confirm = stringResource(R.string.settings_sample_confirm),
            onConfirm = {
                close()
                actions.onLoadSample()
            },
            onDismiss = close,
        )
        SettingsDialog.NONE -> Unit
    }
    if (state.pendingRestore != null) {
        ConfirmDialog(
            title = stringResource(R.string.settings_restore_confirm_title),
            message = stringResource(R.string.settings_restore_confirm_message),
            confirm = stringResource(R.string.settings_restore_confirm),
            onConfirm = actions.onConfirmRestore,
            onDismiss = actions.onCancelRestore,
        )
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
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
                .verticalScroll(rememberScrollState())
                .testTag(SettingsTags.LIST),
        ) {
            if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.isLoading) return@Column

            SectionHeader(R.string.settings_section_plan)
            Setting(
                title = stringResource(R.string.settings_week_start),
                summary = weekStartLabel(settings.weekStart),
                onClick = { dialog = SettingsDialog.WEEK_START },
            )
            Setting(
                title = stringResource(R.string.settings_meals_shown),
                summary = MealSlot.entries.filter { it in settings.visibleSlots }.map { slotName(it) }.joinToString(", "),
                onClick = { dialog = SettingsDialog.MEALS },
            )
            Setting(
                title = stringResource(R.string.settings_units),
                summary = stringResource(settings.unitPreference.labelRes()),
                onClick = { dialog = SettingsDialog.UNITS },
            )

            SectionHeader(R.string.settings_section_shopping)
            Setting(
                title = stringResource(R.string.settings_sales_tax),
                summary = if (settings.salesTaxPercent > 0.0) {
                    stringResource(R.string.settings_sales_tax_summary, formatPercent(settings.salesTaxPercent))
                } else {
                    stringResource(R.string.settings_sales_tax_off)
                },
                onClick = { dialog = SettingsDialog.SALES_TAX },
            )

            SectionHeader(R.string.settings_section_appearance)
            Setting(
                title = stringResource(R.string.settings_theme),
                summary = stringResource(settings.themeMode.labelRes()),
                onClick = { dialog = SettingsDialog.THEME },
            )

            SectionHeader(R.string.settings_section_data)
            Setting(
                title = stringResource(R.string.settings_sync),
                summary = syncSummary(state.sync),
                onClick = actions.onOpenSync,
            )
            Setting(
                title = stringResource(R.string.settings_backup),
                summary = stringResource(R.string.settings_backup_summary),
                enabled = !state.isBusy,
                onClick = actions.onBackUp,
            )
            Setting(
                title = stringResource(R.string.settings_restore),
                summary = stringResource(R.string.settings_restore_summary),
                enabled = !state.isBusy,
                onClick = actions.onRestore,
            )
            Setting(
                title = stringResource(R.string.settings_sample),
                summary = stringResource(R.string.settings_sample_summary),
                enabled = !state.isBusy,
                onClick = { dialog = SettingsDialog.SAMPLE },
            )

            SectionHeader(R.string.settings_section_about)
            AppVersion()
        }
    }
}

@Composable
private fun syncSummary(status: SyncStatus): String = when {
    !status.isSetUp -> stringResource(R.string.settings_sync_off)
    status.isSyncing -> stringResource(R.string.sync_working)
    status.problem != null -> stringResource(R.string.settings_sync_problem)
    status.lastSyncedAt != null -> stringResource(R.string.settings_sync_on, syncTime(status.lastSyncedAt))
    else -> stringResource(R.string.settings_sync_never)
}

@Composable
private fun SectionHeader(title: Int) {
    Column {
        HorizontalDivider()
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
                .semantics { heading() },
        )
    }
}

@Composable
private fun Setting(title: String, summary: String, onClick: () -> Unit, enabled: Boolean = true) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(summary) },
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    )
}

@Composable
private fun AppVersion() {
    val context = LocalContext.current
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    }
    if (version != null) {
        ListItem(headlineContent = { Text(stringResource(R.string.app_name)) }, supportingContent = {
            Text(stringResource(R.string.settings_version, version))
        })
    }
}

@Composable
private fun weekStartLabel(weekStart: WeekStart): String {
    val locale = LocalConfiguration.current.locales[0]
    return when (weekStart) {
        WeekStart.Today -> stringResource(R.string.plan_week_start_rolling)
        is WeekStart.On -> weekStart.day.getDisplayName(TextStyle.FULL, locale)
    }
}

private fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.DARK -> R.string.settings_theme_dark
}

/** "6", "8.875": up to three decimals, in the phone's number format. */
internal fun formatPercent(percent: Double): String =
    NumberFormat.getNumberInstance().apply { maximumFractionDigits = 3 }.format(percent)

@Composable
private fun SalesTaxDialog(current: Double, onSave: (Double) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(formatPercent(current)) }
    val parsed = MoneyText.parsePercent(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_sales_tax)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_sales_tax_explain))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.settings_sales_tax_field)) },
                    suffix = { Text("%") },
                    isError = parsed == null,
                    supportingText = if (parsed == null) {
                        { Text(stringResource(R.string.settings_sales_tax_invalid)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { parsed?.let(onSave) }, enabled = parsed != null) {
                Text(stringResource(R.string.settings_sales_tax_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.pantry_cancel)) } },
    )
}

private fun UnitPreference.labelRes(): Int = when (this) {
    UnitPreference.US -> R.string.settings_units_us
    UnitPreference.METRIC -> R.string.settings_units_metric
}

@Composable
private fun <T> ChoiceDialog(title: String, choices: List<Pair<T, String>>, current: T, onSelect: (T) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                choices.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = value == current, role = Role.RadioButton, onClick = { onSelect(value) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = value == current, onClick = null)
                        Text(label, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.plan_dialog_done)) } },
    )
}

@Composable
private fun ThemeDialog(current: ThemeMode, onSelect: (ThemeMode) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_theme)) },
        text = {
            Column {
                ThemeMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = mode == current, role = Role.RadioButton, onClick = { onSelect(mode) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = mode == current, onClick = null)
                        Text(stringResource(mode.labelRes()), modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.plan_dialog_done)) } },
    )
}

@Composable
private fun ConfirmDialog(title: String, message: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
    )
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun SettingsPreview() {
    WellProvisionedTheme {
        SettingsContent(state = SettingsUiState(isLoading = false, settings = AppSettings()), actions = SettingsActions())
    }
}
