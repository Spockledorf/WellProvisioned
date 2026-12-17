package com.spockledorf.wellprovisioned.domain.recipes

import com.spockledorf.wellprovisioned.domain.model.RecipeSummary

/** What the recipe list is narrowed to. Every part must match (AND). */
public data class RecipeFilter(
    /** Words to find in the name or tags, in any order, ignoring case. */
    val query: String = "",
    val categoryId: String? = null,
    /** The recipe must have all of these tags, ignoring case. */
    val tags: Set<String> = emptySet(),
    val favoritesOnly: Boolean = false,
) {
    val isActive: Boolean
        get() = query.isNotBlank() || categoryId != null || tags.isNotEmpty() || favoritesOnly
}

private val WHITESPACE = Regex("""\s+""")

/** The recipes that match [filter], in their original order. */
public fun List<RecipeSummary>.filterBy(filter: RecipeFilter): List<RecipeSummary> {
    val words = filter.query.trim().lowercase().split(WHITESPACE).filter(String::isNotEmpty)
    val wantedTags = filter.tags.mapTo(HashSet()) { it.lowercase() }
    return filter { recipe ->
        val tags = recipe.tags.mapTo(HashSet()) { it.lowercase() }
        val searchable = buildString {
            append(recipe.name.lowercase())
            tags.forEach { append('\n').append(it) }
        }
        (filter.categoryId == null || recipe.categoryId == filter.categoryId) &&
            (!filter.favoritesOnly || recipe.isFavorite) &&
            tags.containsAll(wantedTags) &&
            words.all { it in searchable }
    }
}

/** Every tag in use, once each (first spelling wins), sorted ignoring case. */
public fun List<RecipeSummary>.allTags(): List<String> =
    flatMap { it.tags }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
