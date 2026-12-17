package com.spockledorf.wellprovisioned.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spockledorf.wellprovisioned.data.sync.SyncManager
import com.spockledorf.wellprovisioned.data.sync.SyncStatus
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Starting sync on this device, or joining one started elsewhere. */
public enum class SyncMode { CREATE, JOIN }

/** Something to fix in the form before setup can start. */
public enum class SyncFormProblem { NEED_TOKEN, NEED_GIST, SHORT_PASSPHRASE, PASSPHRASES_DIFFER }

public data class SyncForm(
    val mode: SyncMode = SyncMode.CREATE,
    val token: String = "",
    val gist: String = "",
    val passphrase: String = "",
    val confirm: String = "",
    val problem: SyncFormProblem? = null,
)

public data class SyncUiState(
    val status: SyncStatus = SyncStatus(),
    val form: SyncForm = SyncForm(),
    /** Why the last setup attempt failed (sync is still off). */
    val setupProblem: SyncProblem? = null,
)

@HiltViewModel
public class SyncViewModel @Inject constructor(private val sync: SyncManager) : ViewModel() {

    private val form = MutableStateFlow(SyncForm())
    private val setupProblem = MutableStateFlow<SyncProblem?>(null)

    public val uiState: StateFlow<SyncUiState> =
        combine(sync.status, form, setupProblem) { status, currentForm, problem ->
            SyncUiState(status, currentForm, problem.takeUnless { status.isSetUp })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SyncUiState(status = sync.status.value))

    public fun setMode(mode: SyncMode): Unit = edit { it.copy(mode = mode) }

    public fun setToken(token: String): Unit = edit { it.copy(token = token) }

    public fun setGist(gist: String): Unit = edit { it.copy(gist = gist) }

    public fun setPassphrase(passphrase: String): Unit = edit { it.copy(passphrase = passphrase) }

    public fun setConfirm(confirm: String): Unit = edit { it.copy(confirm = confirm) }

    /** Checks the form, then creates or joins. On success the form (and its secrets) is cleared. */
    private var submitting = false

    public fun submit() {
        val current = form.value
        val problem = when {
            current.token.isBlank() -> SyncFormProblem.NEED_TOKEN
            current.mode == SyncMode.JOIN && current.gist.isBlank() -> SyncFormProblem.NEED_GIST
            current.passphrase.length < MIN_PASSPHRASE -> SyncFormProblem.SHORT_PASSPHRASE
            current.mode == SyncMode.CREATE && current.confirm != current.passphrase -> SyncFormProblem.PASSPHRASES_DIFFER
            else -> null
        }
        // "Syncing" reaches the screen a moment after the tap, so a quick second tap is caught here.
        if (problem != null || submitting || sync.status.value.isSyncing) {
            form.update { it.copy(problem = problem) }
            return
        }
        submitting = true
        setupProblem.value = null
        viewModelScope.launch {
            try {
                val result = when (current.mode) {
                    SyncMode.CREATE -> sync.createGist(current.token, current.passphrase)
                    SyncMode.JOIN -> sync.connect(current.token, current.gist, current.passphrase)
                }
                setupProblem.value = result
                if (result == null) form.value = SyncForm()
            } finally {
                submitting = false
            }
        }
    }

    public fun changeToken(token: String) {
        if (token.isBlank()) return
        viewModelScope.launch { sync.changeToken(token) }
    }

    public fun syncNow() {
        viewModelScope.launch { sync.syncNow() }
    }

    public fun setAutoSync(on: Boolean) {
        sync.setAutoSync(on)
    }

    public fun turnOff() {
        viewModelScope.launch {
            sync.turnOff()
            setupProblem.value = null
        }
    }

    private fun edit(change: (SyncForm) -> SyncForm) {
        form.update { change(it).copy(problem = null) }
        setupProblem.value = null
    }

    public companion object {
        public const val MIN_PASSPHRASE: Int = 8
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
