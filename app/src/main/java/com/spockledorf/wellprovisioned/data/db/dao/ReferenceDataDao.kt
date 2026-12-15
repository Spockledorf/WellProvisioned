package com.spockledorf.wellprovisioned.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.spockledorf.wellprovisioned.data.db.entity.AisleEntity
import com.spockledorf.wellprovisioned.data.db.entity.CategoryEntity
import com.spockledorf.wellprovisioned.data.db.entity.UnitEntity
import kotlinx.coroutines.flow.Flow

@Dao
public interface ReferenceDataDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder, name")
    public fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM aisles ORDER BY sortOrder, name")
    public fun observeAisles(): Flow<List<AisleEntity>>

    @Query("SELECT * FROM aisles ORDER BY sortOrder, name")
    public suspend fun aisles(): List<AisleEntity>

    @Query("SELECT * FROM categories ORDER BY sortOrder, name")
    public suspend fun categories(): List<CategoryEntity>

    @Query("SELECT * FROM units ORDER BY dimension, id")
    public fun observeUnits(): Flow<List<UnitEntity>>

    @Query("SELECT * FROM units")
    public suspend fun units(): List<UnitEntity>

    /** Existing rows win, so re-seeding never overwrites the user's edits. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public suspend fun insertCategories(categories: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public suspend fun insertAisles(aisles: List<AisleEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public suspend fun insertUnits(units: List<UnitEntity>)
}
