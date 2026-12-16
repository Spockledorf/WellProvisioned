package com.spockledorf.wellprovisioned.data.sync

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The file in the gist (docs/SYNC_SPEC.md section 9). */
@Serializable
internal data class SyncEnvelope(
    val format: String,
    val version: Int,
    val kdf: String,
    val iterations: Int,
    val salt: String,
    val cipher: String,
    val nonce: String,
    val compression: String,
    val ciphertext: String,
)

/** Why a sync file could not be opened. */
internal class SyncCryptoException(val reason: Reason) : Exception(reason.name) {
    enum class Reason {
        /** Not a Well Provisioned sync file, or a damaged one. */
        NOT_A_SYNC_FILE,

        /** Written by a newer version of the app. */
        NEWER_VERSION,

        /** The passphrase does not open it (or the file was changed). */
        WRONG_PASSPHRASE,
    }
}

/** What [SyncCrypto.decrypt] gives: the text, and the salt to keep using for this gist. */
internal class Decrypted(val text: String, val salt: ByteArray)

/**
 * Passphrase encryption of the sync file: PBKDF2-HMAC-SHA256 to an AES-256-GCM key, gzip inside.
 * Uses only the platform (`javax.crypto`); the web app uses the Web Crypto API for the same format.
 */
internal class SyncCrypto(
    private val iterations: Int = ITERATIONS,
    private val random: SecureRandom = SecureRandom(),
) {
    private var cache: Pair<Triple<Int, String, String>, SecretKey>? = null

    fun newSalt(): ByteArray = ByteArray(SALT_BYTES).also(random::nextBytes)

    fun encrypt(text: String, passphrase: String, salt: ByteArray): String {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(passphrase, salt, iterations), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(AAD)
        val sealed = cipher.doFinal(gzip(text.toByteArray(Charsets.UTF_8)))
        val envelope = SyncEnvelope(FORMAT, VERSION, KDF, iterations, b64(salt), CIPHER, b64(nonce), COMPRESSION, b64(sealed))
        return json.encodeToString(SyncEnvelope.serializer(), envelope)
    }

    fun decrypt(file: String, passphrase: String): Decrypted {
        val envelope = try {
            json.decodeFromString(SyncEnvelope.serializer(), file)
        } catch (_: SerializationException) {
            throw SyncCryptoException(SyncCryptoException.Reason.NOT_A_SYNC_FILE)
        } catch (_: IllegalArgumentException) {
            throw SyncCryptoException(SyncCryptoException.Reason.NOT_A_SYNC_FILE)
        }
        if (envelope.format != FORMAT) throw SyncCryptoException(SyncCryptoException.Reason.NOT_A_SYNC_FILE)
        if (envelope.version > VERSION) throw SyncCryptoException(SyncCryptoException.Reason.NEWER_VERSION)
        val known = envelope.kdf == KDF && envelope.cipher == CIPHER && envelope.compression == COMPRESSION &&
            envelope.iterations in MIN_ITERATIONS..MAX_ITERATIONS
        if (!known) throw SyncCryptoException(SyncCryptoException.Reason.NOT_A_SYNC_FILE)
        val salt = unb64(envelope.salt)
        val nonce = unb64(envelope.nonce)
        val sealed = unb64(envelope.ciphertext)
        if (salt.size != SALT_BYTES || nonce.size != NONCE_BYTES) throw SyncCryptoException(SyncCryptoException.Reason.NOT_A_SYNC_FILE)
        val plain = try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(passphrase, salt, envelope.iterations), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(AAD)
            cipher.doFinal(sealed)
        } catch (_: AEADBadTagException) {
            throw SyncCryptoException(SyncCryptoException.Reason.WRONG_PASSPHRASE)
        } catch (_: GeneralSecurityException) {
            throw SyncCryptoException(SyncCryptoException.Reason.NOT_A_SYNC_FILE)
        }
        return Decrypted(String(gunzip(plain), Charsets.UTF_8), salt)
    }

    /** Deriving the key is slow on purpose, so the last one is kept for the next upload. */
    private fun key(passphrase: String, salt: ByteArray, rounds: Int): SecretKey {
        val id = Triple(rounds, b64(salt), passphrase)
        cache?.let { (cachedId, key) -> if (cachedId == id) return key }
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, rounds, KEY_BITS)
        val bytes = try {
            SecretKeyFactory.getInstance(KDF_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return SecretKeySpec(bytes, "AES").also { cache = id to it }
    }

    private fun gzip(bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    /** Reads at most [MAX_PLAIN_BYTES], so a hostile file cannot fill the memory. */
    private fun gunzip(bytes: ByteArray): ByteArray = try {
        GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                if (out.size() > MAX_PLAIN_BYTES) throw SyncCryptoException(SyncCryptoException.Reason.NOT_A_SYNC_FILE)
            }
            out.toByteArray()
        }
    } catch (_: IOException) {
        throw SyncCryptoException(SyncCryptoException.Reason.NOT_A_SYNC_FILE)
    }

    private fun b64(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)

    private fun unb64(text: String): ByteArray = try {
        Base64.getDecoder().decode(text)
    } catch (_: IllegalArgumentException) {
        throw SyncCryptoException(SyncCryptoException.Reason.NOT_A_SYNC_FILE)
    }

    companion object {
        const val FORMAT = "well-provisioned-sync"
        const val VERSION = 1
        const val ITERATIONS = 600_000
        private const val MIN_ITERATIONS = 1_000
        private const val MAX_ITERATIONS = 10_000_000
        private const val KDF = "PBKDF2-HMAC-SHA256"
        private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val CIPHER = "AES-256-GCM"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val COMPRESSION = "gzip"
        private const val SALT_BYTES = 16
        private const val NONCE_BYTES = 12
        private const val KEY_BITS = 256
        private const val TAG_BITS = 128
        private const val BUFFER_BYTES = 16 * 1024
        private const val MAX_PLAIN_BYTES = 50 * 1024 * 1024
        private val AAD = "well-provisioned-sync/1".toByteArray(Charsets.US_ASCII)
        private val json = Json { ignoreUnknownKeys = true }
    }
}
