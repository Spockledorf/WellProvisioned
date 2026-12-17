package com.spockledorf.wellprovisioned.data.sync

import android.util.Log
import com.spockledorf.wellprovisioned.data.backup.BackupManager
import com.spockledorf.wellprovisioned.di.ApplicationScope
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.sync.GistException
import com.spockledorf.wellprovisioned.domain.sync.GistFile
import com.spockledorf.wellprovisioned.domain.sync.GistIds
import com.spockledorf.wellprovisioned.domain.sync.GistSync
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem
import com.spockledorf.wellprovisioned.domain.sync.SyncSide
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What the Sync screen and the Settings row show. */
public data class SyncStatus(
    val isSetUp: Boolean = false,
    val gistId: String? = null,
    val autoSync: Boolean = true,
    val isSyncing: Boolean = false,
    val lastSyncedAt: Long? = null,
    val problem: SyncProblem? = null,
)

/**
 * Sync through one encrypted gist (docs/SYNC_SPEC.md section 8). One sync at a time; failures
 * change nothing and are shown in [status]. Sync only runs once the user has set it up.
 */
@Singleton
public class SyncManager @Inject internal constructor(
    private val backup: BackupManager,
    private val store: SyncStore,
    private val api: GistApi,
    private val crypto: SyncCrypto,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val state = MutableStateFlow(storedStatus())
    private var lastAutoStart = 0L

    public val status: StateFlow<SyncStatus> = state.asStateFlow()

    /** Creates a new secret gist holding this device's data. Null on success. */
    public suspend fun createGist(token: String, passphrase: String): SyncProblem? = attempt {
        // Already set up (a second tap waited its turn): one gist is enough.
        if (store.isSetUp) return@attempt
        val local = backup.snapshot()
        val content = crypto.encrypt(backup.encode(local), passphrase, crypto.newSalt())
        val gist = api.create(token.trim(), content)
        store.save(SyncConfig(gist.gistId, token.trim(), passphrase))
        store.writeBase(local)
        succeeded()
    }

    /** Connects to an existing gist (its id or link), then syncs. Null on success. */
    public suspend fun connect(token: String, gist: String, passphrase: String): SyncProblem? = attempt {
        val gistId = GistIds.parse(gist) ?: throw GistException(SyncProblem.GIST_NOT_FOUND)
        // Opening the file first proves the token, the gist and the passphrase before anything is kept.
        openRemote(api.read(token.trim(), gistId), passphrase)
        val config = SyncConfig(gistId, token.trim(), passphrase)
        store.save(config)
        sync(config)
    }

    /** Replaces the token (for example when it expired), then syncs. Null on success. */
    public suspend fun changeToken(token: String): SyncProblem? = attempt {
        val config = store.config() ?: throw GistException(SyncProblem.NEEDS_SETUP)
        val updated = config.copy(token = token.trim())
        // Reading the gist proves the new token before it replaces the old one.
        api.read(updated.token, updated.gistId)
        store.replaceToken(updated.token)
        sync(updated)
    }

    /** Syncs now. Null on success. */
    public suspend fun syncNow(): SyncProblem? = attempt { syncWithStoredSetup() }

    private suspend fun syncWithStoredSetup() {
        val config = store.config() ?: throw GistException(SyncProblem.NEEDS_SETUP)
        sync(config)
    }

    /** Syncs in the background when sync is on (app opened or left). Skips if one is running. */
    public fun syncInBackground(onStart: Boolean) {
        if (!store.isSetUp || !store.autoSync || mutex.isLocked) return
        val now = clock.millis()
        // Turning the screen stops and starts the app quickly; one sync is enough.
        if (onStart && now - lastAutoStart < AUTO_START_GAP_MS) return
        if (onStart) lastAutoStart = now
        // No connection in the background is normal (the next sync catches up), so it is not shown.
        scope.launch { attempt(quietWhenOffline = true) { syncWithStoredSetup() } }
    }

    public fun setAutoSync(on: Boolean) {
        store.autoSync = on
        state.update { it.copy(autoSync = on) }
    }

    /** Turns sync off on this device. The gist and all data stay as they are. */
    public suspend fun turnOff() {
        mutex.withLock { withContext(Dispatchers.IO) { store.clear() } }
        state.value = storedStatus()
    }

    private suspend fun sync(config: SyncConfig) {
        GistSync.sync(Side(config))
        succeeded()
    }

    /** Decrypts and checks the gist's file (proves the token, gist and passphrase on connecting). */
    private suspend fun openRemote(gist: GistFile, passphrase: String) {
        GistSync.open(Side(SyncConfig(gist.gistId, "", passphrase)), gist)
    }

    /** This device, as [GistSync] sees it: Room through [backup], [crypto], and the gist through [api]. */
    private inner class Side(private val config: SyncConfig) : SyncSide {
        private var salt: ByteArray? = null

        override suspend fun read(version: String?): GistFile = api.read(config.token, config.gistId, version)

        override suspend fun upload(content: String): GistFile = api.update(config.token, config.gistId, content)

        override suspend fun decrypt(content: String): String {
            val opened = try {
                crypto.decrypt(content, config.passphrase)
            } catch (e: SyncCryptoException) {
                throw GistException(
                    when (e.reason) {
                        SyncCryptoException.Reason.NOT_A_SYNC_FILE -> SyncProblem.NOT_A_SYNC_FILE
                        SyncCryptoException.Reason.NEWER_VERSION -> SyncProblem.NEWER_VERSION
                        SyncCryptoException.Reason.WRONG_PASSPHRASE -> SyncProblem.WRONG_PASSPHRASE
                    },
                )
            }
            // The first file opened gives the salt, kept for every upload of this sync (as before).
            if (salt == null) salt = opened.salt
            return opened.text
        }

        override suspend fun encrypt(text: String): String =
            crypto.encrypt(text, config.passphrase, salt ?: throw GistException(SyncProblem.FAILED))

        override suspend fun snapshot(): BackupFile = backup.snapshot()

        override suspend fun replaceIfUnchanged(expected: BackupFile, replacement: BackupFile): Boolean =
            backup.replaceIfUnchanged(expected, replacement)

        override suspend fun readBase(): BackupFile? = store.readBase()

        override suspend fun writeBase(file: BackupFile) = store.writeBase(file)
    }

    /**
     * Runs [block] alone and off the main thread, in the app's scope so that leaving a screen
     * cannot stop it halfway (a gist created but not kept), and records how it went.
     */
    private suspend fun attempt(quietWhenOffline: Boolean = false, block: suspend () -> Unit): SyncProblem? =
        scope.async {
            mutex.withLock {
                state.update { it.copy(isSyncing = true) }
                val problem = withContext(Dispatchers.IO) {
                    try {
                        block()
                        null
                    } catch (e: GistException) {
                        e.problem
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // A full disk, a database error, a bug: report it, never crash (a background
                        // sync has no caller to catch it). Only the type is logged; a message could
                        // hold data, and the token must never reach a log.
                        Log.w(TAG, "Sync failed: ${e.javaClass.name}")
                        SyncProblem.FAILED
                    }
                }
                val quiet = quietWhenOffline && problem == SyncProblem.NO_CONNECTION
                if (problem != null && !quiet && store.isSetUp) store.lastProblem = problem
                state.value = storedStatus().copy(problem = if (quiet) store.lastProblem else problem ?: store.lastProblem)
                problem
            }
        }.await()

    private fun succeeded() {
        store.lastSyncedAt = clock.millis()
        store.lastProblem = null
    }

    private fun storedStatus() = SyncStatus(
        isSetUp = store.isSetUp,
        gistId = store.gistId,
        autoSync = store.autoSync,
        isSyncing = false,
        lastSyncedAt = store.lastSyncedAt,
        problem = store.lastProblem,
    )

    private companion object {
        const val TAG = "WellProvisionedSync"
        const val AUTO_START_GAP_MS = 10_000L
    }
}
