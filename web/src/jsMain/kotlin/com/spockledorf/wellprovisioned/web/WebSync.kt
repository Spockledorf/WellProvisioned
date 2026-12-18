package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupCodec
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupSettings
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.sync.GistException
import com.spockledorf.wellprovisioned.domain.sync.GistFile
import com.spockledorf.wellprovisioned.domain.sync.GistIds
import com.spockledorf.wellprovisioned.domain.sync.GistSync
import com.spockledorf.wellprovisioned.domain.sync.SyncMerge
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem
import com.spockledorf.wellprovisioned.domain.sync.SyncSide
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Where sync stands, for the Sync screen. */
internal data class SyncStatus(
    val isSetUp: Boolean = false,
    val gistId: String? = null,
    val isSyncing: Boolean = false,
    val lastSyncedAt: Double? = null,
    val problem: SyncProblem? = null,
)

/**
 * The web app's data, kept whole in memory and in [KeyValues] as backup JSON (the same format the
 * gist holds), the base of the last sync, and the sync setup.
 */
internal class AppData(private val values: KeyValues) {
    private val writes = Mutex()

    var data: BackupFile = EMPTY
        private set

    suspend fun load() {
        data = (values.get(DATA) as String?)?.let { runCatching { BackupCodec.decode(it) }.getOrNull() } ?: EMPTY
    }

    val hasData: Boolean get() = data.recipes.isNotEmpty() || data.mealPlanEntries.isNotEmpty() || data.shoppingItems.isNotEmpty()

    /**
     * Makes [file] the data at once, then saves it, and [base] with it when given, in one write.
     * Writes take turns and each stores the data as it is by then, so the newest always wins.
     */
    suspend fun save(file: BackupFile, base: BackupFile? = null) {
        data = file
        writes.withLock {
            val entries = mutableMapOf<String, Any?>(DATA to BackupCodec.encode(data))
            if (base != null) entries[BASE] = BackupCodec.encode(base)
            values.putAll(entries)
        }
    }

    /**
     * A change made on this phone: [change] gets the data as it is now, so quick taps never undo
     * each other. False when it changed nothing.
     */
    suspend fun edit(change: (BackupFile) -> BackupFile): Boolean {
        val next = change(data)
        if (next == data) return false
        save(next)
        return true
    }

    suspend fun base(): BackupFile? = (values.get(BASE) as String?)?.let { runCatching { BackupCodec.decode(it) }.getOrNull() }

    suspend fun writeBase(file: BackupFile) = writes.withLock { values.putAll(mapOf(BASE to BackupCodec.encode(file))) }

    companion object {
        const val DATA = "data"
        const val BASE = "base"

        /** Before the first sync: no rows. The settings that sync are taken from the gist on a first sync. */
        val EMPTY = BackupFile(
            format = BackupCodec.FORMAT,
            schemaVersion = BackupCodec.SCHEMA_VERSION,
            exportedAt = 0,
            settings = BackupSettings("TODAY", listOf(MealSlot.BREAKFAST, MealSlot.LUNCH, MealSlot.DINNER), "US", "SYSTEM", null),
        )
    }
}

/** The gist and how to reach it. The passphrase is not kept: only the key made from it. */
internal class SyncSetup(val gistId: String, val token: String, val key: SyncKey)

/**
 * Sync on this phone (docs/SYNC_SPEC.md section 8), through the shared [GistSync]. One at a time;
 * every failure changes nothing and shows in [status].
 */
internal class WebSync(
    private val values: KeyValues,
    private val app: AppData,
    private val gists: Gists,
    private val now: () -> Double,
    private val onChange: (SyncStatus) -> Unit = {},
) {
    var status: SyncStatus = SyncStatus()
        private set

    private var setup: SyncSetup? = null

    suspend fun load() {
        val gistId = values.get(GIST_ID) as String?
        val token = values.get(TOKEN) as String?
        val key = values.get(KEY)
        val salt = values.get(SALT) as String?
        val iterations = (values.get(ITERATIONS) as Number?)?.toInt()
        setup = if (gistId != null && token != null && key != null && salt != null && iterations != null) {
            SyncSetup(gistId, token, SyncKey(key, salt, iterations))
        } else {
            null
        }
        status = SyncStatus(
            isSetUp = setup != null,
            gistId = gistId,
            lastSyncedAt = values.get(LAST_SYNCED) as Double?,
            problem = (values.get(PROBLEM) as String?)?.let { name -> SyncProblem.entries.firstOrNull { it.name == name } },
        )
        onChange(status)
    }

    /** Joins the gist an Android phone made (its id or link). Null on success. */
    suspend fun connect(token: String, gist: String, passphrase: String): SyncProblem? = attempt {
        val gistId = GistIds.parse(gist) ?: throw GistException(SyncProblem.GIST_NOT_FOUND)
        val trimmed = token.trim()
        val file = gists.read(trimmed, gistId)
        val content = file.content ?: throw GistException(SyncProblem.NOT_A_SYNC_FILE)
        val envelope = WebCrypto.envelope(content)
        val key = WebCrypto.deriveKey(passphrase, envelope.salt, envelope.iterations)
        val candidate = SyncSetup(gistId, trimmed, key)
        // Opening the file first proves the token, the gist and the passphrase before anything is kept.
        GistSync.open(Side(candidate), file)
        values.putAll(
            mapOf(GIST_ID to gistId, TOKEN to trimmed, KEY to key.key, SALT to key.salt, ITERATIONS to key.iterations, PROBLEM to null),
        )
        setup = candidate
        sync(candidate)
    }

    /** Syncs now; [quietWhenOffline] for the automatic sync on opening. Null on success. */
    suspend fun syncNow(quietWhenOffline: Boolean = false): SyncProblem? = attempt(quietWhenOffline) {
        sync(setup ?: throw GistException(SyncProblem.NEEDS_SETUP))
    }

    /** Forgets the gist, token and key on this phone. The data stays, and so does the gist. */
    suspend fun turnOff() {
        if (status.isSyncing) return
        values.putAll(listOf(GIST_ID, TOKEN, KEY, SALT, ITERATIONS, LAST_SYNCED, PROBLEM, AppData.BASE).associateWith { null })
        setup = null
        update(SyncStatus())
    }

    private suspend fun sync(setup: SyncSetup) {
        GistSync.sync(Side(setup))
        val at = now()
        values.putAll(mapOf(LAST_SYNCED to at, PROBLEM to null))
        update(status.copy(lastSyncedAt = at, problem = null))
    }

    private suspend fun attempt(quietWhenOffline: Boolean = false, block: suspend () -> Unit): SyncProblem? {
        if (status.isSyncing) return null
        update(status.copy(isSyncing = true))
        val problem = try {
            block()
            null
        } catch (e: GistException) {
            e.problem
        } catch (e: Throwable) {
            // Full storage, a bug: report it, never break the page. Nothing about the data is logged.
            console.warn("Sync failed: ${e::class.simpleName}")
            SyncProblem.FAILED
        }
        val quiet = quietWhenOffline && problem == SyncProblem.NO_CONNECTION
        if (problem != null && !quiet && setup != null) values.putAll(mapOf(PROBLEM to problem.name))
        update(
            status.copy(
                isSetUp = setup != null,
                gistId = setup?.gistId,
                isSyncing = false,
                problem = if (problem == null || quiet) status.problem.takeIf { quiet } else problem,
            ),
        )
        return problem
    }

    private fun update(new: SyncStatus) {
        status = new
        onChange(new)
    }

    /** This phone, as [GistSync] sees it. */
    private inner class Side(private val setup: SyncSetup) : SyncSide {
        override suspend fun read(version: String?): GistFile = gists.read(setup.token, setup.gistId, version)

        override suspend fun upload(content: String): GistFile = gists.update(setup.token, setup.gistId, content)

        override suspend fun decrypt(content: String): String = WebCrypto.decrypt(content, setup.key)

        override suspend fun encrypt(text: String): String = WebCrypto.encrypt(text, setup.key)

        override suspend fun snapshot(): BackupFile = app.data.copy(exportedAt = now().toLong())

        override suspend fun replaceIfUnchanged(expected: BackupFile, replacement: BackupFile): Boolean {
            if (SyncMerge.syncContent(app.data) != SyncMerge.syncContent(expected)) return false
            app.save(replacement.copy(settings = replacement.settings.copy(themeMode = app.data.settings.themeMode, unitPreference = app.data.settings.unitPreference)))
            return true
        }

        override suspend fun readBase(): BackupFile? = app.base()

        override suspend fun writeBase(file: BackupFile) = app.writeBase(file)
    }

    private companion object {
        const val GIST_ID = "sync.gistId"
        const val TOKEN = "sync.token"
        const val KEY = "sync.key"
        const val SALT = "sync.salt"
        const val ITERATIONS = "sync.iterations"
        const val LAST_SYNCED = "sync.lastSyncedAt"
        const val PROBLEM = "sync.problem"
    }
}
