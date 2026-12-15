package com.spockledorf.wellprovisioned.domain.model

import java.time.DayOfWeek

/**
 * Unit display preference. US: US customary, except metric when every combined amount is metric
 * (the spec default). METRIC: always metric. Open question 4 in PLAN.md decides the UI for this.
 */
public enum class UnitPreference { US, METRIC }

public enum class ThemeMode { SYSTEM, LIGHT, DARK }

public data class AppSettings(
    val weekStartDay: DayOfWeek = DayOfWeek.MONDAY,
    /** Breakfast, Lunch and Dinner by default; Breakfast can be hidden (PLAN.md section 7). */
    val visibleSlots: Set<MealSlot> = DEFAULT_VISIBLE_SLOTS,
    val unitPreference: UnitPreference = UnitPreference.US,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val hasSeededReferenceData: Boolean = false,
) {
    public companion object {
        public val DEFAULT_VISIBLE_SLOTS: Set<MealSlot> =
            setOf(MealSlot.BREAKFAST, MealSlot.LUNCH, MealSlot.DINNER)
    }
}
