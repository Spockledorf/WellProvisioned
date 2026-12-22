package com.spockledorf.wellprovisioned.domain.sync

import com.spockledorf.wellprovisioned.domain.backup.BackupCodec
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipe
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeIngredient
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeTag

/**
 * Merges whole data sets for sync (docs/SYNC_SPEC.md sections 3 to 7): table by table with
 * [ThreeWayMerge], recipes as whole units, then restores rows still in use and joins duplicates.
 */
public object SyncMerge {
    /** Every shopping list shares this key: the app keeps one list. */
    private const val ONE_LIST = "the shopping list"

    /** [base] is null on a device's first sync. Theme and units always come from [local]. */
    public fun merge(base: BackupFile?, local: BackupFile, remote: BackupFile): BackupFile {
        val b = base ?: local.copy(
            categories = emptyList(), aisles = emptyList(), units = emptyList(), tags = emptyList(),
            ingredients = emptyList(), recipes = emptyList(), recipeTags = emptyList(), recipeIngredients = emptyList(),
            mealPlanEntries = emptyList(), shoppingLists = emptyList(), shoppingItems = emptyList(),
            pantryItems = emptyList(), lastPrices = emptyList(),
        )
        val sides = listOf(local, remote, b)

        fun <T : Any> table(rows: (BackupFile) -> List<T>, id: (T) -> String, time: (T) -> Long? = { null }): MutableMap<String, T> =
            ThreeWayMerge.rows(rows(b).associateBy(id), rows(local).associateBy(id), rows(remote).associateBy(id), time)
                .toMutableMap()

        val categories = table({ it.categories }, { it.id })
        val aisles = table({ it.aisles }, { it.id })
        val units = table({ it.units }, { it.id })
        val tags = table({ it.tags }, { it.id })
        val ingredients = table({ it.ingredients }, { it.id })
        val recipes = ThreeWayMerge.rows(recipeUnits(b), recipeUnits(local), recipeUnits(remote)) { it.recipe.updatedAt }
            .toMutableMap()
        val entries = table({ it.mealPlanEntries }, { it.id }, { it.updatedAt })
        val lists = table({ it.shoppingLists }, { it.id }, { it.generatedAt })
        val items = table({ it.shoppingItems }, { it.id }, { it.updatedAt })
        val pantry = table({ it.pantryItems }, { it.id }, { it.updatedAt })
        val prices = table({ it.lastPrices }, { it.key }, { it.updatedAt })

        // Section 6: a row still used comes back from whichever side has it, parents after children.
        fun <T : Any> restore(into: MutableMap<String, T>, id: String?, rows: (BackupFile) -> List<T>, idOf: (T) -> String) {
            if (id == null || id in into) return
            sides.firstNotNullOfOrNull { side -> rows(side).firstOrNull { idOf(it) == id } }?.let { into[id] = it }
        }
        var pending = entries.values.mapNotNull { it.leftoversFromEntryId }
        while (pending.isNotEmpty()) {
            val before = entries.keys.toSet()
            pending.forEach { restore(entries, it, { f -> f.mealPlanEntries }, { e -> e.id }) }
            pending = entries.filterKeys { it !in before }.values.mapNotNull { it.leftoversFromEntryId }
        }
        entries.values.mapNotNull { it.recipeId }.toSet().forEach { id ->
            if (id !in recipes) sides.firstNotNullOfOrNull { recipeUnits(it)[id] }?.let { recipes[id] = it }
        }
        (recipes.values.flatMap { u -> u.rows.map { it.ingredientId } } + items.values.mapNotNull { it.ingredientId } +
            pantry.values.mapNotNull { it.ingredientId }).toSet()
            .forEach { restore(ingredients, it, { f -> f.ingredients }, { i -> i.id }) }
        (ingredients.values.mapNotNull { it.defaultAisleId } + items.values.mapNotNull { it.aisleId } +
            pantry.values.mapNotNull { it.aisleId }).toSet()
            .forEach { restore(aisles, it, { f -> f.aisles }, { a -> a.id }) }
        recipes.values.mapNotNull { it.recipe.categoryId }.toSet()
            .forEach { restore(categories, it, { f -> f.categories }, { c -> c.id }) }
        (recipes.values.flatMap { u -> u.rows.mapNotNull { it.unitId } } + pantry.values.mapNotNull { it.unitId } +
            items.values.mapNotNull { it.priceUnitId } + prices.values.mapNotNull { it.priceUnitId }).toSet()
            .forEach { restore(units, it, { f -> f.units }, { u -> u.id }) }
        recipes.values.flatMap { it.tagIds }.toSet().forEach { restore(tags, it, { f -> f.tags }, { t -> t.id }) }
        // A cleared list stays cleared: its items go with it.
        items.values.removeAll { it.listId !in lists }

        // Section 5: duplicates.
        fun <T> inBase(rows: List<T>, idOf: (T) -> String): (String) -> Boolean {
            val ids = rows.map(idOf).toSet()
            return { it in ids }
        }
        val tagResult = ThreeWayMerge.dedupe(tags.values, { it.id }, { it.name.lowercase() }, inBase(b.tags) { it.id }) { null }
        val ingredientResult = ThreeWayMerge.dedupe(
            ingredients.values, { it.id }, { it.normalizedName },
            inBase(b.ingredients) { it.id },
        ) { null }
        val tagMap = tagResult.replaced
        val ingredientMap = ingredientResult.replaced
        val mergedRecipes = recipes.values.map { unit ->
            RecipeUnit(
                unit.recipe,
                unit.rows.map { row -> ingredientMap[row.ingredientId]?.let { row.copy(ingredientId = it) } ?: row },
                unit.tagIds.map { tagMap[it] ?: it }.toSet(),
            )
        }
        // A meal holds several items since M12, so different items are all kept (SYNC_SPEC example 20);
        // the same thing added to the same meal on both devices is kept once (example 20b).
        val entryResult = ThreeWayMerge.dedupe(
            entries.values, { it.id }, { listOf(it.date, it.slot, it.type, it.recipeId, it.text?.trim()?.lowercase()) },
            inBase(b.mealPlanEntries) { it.id },
        ) { it.updatedAt }
        val mergedEntries = entryResult.rows.map { e ->
            e.leftoversFromEntryId?.let { entryResult.replaced[it] }?.let { e.copy(leftoversFromEntryId = it) } ?: e
        }
        val mergedPantry = ThreeWayMerge.dedupe(
            pantry.values.map { p -> p.ingredientId?.let(ingredientMap::get)?.let { p.copy(ingredientId = it) } ?: p },
            { it.id }, { it.key },
            inBase(b.pantryItems) { it.id },
        ) { it.updatedAt }.rows
        // The app keeps one shopping list, so two become one: the newer, holding the other's items too
        // (example 25). A rebuild later drops generated items the plan no longer needs.
        val listResult = ThreeWayMerge.dedupe(lists.values, { it.id }, { ONE_LIST }, inBase(b.shoppingLists) { it.id }) { it.generatedAt }
        val mergedItems = ThreeWayMerge.dedupe(
            items.values.map { i ->
                val moved = listResult.replaced[i.listId]?.let { i.copy(listId = it) } ?: i
                moved.ingredientId?.let(ingredientMap::get)?.let { moved.copy(ingredientId = it) } ?: moved
            },
            { it.id }, { it.listId to it.key },
            inBase(b.shoppingItems) { it.id },
        ) { it.updatedAt }.rows

        // Last, anything still pointing nowhere is cleared (optional links) or dropped (required ones).
        val categoryIds = categories.keys
        val aisleIds = aisles.keys
        val unitIds = units.keys
        val tagIds = tagResult.rows.map { it.id }.toSet()
        val ingredientIds = ingredientResult.rows.map { it.id }.toSet()
        val recipeIds = mergedRecipes.map { it.recipe.id }.toSet()
        val entryIds = mergedEntries.map { it.id }.toSet()
        fun String?.orNullIfNotIn(ids: Set<String>) = this?.takeIf { it in ids }

        val settings = local.settings.copy(
            weekStart = ThreeWayMerge.value(b.settings.weekStart, local.settings.weekStart, remote.settings.weekStart),
            visibleSlots = ThreeWayMerge.value(b.settings.visibleSlots, local.settings.visibleSlots, remote.settings.visibleSlots),
            salesTaxPercent = ThreeWayMerge.value(b.settings.salesTaxPercent, local.settings.salesTaxPercent, remote.settings.salesTaxPercent),
        )
        return normalized(
            BackupFile(
                format = BackupCodec.FORMAT,
                schemaVersion = BackupCodec.SCHEMA_VERSION,
                exportedAt = local.exportedAt,
                settings = settings,
                categories = categories.values.toList(),
                aisles = aisles.values.toList(),
                units = units.values.toList(),
                tags = tagResult.rows,
                ingredients = ingredientResult.rows.map { it.copy(defaultAisleId = it.defaultAisleId.orNullIfNotIn(aisleIds)) },
                recipes = mergedRecipes.map { it.recipe.copy(categoryId = it.recipe.categoryId.orNullIfNotIn(categoryIds)) },
                recipeTags = mergedRecipes.flatMap { u -> u.tagIds.filter { it in tagIds }.map { BackupRecipeTag(u.recipe.id, it) } },
                recipeIngredients = mergedRecipes.flatMap { u ->
                    u.rows.filter { it.ingredientId in ingredientIds }.map { it.copy(unitId = it.unitId.orNullIfNotIn(unitIds)) }
                },
                mealPlanEntries = mergedEntries.map {
                    it.copy(recipeId = it.recipeId.orNullIfNotIn(recipeIds), leftoversFromEntryId = it.leftoversFromEntryId.orNullIfNotIn(entryIds))
                },
                shoppingLists = listResult.rows,
                shoppingItems = mergedItems.map {
                    it.copy(
                        ingredientId = it.ingredientId.orNullIfNotIn(ingredientIds),
                        aisleId = it.aisleId.orNullIfNotIn(aisleIds),
                        priceUnitId = it.priceUnitId.orNullIfNotIn(unitIds),
                    )
                },
                pantryItems = mergedPantry.map {
                    it.copy(
                        ingredientId = it.ingredientId.orNullIfNotIn(ingredientIds),
                        aisleId = it.aisleId.orNullIfNotIn(aisleIds),
                        unitId = it.unitId.orNullIfNotIn(unitIds),
                    )
                },
                lastPrices = prices.values.map { it.copy(priceUnitId = it.priceUnitId.orNullIfNotIn(unitIds)) },
            ),
        )
    }

    /** Every table in a fixed order and [BackupFile.exportedAt] cleared, so equal data compares equal. */
    public fun normalized(file: BackupFile): BackupFile = file.copy(
        exportedAt = 0,
        categories = file.categories.sortedBy { it.id },
        aisles = file.aisles.sortedBy { it.id },
        units = file.units.sortedBy { it.id },
        tags = file.tags.sortedBy { it.id },
        ingredients = file.ingredients.sortedBy { it.id },
        recipes = file.recipes.sortedBy { it.id },
        recipeTags = file.recipeTags.sortedWith(compareBy({ it.recipeId }, { it.tagId })),
        recipeIngredients = file.recipeIngredients.sortedBy { it.id },
        mealPlanEntries = file.mealPlanEntries.sortedBy { it.id },
        shoppingLists = file.shoppingLists.sortedBy { it.id },
        shoppingItems = file.shoppingItems.sortedBy { it.id },
        pantryItems = file.pantryItems.sortedBy { it.id },
        lastPrices = file.lastPrices.sortedBy { it.key },
    )

    /** The data that syncs: [normalized], without the per-device settings (theme and units). */
    public fun syncContent(file: BackupFile): BackupFile =
        normalized(file).let { it.copy(settings = it.settings.copy(unitPreference = "", themeMode = "")) }

    private fun recipeUnits(file: BackupFile): Map<String, RecipeUnit> {
        val rows = file.recipeIngredients.groupBy { it.recipeId }
        val tags = file.recipeTags.groupBy({ it.recipeId }, { it.tagId })
        return file.recipes.associate { it.id to RecipeUnit(it, rows[it.id].orEmpty(), tags[it.id].orEmpty().toSet()) }
    }

    /** A recipe with its ingredient rows and tags; equal when the content is, whatever the row ids. */
    private class RecipeUnit(val recipe: BackupRecipe, val rows: List<BackupRecipeIngredient>, val tagIds: Set<String>) {
        private val content = rows.map { it.copy(id = "") }
            .sortedWith(compareBy({ it.sortOrder }, { it.ingredientId }, { it.quantity }, { it.unitId }, { it.prep }))

        override fun equals(other: Any?): Boolean =
            other is RecipeUnit && recipe == other.recipe && content == other.content && tagIds == other.tagIds

        override fun hashCode(): Int = listOf(recipe, content, tagIds).hashCode() // as Objects.hash
    }
}
