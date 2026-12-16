package com.spockledorf.wellprovisioned

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spockledorf.wellprovisioned.data.sync.SyncManager
import com.spockledorf.wellprovisioned.domain.model.ThemeMode
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@AndroidEntryPoint
public class MainActivity : ComponentActivity() {
    @Inject
    internal lateinit var settings: SettingsRepository

    @Inject
    internal lateinit var sync: SyncManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val themeModes = settings.settings.map { it.themeMode }.distinctUntilChanged()
        // Text or a link shared to the app opens "Import recipe" (M9), once.
        val shared = if (savedInstanceState == null && intent?.action == Intent.ACTION_SEND) {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        setContent {
            val themeMode by themeModes.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            WellProvisionedTheme(darkTheme = dark) {
                WellProvisionedAppShell(sharedText = shared)
            }
        }
    }

    // Gist sync (M10), when the user has set it up and left "Sync automatically" on.
    override fun onStart() {
        super.onStart()
        sync.syncInBackground(onStart = true)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) sync.syncInBackground(onStart = false)
    }
}
