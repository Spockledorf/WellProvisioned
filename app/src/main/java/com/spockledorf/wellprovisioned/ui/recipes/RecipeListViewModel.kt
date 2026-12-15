package com.spockledorf.wellprovisioned.ui.recipes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spockledorf.wellprovisioned.domain.model.Category
import com.spockledorf.wellprovisioned.domain.recipes.RecipeFilter
import com.spockledorf.wellprovisioned.domain.recipes.allTags
import com.spockledorf.wellprovisioned.domain.recipes.filterBy
import com.spockledorf.wellprovisioned.domain.repository.DeletedRecipe
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

public data class RecipeListItem(
    val id: String,
    val name: String,
    val categoryName: String?,
    val tags: List<String>,
    val isFavorite: Boolean,
    val isComplete: Boolean,
)

public data class RecipeListUiState(
    val isLoading: Boolean = true,
    /** The recipes could not be read; shown instead of the list. */
    val loadFailed: Boolean = false,
    /** How many recipes exist before filtering; 0 means show the first-run empty state. */
    val totalCount: Int = 0,
    val recipes: List<RecipeListItem> = emptyList(),
    /** Categories that some recipe uses, for the filter chips. */
    val categories: List<Category> = emptyList(),
    val tags: List<String> = emptyList(),
    val filter: RecipeFilter = RecipeFilter(),
)

public sealed interface RecipeListEvent {
    /** A recipe was deleted; offer undo. */
    public data class Deleted(val name: String) : RecipeListEvent

    public data object RestoreFailed : RecipeListEvent
}

@HiltViewModel
public class RecipeListViewModel @Inject constructor(
    private val recipes: RecipeRepository,
    referenceData: ReferenceDataRepository,
) : ViewModel() {

    private val filter = MutableStateFlow(RecipeFilter())
    private val events = Channel<RecipeListEvent>(Channel.BUFFERED)
    private var lastDeleted: DeletedRecipe? = null

    public val eventFlow: Flow<RecipeListEvent> = events.receiveAsFlow()

    public val uiState: StateFlow<RecipeListUiState> = combine(
        recipes.observeRecipeSummaries(),
        referenceData.observeCategories(),
        filter,
    ) { all, categories, filter ->
        val categoryNames = categories.associate { it.id to it.name }
        val usedCategories = all.mapNotNullTo(HashSet()) { it.categoryId }
        RecipeListUiState(
            isLoading = false,
            totalCount = all.size,
            recipes = all.filterBy(filter).map {
                RecipeListItem(it.id, it.name, it.categoryId?.let(categoryNames::get), it.tags, it.isFavorite, it.isComplete)
            },
            categories = categories.filter { it.id in usedCategories },
            tags = all.allTags(),
            filter = filter,
        )
    }
        .catch { emit(RecipeListUiState(isLoading = false, loadFailed = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), RecipeListUiState())

    public fun onQueryChange(query: String) {
        filter.update { it.copy(query = query) }
    }

    /** Selects the category, or clears it if it is already selected. */
    public fun onCategorySelected(categoryId: String) {
        filter.update { it.copy(categoryId = if (it.categoryId == categoryId) null else categoryId) }
    }

    public fun onTagToggled(tag: String) {
        filter.update { current ->
            val selected = current.tags.firstOrNull { it.equals(tag, ignoreCase = true) }
            current.copy(tags = if (selected != null) current.tags - selected else current.tags + tag)
        }
    }

    public fun onFavoritesToggled() {
        filter.update { it.copy(favoritesOnly = !it.favoritesOnly) }
    }

    public fun onClearFilters() {
        filter.value = RecipeFilter()
    }

    public fun delete(id: String) {
        viewModelScope.launch {
            val deleted = recipes.deleteRecipe(id) ?: return@launch
            lastDeleted = deleted
            events.send(RecipeListEvent.Deleted(deleted.recipe.name))
        }
    }

    public fun undoDelete() {
        val deleted = lastDeleted ?: return
        lastDeleted = null
        viewModelScope.launch {
            recipes.restoreRecipe(deleted).onFailure { events.send(RecipeListEvent.RestoreFailed) }
        }
    }

    public companion object {
        /**
         * Key in the list's back-stack entry saved state: the id of a recipe to delete. The detail
         * screen leaves it there so the delete, and its undo, happen on the list.
         */
        public const val DELETE_REQUEST_KEY: String = "deleteRecipeId"
        internal const val STOP_TIMEOUT_MS = 5_000L
    }
}
