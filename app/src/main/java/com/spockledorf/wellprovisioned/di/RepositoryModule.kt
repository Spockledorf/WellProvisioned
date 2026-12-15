package com.spockledorf.wellprovisioned.di

import com.spockledorf.wellprovisioned.data.repo.RoomIngredientRepository
import com.spockledorf.wellprovisioned.data.repo.RoomMealPlanRepository
import com.spockledorf.wellprovisioned.data.repo.RoomPantryRepository
import com.spockledorf.wellprovisioned.data.repo.RoomRecipeRepository
import com.spockledorf.wellprovisioned.data.repo.RoomReferenceDataRepository
import com.spockledorf.wellprovisioned.data.repo.RoomShoppingListRepository
import com.spockledorf.wellprovisioned.domain.repository.IngredientRepository
import com.spockledorf.wellprovisioned.domain.repository.MealPlanRepository
import com.spockledorf.wellprovisioned.domain.repository.PantryRepository
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import com.spockledorf.wellprovisioned.domain.repository.ShoppingListRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Clock

@Module
@InstallIn(SingletonComponent::class)
public abstract class RepositoryModule {
    @Binds
    internal abstract fun referenceData(impl: RoomReferenceDataRepository): ReferenceDataRepository

    @Binds
    internal abstract fun ingredients(impl: RoomIngredientRepository): IngredientRepository

    @Binds
    internal abstract fun pantry(impl: RoomPantryRepository): PantryRepository

    @Binds
    internal abstract fun recipes(impl: RoomRecipeRepository): RecipeRepository

    @Binds
    internal abstract fun mealPlan(impl: RoomMealPlanRepository): MealPlanRepository

    @Binds
    internal abstract fun shoppingList(impl: RoomShoppingListRepository): ShoppingListRepository

    public companion object {
        /** Wall clock for createdAt / updatedAt; tests pass a fixed one. */
        @Provides
        public fun clock(): Clock = Clock.systemDefaultZone()
    }
}
