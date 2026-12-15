package com.spockledorf.wellprovisioned.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.spockledorf.wellprovisioned.data.prefs.DataStoreSettingsRepository
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
public abstract class SettingsModule {
    @Binds
    internal abstract fun settings(impl: DataStoreSettingsRepository): SettingsRepository

    public companion object {
        /** One DataStore per file for the whole process, as DataStore requires. */
        @Provides
        @Singleton
        public fun preferences(@ApplicationContext context: Context): DataStore<Preferences> =
            PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }
    }
}
