package com.spockledorf.wellprovisioned.domain.backup

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Why a restore was refused. Nothing is changed when it is. */
public class BackupException(public val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    public enum class Reason {
        /** Not JSON, or not a Well Provisioned backup. */
        NOT_A_BACKUP,

        /** Made by a newer version of the app. */
        NEWER_VERSION,

        /** A backup, but with broken or missing data (for example a link to a missing recipe). */
        DAMAGED,
    }
}

/**
 * The backup file as text (DATA_MODEL.md "Backup format"), shared by the Android app's backup and
 * sync and by the web app's sync, so both read and write exactly the same JSON.
 */
public object BackupCodec {
    public const val FORMAT: String = "well-provisioned-backup"

    /** Version of the file format (not the database). Older files stay readable. */
    /**
     * 2 since M7 (pantry), 3 since M8 (prices, tax), 4 since M12 (several items per meal, with
     * their order). Older files restore; newer ones are refused, so an app that knows only one
     * item per meal never syncs a gist that has several and drops the rest.
     */
    public const val SCHEMA_VERSION: Int = 4

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    public fun encode(file: BackupFile): String = json.encodeToString(BackupFile.serializer(), file)

    /** Parses and checks a backup or synced file; throws [BackupException] when it may not be used. */
    public fun decode(text: String): BackupFile {
        val file = try {
            json.decodeFromString(BackupFile.serializer(), text)
        } catch (e: SerializationException) {
            // Tell "not ours at all" from "ours but broken" by the format marker.
            val ours = text.contains("\"$FORMAT\"")
            throw BackupException(if (ours) BackupException.Reason.DAMAGED else BackupException.Reason.NOT_A_BACKUP, e)
        } catch (e: IllegalArgumentException) {
            throw BackupException(BackupException.Reason.NOT_A_BACKUP, e)
        }
        if (file.format != FORMAT) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
        if (file.schemaVersion > SCHEMA_VERSION) throw BackupException(BackupException.Reason.NEWER_VERSION)
        if (!BackupChecks.isConsistent(file)) throw BackupException(BackupException.Reason.DAMAGED)
        return file
    }
}
