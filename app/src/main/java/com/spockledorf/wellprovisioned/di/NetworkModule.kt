package com.spockledorf.wellprovisioned.di

import com.spockledorf.wellprovisioned.data.importer.HttpsRecipeFetcher
import com.spockledorf.wellprovisioned.data.importer.RecipeFetcher
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** The app's only network use: fetching a recipe page the user asked to import (M9). */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class NetworkModule {
    @Binds
    internal abstract fun recipeFetcher(impl: HttpsRecipeFetcher): RecipeFetcher
}
