package com.spockledorf.wellprovisioned.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.spockledorf.wellprovisioned.data.db.entity.PantryItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
public interface PantryDao {
    @Query("SELECT * FROM pantry_items ORDER BY displayName COLLATE NOCASE, id")
    public fun observeAll(): Flow<List<PantryItemEntity>>

    @Query("SELECT * FROM pantry_items ORDER BY displayName COLLATE NOCASE, id")
    public suspend fun all(): List<PantryItemEntity>

    @Query("SELECT * FROM pantry_items WHERE id = :id")
    public suspend fun byId(id: String): PantryItemEntity?

    @Query("SELECT * FROM pantry_items WHERE `key` = :key")
    public suspend fun byKey(key: String): PantryItemEntity?

    @Upsert
    public suspend fun upsert(items: List<PantryItemEntity>)

    @Query("DELETE FROM pantry_items WHERE id IN (:ids)")
    public suspend fun deleteByIds(ids: List<String>)

    /** Saves [item] in place of any other row with the same key (renaming onto an existing item). */
    @Transaction
    public suspend fun save(item: PantryItemEntity) {
        val clash = byKey(item.key)
        if (clash != null && clash.id != item.id) deleteByIds(listOf(clash.id))
        upsert(listOf(item))
    }
}
