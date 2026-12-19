package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupPlanEntry
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingItem
import com.spockledorf.wellprovisioned.domain.model.Aisle
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.RecipeSummary
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.plan.DateRange
import com.spockledorf.wellprovisioned.domain.plan.PlanDay
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import com.spockledorf.wellprovisioned.domain.plan.buildWeek
import com.spockledorf.wellprovisioned.domain.plan.leftoverSources
import com.spockledorf.wellprovisioned.domain.platform.DayOfWeek
import com.spockledorf.wellprovisioned.domain.platform.LocalDate
import com.spockledorf.wellprovisioned.domain.platform.isBefore
import com.spockledorf.wellprovisioned.domain.platform.parseDate
import com.spockledorf.wellprovisioned.domain.platform.plusDays
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
import com.spockledorf.wellprovisioned.domain.recipes.RecipeFilter
import com.spockledorf.wellprovisioned.domain.recipes.filterBy
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingSections
import com.spockledorf.wellprovisioned.domain.shopping.arrangeShoppingList
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** What the screens show, from the data as stored (backup rows), with the shared rules. No page code. */
internal object Views {
    private val json = Json { ignoreUnknownKeys = true }

    /** One stored quantity line, as the Android app stores it: `{"q":1.5,"unit":"tsp"}`. */
    @Serializable
    private data class StoredLine(@SerialName("q") val quantity: Double, @SerialName("unit") val unitId: String? = null)

    private val lines = ListSerializer(StoredLine.serializer())

    fun weekStart(data: BackupFile): WeekStart =
        if (data.settings.weekStart == "TODAY") {
            WeekStart.Today
        } else {
            DayOfWeek.entries.firstOrNull { it.name == data.settings.weekStart }?.let(WeekStart::On) ?: WeekStart.Today
        }

    /** The week containing [today], moved by [weeks]. */
    fun week(data: BackupFile, today: LocalDate, weeks: Long): DateRange = weekStart(data).weekContaining(today).shiftedWeeks(weeks)

    private fun entries(data: BackupFile): List<MealPlanEntry> = data.mealPlanEntries.mapNotNull { row ->
        val date = runCatching { parseDate(row.date) }.getOrNull() ?: return@mapNotNull null
        MealPlanEntry(date, row.slot, row.type, row.recipeId, row.servingsOverride, row.text, row.leftoversFromEntryId, row.id, row.createdAt, row.updatedAt)
    }

    fun planDays(data: BackupFile, range: DateRange): List<PlanDay> = buildWeek(range, entries(data), data.settings.visibleSlots.toSet())

    /** The recipes to pick from, matching [query] in the name or tags: favorites first, then by name, as on Android. */
    fun recipeChoices(data: BackupFile, query: String): List<RecipeSummary> {
        val tagNames = data.tags.associate { it.id to it.name }
        val tags = data.recipeTags.groupBy({ it.recipeId }, { tagNames[it.tagId] }).mapValues { (_, names) -> names.filterNotNull() }
        return data.recipes
            .map { RecipeSummary(it.id, it.name, it.categoryId, it.isFavorite, it.isComplete, tags[it.id].orEmpty()) }
            .filterBy(RecipeFilter(query = query))
            .sortedWith(compareByDescending<RecipeSummary> { it.isFavorite }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    /** An earlier recipe meal that leftovers can come from. */
    data class LeftoverChoice(val entryId: String, val date: LocalDate, val slot: MealSlot, val recipeName: String)

    /** Recipe meals before this slot, in the last two weeks, newest first, as Android offers them. */
    fun leftoverChoices(data: BackupFile, date: LocalDate, slot: MealSlot): List<LeftoverChoice> {
        val names = data.recipes.associate { it.id to it.name }
        val earliest = date.plusDays(-LEFTOVER_LOOKBACK_DAYS)
        val nearby = entries(data).filter { !it.date.isBefore(earliest) }
        return leftoverSources(nearby, date, slot).mapNotNull { entry ->
            entry.recipeId?.let(names::get)?.let { LeftoverChoice(entry.id, entry.date, entry.slot, it) }
        }
    }

    /** Servings for a planned recipe: what the recipe makes, and what is planned. Null servings: the recipe doesn't say. */
    data class Servings(val recipeMakes: Int?, val planned: Int?)

    fun servings(data: BackupFile, entry: BackupPlanEntry): Servings? {
        if (entry.type != MealEntryType.RECIPE) return null
        val recipe = data.recipes.firstOrNull { it.id == entry.recipeId } ?: return null
        val own = recipe.servings?.takeIf { it > 0 }
        return Servings(own, entry.servingsOverride?.takeIf { it > 0 } ?: own)
    }

    private const val LEFTOVER_LOOKBACK_DAYS = 14L

    /** What a filled slot says, as on Android: the recipe's name, the note, "Leftovers: Chili", "Eating out: …". */
    fun entryText(data: BackupFile, entry: MealPlanEntry): String {
        val recipes = data.recipes.associate { it.id to it.name }
        return when (entry.type) {
            MealEntryType.RECIPE -> entry.recipeId?.let(recipes::get)
                ?.let { name -> entry.servingsOverride?.takeIf { it > 0 }?.let { Strings.recipeServings(name, it) } ?: name }
                ?: Strings.RECIPE_MISSING
            MealEntryType.NOTE -> entry.text.orEmpty()
            MealEntryType.LEFTOVERS -> {
                val source = data.mealPlanEntries.firstOrNull { it.id == entry.leftoversFromEntryId }
                val name = source?.recipeId?.let(recipes::get) ?: source?.text
                if (name == null) Strings.LEFTOVERS else Strings.leftoversFrom(name)
            }
            MealEntryType.EAT_OUT -> entry.text?.takeIf { it.isNotBlank() }?.let(Strings::eatOutDetail) ?: Strings.EAT_OUT
        }
    }

    /** The current shopping list (the app keeps one), grouped by aisle and sorted as on Android. */
    fun shopping(data: BackupFile): ShoppingSections {
        val list = data.shoppingLists.maxByOrNull { it.generatedAt }
        val catalog = UnitCatalog(
            data.units.map { UnitDef(it.id, it.singular, it.plural, it.abbr, it.dimension, it.toBase, it.system, it.isBuiltIn) },
        )
        val items = data.shoppingItems.filter { it.listId == list?.id }.map { it.toItem(catalog) }
        return arrangeShoppingList(items, data.aisles.map { Aisle(it.id, it.name, it.sortOrder) })
    }

    private fun BackupShoppingItem.toItem(catalog: UnitCatalog) = ShoppingItem(
        id = id,
        listId = listId,
        key = key,
        displayName = displayName,
        // A line whose unit is no longer known keeps its amount as a plain count, as on Android.
        lines = runCatching { json.decodeFromString(lines, linesJson) }.getOrDefault(emptyList())
            .map { QuantityLine(it.quantity, it.unitId?.let(catalog::byId)) },
        hasUnspecifiedAmount = hasUnspecifiedAmount,
        ingredientId = ingredientId,
        aisleId = aisleId,
        status = status,
        isManual = isManual,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}
