package com.spockledorf.wellprovisioned

import android.app.Application
import com.spockledorf.wellprovisioned.data.seed.ReferenceDataSeeder
import com.spockledorf.wellprovisioned.di.ApplicationScope
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@HiltAndroidApp
public class WellProvisionedApp : Application() {

    @Inject
    internal lateinit var referenceDataSeeder: ReferenceDataSeeder

    @Inject
    @ApplicationScope
    internal lateinit var applicationScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        // Categories, units and aisles on first run; screens observe them, so no need to wait.
        applicationScope.launch { referenceDataSeeder.seedIfNeeded() }
    }
}
