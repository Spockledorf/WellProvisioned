package com.spockledorf.wellprovisioned.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spockledorf.wellprovisioned.data.backup.BackupFiles
import com.spockledorf.wellprovisioned.data.backup.BackupManager
import com.spockledorf.wellprovisioned.data.seed.SampleDataLoader
import com.spockledorf.wellprovisioned.data.sync.SyncManager
import com.spockledorf.wellprovisioned.data.sync.SyncStatus
import com.spockledorf.wellprovisioned.domain.backup.BackupException
import com.spockledorf.wellprovisioned.domain.model.AppSettings
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ThemeMode
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

public data class SettingsUiState(
    val isLoading: Boolean = true,
    val settings: AppSettings = AppSettings(),
    /** A backup, restore or sample load is running. */
    val isBusy: Boolean = false,
    /** A restore file is picked and waits for the user to confirm replacing everything. */
    val pendingRestore: Uri? = null,
    val sync: SyncStatus = SyncStatus(),
)

public sealed interface SettingsEvent {
    public data object BackedUp : SettingsEvent

    public data object BackupFailed : SettingsEvent

    public data class Restored(val recipes: Int, val planEntries: Int) : SettingsEvent

    public data class RestoreFailed(val reason: BackupException.Reason?) : SettingsEvent

    public data class SampleLoaded(val recipes: Int, val planEntries: Int, val hadProblems: Boolean) : SettingsEvent
}

@HiltViewModel
public class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val backup: BackupManager,
    private val files: BackupFiles,
    private val sampleData: SampleDataLoader,
    private val clock: Clock,
    sync: SyncManager,
) : ViewModel() {

    private val busy = MutableStateFlow(false)
    private val pendingRestore = MutableStateFlow<Uri?>(null)
    private val events = Channel<SettingsEvent>(Channel.BUFFERED)

    public val eventFlow: Flow<SettingsEvent> = events.receiveAsFlow()

    public val uiState: StateFlow<SettingsUiState> =
        combine(settings.settings, busy, pendingRestore, sync.status) { current, isBusy, pending, syncStatus ->
            SettingsUiState(isLoading = false, settings = current, isBusy = isBusy, pendingRestore = pending, sync = syncStatus)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SettingsUiState())

    /** Suggested file name for a new backup, e.g. well-provisioned-2026-12-15.json. */
    public fun backupFileName(): String = "well-provisioned-${LocalDate.now(clock)}.json"

    public fun setWeekStart(weekStart: WeekStart) {
        viewModelScope.launch { settings.setWeekStart(weekStart) }
    }

    public fun setVisibleSlots(slots: Set<MealSlot>) {
        viewModelScope.launch { settings.setVisibleSlots(slots) }
    }

    public fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settings.setThemeMode(mode) }
    }

    public fun setUnitPreference(preference: UnitPreference) {
        viewModelScope.launch { settings.setUnitPreference(preference) }
    }

    public fun setSalesTaxPercent(percent: Double) {
        viewModelScope.launch { settings.setSalesTaxPercent(percent) }
    }

    /** Writes a backup to the file the user created. */
    public fun backUpTo(uri: Uri) = work {
        val written = runCatching { backup.export() }.mapCatching { files.write(uri, it).getOrThrow() }
        events.send(if (written.isSuccess) SettingsEvent.BackedUp else SettingsEvent.BackupFailed)
    }

    public fun askToRestore(uri: Uri) {
        pendingRestore.value = uri
    }

    public fun cancelRestore() {
        pendingRestore.value = null
    }

    /** Replaces all data with the picked backup, after the user confirmed. */
    public fun confirmRestore() {
        val uri = pendingRestore.value ?: return
        pendingRestore.value = null
        work {
            val text = files.read(uri).getOrElse {
                events.send(SettingsEvent.RestoreFailed(null))
                return@work
            }
            backup.import(text)
                .onSuccess { events.send(SettingsEvent.Restored(it.recipes, it.planEntries)) }
                .onFailure { events.send(SettingsEvent.RestoreFailed((it as? BackupException)?.reason)) }
        }
    }

    /** Adds the sample recipes and fills the current week with the sample week. */
    public fun loadSampleData() = work {
        val weekStart = settings.settings.first().weekStart.weekContaining(LocalDate.now(clock)).start
        val result = sampleData.load(weekStart)
        events.send(SettingsEvent.SampleLoaded(result.recipesSaved, result.planEntriesSaved, result.problems.isNotEmpty()))
    }

    private fun work(block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                block()
            } finally {
                busy.value = false
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
