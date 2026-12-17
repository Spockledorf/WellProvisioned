package com.spockledorf.wellprovisioned.domain.sync

import com.spockledorf.wellprovisioned.domain.backup.BackupChecks
import com.spockledorf.wellprovisioned.domain.backup.BackupCodec
import com.spockledorf.wellprovisioned.domain.backup.BackupException
import com.spockledorf.wellprovisioned.domain.backup.BackupFile

/**
 * What one device gives a sync: its gist, its encryption and its data. The Android app backs it
 * with Room, `javax.crypto` and HttpURLConnection; the web app with IndexedDB, Web Crypto and fetch.
 * Every call throws [GistException] for a problem the user should see.
 */
public interface SyncSide {
    /** The gist's latest version, or the given [version]. */
    public suspend fun read(version: String? = null): GistFile

    /** Uploads [content] as the gist's new version. */
    public suspend fun upload(content: String): GistFile

    /** Opens a sync file to the backup JSON inside; remembers what [encrypt] needs (the salt). */
    public suspend fun decrypt(content: String): String

    /** Seals backup JSON into a sync file, with the salt of the file [decrypt] last opened. */
    public suspend fun encrypt(text: String): String

    /** This device's data now. */
    public suspend fun snapshot(): BackupFile

    /** Replaces the data with [replacement] only if it still equals [expected]; false when it changed meanwhile. */
    public suspend fun replaceIfUnchanged(expected: BackupFile, replacement: BackupFile): Boolean

    public suspend fun readBase(): BackupFile?

    public suspend fun writeBase(file: BackupFile)
}

/** One sync through the gist (docs/SYNC_SPEC.md section 8), the same on every device. */
public object GistSync {
    private const val MAX_ROUNDS = 4

    /** Downloads, merges, saves and uploads. Throws [GistException]; a failure changes nothing that is not merged. */
    public suspend fun sync(side: SyncSide) {
        var remoteGist = side.read()
        var remote = open(side, remoteGist)
        var base = side.readBase()
        repeat(MAX_ROUNDS) {
            val local = side.snapshot()
            val merged = SyncMerge.merge(base, local, remote)
            if (!BackupChecks.isConsistent(merged)) throw GistException(SyncProblem.FAILED)
            val content = SyncMerge.syncContent(merged)
            // Step 3: replace local data, unless it was edited meanwhile (then merge again).
            if (content != SyncMerge.syncContent(local) && !side.replaceIfUnchanged(local, merged)) return@repeat
            // Step 4: upload, unless the gist already holds exactly this.
            if (content != SyncMerge.syncContent(remote)) {
                val uploaded = side.upload(side.encrypt(BackupCodec.encode(merged)))
                // Our upload must be the newest version, or it was not recorded: stop, nothing is lost.
                if (uploaded.version == remoteGist.version) throw GistException(SyncProblem.FAILED)
                // Versions newer than the one we downloaded, other than ours, came from another device
                // uploading at the same moment: merge the newest of them in, against what we downloaded.
                // (GitHub lists the newest 30 versions; ours and the one downloaded seconds ago are among them.)
                val downloadedAt = uploaded.history.indexOf(remoteGist.version)
                if (downloadedAt > 1) {
                    base = remote
                    remote = open(side, side.read(uploaded.history[1]))
                    remoteGist = uploaded
                    return@repeat
                }
            }
            side.writeBase(merged)
            return
        }
        throw GistException(SyncProblem.FAILED)
    }

    /** Decrypts and checks a gist version's file. */
    public suspend fun open(side: SyncSide, gist: GistFile): BackupFile {
        val content = gist.content ?: throw GistException(SyncProblem.NOT_A_SYNC_FILE)
        val text = side.decrypt(content)
        return try {
            BackupCodec.decode(text)
        } catch (e: BackupException) {
            throw GistException(if (e.reason == BackupException.Reason.NEWER_VERSION) SyncProblem.NEWER_VERSION else SyncProblem.NOT_A_SYNC_FILE)
        }
    }
}
