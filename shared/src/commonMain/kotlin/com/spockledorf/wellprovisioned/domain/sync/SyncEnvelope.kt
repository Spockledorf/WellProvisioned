package com.spockledorf.wellprovisioned.domain.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The file in the gist (docs/SYNC_SPEC.md section 9): the backup file, gzipped and encrypted with a
 * passphrase key. The Android app encrypts with javax.crypto, the web app with Web Crypto; both use
 * this envelope and [SyncFormat].
 */
@Serializable
public data class SyncEnvelope(
    val format: String,
    val version: Int,
    val kdf: String,
    val iterations: Int,
    val salt: String,
    val cipher: String,
    val nonce: String,
    val compression: String,
    val ciphertext: String,
) {
    public companion object {
        private val json = Json { ignoreUnknownKeys = true }

        public fun encode(envelope: SyncEnvelope): String = json.encodeToString(serializer(), envelope)

        /** Throws kotlinx.serialization's SerializationException or IllegalArgumentException if it is not one. */
        public fun decode(text: String): SyncEnvelope = json.decodeFromString(serializer(), text)
    }
}

/** The sync file's fixed parameters. Changing one needs a new [VERSION]. */
public object SyncFormat {
    public const val FORMAT: String = "well-provisioned-sync"

    /** The file's name in the gist. */
    public const val FILE_NAME: String = "well-provisioned-sync.json"
    public const val VERSION: Int = 1
    public const val ITERATIONS: Int = 600_000
    public const val MIN_ITERATIONS: Int = 1_000
    public const val MAX_ITERATIONS: Int = 10_000_000
    public const val KDF: String = "PBKDF2-HMAC-SHA256"
    public const val CIPHER: String = "AES-256-GCM"
    public const val COMPRESSION: String = "gzip"
    public const val SALT_BYTES: Int = 16
    public const val NONCE_BYTES: Int = 12
    public const val KEY_BITS: Int = 256
    public const val TAG_BITS: Int = 128

    /** Additional authenticated data: binds the ciphertext to this format. ASCII. */
    public const val AAD: String = "well-provisioned-sync/1"
}
