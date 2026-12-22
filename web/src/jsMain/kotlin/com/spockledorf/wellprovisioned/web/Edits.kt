package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupIngredient
import com.spockledorf.wellprovisioned.domain.backup.BackupPlanEntry
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipe
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeIngredient
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeTag
import com.spockledorf.wellprovisioned.domain.backup.BackupTag
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.isCompleteRecipe
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.shopping.IngredientNames
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Changes made on this phone, as the Android app makes them: the same rows change, and `updatedAt`
 * says when, so sync merges them as it merges Android's. Each returns the data unchanged when
 * there is nothing to do. No page code.
 */
internal object Edits {
    /**
     * Checks an item off, or puts it back on the list, as Android's checkbox does. Items under
     * "Already have" have no checkbox there, so they are left alone. A price stays with the item.
     */
    fun toggleBought(data: BackupFile, itemId: String, now: Long): BackupFile {
        val item = data.shoppingItems.firstOrNull { it.id == itemId } ?: return data
        val next = when (item.status) {
            ShoppingStatus.NEED -> ShoppingStatus.BOUGHT
            ShoppingStatus.BOUGHT -> ShoppingStatus.NEED
            ShoppingStatus.HAVE_AT_HOME -> return data
        }
        return data.copy(
            shoppingItems = data.shoppingItems.map { if (it.id == itemId) it.copy(status = next, updatedAt = now) else it },
        )
    }

    /**
     * Saves a recipe from the editor (already checked by the shared `validate`), by the rules
     * Android's database applies: its ingredient rows and tags are replaced as a whole; each
     * ingredient is the catalog entry with the same normalized name, or a new one; tags match
     * regardless of case, or are added; unknown units and categories are dropped; "complete"
     * is worked out again. Returns the data and the recipe's id, or null for a blank name.
     */
    fun saveRecipe(data: BackupFile, recipe: Recipe, now: Long, makeId: () -> String = ::newId): Pair<BackupFile, String>? {
        val name = recipe.name.trim()
        if (name.isEmpty()) return null
        val id = recipe.id.ifBlank { makeId() }
        val existing = data.recipes.firstOrNull { it.id == id }
        val knownUnits = data.units.mapTo(HashSet()) { it.id }
        val knownCategories = data.categories.mapTo(HashSet()) { it.id }

        val ingredients = data.ingredients.toMutableList()
        fun catalogIdFor(displayName: String): String? {
            val key = IngredientNames.normalize(displayName.trim())
            if (key.isEmpty()) return null
            ingredients.firstOrNull { it.normalizedName == key }?.let { return it.id }
            return BackupIngredient(makeId(), displayName.trim(), key).also { ingredients += it }.id
        }
        val rows = recipe.ingredients.mapIndexedNotNull { index, row ->
            val ingredientId = catalogIdFor(row.ingredient.name) ?: return@mapIndexedNotNull null
            BackupRecipeIngredient(
                id = makeId(),
                recipeId = id,
                sortOrder = index,
                quantity = row.quantity?.takeIf { it.isFinite() && it > 0.0 },
                unitId = row.unit?.id?.takeIf { it in knownUnits },
                ingredientId = ingredientId,
                prep = row.prep?.trim()?.ifEmpty { null },
            )
        }

        val tags = data.tags.toMutableList()
        val tagRefs = recipe.tags.map(String::trim).filter(String::isNotEmpty).distinctBy { it.lowercase() }.map { tagName ->
            val tag = tags.firstOrNull { it.name.equals(tagName, ignoreCase = true) } ?: BackupTag(makeId(), tagName).also { tags += it }
            BackupRecipeTag(id, tag.id)
        }

        val saved = BackupRecipe(
            id = id,
            name = name,
            categoryId = recipe.categoryId?.takeIf { it in knownCategories },
            prepMinutes = recipe.prepMinutes?.takeIf { it >= 0 },
            cookMinutes = recipe.cookMinutes?.takeIf { it >= 0 },
            servings = recipe.servings?.takeIf { it > 0 },
            calories = recipe.calories?.takeIf { it >= 0 },
            directionsJson = json.encodeToString(steps, recipe.directions.map(String::trim).filter(String::isNotEmpty)),
            notes = recipe.notes,
            sourceUrl = recipe.sourceUrl?.trim()?.ifEmpty { null },
            isFavorite = recipe.isFavorite,
            isComplete = recipe.copy(name = name).isCompleteRecipe(),
            createdAt = existing?.createdAt ?: recipe.createdAt.takeIf { it > 0 } ?: now,
            updatedAt = now,
        )
        val recipes = if (existing == null) data.recipes + saved else data.recipes.map { if (it.id == id) saved else it }
        return data.copy(
            recipes = recipes,
            ingredients = ingredients,
            tags = tags,
            recipeIngredients = data.recipeIngredients.filterNot { it.recipeId == id } + rows,
            recipeTags = data.recipeTags.filterNot { it.recipeId == id } + tagRefs,
        ) to id
    }

    private val json = Json
    private val steps = ListSerializer(String.serializer())

    /** Adds a recipe to the favorites or takes it off, as Android's heart does. */
    fun setFavorite(data: BackupFile, recipeId: String, favorite: Boolean, now: Long): BackupFile {
        val recipe = data.recipes.firstOrNull { it.id == recipeId } ?: return data
        if (recipe.isFavorite == favorite) return data
        return data.copy(recipes = data.recipes.map { if (it.id == recipeId) it.copy(isFavorite = favorite, updatedAt = now) else it })
    }

    /** What the slot editor saves: one item of a meal, its kind and what goes with it. */
    data class Meal(
        val type: MealEntryType,
        val recipeId: String? = null,
        val text: String? = null,
        val leftoversFromEntryId: String? = null,
    )

    private val MEAL_ORDER = compareBy<BackupPlanEntry> { it.position }.thenBy { it.createdAt }.thenBy { it.id }

    /** A meal's items in order (M12: any number). */
    fun meal(data: BackupFile, date: String, slot: MealSlot): List<BackupPlanEntry> =
        data.mealPlanEntries.filter { it.date == date && it.slot == slot }.sortedWith(MEAL_ORDER)

    fun entry(data: BackupFile, id: String): BackupPlanEntry? = data.mealPlanEntries.firstOrNull { it.id == id }

    /**
     * Saves one item of a meal by the rules Android's database applies: a recipe must exist, a
     * note must have text, fields that don't belong to the kind are dropped, and the planned
     * servings stay only while the recipe stays the same. [id] changes that item in place, keeping
     * its place in the meal; null (or an id that is gone) adds a new item at the end of the meal.
     * Saving the same item again changes nothing, so it doesn't sync for nothing.
     */
    fun saveItem(
        data: BackupFile,
        date: String,
        slot: MealSlot,
        id: String?,
        meal: Meal,
        now: Long,
        makeId: () -> String = ::newId,
    ): BackupFile {
        val existing = id?.let { entry(data, it) }
        val text = meal.text?.trim()?.ifEmpty { null }
        when (meal.type) {
            MealEntryType.RECIPE -> if (data.recipes.none { it.id == meal.recipeId }) return data
            MealEntryType.NOTE -> if (text == null) return data
            else -> Unit
        }
        val entryId = existing?.id ?: makeId()
        val sameMeal = existing != null && existing.date == date && existing.slot == slot
        val position = if (sameMeal) existing!!.position else (meal(data, date, slot).maxOfOrNull { it.position } ?: -1) + 1
        val entry = BackupPlanEntry(
            id = entryId,
            date = date,
            slot = slot,
            type = meal.type,
            recipeId = meal.recipeId.takeIf { meal.type == MealEntryType.RECIPE },
            text = text.takeIf { meal.type == MealEntryType.NOTE || meal.type == MealEntryType.EAT_OUT },
            leftoversFromEntryId = meal.leftoversFromEntryId.takeIf { meal.type == MealEntryType.LEFTOVERS && it != entryId },
            servingsOverride = existing?.servingsOverride
                ?.takeIf { meal.type == MealEntryType.RECIPE && existing.type == MealEntryType.RECIPE && existing.recipeId == meal.recipeId },
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            position = position,
        )
        if (existing != null && entry == existing.copy(updatedAt = now)) return data
        return data.copy(mealPlanEntries = data.mealPlanEntries.filterNot { it.id == entryId } + entry)
    }

    /** Takes one item off its meal. The item is returned too, so the page can offer to undo. */
    fun removeItem(data: BackupFile, id: String): Pair<BackupFile, BackupPlanEntry?> {
        val existing = entry(data, id) ?: return data to null
        return data.copy(mealPlanEntries = data.mealPlanEntries - existing) to existing
    }

    /**
     * Undo for [removeItem]: puts the item back where it was, unless it is back already or its
     * recipe has been deleted since. A leftovers source that is gone too is dropped.
     */
    fun restore(data: BackupFile, entry: BackupPlanEntry, now: Long): BackupFile {
        if (entry(data, entry.id) != null) return data
        if (entry.type == MealEntryType.RECIPE && data.recipes.none { it.id == entry.recipeId }) return data
        val source = entry.leftoversFromEntryId?.takeIf { entry(data, it) != null }
        return data.copy(mealPlanEntries = data.mealPlanEntries + entry.copy(leftoversFromEntryId = source, updatedAt = now))
    }

    /** Moves an item [by] places in its meal (-1 up, +1 down), as Android does; past either end, nothing. */
    fun moveItem(data: BackupFile, id: String, by: Int, now: Long): BackupFile {
        val item = entry(data, id) ?: return data
        val meal = meal(data, item.date, item.slot).toMutableList()
        val from = meal.indexOfFirst { it.id == id }
        val to = from + by
        if (by == 0 || to !in meal.indices) return data
        meal.add(to, meal.removeAt(from))
        val renumbered = meal.mapIndexed { index, row ->
            if (row.position != index || row.id == id) row.copy(position = index, updatedAt = now) else row
        }.associateBy { it.id }
        return data.copy(mealPlanEntries = data.mealPlanEntries.map { renumbered[it.id] ?: it })
    }

    /**
     * Changes the servings planned for a recipe item, as Android's slot editor does: from 1 to 99,
     * kept as an override only when it differs from what the recipe makes. A recipe that doesn't
     * say how many it serves isn't scaled, so it has no servings to change.
     */
    fun changeServings(data: BackupFile, id: String, delta: Int, now: Long): BackupFile {
        val entry = entry(data, id)?.takeIf { it.type == MealEntryType.RECIPE } ?: return data
        val own = data.recipes.firstOrNull { it.id == entry.recipeId }?.servings?.takeIf { it > 0 }
        val current = entry.servingsOverride?.takeIf { it > 0 } ?: own ?: return data
        val servings = (current + delta).coerceIn(1, MAX_SERVINGS)
        if (servings == current) return data
        val updated = entry.copy(servingsOverride = servings.takeIf { it != own }, updatedAt = now)
        return data.copy(mealPlanEntries = data.mealPlanEntries.map { if (it.id == entry.id) updated else it })
    }

    const val MAX_SERVINGS = 99
}
