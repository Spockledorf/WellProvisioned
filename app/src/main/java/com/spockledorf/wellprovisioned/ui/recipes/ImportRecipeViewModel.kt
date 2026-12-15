package com.spockledorf.wellprovisioned.ui.recipes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.spockledorf.wellprovisioned.data.importer.ImportResult
import com.spockledorf.wellprovisioned.data.importer.RecipeImporter
import com.spockledorf.wellprovisioned.ui.navigation.ImportRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why an import did not work; the screen shows a message and keeps what was typed. */
public enum class ImportProblem { NO_CONNECTION, NO_RECIPE_ON_PAGE, NO_RECIPE_IN_TEXT, NOT_A_LINK, SITE_FAILED }

public data class ImportUiState(
    val link: String = "",
    val text: String = "",
    val isFetching: Boolean = false,
    val problem: ImportProblem? = null,
)

public sealed interface ImportEvent {
    /** A draft is ready: open the editor to review it. */
    public data object OpenEditor : ImportEvent
}

@HiltViewModel
public class ImportRecipeViewModel @Inject constructor(
    private val importer: RecipeImporter,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val state = MutableStateFlow(initial(savedStateHandle.toRoute<ImportRoute>().text))
    public val uiState: StateFlow<ImportUiState> = state.asStateFlow()

    private val events = Channel<ImportEvent>(Channel.BUFFERED)
    public val eventFlow: Flow<ImportEvent> = events.receiveAsFlow()

    public fun onLinkChange(link: String) {
        state.update { it.copy(link = link, problem = null) }
    }

    public fun onTextChange(text: String) {
        state.update { it.copy(text = text, problem = null) }
    }

    /** Reads the pasted text. Works offline. */
    public fun importText() {
        val text = state.value.text
        if (text.isBlank()) return
        viewModelScope.launch { handle(importer.fromText(text), ImportProblem.NO_RECIPE_IN_TEXT) }
    }

    /** One request for the page, only because the user tapped. */
    public fun importLink() {
        val current = state.value
        if (current.link.isBlank() || current.isFetching) return
        state.update { it.copy(isFetching = true, problem = null) }
        viewModelScope.launch {
            val result = importer.fromLink(current.link)
            state.update { it.copy(isFetching = false) }
            handle(result, ImportProblem.NO_RECIPE_ON_PAGE)
        }
    }

    private suspend fun handle(result: ImportResult, nothingFound: ImportProblem) {
        val problem = when (result) {
            ImportResult.Ready -> {
                events.send(ImportEvent.OpenEditor)
                null
            }
            ImportResult.NothingFound -> nothingFound
            ImportResult.NotALink -> ImportProblem.NOT_A_LINK
            ImportResult.NoConnection -> ImportProblem.NO_CONNECTION
            ImportResult.Failed -> ImportProblem.SITE_FAILED
        }
        state.update { it.copy(problem = problem) }
    }

    internal companion object {
        private val LINK = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

        /** Shared text that is mostly a link fills the link field; anything else, the text box. */
        fun initial(shared: String): ImportUiState {
            val link = LINK.find(shared)?.value
            val otherLines = shared.lines().count { it.isNotBlank() && (link == null || link !in it) }
            return if (link != null && otherLines <= 1) ImportUiState(link = link) else ImportUiState(text = shared)
        }
    }
}
