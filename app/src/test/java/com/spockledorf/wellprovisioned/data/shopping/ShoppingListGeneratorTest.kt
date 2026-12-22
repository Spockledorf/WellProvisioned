package com.spockledorf.wellprovisioned.data.shopping

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spockledorf.wellprovisioned.data.db.DatabaseTest
import com.spockledorf.wellprovisioned.data.pantry.PantryCook
import com.spockledorf.wellprovisioned.data.pantry.PantryStocker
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
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.PantryItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import com.spockledorf.wellprovisioned.domain.pantry.PantryUseKind
import com.spockledorf.wellprovisioned.domain.plan.DateRange
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingListText
import com.spockledorf.wellprovisioned.domain.shopping.arrangeShoppingList
import java.io.File
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** M5's "done when", against the real seed files and an in-memory database. */
@RunWith(AndroidJUnit4::class)
class ShoppingListGeneratorTest : DatabaseTest() {

    @get:Rule
    val folder = TemporaryFolder()

    private val files = SeedSource { name ->
        listOf(File("../seed", name), File("seed", name)).firstOrNull { it.exists() }?.readText()
    }
    private val monday = LocalDate.of(2026, 12, 14)
    private val week = DateRange(monday, monday.plusDays(6))
    private val clock = Clock.systemUTC()

    private lateinit var settings: DataStoreSettingsRepository
    private val referenceData by lazy { RoomReferenceDataRepository(db.referenceDataDao()) }
    private val plan by lazy { RoomMealPlanRepository(db, clock) }
    private val shopping by lazy { RoomShoppingListRepository(db, referenceData, clock) }
    private val pantry by lazy { RoomPantryRepository(db, referenceData, clock) }

    private suspend fun TestScope.setUp(): ShoppingListGenerator {
        settings = DataStoreSettingsRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "s.preferences_pb") },
        )
        val recipes = RoomRecipeRepository(db, clock)
        val seeder = ReferenceDataSeeder(db.referenceDataDao(), settings, files)
        SampleDataLoader(seeder, referenceData, recipes, plan, files).load(monday)
        return ShoppingListGenerator(
            plan, recipes, RoomIngredientRepository(db.ingredientDao()), referenceData, settings, shopping, pantry, clock,
        )
    }

    private suspend fun currentItems() = shopping.items(shopping.observeCurrentList().first()!!.id)

    @Test
    fun sampleWeekGivesAnAisleGroupedList() = runTest {
        val generator = setUp()
        val result = generator.generate(week).getOrThrow()
        assertEquals(7, result.itemCount)

        val sections = arrangeShoppingList(currentItems(), referenceData.observeAisles().first())
        val byAisle = sections.aisles.associate { section ->
            section.aisle?.name to section.items.map { "${it.displayName}: ${it.lines.joinToString { l -> QuantityFormatter.format(l) }}" }
        }
        assertEquals(
            mapOf(
                "Dairy & Eggs" to listOf("Egg: 1 large", "Milk: 1 cup"),
                "Baking & Spices" to listOf(
                    "All-purpose flour: 1 cup", "Baking powder: 2 tsp", "Salt: 1/2 tsp", "White sugar: 2 tbsp",
                ),
                "Oils, Sauces & Condiments" to listOf("Oil: 2 tbsp"),
            ),
            byAisle,
        )
        // Aisles come in store order.
        assertEquals(listOf("Dairy & Eggs", "Baking & Spices", "Oils, Sauces & Condiments"), byAisle.keys.toList())

        val list = shopping.observeCurrentList().first()!!
        assertEquals(monday to monday.plusDays(6), list.startDate to list.endDate)
        val text = ShoppingListText.format("List", sections, "Other", "plus some")
        assertTrue(text, text.contains("DAIRY & EGGS\n[ ] Egg: 1 large\n[ ] Milk: 1 cup"))
    }

    @Test
    fun everyRecipeInAMealCountsWithItsOwnServings() = runTest {
        val generator = setUp()
        // A second helping of the sample pancakes in the same meal, at double servings (M12).
        val pancakes = plan.entries(monday, monday.plusDays(6)).first { it.recipeId == SampleDataLoader.recipeId("Easy Pancakes") }
        plan.addEntry(pancakes.copy(id = "second", servingsOverride = 8, createdAt = 0)).getOrThrow()
        generator.generate(week).getOrThrow()
        val flour = currentItems().single { it.displayName == "All-purpose flour" }
        // 1 cup for the first, 2 cups for the doubled second.
        assertEquals("3 cups", QuantityFormatter.format(flour.lines.single()))
    }

    @Test
    fun thePantryComesOffTheList() = runTest {
        val generator = setUp()
        val cup = referenceData.unitCatalog().byId("cup")
        pantry.save(PantryItem(id = "f", key = "", displayName = "All-purpose flour", quantity = 0.5, unit = cup)).getOrThrow()
        pantry.save(PantryItem(id = "s", key = "", displayName = "Salt", alwaysHave = true)).getOrThrow()
        pantry.save(PantryItem(id = "m", key = "", displayName = "Milk")).getOrThrow()

        generator.generate(week).getOrThrow()

        val items = currentItems().associateBy { it.displayName }
        assertFalse("Salt" in items)
        // The sample week needs 1 cup; half a cup is at home.
        assertEquals("1/2 cup", QuantityFormatter.format(items.getValue("All-purpose flour").lines.single()))
        // Some milk at home, amount unknown: on the list, under "Already have".
        assertEquals(ShoppingStatus.HAVE_AT_HOME, items.getValue("Milk").status)
        assertEquals(ShoppingStatus.NEED, items.getValue("Egg").status)
    }

    @Test
    fun movingCheckedItemsToThePantryKeepsThemOffTheList() = runTest {
        val generator = setUp()
        pantry.save(PantryItem(id = "s", key = "", displayName = "Salt", alwaysHave = true)).getOrThrow()
        generator.generate(week).getOrThrow()
        val listId = shopping.observeCurrentList().first()!!.id
        val before = currentItems().associateBy { it.displayName }
        assertFalse("Salt" in before)
        shopping.setStatus(before.getValue("All-purpose flour").id, ShoppingStatus.BOUGHT)
        shopping.setStatus(before.getValue("Milk").id, ShoppingStatus.BOUGHT)
        val stocker = PantryStocker(db, pantry, shopping, clock)

        val moved = stocker.moveBought(listId).getOrThrow()

        assertEquals(2, moved.count)
        val stock = pantry.items().associateBy { it.displayName }
        assertEquals("1 cup", QuantityFormatter.format(QuantityLine(stock.getValue("All-purpose flour").quantity!!, stock.getValue("All-purpose flour").unit)))
        assertTrue(stock.getValue("Salt").alwaysHave)
        assertFalse("Milk" in currentItems().map { it.displayName })

        // Making the list again does not ask for them.
        generator.generate(week).getOrThrow()
        val after = currentItems().map { it.displayName }
        assertFalse("All-purpose flour" in after)
        assertFalse("Milk" in after)
        assertTrue("Egg" in after)

        // Undo puts the pantry and the list back.
        stocker.undo(moved)
        assertEquals(listOf("Salt"), pantry.items().map { it.displayName })
    }

    @Test
    fun cookingARecipeTakesWhatItUsedOutOfThePantry() = runTest {
        setUp()
        val cup = referenceData.unitCatalog().byId("cup")
        pantry.save(PantryItem(id = "f", key = "", displayName = "All-purpose flour", quantity = 3.0, unit = cup)).getOrThrow()
        pantry.save(PantryItem(id = "m", key = "", displayName = "Milk", quantity = 1.0, unit = cup)).getOrThrow()
        pantry.save(PantryItem(id = "o", key = "", displayName = "Oil")).getOrThrow()
        pantry.save(PantryItem(id = "s", key = "", displayName = "Salt", alwaysHave = true)).getOrThrow()
        val cook = PantryCook(db, RoomRecipeRepository(db, clock), referenceData, settings, pantry, clock)
        val pancakes = SampleDataLoader.recipeId("Easy Pancakes")

        // Pancakes serve 4; cooked for 8, they use 2 cups of flour and 2 of milk.
        val uses = cook.preview(pancakes, servings = 8).getOrThrow().associateBy { it.before.displayName }
        assertEquals(setOf("All-purpose flour", "Milk", "Oil"), uses.keys)
        assertEquals(PantryUseKind.SUBTRACT, uses.getValue("All-purpose flour").kind)
        assertEquals(PantryUseKind.USED_UP, uses.getValue("Milk").kind)
        assertEquals(PantryUseKind.UNKNOWN, uses.getValue("Oil").kind)

        val used = cook.apply(uses.values.filter { it.selectedByDefault }).getOrThrow()

        val stock = pantry.items().associateBy { it.displayName }
        assertEquals(setOf("All-purpose flour", "Oil", "Salt"), stock.keys)
        assertEquals(1.0, stock.getValue("All-purpose flour").quantity!!, 1e-3)

        cook.undo(used)
        val restored = pantry.items().associateBy { it.displayName }
        assertEquals(3.0, restored.getValue("All-purpose flour").quantity!!, 1e-9)
        assertEquals(1.0, restored.getValue("Milk").quantity!!, 1e-9)
        assertTrue(cook.preview("no-such-recipe", null).getOrThrow().isEmpty())
    }

    @Test
    fun editingThePlanThenRegeneratingKeepsCheckMarks() = runTest {
        val generator = setUp()
        generator.generate(week).getOrThrow()
        val items = currentItems().associateBy { it.displayName }
        shopping.setStatus(items.getValue("Milk").id, ShoppingStatus.BOUGHT)
        shopping.setStatus(items.getValue("Salt").id, ShoppingStatus.HAVE_AT_HOME)
        shopping.setStatus(items.getValue("Oil").id, ShoppingStatus.BOUGHT)
        val listId = shopping.observeCurrentList().first()!!.id
        shopping.addManualItem(listId, "Paper towels").getOrThrow()

        // Plan pancakes a second time: every amount doubles.
        val pancakes = SampleDataLoader.recipeId("Easy Pancakes")
        plan.setEntry(MealPlanEntry(monday.plusDays(6), MealSlot.BREAKFAST, MealEntryType.RECIPE, recipeId = pancakes)).getOrThrow()
        generator.generate(week).getOrThrow()

        val after = currentItems().associateBy { it.displayName }
        assertEquals(listId, shopping.observeCurrentList().first()!!.id)
        assertEquals(items.getValue("Milk").id, after.getValue("Milk").id)
        assertEquals("2 cups", QuantityFormatter.format(after.getValue("Milk").lines.single()))
        // Bought 1 cup, now 2 are needed: back on the list.
        assertEquals(ShoppingStatus.NEED, after.getValue("Milk").status)
        assertEquals(ShoppingStatus.HAVE_AT_HOME, after.getValue("Salt").status)
        assertEquals(ShoppingStatus.NEED, after.getValue("Oil").status)
        assertTrue(after.getValue("Paper towels").isManual)

        // Unplan everything: unbought generated items go, bought and manual items stay.
        shopping.setStatus(after.getValue("Egg").id, ShoppingStatus.BOUGHT)
        plan.entries(monday, monday.plusDays(6)).forEach { plan.clearSlot(it.date, it.slot) }
        generator.generate(week).getOrThrow()
        assertEquals(setOf("Egg", "Paper towels"), currentItems().map { it.displayName }.toSet())
    }

    @Test
    fun metricPreferenceShowsMetricAmounts() = runTest {
        val generator = setUp()
        settings.setUnitPreference(UnitPreference.METRIC)
        generator.generate(week).getOrThrow()
        val milk = currentItems().single { it.displayName == "Milk" }
        assertTrue(milk.lines.single().unit!!.isMetric)
    }
}
