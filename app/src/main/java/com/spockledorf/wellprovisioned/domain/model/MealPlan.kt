package com.spockledorf.wellprovisioned.domain.model

import java.time.LocalDate

public enum class MealSlot { BREAKFAST, LUNCH, DINNER, SNACK }

/** What fills a slot. Only RECIPE entries add to the shopping list. */
public enum class MealEntryType { RECIPE, NOTE, LEFTOVERS, EAT_OUT }

/** One planned slot. [servingsOverride] scales the recipe; null means the recipe's own servings. */
public data class PlanEntry(
    val date: LocalDate,
    val slot: MealSlot,
    val type: MealEntryType,
    val recipeId: String? = null,
    val servingsOverride: Int? = null,
)
