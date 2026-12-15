package com.spockledorf.wellprovisioned.data.backup

import android.database.SQLException
import androidx.room.withTransaction
import com.spockledorf.wellprovisioned.data.db.WellProvisionedDatabase
import com.spockledorf.wellprovisioned.domain.cart.MoneyText
import com.spockledorf.wellprovisioned.domain.model.AppSettings
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ThemeMode
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Why a restore was refused. Nothing is changed when it is. */
public class BackupException(public val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    public enum class Reason {
        /** Not JSON, or not a Well Provisioned backup. */
        NOT_A_BACKUP,

        /** Made by a newer version of the app. */
        NEWER_VERSION,

        /** A backup, but with broken or missing data (for example a link to a missing recipe). */
        DAMAGED,
    }
}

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

    public suspend fun export(): String {
        val file = db.withTransaction {
            BackupFile(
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
        }
        return json.encodeToString(BackupFile.serializer(), file)
    }

    /** Checks [text] completely, then replaces all data with it. */
    public suspend fun import(text: String): Result<RestoreSummary> {
        val file = try {
            parse(text)
        } catch (e: BackupException) {
            return Result.failure(e)
        }
        return try {
            db.withTransaction {
                clearAll()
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
            restoreSettings(file.settings)
            Result.success(RestoreSummary(file.recipes.size, file.mealPlanEntries.size, file.shoppingItems.size))
        } catch (e: SQLException) {
            Result.failure(BackupException(BackupException.Reason.DAMAGED, e))
        }
    }

    private fun parse(text: String): BackupFile {
        val file = try {
            json.decodeFromString(BackupFile.serializer(), text)
        } catch (e: SerializationException) {
            // Tell "not ours at all" from "ours but broken" by the format marker.
            val ours = text.contains("\"$FORMAT\"")
            throw BackupException(if (ours) BackupException.Reason.DAMAGED else BackupException.Reason.NOT_A_BACKUP, e)
        } catch (e: IllegalArgumentException) {
            throw BackupException(BackupException.Reason.NOT_A_BACKUP, e)
        }
        if (file.format != FORMAT) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
        if (file.schemaVersion > SCHEMA_VERSION) throw BackupException(BackupException.Reason.NEWER_VERSION)
        if (!file.isConsistent()) throw BackupException(BackupException.Reason.DAMAGED)
        return file
    }

    /** Every reference points at a row in the file, ids are unique, and dates parse. */
    private fun BackupFile.isConsistent(): Boolean {
        fun <T> unique(rows: List<T>, id: (T) -> Any) = rows.map(id).toSet().size == rows.size
        val categoryIds = categories.map { it.id }.toSet()
        val aisleIds = aisles.map { it.id }.toSet()
        val unitIds = units.map { it.id }.toSet()
        val tagIds = tags.map { it.id }.toSet()
        val ingredientIds = ingredients.map { it.id }.toSet()
        val recipeIds = recipes.map { it.id }.toSet()
        val entryIds = mealPlanEntries.map { it.id }.toSet()
        val listIds = shoppingLists.map { it.id }.toSet()
        fun ok(id: String?, ids: Set<String>) = id == null || id in ids
        return unique(categories) { it.id } && unique(aisles) { it.id } && unique(units) { it.id } &&
            unique(tags) { it.id } && unique(ingredients) { it.id } && unique(recipes) { it.id } &&
            unique(recipeIngredients) { it.id } && unique(mealPlanEntries) { it.id } &&
            unique(mealPlanEntries) { it.date to it.slot } && unique(shoppingLists) { it.id } &&
            unique(shoppingItems) { it.id } && unique(recipeTags) { it.recipeId to it.tagId } &&
            ingredients.all { ok(it.defaultAisleId, aisleIds) } &&
            recipes.all { ok(it.categoryId, categoryIds) } &&
            recipeTags.all { it.recipeId in recipeIds && it.tagId in tagIds } &&
            recipeIngredients.all { it.recipeId in recipeIds && it.ingredientId in ingredientIds && ok(it.unitId, unitIds) } &&
            mealPlanEntries.all { ok(it.recipeId, recipeIds) && ok(it.leftoversFromEntryId, entryIds) && parses(it.date) } &&
            shoppingLists.all { parses(it.startDate) && parses(it.endDate) } &&
            shoppingItems.all {
                it.listId in listIds && ok(it.ingredientId, ingredientIds) && ok(it.aisleId, aisleIds) && ok(it.priceUnitId, unitIds)
            } &&
            unique(lastPrices) { it.key } && lastPrices.all { ok(it.priceUnitId, unitIds) } &&
            (settings.salesTaxPercent ?: 0.0).let { it.isFinite() && it in 0.0..MoneyText.MAX_TAX_PERCENT } &&
            unique(pantryItems) { it.id } && unique(pantryItems) { it.key } &&
            pantryItems.all { ok(it.ingredientId, ingredientIds) && ok(it.aisleId, aisleIds) && ok(it.unitId, unitIds) }
    }

    private fun parses(date: String) = runCatching { LocalDate.parse(date) }.isSuccess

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

    /** Unknown values keep the current setting rather than failing the restore. */
    private suspend fun restoreSettings(backup: BackupSettings) {
        val weekStart = if (backup.weekStart == TODAY) {
            WeekStart.Today
        } else {
            DayOfWeek.entries.firstOrNull { it.name == backup.weekStart }?.let(WeekStart::On)
        }
        weekStart?.let { settings.setWeekStart(it) }
        if (backup.visibleSlots.isNotEmpty()) settings.setVisibleSlots(backup.visibleSlots.toSet())
        UnitPreference.entries.firstOrNull { it.name == backup.unitPreference }?.let { settings.setUnitPreference(it) }
        ThemeMode.entries.firstOrNull { it.name == backup.themeMode }?.let { settings.setThemeMode(it) }
        backup.salesTaxPercent?.let { settings.setSalesTaxPercent(it) }
    }

    public companion object {
        public const val FORMAT: String = "well-provisioned-backup"

        /** Version of the file format (not the database). Older files stay readable. */
        /** 2 since M7 (pantry), 3 since M8 (prices, tax). Older files restore; newer ones are refused. */
        public const val SCHEMA_VERSION: Int = 3
        private const val TODAY = "TODAY"

        private val json = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
