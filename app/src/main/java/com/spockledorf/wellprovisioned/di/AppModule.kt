package com.spockledorf.wellprovisioned.di

import com.spockledorf.wellprovisioned.data.seed.AssetSeedSource
import com.spockledorf.wellprovisioned.data.seed.SeedSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** A scope that lives as long as the app, for work like first-run seeding. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
public annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
public abstract class AppModule {
    @Binds
    internal abstract fun seedSource(impl: AssetSeedSource): SeedSource

    public companion object {
        @Provides
        @Singleton
        @ApplicationScope
        public fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
