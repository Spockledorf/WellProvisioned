package com.spockledorf.wellprovisioned.data.seed

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spockledorf.wellprovisioned.data.db.DatabaseTest
import com.spockledorf.wellprovisioned.data.prefs.DataStoreSettingsRepository
import com.spockledorf.wellprovisioned.data.repo.RoomMealPlanRepository
import com.spockledorf.wellprovisioned.data.repo.RoomRecipeRepository
import com.spockledorf.wellprovisioned.data.repo.RoomReferenceDataRepository
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.domain.shopping.PlanNeeds
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingListAggregator
import java.io.File
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SeedingTest : DatabaseTest() {

    @get:Rule
    val folder = TemporaryFolder()

    /** Reads the repo's seed/ folder directly. */
    private val files = SeedSource { name ->
        listOf(File("../seed", name), File("seed", name)).firstOrNull { it.exists() }?.readText()
    }

    private val monday = LocalDate.of(2026, 12, 14)

    private fun TestScope.settings() = DataStoreSettingsRepository(
        PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "s.preferences_pb") },
    )

    private fun TestScope.loader(source: SeedSource = files): Pair<SampleDataLoader, ReferenceDataSeeder> {
        val seeder = ReferenceDataSeeder(db.referenceDataDao(), settings(), source)
        val clock = Clock.systemUTC()
        return SampleDataLoader(
            seeder, RoomReferenceDataRepository(db.referenceDataDao()), RoomRecipeRepository(db, clock),
            RoomMealPlanRepository(db, clock), source,
        ) to seeder
    }

    @Test
    fun seedFilesArePackagedAsAssets() {
        val assets = AssetSeedSource(ApplicationProvider.getApplicationContext())
        listOf(SeedSource.REFERENCE_DATA, SeedSource.SAMPLE_RECIPES, SeedSource.SAMPLE_WEEK).forEach {
            assertNotNull("$it should be an asset", assets.read(it))
        }
        assertNull(assets.read("missing.json"))
    }

    @Test
    fun referenceDataSeedsOnce() = runTest {
        val settings = settings()
        val seeder = ReferenceDataSeeder(db.referenceDataDao(), settings, files)
        assertTrue(seeder.seedIfNeeded())
        assertEquals(12, db.referenceDataDao().categories().size)
        assertEquals(12, db.referenceDataDao().aisles().size)
        assertEquals(21, db.referenceDataDao().units().size)
        assertTrue(settings.settings.first().hasSeededReferenceData)
        assertEquals("Produce", db.referenceDataDao().aisles().first().name)
        assertEquals(ReferenceDataSeeder.aisleId("Produce"), db.referenceDataDao().aisles().first().id)
    }

    @Test
    fun reseedingKeepsTheUsersEdits() = runTest {
        val settings = settings()
        val seeder = ReferenceDataSeeder(db.referenceDataDao(), settings, files)
        seeder.seedIfNeeded()
        db.openHelper.writableDatabase.execSQL("UPDATE aisles SET name = 'Veg' WHERE name = 'Produce'")
        settings.setHasSeededReferenceData(false)
        seeder.seedIfNeeded()
        assertEquals("Veg", db.referenceDataDao().aisles().first().name)
        assertEquals(12, db.referenceDataDao().aisles().size)
    }

    @Test
    fun missingSeedFileIsNotMarkedSeeded() = runTest {
        val settings = settings()
        assertFalse(ReferenceDataSeeder(db.referenceDataDao(), settings) { null }.seedIfNeeded())
        assertFalse(ReferenceDataSeeder(db.referenceDataDao(), settings) { "not json" }.seedIfNeeded())
        assertFalse(settings.settings.first().hasSeededReferenceData)
    }

    @Test
    fun sampleDataLoadsRecipesAndTheWeek() = runTest {
        val (loader, _) = loader()
        val result = loader.load(monday)
        assertEquals(emptyList<String>(), result.problems)
        assertEquals(7, result.recipesSaved)
        assertEquals(13, result.planEntriesSaved)

        val recipes = RoomRecipeRepository(db, Clock.systemUTC())
        val pizza = recipes.getRecipe(SampleDataLoader.recipeId("Spinach Feta Pizza"))!!
        assertTrue(pizza.isComplete)
        assertEquals(13, pizza.ingredients.size)
        assertEquals(0.5, pizza.ingredients.first { it.ingredient.name == "Salt" }.quantity!!, 0.0)
        assertEquals(ReferenceDataSeeder.categoryId("Main course"), pizza.categoryId)
        val garlic = pizza.ingredients.first { it.ingredient.name == "Garlic" }
        assertEquals("minced", garlic.prep)
        assertEquals(ReferenceDataSeeder.aisleId("Produce"), garlic.ingredient.defaultAisleId)
        assertTrue(pizza.ingredients.first { it.ingredient.name == "Water" }.ingredient.excludeFromShopping)

        assertFalse(recipes.getRecipe(SampleDataLoader.recipeId("Easy Pancakes"))!!.isComplete) // no directions
        assertFalse(recipes.getRecipe(SampleDataLoader.recipeId("Tacos"))!!.isComplete)

        val week = RoomMealPlanRepository(db, Clock.systemUTC()).entries(monday, monday.plusDays(6))
        assertEquals(MealEntryType.EAT_OUT, week.single { it.date == monday.plusDays(6) && it.slot == MealSlot.DINNER }.type)
        assertEquals("Chicken Salad", week.single { it.date == monday.plusDays(1) && it.slot == MealSlot.LUNCH }.text)
    }

    @Test
    fun loadingTwiceDoesNotDuplicate() = runTest {
        val (loader, _) = loader()
        loader.load(monday)
        loader.load(monday)
        assertEquals(7, RoomRecipeRepository(db, Clock.systemUTC()).observeRecipeSummaries().first().size)
        assertEquals(13, RoomMealPlanRepository(db, Clock.systemUTC()).entries(monday, monday.plusDays(6)).size)
    }

    @Test
    fun badSampleDataIsReportedNotThrown() = runTest {
        val broken = SeedSource { name ->
            when (name) {
                SeedSource.SAMPLE_RECIPES ->
                    """{"recipes":[{"name":"Odd","ingredients":[{"quantity":"a pinch","unit":"smidgen","ingredient":"Salt"}]}]}"""
                SeedSource.SAMPLE_WEEK ->
                    """{"days":[{"dayOffset":0,"dinner":{"type":"RECIPE","recipe":"Nope"},"lunch":{"type":"BRUNCH"}}]}"""
                else -> files.read(name)
            }
        }
        val result = loader(broken).first.load(monday)
        assertEquals(1, result.recipesSaved)
        assertEquals(0, result.planEntriesSaved)
        assertEquals(4, result.problems.size)
    }

    @Test
    fun sampleWeekShoppingListEndToEnd() = runTest {
        loader().first.load(monday)
        val clock = Clock.systemUTC()
        val week = RoomMealPlanRepository(db, clock).entries(monday, monday.plusDays(6))
        val recipes = RoomRecipeRepository(db, clock).shoppingRecipes(week.mapNotNull { it.recipeId })
        val units = RoomReferenceDataRepository(db.referenceDataDao()).unitCatalog()

        val items = ShoppingListAggregator(units).aggregate(PlanNeeds.needsFor(week, recipes))
            .associate { it.displayName to it.lines.joinToString(" + ", transform = QuantityFormatter::format) }

        // Only Easy Pancakes has ingredients; the other planned recipes are name-only stubs.
        assertEquals(
            mapOf(
                "All-purpose flour" to "1 cup",
                "Baking powder" to "2 tsp",
                "Egg" to "1 large",
                "Milk" to "1 cup",
                "Oil" to "2 tbsp",
                "Salt" to "1/2 tsp",
                "White sugar" to "2 tbsp",
            ),
            items,
        )
    }
}
