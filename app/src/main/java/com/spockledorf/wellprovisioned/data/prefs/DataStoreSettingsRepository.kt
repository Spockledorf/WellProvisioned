package com.spockledorf.wellprovisioned.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.spockledorf.wellprovisioned.domain.cart.MoneyText
import com.spockledorf.wellprovisioned.domain.model.AppSettings
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ThemeMode
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import java.io.IOException
import java.time.DayOfWeek
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** App settings in Preferences DataStore. Missing or unreadable values fall back to defaults. */
public class DataStoreSettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    override val settings: Flow<AppSettings> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { it.toSettings() }
        .distinctUntilChanged()

    /** Stored as "TODAY" or a day name such as "MONDAY". */
    override suspend fun setWeekStart(weekStart: WeekStart) {
        val stored = when (weekStart) {
            WeekStart.Today -> TODAY
            is WeekStart.On -> weekStart.day.name
        }
        dataStore.edit { it[WEEK_START] = stored }
    }

    /** An empty set would hide the whole plan, so it resets to the default slots. */
    override suspend fun setVisibleSlots(slots: Set<MealSlot>) {
        val stored = slots.ifEmpty { AppSettings.DEFAULT_VISIBLE_SLOTS }
        dataStore.edit { it[VISIBLE_SLOTS] = stored.mapTo(HashSet()) { slot -> slot.name } }
    }

    override suspend fun setUnitPreference(preference: UnitPreference) {
        dataStore.edit { it[UNIT_PREFERENCE] = preference.name }
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME_MODE] = mode.name }
    }

    override suspend fun setSalesTaxPercent(percent: Double) {
        if (!percent.isValidTax()) return
        dataStore.edit { it[SALES_TAX_PERCENT] = percent }
    }

    private fun Double.isValidTax() = isFinite() && this in 0.0..MoneyText.MAX_TAX_PERCENT

    override suspend fun setHasSeededReferenceData(seeded: Boolean) {
        dataStore.edit { it[HAS_SEEDED] = seeded }
    }

    private fun Preferences.toSettings(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            weekStart = this[WEEK_START].let { stored ->
                if (stored == TODAY) WeekStart.Today else enumOrNull<DayOfWeek>(stored)?.let(WeekStart::On)
            } ?: defaults.weekStart,
            visibleSlots = this[VISIBLE_SLOTS]
                ?.mapNotNullTo(LinkedHashSet()) { enumOrNull<MealSlot>(it) }
                ?.takeIf { it.isNotEmpty() }
                ?: defaults.visibleSlots,
            unitPreference = enumOrNull<UnitPreference>(this[UNIT_PREFERENCE]) ?: defaults.unitPreference,
            themeMode = enumOrNull<ThemeMode>(this[THEME_MODE]) ?: defaults.themeMode,
            hasSeededReferenceData = this[HAS_SEEDED] ?: defaults.hasSeededReferenceData,
            salesTaxPercent = this[SALES_TAX_PERCENT]?.takeIf { it.isValidTax() } ?: defaults.salesTaxPercent,
        )
    }

    private inline fun <reified E : Enum<E>> enumOrNull(name: String?): E? =
        name?.let { value -> enumValues<E>().firstOrNull { it.name == value } }

    internal companion object {
        val WEEK_START = stringPreferencesKey("week_start_day")
        const val TODAY = "TODAY"
        val VISIBLE_SLOTS = stringSetPreferencesKey("visible_slots")
        val UNIT_PREFERENCE = stringPreferencesKey("unit_preference")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HAS_SEEDED = booleanPreferencesKey("has_seeded_reference_data")
        val SALES_TAX_PERCENT = doublePreferencesKey("sales_tax_percent")
    }
}
