package com.spockledorf.wellprovisioned.domain.model

import com.spockledorf.wellprovisioned.domain.plan.WeekStart

/**
 * Unit display preference. US: US customary, except metric when every combined amount is metric
 * (the spec default). METRIC: always metric. Open question 4 in PLAN.md decides the UI for this.
 */
public enum class UnitPreference { US, METRIC }

public enum class ThemeMode { SYSTEM, LIGHT, DARK }

public data class AppSettings(
    /** Rolling (today plus six days) by default, as in PLAN.md section 4. */
    val weekStart: WeekStart = WeekStart.Today,
    /** Breakfast, Lunch and Dinner by default; Breakfast can be hidden (PLAN.md section 7). */
    val visibleSlots: Set<MealSlot> = DEFAULT_VISIBLE_SLOTS,
    val unitPreference: UnitPreference = UnitPreference.US,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val hasSeededReferenceData: Boolean = false,
    /** Estimated sales tax added to the cart total (M8); 0 turns it off. */
    val salesTaxPercent: Double = DEFAULT_SALES_TAX_PERCENT,
) {
    public companion object {
        public const val DEFAULT_SALES_TAX_PERCENT: Double = 6.0

        public val DEFAULT_VISIBLE_SLOTS: Set<MealSlot> =
            setOf(MealSlot.BREAKFAST, MealSlot.LUNCH, MealSlot.DINNER)
    }
}
