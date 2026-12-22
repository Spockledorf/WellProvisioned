package com.spockledorf.wellprovisioned.data.backup

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spockledorf.wellprovisioned.data.db.DatabaseTest
import com.spockledorf.wellprovisioned.data.prefs.DataStoreSettingsRepository
import com.spockledorf.wellprovisioned.data.repo.RoomIngredientRepository
import com.spockledorf.wellprovisioned.data.repo.RoomMealPlanRepository
import com.spockledorf.wellprovisioned.data.repo.RoomPantryRepository
import com.spockledorf.wellprovisioned.data.repo.RoomRecipeRepository
import com.spockledorf.wellprovisioned.data.repo.RoomReferenceDataRepository
import com.spockledorf.wellprovisioned.data.repo.RoomShoppingListRepository
import com.spockledorf.wellprovisioned.data.seed.ReferenceDataSeeder
import com.spockledorf.wellprovisioned.data.seed.SampleDataLoader
import com.spockledorf.wellprovisioned.data.seed.SeedSource
import com.spockledorf.wellprovisioned.data.shopping.ShoppingListGenerator
import com.spockledorf.wellprovisioned.domain.backup.BackupException
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.PantryItem
import com.spockledorf.wellprovisioned.domain.model.Price
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.model.ThemeMode
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import com.spockledorf.wellprovisioned.domain.plan.DateRange
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import java.io.File
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** DATA_MODEL.md "Backup format": export, wipe, import, compare. */
@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest : DatabaseTest() {

    @get:Rule
    val folder = TemporaryFolder()

    private val files = SeedSource { name ->
        listOf(File("../seed", name), File("seed", name)).firstOrNull { it.exists() }?.readText()
    }
    private val monday = LocalDate.of(2026, 12, 14)
    private val clock = Clock.systemUTC()
    private lateinit var settings: DataStoreSettingsRepository

    private fun TestScope.backup(): BackupManager {
        settings = DataStoreSettingsRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.newFolder(), "s.preferences_pb") },
        )
        return BackupManager(db, settings, clock)
    }

    /** Sample recipes and week, a meal with two items, a leftovers link, a shopping list with state, and settings. */
    private suspend fun fillEverything() {
        val reference = RoomReferenceDataRepository(db.referenceDataDao())
        val recipes = RoomRecipeRepository(db, clock)
        val plan = RoomMealPlanRepository(db, clock)
        val shopping = RoomShoppingListRepository(db, reference, clock)
        SampleDataLoader(ReferenceDataSeeder(db.referenceDataDao(), settings, files), reference, recipes, plan, files)
            .load(monday)
        val dinner = plan.entries(monday, monday).single { it.slot == MealSlot.DINNER }
        plan.setEntry(
            MealPlanEntry(monday.plusDays(1), MealSlot.BREAKFAST, MealEntryType.LEFTOVERS, leftoversFromEntryId = dinner.id),
        ).getOrThrow()
        // Several items in one meal (M12), kept with their order.
        plan.addEntry(MealPlanEntry(monday, MealSlot.DINNER, MealEntryType.NOTE, text = "Salad")).getOrThrow()
        recipes.setFavorite(SampleDataLoader.recipeId("Easy Pancakes"), true)
        ShoppingListGenerator(
            plan, recipes, RoomIngredientRepository(db.ingredientDao()), reference, settings, shopping,
            RoomPantryRepository(db, reference, clock), clock,
        ).generate(DateRange(monday, monday.plusDays(6))).getOrThrow()
        val listId = shopping.observeCurrentList().first()!!.id
        val bought = shopping.items(listId).first()
        shopping.setStatus(bought.id, ShoppingStatus.BOUGHT)
        shopping.setPrice(bought.id, Price.PerUnit(349, 1.6, reference.unitCatalog().byId("lb"))).getOrThrow()
        shopping.addManualItem(listId, "Paper towels").getOrThrow()
        shopping.addToCart(listId, "Coffee", Price.Total(899)).getOrThrow()
        val pantry = RoomPantryRepository(db, reference, clock)
        pantry.save(PantryItem(id = "p1", key = "", displayName = "All-purpose flour", quantity = 1.5, unit = reference.unitCatalog().byId("cup"))).getOrThrow()
        pantry.save(PantryItem(id = "p2", key = "", displayName = "Salt", alwaysHave = true)).getOrThrow()
        settings.setWeekStart(WeekStart.On(DayOfWeek.SUNDAY))
        settings.setVisibleSlots(setOf(MealSlot.LUNCH, MealSlot.DINNER))
        settings.setUnitPreference(UnitPreference.METRIC)
        settings.setThemeMode(ThemeMode.DARK)
        settings.setSalesTaxPercent(7.25)
    }

    private suspend fun snapshot() = db.backupDao().let { dao ->
        listOf(
            dao.categories(), dao.aisles(), dao.units(), dao.tags(), dao.ingredients(), dao.recipes(),
            dao.recipeTags(), dao.recipeIngredients(), dao.mealPlanEntries(), dao.shoppingLists(), dao.shoppingItems(),
            dao.pantryItems(), dao.lastPrices(),
        )
    }

    @Test
    fun exportWipeImportGivesTheSameData() = runTest {
        val backup = backup()
        fillEverything()
        val before = snapshot()
        val settingsBefore = settings.settings.first()
        assertTrue(before.all { it.isNotEmpty() })

        val json = backup.export()
        db.clearAllTables()
        settings.setWeekStart(WeekStart.Today)
        settings.setUnitPreference(UnitPreference.US)
        assertTrue(snapshot().all { it.isEmpty() })

        val summary = backup.import(json).getOrThrow()
        assertEquals(before, snapshot())
        assertEquals(settingsBefore, settings.settings.first())
        assertEquals(before[5].size, summary.recipes)
        assertEquals(before[8].size, summary.planEntries)
    }

    @Test
    fun importReplacesWhatIsThere() = runTest {
        val backup = backup()
        fillEverything()
        val json = backup.export()
        val before = snapshot()
        // A recipe added after the backup is gone after restoring it.
        RoomRecipeRepository(db, clock).saveRecipe(Recipe(id = "", name = "Added later")).getOrThrow()
        backup.import(json).getOrThrow()
        assertEquals(before, snapshot())
    }

    @Test
    fun aVersion1FileWithoutAPantryStillRestores() = runTest {
        val backup = backup()
        fillEverything()
        val before = snapshot()
        // A file from before M7: schemaVersion 1, no pantry, no last prices, no tax setting.
        val version1 = Json.parseToJsonElement(backup.export()).jsonObject.let { file ->
            val oldSettings = JsonObject(file.getValue("settings").jsonObject - "salesTaxPercent")
            JsonObject(file - "pantryItems" - "lastPrices" + ("schemaVersion" to JsonPrimitive(1)) + ("settings" to oldSettings))
        }.toString()
        settings.setSalesTaxPercent(5.0)

        backup.import(version1).getOrThrow()

        assertEquals(before.dropLast(2), snapshot().dropLast(2))
        assertTrue(db.backupDao().pantryItems().isEmpty())
        assertTrue(db.backupDao().lastPrices().isEmpty())
        // No tax rate in the file: the current one stays.
        assertEquals(5.0, settings.settings.first().salesTaxPercent, 0.0)
    }

    @Test
    fun pricesAndTheTaxRateSurviveARoundTrip() = runTest {
        val backup = backup()
        fillEverything()
        val json = backup.export()
        db.clearAllTables()
        settings.setSalesTaxPercent(0.0)

        backup.import(json).getOrThrow()

        val listId = db.backupDao().shoppingLists().single().id
        val prices = RoomShoppingListRepository(db, RoomReferenceDataRepository(db.referenceDataDao()), clock).items(listId).mapNotNull { it.price }
        assertEquals(setOf(558L, 899L), prices.map { it.totalCents() }.toSet())
        assertEquals(2, db.backupDao().lastPrices().size)
        assertEquals(7.25, settings.settings.first().salesTaxPercent, 0.0)
    }

    @Test
    fun aPantryItemWithAMissingUnitIsDamaged() = runTest {
        val backup = backup()
        fillEverything()
        val good = backup.export()
        val damaged = good.replaceFirst("\"unitId\": \"cup\",\n            \"alwaysHave\"", "\"unitId\": \"no-such-unit\",\n            \"alwaysHave\"")
        assertTrue("the edit must hit the pantry item", damaged != good)
        assertEquals(BackupException.Reason.DAMAGED, (backup.import(damaged).exceptionOrNull() as BackupException).reason)
    }

    @Test
    fun badFilesAreRejectedAndLeaveDataAlone() = runTest {
        val backup = backup()
        fillEverything()
        val good = backup.export()
        val before = snapshot()

        suspend fun reason(json: String) = (backup.import(json).exceptionOrNull() as BackupException).reason
        assertEquals(BackupException.Reason.NOT_A_BACKUP, reason("hello"))
        assertEquals(BackupException.Reason.NOT_A_BACKUP, reason("""{"recipes": []}"""))
        assertEquals(
            BackupException.Reason.NEWER_VERSION,
            reason(good.replaceFirst("\"schemaVersion\": ${BackupManager.SCHEMA_VERSION}", "\"schemaVersion\": 99")),
        )
        // A plan entry pointing at a recipe that is not in the file.
        val dangling = good.replaceFirst("\"recipeId\": \"", "\"recipeId\": \"missing-")
        assertEquals(BackupException.Reason.DAMAGED, reason(dangling))
        assertEquals(before, snapshot())
    }
}
