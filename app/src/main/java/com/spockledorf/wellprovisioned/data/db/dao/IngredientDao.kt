package com.spockledorf.wellprovisioned.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.spockledorf.wellprovisioned.data.db.entity.IngredientEntity
import kotlinx.coroutines.flow.Flow

@Dao
public interface IngredientDao {
    @Query("SELECT * FROM ingredients ORDER BY name COLLATE NOCASE")
    public fun observeAll(): Flow<List<IngredientEntity>>

    @Query("SELECT * FROM ingredients WHERE id = :id")
    public suspend fun byId(id: String): IngredientEntity?

    @Query("SELECT * FROM ingredients WHERE normalizedName = :normalizedName")
    public suspend fun byNormalizedName(normalizedName: String): IngredientEntity?

    /** [pattern] is a LIKE pattern, already escaped with '\'. */
    @Query(
        "SELECT * FROM ingredients WHERE name LIKE :pattern ESCAPE '\\' " +
            "ORDER BY name COLLATE NOCASE LIMIT :limit",
    )
    public suspend fun search(pattern: String, limit: Int): List<IngredientEntity>

    /** Returns -1 when an ingredient with the same normalized name already exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public suspend fun insert(ingredient: IngredientEntity): Long

    @Query("UPDATE ingredients SET defaultAisleId = :aisleId WHERE id = :id")
    public suspend fun setDefaultAisle(id: String, aisleId: String?)
}
