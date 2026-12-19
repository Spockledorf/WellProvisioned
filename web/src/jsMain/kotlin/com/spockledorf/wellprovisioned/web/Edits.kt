package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.model.newId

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

    /** Adds a recipe to the favorites or takes it off, as Android's heart does. */
    fun setFavorite(data: BackupFile, recipeId: String, favorite: Boolean, now: Long): BackupFile {
        val recipe = data.recipes.firstOrNull { it.id == recipeId } ?: return data
        if (recipe.isFavorite == favorite) return data
        return data.copy(recipes = data.recipes.map { if (it.id == recipeId) it.copy(isFavorite = favorite, updatedAt = now) else it })
    }

    /** What the slot editor saves: one kind of meal and what goes with it. */
    data class Meal(
        val type: MealEntryType,
        val recipeId: String? = null,
        val text: String? = null,
        val leftoversFromEntryId: String? = null,
    )

    fun entryIn(data: BackupFile, date: String, slot: MealSlot): BackupPlanEntry? =
        data.mealPlanEntries.firstOrNull { it.date == date && it.slot == slot }

    /**
     * Fills a slot, replacing what was there, by the rules Android's database applies when it saves
     * one: a recipe must exist, a note must have text, fields that don't belong to the kind are
     * dropped, and the planned servings stay only while the recipe stays the same. Saving the same
     * meal again changes nothing, so it doesn't sync for nothing.
     */
    fun setMeal(data: BackupFile, date: String, slot: MealSlot, meal: Meal, now: Long, makeId: () -> String = ::newId): BackupFile {
        val existing = entryIn(data, date, slot)
        val text = meal.text?.trim()?.ifEmpty { null }
        when (meal.type) {
            MealEntryType.RECIPE -> if (data.recipes.none { it.id == meal.recipeId }) return data
            MealEntryType.NOTE -> if (text == null) return data
            else -> Unit
        }
        val id = existing?.id ?: makeId()
        val entry = BackupPlanEntry(
            id = id,
            date = date,
            slot = slot,
            type = meal.type,
            recipeId = meal.recipeId.takeIf { meal.type == MealEntryType.RECIPE },
            text = text.takeIf { meal.type == MealEntryType.NOTE || meal.type == MealEntryType.EAT_OUT },
            leftoversFromEntryId = meal.leftoversFromEntryId.takeIf { meal.type == MealEntryType.LEFTOVERS && it != id },
            servingsOverride = existing?.servingsOverride
                ?.takeIf { meal.type == MealEntryType.RECIPE && existing.type == MealEntryType.RECIPE && existing.recipeId == meal.recipeId },
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )
        if (existing != null && entry == existing.copy(updatedAt = now)) return data
        return data.copy(mealPlanEntries = data.mealPlanEntries.filterNot { it.date == date && it.slot == slot } + entry)
    }

    /** Empties a slot. The entry is returned too, so the page can offer to undo. */
    fun clearSlot(data: BackupFile, date: String, slot: MealSlot): Pair<BackupFile, BackupPlanEntry?> {
        val existing = entryIn(data, date, slot) ?: return data to null
        return data.copy(mealPlanEntries = data.mealPlanEntries - existing) to existing
    }

    /** Undo for [clearSlot]: puts the entry back, unless something else has filled the slot since. */
    fun restore(data: BackupFile, entry: BackupPlanEntry, now: Long): BackupFile {
        if (entryIn(data, entry.date, entry.slot) != null) return data
        return data.copy(mealPlanEntries = data.mealPlanEntries + entry.copy(updatedAt = now))
    }

    /**
     * Changes the servings planned for a recipe meal, as Android's slot editor does: from 1 to 99,
     * kept as an override only when it differs from what the recipe makes. A recipe that doesn't
     * say how many it serves isn't scaled, so it has no servings to change.
     */
    fun changeServings(data: BackupFile, date: String, slot: MealSlot, delta: Int, now: Long): BackupFile {
        val entry = entryIn(data, date, slot)?.takeIf { it.type == MealEntryType.RECIPE } ?: return data
        val own = data.recipes.firstOrNull { it.id == entry.recipeId }?.servings?.takeIf { it > 0 }
        val current = entry.servingsOverride?.takeIf { it > 0 } ?: own ?: return data
        val servings = (current + delta).coerceIn(1, MAX_SERVINGS)
        if (servings == current) return data
        val updated = entry.copy(servingsOverride = servings.takeIf { it != own }, updatedAt = now)
        return data.copy(mealPlanEntries = data.mealPlanEntries.map { if (it.id == entry.id) updated else it })
    }

    const val MAX_SERVINGS = 99
}
