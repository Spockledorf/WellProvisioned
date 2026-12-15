package com.spockledorf.wellprovisioned.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.spockledorf.wellprovisioned.data.db.entity.AisleEntity
import com.spockledorf.wellprovisioned.data.db.entity.CategoryEntity
import com.spockledorf.wellprovisioned.data.db.entity.IngredientEntity
import com.spockledorf.wellprovisioned.data.db.entity.LastPriceEntity
import com.spockledorf.wellprovisioned.data.db.entity.MealPlanEntryEntity
import com.spockledorf.wellprovisioned.data.db.entity.PantryItemEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeIngredientEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeTagCrossRef
import com.spockledorf.wellprovisioned.data.db.entity.ShoppingItemEntity
import com.spockledorf.wellprovisioned.data.db.entity.ShoppingListEntity
import com.spockledorf.wellprovisioned.data.db.entity.TagEntity
import com.spockledorf.wellprovisioned.data.db.entity.UnitEntity

/** Whole-table reads and writes for backup and restore. Reads are ordered so exports are stable. */
@Dao
public interface BackupDao {
    @Query("SELECT * FROM categories ORDER BY id") public suspend fun categories(): List<CategoryEntity>
    @Query("SELECT * FROM aisles ORDER BY id") public suspend fun aisles(): List<AisleEntity>
    @Query("SELECT * FROM units ORDER BY id") public suspend fun units(): List<UnitEntity>
    @Query("SELECT * FROM tags ORDER BY id") public suspend fun tags(): List<TagEntity>
    @Query("SELECT * FROM ingredients ORDER BY id") public suspend fun ingredients(): List<IngredientEntity>
    @Query("SELECT * FROM recipes ORDER BY id") public suspend fun recipes(): List<RecipeEntity>
    @Query("SELECT * FROM recipe_tags ORDER BY recipeId, tagId") public suspend fun recipeTags(): List<RecipeTagCrossRef>
    @Query("SELECT * FROM recipe_ingredients ORDER BY id") public suspend fun recipeIngredients(): List<RecipeIngredientEntity>
    @Query("SELECT * FROM meal_plan_entries ORDER BY id") public suspend fun mealPlanEntries(): List<MealPlanEntryEntity>
    @Query("SELECT * FROM shopping_lists ORDER BY id") public suspend fun shoppingLists(): List<ShoppingListEntity>
    @Query("SELECT * FROM shopping_items ORDER BY id") public suspend fun shoppingItems(): List<ShoppingItemEntity>
    @Query("SELECT * FROM pantry_items ORDER BY id") public suspend fun pantryItems(): List<PantryItemEntity>
    @Query("SELECT * FROM last_prices ORDER BY `key`") public suspend fun lastPrices(): List<LastPriceEntity>

    // Children first, so foreign keys never block a delete.
    @Query("DELETE FROM pantry_items") public suspend fun deletePantryItems()
    @Query("DELETE FROM last_prices") public suspend fun deleteLastPrices()
    @Query("DELETE FROM shopping_items") public suspend fun deleteShoppingItems()
    @Query("DELETE FROM shopping_lists") public suspend fun deleteShoppingLists()
    @Query("DELETE FROM meal_plan_entries") public suspend fun deleteMealPlanEntries()
    @Query("DELETE FROM recipe_ingredients") public suspend fun deleteRecipeIngredients()
    @Query("DELETE FROM recipe_tags") public suspend fun deleteRecipeTags()
    @Query("DELETE FROM recipes") public suspend fun deleteRecipes()
    @Query("DELETE FROM ingredients") public suspend fun deleteIngredients()
    @Query("DELETE FROM tags") public suspend fun deleteTags()
    @Query("DELETE FROM units") public suspend fun deleteUnits()
    @Query("DELETE FROM aisles") public suspend fun deleteAisles()
    @Query("DELETE FROM categories") public suspend fun deleteCategories()

    @Insert public suspend fun insertCategories(rows: List<CategoryEntity>)
    @Insert public suspend fun insertAisles(rows: List<AisleEntity>)
    @Insert public suspend fun insertUnits(rows: List<UnitEntity>)
    @Insert public suspend fun insertTags(rows: List<TagEntity>)
    @Insert public suspend fun insertIngredients(rows: List<IngredientEntity>)
    @Insert public suspend fun insertRecipes(rows: List<RecipeEntity>)
    @Insert public suspend fun insertRecipeTags(rows: List<RecipeTagCrossRef>)
    @Insert public suspend fun insertRecipeIngredients(rows: List<RecipeIngredientEntity>)
    @Insert public suspend fun insertMealPlanEntries(rows: List<MealPlanEntryEntity>)
    @Insert public suspend fun insertShoppingLists(rows: List<ShoppingListEntity>)
    @Insert public suspend fun insertShoppingItems(rows: List<ShoppingItemEntity>)
    @Insert public suspend fun insertPantryItems(rows: List<PantryItemEntity>)
    @Insert public suspend fun insertLastPrices(rows: List<LastPriceEntity>)

    @Query("UPDATE meal_plan_entries SET leftoversFromEntryId = :fromId WHERE id = :id")
    public suspend fun setLeftoversFrom(id: String, fromId: String)
}
