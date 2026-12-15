package com.spockledorf.wellprovisioned.data.seed

import com.spockledorf.wellprovisioned.domain.model.Ingredient
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.RecipeIngredient
import com.spockledorf.wellprovisioned.domain.quantity.ParsedQuantity
import com.spockledorf.wellprovisioned.domain.quantity.QuantityParser
import com.spockledorf.wellprovisioned.domain.repository.MealPlanRepository
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException

/** What loading the sample data did. [problems] lists anything skipped, in plain words. */
public data class SampleDataResult(
    val recipesSaved: Int,
    val planEntriesSaved: Int,
    val problems: List<String>,
)

/**
 * The first-run "load sample data" option: the recipes in seed/sample_recipes.json and the week
 * in seed/sample_week.json. Recipes go through [RecipeRepository.saveRecipe], the same path as the
 * editor. Recipe ids are derived from names, so loading twice updates instead of duplicating.
 */
public class SampleDataLoader @Inject constructor(
    private val seeder: ReferenceDataSeeder,
    private val referenceData: ReferenceDataRepository,
    private val recipes: RecipeRepository,
    private val plan: MealPlanRepository,
    private val source: SeedSource,
) {
    /** Loads the sample recipes, and the sample week starting on [weekStart]. */
    public suspend fun load(weekStart: LocalDate): SampleDataResult {
        val problems = mutableListOf<String>()
        if (!seeder.seedIfNeeded()) problems += "Reference data could not be loaded"

        val recipesSeed = decode<RecipesSeed>(SeedSource.SAMPLE_RECIPES, problems) ?: RecipesSeed()
        val categories = referenceData.observeCategories().first().associate { it.name.lowercase() to it.id }
        val aisles = referenceData.observeAisles().first().associate { it.name.lowercase() to it.id }
        val units = referenceData.unitCatalog()

        val recipeIds = mutableMapOf<String, String>()
        recipesSeed.recipes.forEach { seed ->
            val recipe = Recipe(
                id = recipeId(seed.name),
                name = seed.name,
                categoryId = seed.category?.let { categories[it.trim().lowercase()] },
                prepMinutes = seed.prepMinutes,
                cookMinutes = seed.cookMinutes,
                servings = seed.servings,
                calories = seed.calories,
                directions = seed.directions,
                notes = seed.notes.orEmpty(),
                tags = seed.tags,
                ingredients = seed.ingredients.map { row ->
                    val quantity = when (val parsed = QuantityParser.parse(row.quantity?.content.orEmpty())) {
                        is ParsedQuantity.Amount -> parsed.value
                        ParsedQuantity.Unspecified -> null
                        is ParsedQuantity.Invalid -> {
                            problems += "${seed.name}: amount '${parsed.input}' for ${row.ingredient} is not a number"
                            null
                        }
                    }
                    val unit = row.unit?.let { id ->
                        units.byId(id) ?: null.also { problems += "${seed.name}: unknown unit '$id'" }
                    }
                    RecipeIngredient(
                        id = "",
                        ingredient = Ingredient(
                            id = "",
                            name = row.ingredient,
                            normalizedName = "",
                            defaultAisleId = row.aisle?.let { aisles[it.trim().lowercase()] },
                            excludeFromShopping = row.excludeFromShopping,
                        ),
                        quantity = quantity,
                        unit = unit,
                        prep = row.prep,
                    )
                },
            )
            recipes.saveRecipe(recipe)
                .onSuccess { recipeIds[seed.name.trim().lowercase()] = it }
                .onFailure { problems += "${seed.name}: not saved" }
        }

        var planEntries = 0
        val week = decode<WeekSeed>(SeedSource.SAMPLE_WEEK, problems) ?: WeekSeed()
        week.days.forEach { day ->
            val date = weekStart.plusDays(day.dayOffset.toLong())
            listOf(
                MealSlot.BREAKFAST to day.breakfast,
                MealSlot.LUNCH to day.lunch,
                MealSlot.DINNER to day.dinner,
                MealSlot.SNACK to day.snack,
            ).forEach { (slot, seed) ->
                if (seed == null) return@forEach
                val entry = seed.toEntry(date, slot, recipeIds, problems) ?: return@forEach
                plan.setEntry(entry)
                    .onSuccess { planEntries++ }
                    .onFailure { problems += "$date $slot: not saved" }
            }
        }
        return SampleDataResult(recipeIds.size, planEntries, problems)
    }

    private fun SlotSeed.toEntry(
        date: LocalDate,
        slot: MealSlot,
        recipeIds: Map<String, String>,
        problems: MutableList<String>,
    ): MealPlanEntry? {
        val entryType = MealEntryType.entries.firstOrNull { it.name == type }
        if (entryType == null) {
            problems += "$date $slot: unknown entry type '$type'"
            return null
        }
        val recipeId = recipe?.let { recipeIds[it.trim().lowercase()] }
        if (entryType == MealEntryType.RECIPE && recipeId == null) {
            problems += "$date $slot: recipe '$recipe' not found"
            return null
        }
        return MealPlanEntry(date = date, slot = slot, type = entryType, recipeId = recipeId, text = text)
    }

    private inline fun <reified T> decode(fileName: String, problems: MutableList<String>): T? {
        val text = source.read(fileName)
        if (text == null) {
            problems += "$fileName could not be read"
            return null
        }
        return try {
            SeedJson.json.decodeFromString<T>(text)
        } catch (e: SerializationException) {
            problems += "$fileName is not valid: ${e.message}"
            null
        } catch (e: IllegalArgumentException) {
            problems += "$fileName is not valid: ${e.message}"
            null
        }
    }

    public companion object {
        public fun recipeId(name: String): String = SeedJson.stableId("sample-recipe", name)
    }
}
