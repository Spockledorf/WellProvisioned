package com.spockledorf.wellprovisioned.data.prefs

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.spockledorf.wellprovisioned.domain.model.AppSettings
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ThemeMode
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import java.io.File
import java.time.DayOfWeek
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataStoreSettingsRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun TestScope.dataStore(scope: CoroutineScope = backgroundScope) =
        PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "settings.preferences_pb") }

    @Test
    fun defaults() = runTest {
        val settings = DataStoreSettingsRepository(dataStore()).settings.first()
        assertEquals(AppSettings(), settings)
        assertEquals(setOf(MealSlot.BREAKFAST, MealSlot.LUNCH, MealSlot.DINNER), settings.visibleSlots)
        assertEquals(WeekStart.Today, settings.weekStart)
    }

    @Test
    fun valuesRoundTrip() = runTest {
        val repo = DataStoreSettingsRepository(dataStore())
        repo.setWeekStart(WeekStart.On(DayOfWeek.SUNDAY))
        repo.setVisibleSlots(setOf(MealSlot.LUNCH, MealSlot.DINNER))
        repo.setUnitPreference(UnitPreference.METRIC)
        repo.setThemeMode(ThemeMode.DARK)
        repo.setHasSeededReferenceData(true)
        assertEquals(
            AppSettings(
                weekStart = WeekStart.On(DayOfWeek.SUNDAY),
                visibleSlots = setOf(MealSlot.LUNCH, MealSlot.DINNER),
                unitPreference = UnitPreference.METRIC,
                themeMode = ThemeMode.DARK,
                hasSeededReferenceData = true,
            ),
            repo.settings.first(),
        )
    }

    @Test
    fun salesTaxDefaultsToSixPercentAndRejectsNonsense() = runTest {
        val repo = DataStoreSettingsRepository(dataStore())
        assertEquals(6.0, repo.settings.first().salesTaxPercent, 0.0)
        repo.setSalesTaxPercent(8.875)
        assertEquals(8.875, repo.settings.first().salesTaxPercent, 0.0)
        repo.setSalesTaxPercent(0.0)
        assertEquals(0.0, repo.settings.first().salesTaxPercent, 0.0)
        listOf(-1.0, 31.0, Double.NaN).forEach { repo.setSalesTaxPercent(it) }
        assertEquals(0.0, repo.settings.first().salesTaxPercent, 0.0)
    }

    @Test
    fun rollingWeekRoundTripsAfterAFixedDay() = runTest {
        val repo = DataStoreSettingsRepository(dataStore())
        repo.setWeekStart(WeekStart.On(DayOfWeek.MONDAY))
        repo.setWeekStart(WeekStart.Today)
        assertEquals(WeekStart.Today, repo.settings.first().weekStart)
    }

    @Test
    fun emptySlotSetResetsToDefault() = runTest {
        val repo = DataStoreSettingsRepository(dataStore())
        repo.setVisibleSlots(emptySet())
        assertEquals(AppSettings.DEFAULT_VISIBLE_SLOTS, repo.settings.first().visibleSlots)
    }

    @Test
    fun unknownStoredValuesFallBackToDefaults() = runTest {
        val store = dataStore()
        store.edit {
            it[stringPreferencesKey("week_start_day")] = "FUNDAY"
            it[stringSetPreferencesKey("visible_slots")] = setOf("ELEVENSES")
            it[stringPreferencesKey("theme_mode")] = "NEON"
        }
        assertEquals(AppSettings(), DataStoreSettingsRepository(store).settings.first())
    }
}
