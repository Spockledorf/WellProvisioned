package com.spockledorf.wellprovisioned.di

import com.spockledorf.wellprovisioned.data.sync.GistApi
import com.spockledorf.wellprovisioned.data.sync.HttpsGistApi
import com.spockledorf.wellprovisioned.data.sync.KeystoreSecretBox
import com.spockledorf.wellprovisioned.data.sync.SecretBox
import com.spockledorf.wellprovisioned.data.sync.SyncCrypto
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Gist sync (M10): the network calls to api.github.com, the Keystore, and the file encryption. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class SyncModule {
    @Binds
    internal abstract fun gistApi(impl: HttpsGistApi): GistApi

    @Binds
    internal abstract fun secretBox(impl: KeystoreSecretBox): SecretBox

    internal companion object {
        @Provides
        @Singleton
        internal fun syncCrypto(): SyncCrypto = SyncCrypto()
    }
}
