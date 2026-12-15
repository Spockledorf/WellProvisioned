package com.spockledorf.wellprovisioned.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.spockledorf.wellprovisioned.data.db.entity.MealPlanEntryEntity
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Meal order, not alphabetical: breakfast, lunch, dinner, snack. */
private const val SLOT_ORDER =
    "CASE slot WHEN 'BREAKFAST' THEN 0 WHEN 'LUNCH' THEN 1 WHEN 'DINNER' THEN 2 ELSE 3 END"

@Dao
public interface MealPlanDao {
    @Query("SELECT * FROM meal_plan_entries WHERE date BETWEEN :start AND :end ORDER BY date, $SLOT_ORDER")
    public fun observeRange(start: LocalDate, end: LocalDate): Flow<List<MealPlanEntryEntity>>

    @Query("SELECT * FROM meal_plan_entries WHERE date BETWEEN :start AND :end ORDER BY date, $SLOT_ORDER")
    public suspend fun range(start: LocalDate, end: LocalDate): List<MealPlanEntryEntity>

    @Query("SELECT * FROM meal_plan_entries WHERE date = :date AND slot = :slot")
    public suspend fun inSlot(date: LocalDate, slot: MealSlot): MealPlanEntryEntity?

    @Query("SELECT * FROM meal_plan_entries WHERE id = :id")
    public suspend fun byId(id: String): MealPlanEntryEntity?

    @Query("SELECT * FROM meal_plan_entries WHERE recipeId = :recipeId")
    public suspend fun byRecipe(recipeId: String): List<MealPlanEntryEntity>

    @Insert
    public suspend fun insert(entry: MealPlanEntryEntity)

    @Query("DELETE FROM meal_plan_entries WHERE id IN (:ids)")
    public suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM meal_plan_entries WHERE date = :date AND slot = :slot")
    public suspend fun deleteSlot(date: LocalDate, slot: MealSlot)

    /** Replaces whatever is in the entry's (date, slot). */
    @Transaction
    public suspend fun replaceSlot(entry: MealPlanEntryEntity) {
        deleteSlot(entry.date, entry.slot)
        insert(entry)
    }

    /** Keeps the plan readable when a recipe is deleted: its entries become notes. */
    @Query(
        "UPDATE meal_plan_entries SET type = 'NOTE', text = :recipeName, recipeId = NULL, " +
            "servingsOverride = NULL, updatedAt = :now WHERE recipeId = :recipeId",
    )
    public suspend fun convertRecipeEntriesToNotes(recipeId: String, recipeName: String, now: Long): Int
}
