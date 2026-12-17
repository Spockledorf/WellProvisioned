package com.spockledorf.wellprovisioned.data.sync

import android.util.Log
import com.spockledorf.wellprovisioned.data.backup.BackupManager
import com.spockledorf.wellprovisioned.di.ApplicationScope
import com.spockledorf.wellprovisioned.domain.backup.BackupChecks
import com.spockledorf.wellprovisioned.domain.backup.BackupException
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.sync.SyncMerge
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

/** Why a sync, or setting sync up, did not work. Nothing is changed when one of these happens. */
public enum class SyncProblem {
    NO_CONNECTION,
    TOKEN_REFUSED,
    GIST_NOT_FOUND,
    WRONG_PASSPHRASE,
    NOT_A_SYNC_FILE,
    NEWER_VERSION,

    /** This device can no longer open its stored token and passphrase: set sync up again. */
    NEEDS_SETUP,
    FAILED,
}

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
        var remoteGist = api.read(config.token, config.gistId)
        val opened = openRemote(remoteGist, config.passphrase)
        var remote = opened.second
        val salt = opened.first
        var base = store.readBase()
        repeat(MAX_ROUNDS) {
            val local = backup.snapshot()
            val merged = SyncMerge.merge(base, local, remote)
            if (!BackupChecks.isConsistent(merged)) throw GistException(SyncProblem.FAILED)
            val content = SyncMerge.syncContent(merged)
            // Step 3: replace local data, unless it was edited meanwhile (then merge again).
            if (content != SyncMerge.syncContent(local) && !backup.replaceIfUnchanged(local, merged)) return@repeat
            // Step 4: upload, unless the gist already holds exactly this.
            if (content != SyncMerge.syncContent(remote)) {
                val uploaded = api.update(config.token, config.gistId, crypto.encrypt(backup.encode(merged), config.passphrase, salt))
                // Our upload must be the newest version, or it was not recorded: stop, nothing is lost.
                if (uploaded.version == remoteGist.version) throw GistException(SyncProblem.FAILED)
                // Versions newer than the one we downloaded, other than ours, came from another device
                // uploading at the same moment: merge the newest of them in, against what we downloaded.
                // (GitHub lists the newest 30 versions; ours and the one downloaded seconds ago are among them.)
                val downloadedAt = uploaded.history.indexOf(remoteGist.version)
                if (downloadedAt > 1) {
                    base = remote
                    remote = openRemote(api.read(config.token, config.gistId, uploaded.history[1]), config.passphrase).second
                    remoteGist = uploaded
                    return@repeat
                }
            }
            store.writeBase(merged)
            succeeded()
            return
        }
        throw GistException(SyncProblem.FAILED)
    }

    /** Decrypts and checks the gist's file: its salt, and the data. */
    private fun openRemote(gist: GistFile, passphrase: String): Pair<ByteArray, BackupFile> {
        val content = gist.content ?: throw GistException(SyncProblem.NOT_A_SYNC_FILE)
        val opened = try {
            crypto.decrypt(content, passphrase)
        } catch (e: SyncCryptoException) {
            throw GistException(
                when (e.reason) {
                    SyncCryptoException.Reason.NOT_A_SYNC_FILE -> SyncProblem.NOT_A_SYNC_FILE
                    SyncCryptoException.Reason.NEWER_VERSION -> SyncProblem.NEWER_VERSION
                    SyncCryptoException.Reason.WRONG_PASSPHRASE -> SyncProblem.WRONG_PASSPHRASE
                },
            )
        }
        val data = try {
            backup.decode(opened.text)
        } catch (e: BackupException) {
            throw GistException(if (e.reason == BackupException.Reason.NEWER_VERSION) SyncProblem.NEWER_VERSION else SyncProblem.NOT_A_SYNC_FILE)
        }
        return opened.salt to data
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
        const val MAX_ROUNDS = 4
        const val AUTO_START_GAP_MS = 10_000L
    }
}
