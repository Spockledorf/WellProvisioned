package com.spockledorf.wellprovisioned.domain.sync

import com.spockledorf.wellprovisioned.domain.backup.BackupCodec
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipe
import com.spockledorf.wellprovisioned.domain.backup.BackupSettings
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** docs/SYNC_SPEC.md section 8, step by step, with an in-memory gist and device (both apps run these steps). */
class GistSyncTest {

    private val settings = BackupSettings("TODAY", listOf(MealSlot.DINNER), "US", "SYSTEM", 6.0)
    private fun data(vararg recipes: BackupRecipe) =
        BackupFile(BackupCodec.FORMAT, BackupCodec.SCHEMA_VERSION, 0, settings, recipes = recipes.toList())
    private fun recipe(id: String, name: String = id, updatedAt: Long = 100) = BackupRecipe(id = id, name = name, createdAt = 1, updatedAt = updatedAt)

    /** The gist: every upload is a version, newest first in [GistFile.history], like GitHub. */
    private class Gist {
        val versions = mutableListOf<String>()
        var beforeNextUpload: (() -> Unit)? = null
        var ignoreUploads = false
        fun file(index: Int) = GistFile("aa11bb22cc33", (index downTo 0).map { "v$it" }, versions[index])
        fun push(data: BackupFile) {
            versions += SEAL + BackupCodec.encode(data)
        }
        fun latest(): BackupFile = BackupCodec.decode(versions.last().removePrefix(SEAL))
    }

    /** A device: its data, its base, and a gist it reaches. */
    private class Device(val gist: Gist, var data: BackupFile) : SyncSide {
        var base: BackupFile? = null
        var beforeNextReplace: (() -> Unit)? = null
        var uploads = 0

        override suspend fun read(version: String?): GistFile =
            gist.file(version?.removePrefix("v")?.toInt() ?: gist.versions.lastIndex)

        override suspend fun upload(content: String): GistFile {
            gist.beforeNextUpload?.also { gist.beforeNextUpload = null }?.invoke()
            uploads++
            if (!gist.ignoreUploads) gist.versions += content
            return gist.file(gist.versions.lastIndex)
        }

        override suspend fun decrypt(content: String): String =
            if (content.startsWith(SEAL)) content.removePrefix(SEAL) else throw GistException(SyncProblem.WRONG_PASSPHRASE)

        override suspend fun encrypt(text: String): String = SEAL + text

        override suspend fun snapshot(): BackupFile = data

        override suspend fun replaceIfUnchanged(expected: BackupFile, replacement: BackupFile): Boolean {
            beforeNextReplace?.also { beforeNextReplace = null }?.invoke()
            if (data != expected) return false
            data = replacement
            return true
        }

        override suspend fun readBase(): BackupFile? = base

        override suspend fun writeBase(file: BackupFile) {
            base = file
        }
    }

    private fun sync(device: Device) = runNow { GistSync.sync(device) }

    private fun names(file: BackupFile) = file.recipes.map { it.name }.sorted()

    @Test
    fun first_sync_joins_both_sides_and_uploads() {
        val gist = Gist().apply { push(data(recipe("a"))) }
        val phone = Device(gist, data(recipe("b")))
        sync(phone)
        assertEquals(listOf("a", "b"), names(phone.data))
        assertEquals(listOf("a", "b"), names(gist.latest()))
        assertEquals(listOf("a", "b"), names(phone.base!!))
    }

    @Test
    fun nothing_changed_uploads_nothing() {
        val gist = Gist().apply { push(data(recipe("a"))) }
        val phone = Device(gist, data(recipe("a")))
        sync(phone)
        sync(phone)
        assertEquals(0, phone.uploads)
        assertEquals(1, gist.versions.size)
    }

    @Test
    fun an_edit_on_the_other_device_comes_in_without_an_upload() {
        val gist = Gist().apply { push(data(recipe("a"))) }
        val phone = Device(gist, data(recipe("a")))
        sync(phone)
        gist.push(data(recipe("a", "Chili", updatedAt = 200)))
        sync(phone)
        assertEquals(listOf("Chili"), names(phone.data))
        assertEquals(0, phone.uploads)
    }

    @Test
    fun an_edit_made_during_the_sync_is_merged_not_lost() {
        val gist = Gist().apply { push(data(recipe("a"))) }
        val phone = Device(gist, data(recipe("b")))
        phone.beforeNextReplace = { phone.data = data(recipe("b"), recipe("c")) }
        sync(phone)
        assertEquals(listOf("a", "b", "c"), names(phone.data))
        assertEquals(listOf("a", "b", "c"), names(gist.latest()))
    }

    @Test
    fun another_device_uploading_at_the_same_moment_is_merged_in() {
        val gist = Gist().apply { push(data(recipe("a"))) }
        val phone = Device(gist, data(recipe("a")))
        sync(phone)
        phone.data = data(recipe("a"), recipe("mine"))
        gist.beforeNextUpload = { gist.push(data(recipe("a"), recipe("theirs"))) }
        sync(phone)
        assertEquals(listOf("a", "mine", "theirs"), names(phone.data))
        assertEquals(listOf("a", "mine", "theirs"), names(gist.latest()))
    }

    @Test
    fun an_upload_that_was_not_recorded_fails() {
        val gist = Gist().apply { push(data(recipe("a"))) }
        val phone = Device(gist, data(recipe("b")))
        gist.ignoreUploads = true
        assertEquals(SyncProblem.FAILED, assertFailsWith<GistException> { sync(phone) }.problem)
        assertNull(phone.base)
    }

    @Test
    fun a_file_that_does_not_open_changes_nothing() {
        val gist = Gist().apply { versions += "sealed with another passphrase" }
        val phone = Device(gist, data(recipe("b")))
        assertEquals(SyncProblem.WRONG_PASSPHRASE, assertFailsWith<GistException> { sync(phone) }.problem)
        assertEquals(listOf("b"), names(phone.data))
        assertNull(phone.base)
    }

    @Test
    fun a_file_from_a_newer_app_is_refused() {
        val gist = Gist().apply { push(data().copy(schemaVersion = BackupCodec.SCHEMA_VERSION + 1)) }
        val phone = Device(gist, data(recipe("b")))
        assertEquals(SyncProblem.NEWER_VERSION, assertFailsWith<GistException> { sync(phone) }.problem)
    }

    @Test
    fun a_gist_without_the_file_is_not_a_sync_file() {
        val phone = Device(Gist(), data())
        val empty = GistFile("aa11bb22cc33", listOf("v0"), null)
        assertEquals(SyncProblem.NOT_A_SYNC_FILE, assertFailsWith<GistException> { runNow { GistSync.open(phone, empty) } }.problem)
    }

    private companion object {
        const val SEAL = "sealed:"

        /** Runs a suspending block whose fakes never wait, so it finishes at once on every platform. */
        fun runNow(block: suspend () -> Unit) {
            var outcome: Result<Unit>? = null
            block.startCoroutine(Continuation(EmptyCoroutineContext) { outcome = it })
            (outcome ?: error("The block waited; these fakes never do")).getOrThrow()
        }
    }
}
