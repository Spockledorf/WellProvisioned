package com.spockledorf.wellprovisioned.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.spockledorf.wellprovisioned.data.db.dao.BackupDao
import com.spockledorf.wellprovisioned.data.db.dao.IngredientDao
import com.spockledorf.wellprovisioned.data.db.dao.LastPriceDao
import com.spockledorf.wellprovisioned.data.db.dao.MealPlanDao
import com.spockledorf.wellprovisioned.data.db.dao.PantryDao
import com.spockledorf.wellprovisioned.data.db.dao.RecipeDao
import com.spockledorf.wellprovisioned.data.db.dao.ReferenceDataDao
import com.spockledorf.wellprovisioned.data.db.dao.ShoppingDao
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

/**
 * The app database. Every schema change needs a version bump, a migration and a migration test;
 * schemas are exported to app/schemas and committed. No destructive fallback.
 */
@Database(
    entities = [
        CategoryEntity::class,
        AisleEntity::class,
        UnitEntity::class,
        TagEntity::class,
        IngredientEntity::class,
        RecipeEntity::class,
        RecipeTagCrossRef::class,
        RecipeIngredientEntity::class,
        MealPlanEntryEntity::class,
        ShoppingListEntity::class,
        ShoppingItemEntity::class,
        PantryItemEntity::class,
        LastPriceEntity::class,
    ],
    version = WellProvisionedDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
public abstract class WellProvisionedDatabase : RoomDatabase() {
    public abstract fun referenceDataDao(): ReferenceDataDao

    public abstract fun ingredientDao(): IngredientDao

    public abstract fun recipeDao(): RecipeDao

    public abstract fun mealPlanDao(): MealPlanDao

    public abstract fun shoppingDao(): ShoppingDao

    public abstract fun backupDao(): BackupDao

    public abstract fun pantryDao(): PantryDao

    public abstract fun lastPriceDao(): LastPriceDao

    public companion object {
        public const val NAME: String = "well_provisioned.db"

        /** Schema version. Bumping it needs a migration in [Migrations] and an exported schema. */
        public const val VERSION: Int = 4
    }
}
