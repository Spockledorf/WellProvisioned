package com.spockledorf.wellprovisioned.di

import android.content.Context
import androidx.room.Room
import com.spockledorf.wellprovisioned.data.db.Migrations
import com.spockledorf.wellprovisioned.data.db.WellProvisionedDatabase
import com.spockledorf.wellprovisioned.data.db.dao.IngredientDao
import com.spockledorf.wellprovisioned.data.db.dao.MealPlanDao
import com.spockledorf.wellprovisioned.data.db.dao.RecipeDao
import com.spockledorf.wellprovisioned.data.db.dao.ReferenceDataDao
import com.spockledorf.wellprovisioned.data.db.dao.ShoppingDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
public object DatabaseModule {

    @Provides
    @Singleton
    public fun database(@ApplicationContext context: Context): WellProvisionedDatabase =
        Room.databaseBuilder(context, WellProvisionedDatabase::class.java, WellProvisionedDatabase.NAME)
            .addMigrations(*Migrations.ALL)
            .build()

    @Provides
    public fun referenceDataDao(db: WellProvisionedDatabase): ReferenceDataDao = db.referenceDataDao()

    @Provides
    public fun ingredientDao(db: WellProvisionedDatabase): IngredientDao = db.ingredientDao()

    @Provides
    public fun recipeDao(db: WellProvisionedDatabase): RecipeDao = db.recipeDao()

    @Provides
    public fun mealPlanDao(db: WellProvisionedDatabase): MealPlanDao = db.mealPlanDao()

    @Provides
    public fun shoppingDao(db: WellProvisionedDatabase): ShoppingDao = db.shoppingDao()
}
