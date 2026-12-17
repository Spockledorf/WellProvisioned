package com.spockledorf.wellprovisioned.data.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.content.edit
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Seals small secrets (the token and the passphrase) so they are never stored as plain text. */
internal interface SecretBox {
    fun seal(plain: String): String

    /** Null when the sealed text cannot be opened (for example the key was lost). */
    fun open(sealed: String): String?
}

/** AES-GCM with a key that never leaves the Android Keystore. */
internal class KeystoreSecretBox @Inject constructor() : SecretBox {

    override fun seal(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val sealed = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(sealed)
    }

    override fun open(sealed: String): String? = try {
        val bytes = Base64.getDecoder().decode(sealed)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "well-provisioned-sync"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val KEY_BITS = 256
    }
}

/** What sync needs to run. */
internal data class SyncConfig(val gistId: String, val token: String, val passphrase: String)

/**
 * Sync's own storage: the settings file `sync.xml` (excluded from Android backups, see
 * res/xml/backup_rules.xml) with the token and passphrase sealed by [SecretBox], and the base
 * (the data as last synced, docs/SYNC_SPEC.md) in the no-backup files folder.
 */
@Singleton
internal class SyncStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val box: SecretBox,
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val baseFile get() = File(context.noBackupFilesDir, BASE_FILE)

    val isSetUp: Boolean get() = prefs.contains(GIST_ID)
    val gistId: String? get() = prefs.getString(GIST_ID, null)

    /** Null when sync is off, or the sealed secrets can no longer be opened. */
    fun config(): SyncConfig? {
        val id = prefs.getString(GIST_ID, null) ?: return null
        val token = prefs.getString(TOKEN, null)?.let(box::open) ?: return null
        val passphrase = prefs.getString(PASSPHRASE, null)?.let(box::open) ?: return null
        return SyncConfig(id, token, passphrase)
    }

    /** Keeps a new setup; any base from an earlier one is forgotten (the next sync is a first sync). */
    fun save(config: SyncConfig) {
        baseFile.delete()
        prefs.edit {
            putString(GIST_ID, config.gistId)
            putString(TOKEN, box.seal(config.token))
            putString(PASSPHRASE, box.seal(config.passphrase))
            putBoolean(AUTO, true)
            remove(LAST_SYNCED)
            remove(LAST_PROBLEM)
        }
    }

    /** A new token for the same setup (the old one expired); unlike [save], the base stays. */
    fun replaceToken(token: String) {
        prefs.edit { putString(TOKEN, box.seal(token)) }
    }

    var autoSync: Boolean
        get() = prefs.getBoolean(AUTO, true)
        set(value) = prefs.edit { putBoolean(AUTO, value) }

    var lastSyncedAt: Long?
        get() = prefs.getLong(LAST_SYNCED, 0L).takeIf { it > 0 }
        set(value) = prefs.edit { if (value == null) remove(LAST_SYNCED) else putLong(LAST_SYNCED, value) }

    var lastProblem: SyncProblem?
        get() = prefs.getString(LAST_PROBLEM, null)?.let { name -> SyncProblem.entries.firstOrNull { it.name == name } }
        set(value) = prefs.edit { if (value == null) remove(LAST_PROBLEM) else putString(LAST_PROBLEM, value.name) }

    fun readBase(): BackupFile? = try {
        baseFile.takeIf { it.exists() }?.readText()?.let { json.decodeFromString(BackupFile.serializer(), it) }
    } catch (_: IOException) {
        null
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    fun writeBase(file: BackupFile) {
        val target = baseFile
        val temp = File(target.parentFile, "$BASE_FILE.tmp")
        temp.writeText(json.encodeToString(BackupFile.serializer(), file))
        if (!temp.renameTo(target)) {
            target.delete()
            temp.renameTo(target)
        }
    }

    /** Turns sync off on this device: secrets and base are deleted; the gist is left as it is. */
    fun clear() {
        prefs.edit { clear() }
        baseFile.delete()
    }

    private companion object {
        const val PREFS = "sync"
        const val BASE_FILE = "sync_base.json"
        const val GIST_ID = "gist_id"
        const val TOKEN = "token"
        const val PASSPHRASE = "passphrase"
        const val AUTO = "auto_sync"
        const val LAST_SYNCED = "last_synced_at"
        const val LAST_PROBLEM = "last_problem"
        val json = Json { ignoreUnknownKeys = true }
    }
}
