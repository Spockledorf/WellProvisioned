package com.spockledorf.wellprovisioned.domain.repository

import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.platform.LocalDate
import kotlinx.coroutines.flow.Flow

/**
 * The plan. A meal (date and slot) holds any number of items since M12, in order. Every save
 * fails if a RECIPE entry has no recipe or its recipe does not exist.
 */
public interface MealPlanRepository {
    /** Entries from [start] to [end] inclusive, by date, then meal, then order within the meal. */
    public fun observeEntries(start: LocalDate, end: LocalDate): Flow<List<MealPlanEntry>>

    public suspend fun entries(start: LocalDate, end: LocalDate): List<MealPlanEntry>

    /**
     * Saves [entry] as one item of its meal. An existing id is changed in place, keeping its
     * place in the meal. A new id replaces the meal's first item and leaves any others, which is
     * what a screen that shows one item per meal means by "set the meal"; an empty meal gets it as
     * its only item.
     */
    public suspend fun setEntry(entry: MealPlanEntry): Result<Unit>

    /** Adds [entry] at the end of its meal and returns it as saved. */
    public suspend fun addEntry(entry: MealPlanEntry): Result<MealPlanEntry>

    /** Moves an item [by] places within its meal (-1 up, +1 down); nothing happens past either end. */
    public suspend fun moveEntry(id: String, by: Int)

    /** Removes one item and returns it, for undo with [restoreEntries]. */
    public suspend fun removeEntry(id: String): MealPlanEntry?

    /** Empties a meal and returns what it held, in order, for undo with [restoreEntries]. */
    public suspend fun clearSlot(date: LocalDate, slot: MealSlot): List<MealPlanEntry>

    /**
     * Puts removed items back where they were. Items whose id exists again, or whose recipe has
     * since been deleted, are skipped. Returns how many came back.
     */
    public suspend fun restoreEntries(entries: List<MealPlanEntry>): Int

    /**
     * Adds [entries] in one transaction, only into meals that were empty before the call (a copied
     * meal comes with all its items); RECIPE entries whose recipe no longer exists are skipped.
     * Returns the entries actually added.
     */
    public suspend fun addEntries(entries: List<MealPlanEntry>): List<MealPlanEntry>

    /** Removes entries by id, for example to undo [addEntries]. */
    public suspend fun deleteEntries(ids: Collection<String>)
}
