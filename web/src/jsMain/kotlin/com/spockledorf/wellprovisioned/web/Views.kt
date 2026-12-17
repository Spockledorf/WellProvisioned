package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingItem
import com.spockledorf.wellprovisioned.domain.model.Aisle
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.plan.DateRange
import com.spockledorf.wellprovisioned.domain.plan.PlanDay
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import com.spockledorf.wellprovisioned.domain.plan.buildWeek
import com.spockledorf.wellprovisioned.domain.platform.DayOfWeek
import com.spockledorf.wellprovisioned.domain.platform.LocalDate
import com.spockledorf.wellprovisioned.domain.platform.parseDate
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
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

    fun planDays(data: BackupFile, range: DateRange): List<PlanDay> {
        val entries = data.mealPlanEntries.mapNotNull { row ->
            val date = runCatching { parseDate(row.date) }.getOrNull() ?: return@mapNotNull null
            MealPlanEntry(date, row.slot, row.type, row.recipeId, row.servingsOverride, row.text, row.leftoversFromEntryId, row.id, row.createdAt, row.updatedAt)
        }
        return buildWeek(range, entries, data.settings.visibleSlots.toSet())
    }

    /** What a filled slot says, as on Android: the recipe's name, the note, "Leftovers: Chili", "Eating out: …". */
    fun entryText(data: BackupFile, entry: MealPlanEntry): String {
        val recipes = data.recipes.associate { it.id to it.name }
        return when (entry.type) {
            MealEntryType.RECIPE -> entry.recipeId?.let(recipes::get) ?: entry.text ?: Strings.RECIPE_MISSING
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
