package com.spockledorf.wellprovisioned.domain.model

import com.spockledorf.wellprovisioned.domain.platform.LocalDate

public enum class MealSlot { BREAKFAST, LUNCH, DINNER, SNACK }

/** What fills a slot. Only RECIPE entries add to the shopping list. */
public enum class MealEntryType { RECIPE, NOTE, LEFTOVERS, EAT_OUT }

/**
 * One item in a meal. A meal (date and slot) holds any number of items since M12, listed by
 * [position], then by [createdAt].
 *
 * @property text the note for NOTE and EAT_OUT entries (optional otherwise).
 * @property leftoversFromEntryId for LEFTOVERS, the entry whose leftovers these are, if known.
 * @property servingsOverride scales the recipe; null means the recipe's own servings.
 */
public data class MealPlanEntry(
    val date: LocalDate,
    val slot: MealSlot,
    val type: MealEntryType,
    val recipeId: String? = null,
    val servingsOverride: Int? = null,
    val text: String? = null,
    val leftoversFromEntryId: String? = null,
    val id: String = newId(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    /** Order within the meal, from 0 (M12). */
    val position: Int = 0,
)
