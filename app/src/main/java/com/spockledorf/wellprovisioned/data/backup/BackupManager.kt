package com.spockledorf.wellprovisioned.data.backup

import android.database.SQLException
import androidx.room.withTransaction
import com.spockledorf.wellprovisioned.data.db.WellProvisionedDatabase
import com.spockledorf.wellprovisioned.domain.backup.BackupAisle
import com.spockledorf.wellprovisioned.domain.backup.BackupCategory
import com.spockledorf.wellprovisioned.domain.backup.BackupCodec
import com.spockledorf.wellprovisioned.domain.backup.BackupException
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupIngredient
import com.spockledorf.wellprovisioned.domain.backup.BackupLastPrice
import com.spockledorf.wellprovisioned.domain.backup.BackupPantryItem
import com.spockledorf.wellprovisioned.domain.backup.BackupPlanEntry
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipe
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeIngredient
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeTag
import com.spockledorf.wellprovisioned.domain.backup.BackupSettings
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingItem
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingList
import com.spockledorf.wellprovisioned.domain.backup.BackupTag
import com.spockledorf.wellprovisioned.domain.backup.BackupUnit
import com.spockledorf.wellprovisioned.domain.model.AppSettings
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ThemeMode
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import com.spockledorf.wellprovisioned.domain.sync.SyncMerge
import java.time.Clock
import java.time.DayOfWeek
import javax.inject.Inject
import kotlinx.coroutines.flow.first

public data class RestoreSummary(val recipes: Int, val planEntries: Int, val shoppingItems: Int)

/**
 * Backup and restore (DATA_MODEL.md "Backup format"): one JSON file with every table and the
 * settings. Restore replaces everything, in one transaction; a bad file changes nothing.
 */
public class BackupManager @Inject constructor(
    private val db: WellProvisionedDatabase,
    private val settings: SettingsRepository,
    private val clock: Clock,
) {
    private val dao = db.backupDao()

    public suspend fun export(): String = encode(db.withTransaction { snapshotRows() })

    /** Everything, as a backup file (for sync). */
    internal suspend fun snapshot(): BackupFile = db.withTransaction { snapshotRows() }

    internal fun encode(file: BackupFile): String = BackupCodec.encode(file)

    /** Parses and checks a backup or synced file; throws [BackupException] like a restore would. */
    internal fun decode(text: String): BackupFile = BackupCodec.decode(text)

    /**
     * Replaces all data with [replacement], but only if the data still equals [expected] (ignoring
     * theme and units), so an edit made during a sync is never lost: false means "changed, try
     * again". Only the settings that sync (week start, meals shown, tax) are taken from [replacement].
     */
    internal suspend fun replaceIfUnchanged(expected: BackupFile, replacement: BackupFile): Boolean {
        val replaced = db.withTransaction {
            val unchanged = SyncMerge.syncContent(snapshotRows()) == SyncMerge.syncContent(expected)
            if (unchanged) {
                clearAll()
                insertAll(replacement)
            }
            unchanged
        }
        if (replaced) restoreSettings(replacement.settings, perDevice = false)
        return replaced
    }

    private suspend fun snapshotRows(): BackupFile = BackupFile(
        format = FORMAT,
        schemaVersion = SCHEMA_VERSION,
        exportedAt = clock.millis(),
        settings = settings.settings.first().toBackup(),
        categories = dao.categories().map(BackupCategory::of),
        aisles = dao.aisles().map(BackupAisle::of),
        units = dao.units().map(BackupUnit::of),
        tags = dao.tags().map(BackupTag::of),
        ingredients = dao.ingredients().map(BackupIngredient::of),
        recipes = dao.recipes().map(BackupRecipe::of),
        recipeTags = dao.recipeTags().map(BackupRecipeTag::of),
        recipeIngredients = dao.recipeIngredients().map(BackupRecipeIngredient::of),
        mealPlanEntries = dao.mealPlanEntries().map(BackupPlanEntry::of),
        shoppingLists = dao.shoppingLists().map(BackupShoppingList::of),
        shoppingItems = dao.shoppingItems().map(BackupShoppingItem::of),
        pantryItems = dao.pantryItems().map(BackupPantryItem::of),
        lastPrices = dao.lastPrices().map(BackupLastPrice::of),
    )

    /** Checks [text] completely, then replaces all data with it. */
    public suspend fun import(text: String): Result<RestoreSummary> {
        val file = try {
            BackupCodec.decode(text)
        } catch (e: BackupException) {
            return Result.failure(e)
        }
        return try {
            db.withTransaction {
                clearAll()
                insertAll(file)
            }
            restoreSettings(file.settings, perDevice = true)
            Result.success(RestoreSummary(file.recipes.size, file.mealPlanEntries.size, file.shoppingItems.size))
        } catch (e: SQLException) {
            Result.failure(BackupException(BackupException.Reason.DAMAGED, e))
        }
    }

    private suspend fun insertAll(file: BackupFile) {
        dao.insertCategories(file.categories.map { it.toEntity() })
        dao.insertAisles(file.aisles.map { it.toEntity() })
        dao.insertUnits(file.units.map { it.toEntity() })
        dao.insertTags(file.tags.map { it.toEntity() })
        dao.insertIngredients(file.ingredients.map { it.toEntity() })
        dao.insertRecipes(file.recipes.map { it.toEntity() })
        dao.insertRecipeTags(file.recipeTags.map { it.toEntity() })
        dao.insertRecipeIngredients(file.recipeIngredients.map { it.toEntity() })
        // Entries can point at each other (leftovers): insert, then link.
        val entries = file.mealPlanEntries.map { it.toEntity() }
        dao.insertMealPlanEntries(entries.map { it.copy(leftoversFromEntryId = null) })
        entries.forEach { e -> e.leftoversFromEntryId?.let { dao.setLeftoversFrom(e.id, it) } }
        dao.insertShoppingLists(file.shoppingLists.map { it.toEntity() })
        dao.insertShoppingItems(file.shoppingItems.map { it.toEntity() })
        dao.insertPantryItems(file.pantryItems.map { it.toEntity() })
        dao.insertLastPrices(file.lastPrices.map { it.toEntity() })
    }

    private suspend fun clearAll() {
        dao.deleteLastPrices()
        dao.deletePantryItems()
        dao.deleteShoppingItems()
        dao.deleteShoppingLists()
        dao.deleteMealPlanEntries()
        dao.deleteRecipeIngredients()
        dao.deleteRecipeTags()
        dao.deleteRecipes()
        dao.deleteIngredients()
        dao.deleteTags()
        dao.deleteUnits()
        dao.deleteAisles()
        dao.deleteCategories()
    }

    private fun AppSettings.toBackup() = BackupSettings(
        weekStart = when (val start = weekStart) {
            WeekStart.Today -> TODAY
            is WeekStart.On -> start.day.name
        },
        visibleSlots = MealSlot.entries.filter { it in visibleSlots },
        unitPreference = unitPreference.name,
        themeMode = themeMode.name,
        salesTaxPercent = salesTaxPercent,
    )

    /**
     * Unknown values keep the current setting rather than failing the restore. Theme and units are
     * restored only when [perDevice] (a backup restore, not a sync).
     */
    private suspend fun restoreSettings(backup: BackupSettings, perDevice: Boolean) {
        val weekStart = if (backup.weekStart == TODAY) {
            WeekStart.Today
        } else {
            DayOfWeek.entries.firstOrNull { it.name == backup.weekStart }?.let(WeekStart::On)
        }
        weekStart?.let { settings.setWeekStart(it) }
        if (backup.visibleSlots.isNotEmpty()) settings.setVisibleSlots(backup.visibleSlots.toSet())
        if (perDevice) {
            UnitPreference.entries.firstOrNull { it.name == backup.unitPreference }?.let { settings.setUnitPreference(it) }
            ThemeMode.entries.firstOrNull { it.name == backup.themeMode }?.let { settings.setThemeMode(it) }
        }
        backup.salesTaxPercent?.let { settings.setSalesTaxPercent(it) }
    }

    public companion object {
        public const val FORMAT: String = BackupCodec.FORMAT
        public const val SCHEMA_VERSION: Int = BackupCodec.SCHEMA_VERSION
        private const val TODAY = "TODAY"
    }
}
