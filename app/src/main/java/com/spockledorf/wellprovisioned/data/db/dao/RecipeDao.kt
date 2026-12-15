package com.spockledorf.wellprovisioned.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.spockledorf.wellprovisioned.data.db.entity.RecipeEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeIngredientEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeTagCrossRef
import com.spockledorf.wellprovisioned.data.db.entity.RecipeWithDetails
import com.spockledorf.wellprovisioned.data.db.entity.RecipeWithTags
import com.spockledorf.wellprovisioned.data.db.entity.TagEntity
import kotlinx.coroutines.flow.Flow

@Dao
public interface RecipeDao {
    @Transaction
    @Query("SELECT * FROM recipes ORDER BY name COLLATE NOCASE")
    public fun observeWithTags(): Flow<List<RecipeWithTags>>

    @Transaction
    @Query("SELECT * FROM recipes WHERE id = :id")
    public fun observeDetails(id: String): Flow<RecipeWithDetails?>

    @Transaction
    @Query("SELECT * FROM recipes WHERE id = :id")
    public suspend fun details(id: String): RecipeWithDetails?

    @Transaction
    @Query("SELECT * FROM recipes WHERE id IN (:ids)")
    public suspend fun detailsFor(ids: List<String>): List<RecipeWithDetails>

    @Query("SELECT * FROM recipes WHERE id = :id")
    public suspend fun byId(id: String): RecipeEntity?

    @Upsert
    public suspend fun upsert(recipe: RecipeEntity)

    @Query("DELETE FROM recipes WHERE id = :id")
    public suspend fun delete(id: String): Int

    @Query("DELETE FROM recipe_ingredients WHERE recipeId = :recipeId")
    public suspend fun deleteIngredients(recipeId: String)

    @Insert
    public suspend fun insertIngredients(rows: List<RecipeIngredientEntity>)

    @Query("DELETE FROM recipe_tags WHERE recipeId = :recipeId")
    public suspend fun deleteTagRefs(recipeId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public suspend fun insertTagRefs(refs: List<RecipeTagCrossRef>)

    @Query("SELECT * FROM tags WHERE name = :name")
    public suspend fun tagByName(name: String): TagEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public suspend fun insertTag(tag: TagEntity): Long

    @Query("UPDATE recipes SET isFavorite = :favorite, updatedAt = :now WHERE id = :id")
    public suspend fun setFavorite(id: String, favorite: Boolean, now: Long)
}
