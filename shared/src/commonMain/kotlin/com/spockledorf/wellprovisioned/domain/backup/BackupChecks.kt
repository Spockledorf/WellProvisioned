package com.spockledorf.wellprovisioned.domain.backup

import com.spockledorf.wellprovisioned.domain.cart.MoneyText
import com.spockledorf.wellprovisioned.domain.platform.parseDate

/** Checks a backup (or a merged sync result) before it may replace the data. */
public object BackupChecks {
    /** Every reference points at a row in the file, ids are unique, and dates parse. */
    public fun isConsistent(file: BackupFile): Boolean = with(file) {
        consistent()
    }

    private fun BackupFile.consistent(): Boolean {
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
            unique(tags) { it.id } && unique(tags) { it.name.lowercase() } && unique(ingredients) { it.id } &&
            unique(ingredients) { it.normalizedName } && unique(recipes) { it.id } &&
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

    private fun parses(date: String) = runCatching { parseDate(date) }.isSuccess
}
