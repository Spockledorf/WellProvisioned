package com.spockledorf.wellprovisioned.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import com.spockledorf.wellprovisioned.data.db.WellProvisionedDatabase
import com.spockledorf.wellprovisioned.data.db.dao.IngredientDao
import com.spockledorf.wellprovisioned.data.db.dao.MealPlanDao
import com.spockledorf.wellprovisioned.data.db.dao.RecipeDao
import com.spockledorf.wellprovisioned.data.db.dao.ReferenceDataDao
import com.spockledorf.wellprovisioned.data.db.dao.ShoppingDao
import com.spockledorf.wellprovisioned.data.prefs.DataStoreSettingsRepository
import com.spockledorf.wellprovisioned.data.sync.FakeGistApi
import com.spockledorf.wellprovisioned.data.sync.FakeSecretBox
import com.spockledorf.wellprovisioned.data.sync.GistApi
import com.spockledorf.wellprovisioned.data.sync.SecretBox
import com.spockledorf.wellprovisioned.data.sync.SyncCrypto
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.io.File
import javax.inject.Singleton

/** Hilt tests get an in-memory database. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DatabaseModule::class])
object TestDatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): WellProvisionedDatabase =
        Room.inMemoryDatabaseBuilder(context, WellProvisionedDatabase::class.java).build()

    @Provides
    fun referenceDataDao(db: WellProvisionedDatabase): ReferenceDataDao = db.referenceDataDao()

    @Provides
    fun ingredientDao(db: WellProvisionedDatabase): IngredientDao = db.ingredientDao()

    @Provides
    fun recipeDao(db: WellProvisionedDatabase): RecipeDao = db.recipeDao()

    @Provides
    fun mealPlanDao(db: WellProvisionedDatabase): MealPlanDao = db.mealPlanDao()

    @Provides
    fun shoppingDao(db: WellProvisionedDatabase): ShoppingDao = db.shoppingDao()
}

/** Hilt tests get settings in a fresh file each time (DataStore allows one instance per file). */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [SettingsModule::class])
abstract class TestSettingsModule {
    @Binds
    abstract fun settings(impl: DataStoreSettingsRepository): SettingsRepository

    companion object {
        @Provides
        @Singleton
        fun preferences(): DataStore<Preferences> {
            val file = File.createTempFile("settings", ".preferences_pb").apply { delete() }
            return PreferenceDataStoreFactory.create { file }
        }
    }
}

/** Hilt tests never reach GitHub or the Keystore: an in-memory gist, and fast key derivation. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [SyncModule::class])
internal abstract class TestSyncModule {
    @Binds
    internal abstract fun gistApi(fake: FakeGistApi): GistApi

    @Binds
    internal abstract fun secretBox(fake: FakeSecretBox): SecretBox

    internal companion object {
        @Provides
        @Singleton
        internal fun syncCrypto(): SyncCrypto = SyncCrypto(iterations = 1_000)
    }
}
