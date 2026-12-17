package com.spockledorf.wellprovisioned.ui.settings

import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.spockledorf.wellprovisioned.HiltTestActivity
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.data.backup.BackupManager
import com.spockledorf.wellprovisioned.data.seed.ReferenceDataSeeder
import com.spockledorf.wellprovisioned.data.seed.SampleDataLoader
import com.spockledorf.wellprovisioned.data.sync.FakeGistApi
import com.spockledorf.wellprovisioned.data.sync.SyncCrypto
import com.spockledorf.wellprovisioned.data.sync.SyncManager
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipe
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.sync.GistIds
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem
import com.spockledorf.wellprovisioned.ui.eventually
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** M10: setting sync up from the Sync screen, against an in-memory gist. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class SyncFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    @Inject internal lateinit var gist: FakeGistApi
    @Inject lateinit var sync: SyncManager
    @Inject internal lateinit var crypto: SyncCrypto
    @Inject lateinit var backup: BackupManager
    @Inject lateinit var seeder: ReferenceDataSeeder
    @Inject lateinit var sampleData: SampleDataLoader

    private val passphrase = "pass phrase one"

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    /** The field shows [value] as typed (InputText always holds it; EditableText is what is drawn). */
    private fun displays(value: String) = SemanticsMatcher("displays '$value'") {
        it.config.getOrNull(SemanticsProperties.EditableText)?.text == value
    }

    private fun localNames() = runBlocking { backup.snapshot().recipes.map { it.name }.toSet() }

    @Before
    fun setUp() {
        hilt.inject()
        runBlocking {
            seeder.seedIfNeeded()
            sampleData.load(LocalDate.of(2026, 12, 14))
        }
    }

    private fun showSyncScreen() {
        compose.setContent { WellProvisionedTheme { SyncScreen(onBack = {}) } }
        waitFor(hasText(text(R.string.sync_intro)))
    }

    private fun type(tag: String, value: String) {
        compose.onNodeWithTag(tag).performScrollTo().performTextInput(value)
    }

    @Test
    fun startSyncingThenReceiveTheOtherDevicesChangeThenTurnOff() {
        showSyncScreen()
        type(SyncTags.TOKEN, FakeGistApi.TOKEN)
        type(SyncTags.PASSPHRASE, passphrase)
        type(SyncTags.CONFIRM, passphrase)
        compose.onNodeWithTag(SyncTags.SUBMIT).performScrollTo().performClick()

        // Synced: the gist ID to enter on the other device is shown.
        waitFor(hasTestTag(SyncTags.GIST_ID))
        compose.onNodeWithTag(SyncTags.GIST_ID).assertIsDisplayed()
        compose.onNodeWithText(GistIds.grouped(FakeGistApi.GIST_ID)).assertIsDisplayed()
        assertEquals(1, gist.versions.size)

        // The other device adds a recipe; "Sync now" brings it here.
        val opened = crypto.decrypt(gist.latest, passphrase)
        val theirs = backup.decode(opened.text).let { it.copy(recipes = it.recipes + BackupRecipe(id = newId(), name = "Chili", createdAt = 1, updatedAt = 2)) }
        gist.push(crypto.encrypt(backup.encode(theirs), passphrase, opened.salt))
        compose.onNode(hasText(text(R.string.sync_now)) and hasClickAction()).performScrollTo().performClick()
        compose.eventually { "Chili" in localNames() }

        // Turning sync off asks first, keeps the data, and shows the setup again.
        compose.onNodeWithText(text(R.string.sync_turn_off)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.sync_turn_off_confirm)).performClick()
        waitFor(hasTestTag(SyncTags.TOKEN))
        assertTrue("Chili" in localNames())
    }

    @Test
    fun joinASyncStartedElsewhere() {
        val theirs = runBlocking { backup.snapshot() }.let {
            it.copy(
                categories = emptyList(), aisles = emptyList(), units = emptyList(), tags = emptyList(), ingredients = emptyList(),
                recipes = listOf(BackupRecipe(id = newId(), name = "Grandma's chili", createdAt = 1, updatedAt = 2)),
                recipeTags = emptyList(), recipeIngredients = emptyList(), mealPlanEntries = emptyList(), shoppingLists = emptyList(),
                shoppingItems = emptyList(), pantryItems = emptyList(), lastPrices = emptyList(),
            )
        }
        runBlocking { gist.create(FakeGistApi.TOKEN, crypto.encrypt(backup.encode(theirs), passphrase, crypto.newSalt())) }

        showSyncScreen()
        compose.onNodeWithText(text(R.string.sync_mode_join)).performScrollTo().performClick()
        type(SyncTags.TOKEN, FakeGistApi.TOKEN)
        type(SyncTags.GIST, FakeGistApi.GIST_ID)
        type(SyncTags.PASSPHRASE, passphrase)
        compose.onNodeWithTag(SyncTags.SUBMIT).performScrollTo().performClick()

        waitFor(hasTestTag(SyncTags.GIST_ID))
        assertTrue("Grandma's chili" in localNames())
        assertTrue("Easy Pancakes" in localNames())
    }

    @Test
    fun aWrongPassphraseOrAMismatchIsExplainedAndNothingIsKept() {
        runBlocking { gist.create(FakeGistApi.TOKEN, crypto.encrypt(backup.encode(backup.snapshot()), passphrase, crypto.newSalt())) }
        showSyncScreen()
        type(SyncTags.TOKEN, FakeGistApi.TOKEN)
        type(SyncTags.PASSPHRASE, passphrase)
        type(SyncTags.CONFIRM, "something else")
        compose.onNodeWithTag(SyncTags.SUBMIT).performScrollTo().performClick()
        waitFor(hasText(text(R.string.sync_passphrase_mismatch)))

        compose.onNodeWithText(text(R.string.sync_mode_join)).performScrollTo().performClick()
        type(SyncTags.GIST, FakeGistApi.GIST_ID)
        compose.onNodeWithTag(SyncTags.PASSPHRASE).performScrollTo().performTextInput("!")
        compose.onNodeWithTag(SyncTags.SUBMIT).performScrollTo().performClick()
        waitFor(hasText(text(R.string.sync_problem_passphrase)))
        compose.onNodeWithTag(SyncTags.TOKEN).assertIsDisplayed()
    }

    @Test
    fun noConnectionDuringSetupSaysToTryAgainAndKeepsNothing() {
        gist.offline = true
        showSyncScreen()
        type(SyncTags.TOKEN, FakeGistApi.TOKEN)
        type(SyncTags.PASSPHRASE, passphrase)
        type(SyncTags.CONFIRM, passphrase)
        compose.onNodeWithTag(SyncTags.SUBMIT).performScrollTo().performClick()

        waitFor(hasText(text(R.string.sync_setup_no_connection)))
        compose.onNodeWithTag(SyncTags.SUBMIT).assertIsDisplayed()
        assertTrue(gist.versions.isEmpty())
    }

    @Test
    fun showRevealsTheTypedPassphraseSoItCanBeChecked() {
        showSyncScreen()
        type(SyncTags.PASSPHRASE, passphrase)
        compose.onNodeWithTag(SyncTags.PASSPHRASE).assert(!displays(passphrase))
        // Token, passphrase, then the passphrase again: each field has its own Show.
        compose.onAllNodes(hasText(text(R.string.sync_show)) and hasClickAction())[1].performScrollTo().performClick()
        compose.onNodeWithTag(SyncTags.PASSPHRASE).assert(displays(passphrase))
    }

    @Test
    fun changeTheTokenWhenTheOldOneExpired() {
        runBlocking {
            sync.createGist(FakeGistApi.TOKEN, passphrase)
            gist.acceptedToken = "the new token"
            assertEquals(SyncProblem.TOKEN_REFUSED, sync.syncNow())
        }
        showSyncScreen()
        waitFor(hasText(text(R.string.sync_problem_token)))

        compose.onNodeWithText(text(R.string.sync_change_token)).performScrollTo().performClick()
        compose.onNodeWithTag(SyncTags.NEW_TOKEN).performTextInput("the new token")
        compose.onNodeWithText(text(R.string.sync_change_token_confirm)).performClick()

        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText(text(R.string.sync_problem_token))).fetchSemanticsNodes().isEmpty() && !sync.status.value.isSyncing
        }
        assertNull(runBlocking { sync.syncNow() })
        assertEquals(FakeGistApi.GIST_ID, sync.status.value.gistId)
    }

    @Test
    fun settingsShowsSyncAndOpensIt() {
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
        waitFor(hasText(text(R.string.plan_title)))
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.settings_open)).performClick()
        waitFor(hasText(text(R.string.settings_sync_off)))
        compose.onNodeWithText(text(R.string.settings_sync_off)).performScrollTo().performClick()
        waitFor(hasText(text(R.string.sync_intro)))
    }
}
