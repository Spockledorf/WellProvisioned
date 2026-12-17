package com.spockledorf.wellprovisioned.ui.settings

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.spockledorf.wellprovisioned.HiltTestActivity
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.data.backup.BackupFiles
import com.spockledorf.wellprovisioned.data.backup.BackupManager
import com.spockledorf.wellprovisioned.data.seed.SampleDataLoader
import com.spockledorf.wellprovisioned.data.sync.SyncManager
import com.spockledorf.wellprovisioned.domain.SeedUnits
import com.spockledorf.wellprovisioned.domain.backup.BackupException
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.ThemeMode
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import com.spockledorf.wellprovisioned.domain.quantity.QuantityFormatter
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingListAggregator
import com.spockledorf.wellprovisioned.ui.eventually
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp")
class SettingsTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    @get:Rule(order = 2)
    val folder = TemporaryFolder()

    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var sync: SyncManager
    @Inject lateinit var recipes: RecipeRepository
    @Inject lateinit var backup: BackupManager
    @Inject lateinit var files: BackupFiles
    @Inject lateinit var sampleData: SampleDataLoader
    @Inject lateinit var clock: Clock

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    @Before
    fun setUp() = hilt.inject()

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun openSettingsFromPlan() {
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
        waitFor(hasText(text(R.string.plan_title)))
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.settings_open)).performClick()
        waitFor(hasText(text(R.string.settings_backup)))
    }

    @Test
    fun themeChoiceIsSaved() {
        openSettingsFromPlan()
        // The bottom bar is hidden on Settings.
        assertTrue(compose.onAllNodes(hasText(text(R.string.nav_shop)) and isSelectable()).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText(text(R.string.settings_theme)).performClick()
        compose.onNodeWithText(text(R.string.settings_theme_dark)).performClick()
        compose.eventually { runBlocking { settings.settings.first().themeMode } == ThemeMode.DARK }
        // The summary under "Theme" now says Dark (the dialog has closed).
        compose.onNodeWithText(text(R.string.settings_theme_dark)).assertExists()
    }

    @Test
    fun metricUnitsShowOnTheRecipePage() {
        runBlocking { sampleData.load(LocalDate.now(clock)) }
        openSettingsFromPlan()
        compose.onNodeWithText(text(R.string.settings_units_us)).assertExists()
        compose.onNodeWithText(text(R.string.settings_units)).performClick()
        compose.onNodeWithText(text(R.string.settings_units_metric)).performClick()
        compose.eventually { runBlocking { settings.settings.first().unitPreference } == UnitPreference.METRIC }

        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.onNode(hasText(text(R.string.nav_recipes)) and isSelectable()).performClick()
        waitFor(hasText("Easy Pancakes"))
        compose.onNodeWithText("Easy Pancakes").performScrollTo().performClick()
        // 1 cup of flour, shown in ml.
        val cupInMl = QuantityFormatter.format(
            ShoppingListAggregator(SeedUnits.catalog, preferMetric = true).inPreferredUnits(QuantityLine(1.0, SeedUnits.unit("cup"))),
        )
        assertTrue(cupInMl.endsWith("ml"))
        waitFor(hasText(cupInMl, substring = true))
    }

    @Test
    fun loadSampleDataAfterConfirming() {
        openSettingsFromPlan()
        compose.onNodeWithText(text(R.string.settings_sample)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.settings_sample_confirm)).performClick()
        waitFor(hasText(text(R.string.settings_sample_loaded, 7, 13)))
        assertEquals(7, runBlocking { recipes.observeRecipeSummaries().first() }.size)
    }

    @Test
    fun backUpThenRestoreThroughFiles() = runBlocking {
        // The test thread is Robolectric's main thread, blocked here; run the ViewModel elsewhere.
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            backUpThenRestore()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private suspend fun backUpThenRestore() {
        val viewModel = SettingsViewModel(settings, backup, files, sampleData, clock, sync)
        val events = viewModel.eventFlow
        val uri = Uri.fromFile(File(folder.root, viewModel.backupFileName()))
        recipes.saveRecipe(Recipe(id = "", name = "Tacos")).getOrThrow()

        viewModel.backUpTo(uri)
        assertEquals(SettingsEvent.BackedUp, withTimeout(5_000) { events.first() })
        assertTrue(File(folder.root, viewModel.backupFileName()).readText().contains("\"Tacos\""))

        recipes.saveRecipe(Recipe(id = "", name = "Added after the backup")).getOrThrow()
        viewModel.askToRestore(uri)
        viewModel.confirmRestore()
        assertEquals(SettingsEvent.Restored(1, 0), withTimeout(5_000) { events.first() })
        assertEquals(listOf("Tacos"), recipes.observeRecipeSummaries().first().map { it.name })

        // Not a backup: refused, nothing changes.
        val other = File(folder.root, "notes.txt").apply { writeText("shopping: eggs") }
        viewModel.askToRestore(Uri.fromFile(other))
        viewModel.confirmRestore()
        assertEquals(
            SettingsEvent.RestoreFailed(BackupException.Reason.NOT_A_BACKUP),
            withTimeout(5_000) { events.first() },
        )
        assertEquals(listOf("Tacos"), recipes.observeRecipeSummaries().first().map { it.name })
    }

    @Test
    fun restoreAsksFirst() {
        var confirmed = false
        var cancelled = false
        compose.setContent {
            WellProvisionedTheme {
                SettingsContent(
                    state = SettingsUiState(isLoading = false, pendingRestore = Uri.parse("content://backup")),
                    actions = SettingsActions(onConfirmRestore = { confirmed = true }, onCancelRestore = { cancelled = true }),
                )
            }
        }
        compose.onNodeWithText(text(R.string.settings_restore_confirm_title)).assertExists()
        compose.onNodeWithText(text(R.string.settings_cancel)).performClick()
        assertTrue(cancelled)
        compose.onNodeWithText(text(R.string.settings_restore_confirm)).performClick()
        assertTrue(confirmed)
    }
}
