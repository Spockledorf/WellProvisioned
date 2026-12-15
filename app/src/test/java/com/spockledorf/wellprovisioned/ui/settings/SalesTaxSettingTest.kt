package com.spockledorf.wellprovisioned.ui.settings

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.spockledorf.wellprovisioned.HiltTestActivity
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.data.backup.BackupException
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.ThemeMode
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import com.spockledorf.wellprovisioned.ui.eventually
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** M8: the estimated sales tax setting. Robolectric's default size, as for other dialogs with a text field. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class SalesTaxSettingTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    @Inject lateinit var settings: SettingsRepository

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    @Before
    fun setUp() = hilt.inject()

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun salesTaxDefaultsToSixPercentAndCanBeChanged() {
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
        waitFor(hasText(text(R.string.plan_title)))
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.settings_open)).performClick()
        waitFor(hasText(text(R.string.settings_sales_tax_summary, "6")))

        compose.onNodeWithText(text(R.string.settings_sales_tax)).performClick()
        val field = hasSetTextAction()
        compose.onNode(field).performTextReplacement("abc")
        compose.onNodeWithText(text(R.string.settings_sales_tax_invalid)).assertExists()
        compose.onNode(hasText(text(R.string.settings_sales_tax_save)) and hasClickAction()).assertIsNotEnabled()

        compose.onNode(field).performTextReplacement("8.875")
        compose.onNode(hasText(text(R.string.settings_sales_tax_save)) and hasClickAction()).performClick()
        compose.eventually { runBlocking { settings.settings.first().salesTaxPercent } == 8.875 }
        waitFor(hasText(text(R.string.settings_sales_tax_summary, "8.875")))
    }
}
