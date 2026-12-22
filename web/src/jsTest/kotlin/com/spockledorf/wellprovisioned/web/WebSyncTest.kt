package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupCodec
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupPlanEntry
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipe
import com.spockledorf.wellprovisioned.domain.backup.BackupSettings
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingItem
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingList
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.sync.GistException
import com.spockledorf.wellprovisioned.domain.sync.GistFile
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Joining and syncing on the phone, with real Web Crypto and an in-memory gist. */
class WebSyncTest {

    private class FakeGists : Gists {
        val versions = mutableListOf<String>()
        var offline = false

        private fun file(index: Int) = GistFile(GIST_ID, (index downTo 0).map { (it + 1).toString(16).padStart(40, '0') }, versions[index])

        private fun check(token: String, gistId: String) {
            if (offline) throw GistException(SyncProblem.NO_CONNECTION)
            if (token != TOKEN) throw GistException(SyncProblem.TOKEN_REFUSED)
            if (gistId != GIST_ID || versions.isEmpty()) throw GistException(SyncProblem.GIST_NOT_FOUND)
        }

        override suspend fun create(token: String, content: String): GistFile = error("not used")

        override suspend fun read(token: String, gistId: String, version: String?): GistFile {
            check(token, gistId)
            val index = version?.let { v -> versions.indices.first { file(it).version == v } } ?: versions.lastIndex
            return file(index)
        }

        override suspend fun update(token: String, gistId: String, content: String): GistFile {
            check(token, gistId)
            versions += content
            return file(versions.lastIndex)
        }
    }

    private val settings = BackupSettings("MONDAY", listOf(MealSlot.DINNER), "METRIC", "DARK", 7.0)
    private fun data(vararg names: String) = BackupFile(
        BackupCodec.FORMAT, BackupCodec.SCHEMA_VERSION, 0, settings,
        recipes = names.map { BackupRecipe(id = it, name = it, createdAt = 1, updatedAt = 100) },
    )

    private val values = MemoryValues()
    private val app = AppData(values)
    private val gists = FakeGists()
    private val sync = WebSync(values, app, gists, now = { 1_000.0 })
    private lateinit var androidKey: SyncKey

    /** What the Android phone uploaded: its data, sealed with the passphrase (1,000 rounds for speed). */
    private suspend fun androidUploads(data: BackupFile) {
        if (!::androidKey.isInitialized) androidKey = WebCrypto.deriveKey(Fixtures.PASSPHRASE, WebCrypto.newSalt(), 1000)
        gists.versions += WebCrypto.encrypt(BackupCodec.encode(data), androidKey)
    }

    private suspend fun gistData(): BackupFile = BackupCodec.decode(WebCrypto.decrypt(gists.versions.last(), androidKey))

    @Test
    fun joining_brings_in_the_android_data_and_keeps_no_passphrase() = runAsync {
        androidUploads(data("Chili", "Pancakes"))
        assertNull(sync.connect(" $TOKEN ", "https://gist.github.com/someone/$GIST_ID", Fixtures.PASSPHRASE))
        assertEquals(listOf("Chili", "Pancakes"), app.data.recipes.map { it.name })
        // Synced settings come from the gist on a first sync; theme and units stay this phone's.
        assertEquals("MONDAY", app.data.settings.weekStart)
        assertEquals("SYSTEM", app.data.settings.themeMode)
        assertNotNull(app.base())
        assertTrue(sync.status.isSetUp)
        assertEquals(1_000.0, sync.status.lastSyncedAt)
        assertEquals(1, gists.versions.size, "nothing new to upload")
        assertFalse(values.values.values.any { it == Fixtures.PASSPHRASE }, "the passphrase is not stored")
        assertEquals(TOKEN, values.values["sync.token"])
    }

    @Test
    fun the_data_survives_a_reload() = runAsync {
        androidUploads(data("Chili"))
        sync.connect(TOKEN, GIST_ID, Fixtures.PASSPHRASE)
        val again = AppData(values).also { it.load() }
        val syncAgain = WebSync(values, again, gists, now = { 2_000.0 }).also { it.load() }
        assertEquals(listOf("Chili"), again.data.recipes.map { it.name })
        assertTrue(syncAgain.status.isSetUp)
        androidUploads(data("Chili", "Soup"))
        assertNull(syncAgain.syncNow())
        assertEquals(listOf("Chili", "Soup"), again.data.recipes.map { it.name })
    }

    @Test
    fun a_wrong_passphrase_keeps_nothing() = runAsync {
        androidUploads(data("Chili"))
        assertEquals(SyncProblem.WRONG_PASSPHRASE, sync.connect(TOKEN, GIST_ID, "not it"))
        assertFalse(sync.status.isSetUp)
        assertTrue(values.values.keys.none { it.startsWith("sync.") })
        assertTrue(app.data.recipes.isEmpty())
    }

    @Test
    fun a_bad_token_or_gist_is_reported() = runAsync {
        androidUploads(data("Chili"))
        assertEquals(SyncProblem.TOKEN_REFUSED, sync.connect("other", GIST_ID, Fixtures.PASSPHRASE))
        assertEquals(SyncProblem.GIST_NOT_FOUND, sync.connect(TOKEN, "not a gist", Fixtures.PASSPHRASE))
        assertEquals(SyncProblem.GIST_NOT_FOUND, sync.connect(TOKEN, "ffff0000ffff0000", Fixtures.PASSPHRASE))
    }

    @Test
    fun offline_in_the_background_is_quiet() = runAsync {
        androidUploads(data("Chili"))
        sync.connect(TOKEN, GIST_ID, Fixtures.PASSPHRASE)
        gists.offline = true
        assertEquals(SyncProblem.NO_CONNECTION, sync.syncNow(quietWhenOffline = true))
        assertNull(sync.status.problem)
        assertEquals(SyncProblem.NO_CONNECTION, sync.syncNow())
        assertEquals(SyncProblem.NO_CONNECTION, sync.status.problem)
    }

    @Test
    fun data_the_phone_has_is_uploaded_for_android() = runAsync {
        androidUploads(data("Chili"))
        // Data already on this phone (as after turning sync off and joining again) is joined, not lost.
        app.save(data("Soup"))
        assertNull(sync.connect(TOKEN, GIST_ID, Fixtures.PASSPHRASE))
        assertEquals(listOf("Chili", "Soup"), gistData().recipes.map { it.name }.sorted())
        assertEquals(2, gists.versions.size)
    }

    @Test
    fun turning_off_forgets_the_setup_but_keeps_the_data() = runAsync {
        androidUploads(data("Chili"))
        sync.connect(TOKEN, GIST_ID, Fixtures.PASSPHRASE)
        sync.turnOff()
        assertFalse(sync.status.isSetUp)
        assertTrue(values.values.keys.none { it.startsWith("sync.") })
        assertNull(app.base())
        assertEquals(listOf("Chili"), app.data.recipes.map { it.name })
        assertEquals(SyncProblem.NEEDS_SETUP, sync.syncNow())
    }

    @Test
    fun ticks_on_the_phone_and_on_android_both_reach_the_gist() = runAsync {
        fun item(id: String) = BackupShoppingItem(id = id, listId = "list", key = id, displayName = id, status = ShoppingStatus.NEED, createdAt = 1, updatedAt = 1)
        val list = data("Chili").copy(
            shoppingLists = listOf(BackupShoppingList("list", "2026-12-14", "2026-12-20", 1)),
            shoppingItems = listOf(item("milk"), item("eggs")),
        )
        androidUploads(list)
        sync.connect(TOKEN, GIST_ID, Fixtures.PASSPHRASE)
        // In the store: milk ticked on the phone, eggs on Android at the same time.
        app.edit { Edits.toggleBought(it, "milk", 50) }
        androidUploads(list.copy(shoppingItems = listOf(item("milk"), item("eggs").copy(status = ShoppingStatus.BOUGHT, updatedAt = 60))))
        assertNull(sync.syncNow())
        val bought = { file: BackupFile -> file.shoppingItems.filter { it.status == ShoppingStatus.BOUGHT }.map { it.id }.sorted() }
        assertEquals(listOf("eggs", "milk"), bought(gistData()))
        assertEquals(listOf("eggs", "milk"), bought(app.data))
    }

    @Test
    fun meals_planned_on_the_phone_and_on_android_both_reach_the_gist() = runAsync {
        androidUploads(data("Chili", "Soup"))
        sync.connect(TOKEN, GIST_ID, Fixtures.PASSPHRASE)
        app.edit { Edits.saveItem(it, "2026-12-15", MealSlot.DINNER, null, Edits.Meal(MealEntryType.RECIPE, recipeId = "Soup"), now = 50) }
        androidUploads(
            data("Chili", "Soup").copy(
                mealPlanEntries = listOf(BackupPlanEntry("a1", "2026-12-16", MealSlot.DINNER, MealEntryType.NOTE, text = "Tacos", createdAt = 60, updatedAt = 60)),
            ),
        )
        assertNull(sync.syncNow())
        val planned = { file: BackupFile -> file.mealPlanEntries.map { "${it.date} ${it.recipeId ?: it.text}" }.sorted() }
        assertEquals(listOf("2026-12-15 Soup", "2026-12-16 Tacos"), planned(gistData()))
        assertEquals(planned(gistData()), planned(app.data))
    }

    private companion object {
        const val GIST_ID = "aa11bb22cc33dd44ee55"
        const val TOKEN = "test-token"
    }
}
