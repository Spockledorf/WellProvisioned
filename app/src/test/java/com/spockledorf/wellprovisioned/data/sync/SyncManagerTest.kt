package com.spockledorf.wellprovisioned.data.sync

import com.spockledorf.wellprovisioned.data.backup.BackupManager
import com.spockledorf.wellprovisioned.data.seed.ReferenceDataSeeder
import com.spockledorf.wellprovisioned.data.seed.SampleDataLoader
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipe
import com.spockledorf.wellprovisioned.domain.model.Recipe
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** docs/SYNC_SPEC.md section 8: a whole sync against an in-memory gist. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class SyncManagerTest {

    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject lateinit var sync: SyncManager
    @Inject internal lateinit var gist: FakeGistApi
    @Inject internal lateinit var crypto: SyncCrypto
    @Inject lateinit var backup: BackupManager
    @Inject lateinit var seeder: ReferenceDataSeeder
    @Inject lateinit var sampleData: SampleDataLoader
    @Inject lateinit var recipes: RecipeRepository

    private val token = FakeGistApi.TOKEN
    private val passphrase = "pass phrase one"

    @Before
    fun setUp() {
        hilt.inject()
        runBlocking {
            seeder.seedIfNeeded()
            sampleData.load(LocalDate.of(2026, 12, 14))
        }
    }

    private fun gistData(file: String = gist.latest): BackupFile = backup.decode(crypto.decrypt(file, passphrase).text)

    private fun names(file: BackupFile) = file.recipes.map { it.name }.toSet()

    private fun localNames() = runBlocking { names(backup.snapshot()) }

    /** Another device edits the gist's data and uploads it. */
    private fun otherDevice(edit: (BackupFile) -> BackupFile) {
        val opened = crypto.decrypt(gist.latest, passphrase)
        gist.push(crypto.encrypt(backup.encode(edit(backup.decode(opened.text))), passphrase, opened.salt))
    }

    private fun withRecipe(name: String): (BackupFile) -> BackupFile = { file ->
        file.copy(recipes = file.recipes + BackupRecipe(id = newId(), name = name, createdAt = 1, updatedAt = System.currentTimeMillis()))
    }

    private fun withoutRecipe(name: String): (BackupFile) -> BackupFile = { file ->
        val id = file.recipes.single { it.name == name }.id
        file.copy(
            recipes = file.recipes.filter { it.id != id },
            recipeIngredients = file.recipeIngredients.filter { it.recipeId != id },
            recipeTags = file.recipeTags.filter { it.recipeId != id },
            mealPlanEntries = file.mealPlanEntries.map { if (it.recipeId == id) it.copy(recipeId = null) else it },
        )
    }

    private fun saveLocally(name: String) = runBlocking { recipes.saveRecipe(Recipe(id = "", name = name)).getOrThrow() }

    @Test
    fun creatingAGistUploadsThisDevicesDataEncrypted() = runBlocking {
        assertNull(sync.createGist(token, passphrase))
        assertEquals(1, gist.versions.size)
        assertFalse("the gist must not hold plain text", gist.latest.contains("Pancakes"))
        assertEquals(localNames(), names(gistData()))
        val status = sync.status.value
        assertTrue(status.isSetUp)
        assertEquals(FakeGistApi.GIST_ID, status.gistId)
        assertNotNull(status.lastSyncedAt)
        assertNull(status.problem)
    }

    @Test
    fun startingTwiceAtOnceMakesOneGist() = runBlocking {
        val first = async { sync.createGist(token, passphrase) }
        val second = async { sync.createGist(token, passphrase) }
        assertNull(first.await())
        assertNull(second.await())
        assertEquals(1, gist.creates)
        assertEquals(FakeGistApi.GIST_ID, sync.status.value.gistId)
    }

    @Test
    fun anEditOnTheOtherDeviceArrives() = runBlocking {
        sync.createGist(token, passphrase)
        otherDevice(withRecipe("Chili"))
        assertNull(sync.syncNow())
        assertTrue("Chili" in localNames())
    }

    @Test
    fun editsOnBothDevicesBothSurvive() = runBlocking {
        sync.createGist(token, passphrase)
        otherDevice(withRecipe("Chili"))
        saveLocally("Tacos")
        assertNull(sync.syncNow())
        assertTrue(localNames().containsAll(listOf("Chili", "Tacos")))
        assertTrue(names(gistData()).containsAll(listOf("Chili", "Tacos")))
    }

    @Test
    fun aDeleteOnTheOtherDeviceArrives() = runBlocking {
        sync.createGist(token, passphrase)
        otherDevice(withoutRecipe("Easy Pancakes"))
        assertNull(sync.syncNow())
        assertFalse("Easy Pancakes" in localNames())
    }

    @Test
    fun anExpiredTokenIsReplacedAndTheBaseIsKept() = runBlocking {
        sync.createGist(token, passphrase)
        gist.acceptedToken = "the new token"
        assertEquals(SyncProblem.TOKEN_REFUSED, sync.syncNow())
        // A wrong new token is refused before it replaces anything.
        assertEquals(SyncProblem.TOKEN_REFUSED, sync.changeToken("a typo"))

        // Meanwhile the other device deleted a recipe: it arrives as a delete only if the base was kept.
        otherDevice(withoutRecipe("Easy Pancakes"))
        assertNull(sync.changeToken(" the new token "))
        assertFalse("Easy Pancakes" in localNames())
        assertNull(sync.status.value.problem)
        assertNull(sync.syncNow())
        assertEquals(1, gist.creates)
    }

    @Test
    fun whenNothingChangedNothingIsUploaded() = runBlocking {
        sync.createGist(token, passphrase)
        assertNull(sync.syncNow())
        assertNull(sync.syncNow())
        assertEquals(0, gist.updates)
    }

    @Test
    fun anUnexpectedErrorIsReportedNotThrownAndTheNextSyncFinishes() = runBlocking {
        sync.createGist(token, passphrase)
        saveLocally("Tacos")
        gist.beforeNextUpdate = { throw IllegalStateException("disk full") }
        assertEquals(SyncProblem.FAILED, sync.syncNow())
        assertFalse(sync.status.value.isSyncing)
        assertEquals(SyncProblem.FAILED, sync.status.value.problem)

        assertNull(sync.syncNow())
        assertTrue("Tacos" in names(gistData()))
        assertNull(sync.status.value.problem)
    }

    @Test
    fun anotherDeviceUploadingAtTheSameMomentIsMergedIn() = runBlocking {
        sync.createGist(token, passphrase)
        saveLocally("Tacos")
        gist.beforeNextUpdate = { otherDevice(withRecipe("Chili")) }
        assertNull(sync.syncNow())
        assertTrue(names(gistData()).containsAll(listOf("Chili", "Tacos")))
        assertTrue(localNames().containsAll(listOf("Chili", "Tacos")))
    }

    @Test
    fun connectingCombinesBothDataSets() = runBlocking {
        // Another device made the gist with one recipe of its own.
        val theirs = backup.snapshot().let { mine ->
            mine.copy(
                categories = emptyList(), aisles = emptyList(), units = emptyList(), tags = emptyList(), ingredients = emptyList(),
                recipes = emptyList(), recipeTags = emptyList(), recipeIngredients = emptyList(), mealPlanEntries = emptyList(),
                shoppingLists = emptyList(), shoppingItems = emptyList(), pantryItems = emptyList(), lastPrices = emptyList(),
            )
        }.let(withRecipe("Grandma's chili"))
        gist.create(token, crypto.encrypt(backup.encode(theirs), passphrase, crypto.newSalt()))
        val mine = localNames()

        assertNull(sync.connect(token, "https://gist.github.com/someone/${FakeGistApi.GIST_ID}", passphrase))
        assertEquals(mine + "Grandma's chili", localNames())
        assertEquals(mine + "Grandma's chili", names(gistData()))
    }

    @Test
    fun joiningWithTheSameSampleDataOnBothDevicesDoublesNothing() = runBlocking {
        // The other device loaded the same samples, a little later: the same recipe ids (made from
        // the names), but its own ids for ingredients, tags, ingredient rows and plan entries.
        val mine = backup.snapshot()
        val ingredientIds = mine.ingredients.associate { it.id to newId() }
        val tagIds = mine.tags.associate { it.id to newId() }
        val entryIds = mine.mealPlanEntries.associate { it.id to newId() }
        val theirs = mine.copy(
            tags = mine.tags.map { it.copy(id = tagIds.getValue(it.id)) },
            ingredients = mine.ingredients.map { it.copy(id = ingredientIds.getValue(it.id)) },
            recipes = mine.recipes.map { it.copy(createdAt = it.createdAt + 5_000, updatedAt = it.updatedAt + 5_000) },
            recipeTags = mine.recipeTags.map { it.copy(tagId = tagIds.getValue(it.tagId)) },
            recipeIngredients = mine.recipeIngredients.map { it.copy(id = newId(), ingredientId = ingredientIds.getValue(it.ingredientId)) },
            mealPlanEntries = mine.mealPlanEntries.map {
                it.copy(
                    id = entryIds.getValue(it.id),
                    leftoversFromEntryId = it.leftoversFromEntryId?.let(entryIds::getValue),
                    createdAt = it.createdAt + 5_000,
                    updatedAt = it.updatedAt + 5_000,
                )
            },
        )
        gist.create(token, crypto.encrypt(backup.encode(theirs), passphrase, crypto.newSalt()))

        assertNull(sync.connect(token, FakeGistApi.GIST_ID, passphrase))
        val after = backup.snapshot()
        assertEquals(mine.recipes.size, after.recipes.size)
        assertEquals(mine.recipeIngredients.size, after.recipeIngredients.size)
        assertEquals(mine.ingredients.size, after.ingredients.size)
        assertEquals(mine.tags.size, after.tags.size)
        assertEquals(mine.mealPlanEntries.size, after.mealPlanEntries.size)
        assertEquals(after.recipes.map { it.name }.sorted(), gistData().recipes.map { it.name }.sorted())
    }

    @Test
    fun aWrongPassphraseKeepsNothing() = runBlocking {
        gist.create(token, crypto.encrypt(backup.encode(backup.snapshot()), "the right one", crypto.newSalt()))
        assertEquals(SyncProblem.WRONG_PASSPHRASE, sync.connect(token, FakeGistApi.GIST_ID, "the wrong one"))
        assertFalse(sync.status.value.isSetUp)
    }

    @Test
    fun aRefusedTokenOrMissingGistIsReported() = runBlocking {
        assertEquals(SyncProblem.TOKEN_REFUSED, sync.createGist("bad-token", passphrase))
        assertFalse(sync.status.value.isSetUp)
        gist.create(token, crypto.encrypt(backup.encode(backup.snapshot()), passphrase, crypto.newSalt()))
        assertEquals(SyncProblem.GIST_NOT_FOUND, sync.connect(token, "not a gist", passphrase))
        assertEquals(SyncProblem.GIST_NOT_FOUND, sync.connect(token, "0123456789abcdef", passphrase))
    }

    @Test
    fun withNoConnectionNothingChangesAndTheProblemIsShown() = runBlocking {
        sync.createGist(token, passphrase)
        saveLocally("Tacos")
        gist.offline = true
        assertEquals(SyncProblem.NO_CONNECTION, sync.syncNow())
        assertEquals(SyncProblem.NO_CONNECTION, sync.status.value.problem)
        assertTrue("Tacos" in localNames())
        gist.offline = false
        assertNull(sync.syncNow())
        assertNull(sync.status.value.problem)
        assertTrue("Tacos" in names(gistData()))
    }

    @Test
    fun turningSyncOffForgetsTheSetupButKeepsTheData() = runBlocking {
        sync.createGist(token, passphrase)
        val before = localNames()
        sync.turnOff()
        assertFalse(sync.status.value.isSetUp)
        assertEquals(before, localNames())
        assertEquals(1, gist.versions.size)
    }
}
