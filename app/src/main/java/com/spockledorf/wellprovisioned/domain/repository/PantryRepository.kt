package com.spockledorf.wellprovisioned.domain.repository

import com.spockledorf.wellprovisioned.domain.model.PantryItem
import kotlinx.coroutines.flow.Flow

/** What is kept at home (docs/PLAN.md, M7). */
public interface PantryRepository {
    /** Every pantry item, by name. */
    public fun observePantry(): Flow<List<PantryItem>>

    public suspend fun items(): List<PantryItem>

    public suspend fun item(id: String): PantryItem?

    /**
     * Saves [item] by its display name: the key is the normalized name, and a new item takes the
     * ingredient's aisle when the app knows the ingredient. Saving under the name of another item
     * replaces that item. Fails on a blank name.
     */
    public suspend fun save(item: PantryItem): Result<PantryItem>

    /** Saves items whose keys are already set (restock and undo). */
    public suspend fun saveAll(items: List<PantryItem>)

    public suspend fun delete(ids: List<String>)
}
