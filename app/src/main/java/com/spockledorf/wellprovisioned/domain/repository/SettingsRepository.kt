package com.spockledorf.wellprovisioned.domain.repository

import com.spockledorf.wellprovisioned.domain.model.AppSettings
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ThemeMode
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import java.time.DayOfWeek
import kotlinx.coroutines.flow.Flow

public interface SettingsRepository {
    public val settings: Flow<AppSettings>

    public suspend fun setWeekStartDay(day: DayOfWeek)

    public suspend fun setVisibleSlots(slots: Set<MealSlot>)

    public suspend fun setUnitPreference(preference: UnitPreference)

    public suspend fun setThemeMode(mode: ThemeMode)

    public suspend fun setHasSeededReferenceData(seeded: Boolean)
}
