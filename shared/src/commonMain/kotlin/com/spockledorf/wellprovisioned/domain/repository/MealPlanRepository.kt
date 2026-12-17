package com.spockledorf.wellprovisioned.domain.repository

import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.platform.LocalDate
import kotlinx.coroutines.flow.Flow

public interface MealPlanRepository {
    /** Entries from [start] to [end] inclusive, by date then slot. */
    public fun observeEntries(start: LocalDate, end: LocalDate): Flow<List<MealPlanEntry>>

    public suspend fun entries(start: LocalDate, end: LocalDate): List<MealPlanEntry>

    /**
     * Puts [entry] in its (date, slot), replacing whatever was there. Fails if a RECIPE entry has
     * no recipe or its recipe does not exist.
     */
    public suspend fun setEntry(entry: MealPlanEntry): Result<Unit>

    public suspend fun clearSlot(date: LocalDate, slot: MealSlot)

    /**
     * Adds [entries] in one transaction, only into empty slots; RECIPE entries whose recipe no
     * longer exists are skipped. Returns the entries actually added.
     */
    public suspend fun addEntries(entries: List<MealPlanEntry>): List<MealPlanEntry>

    /** Removes entries by id, for example to undo [addEntries]. */
    public suspend fun deleteEntries(ids: Collection<String>)
}
