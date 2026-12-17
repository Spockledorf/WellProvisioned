package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.sync.GistException
import com.spockledorf.wellprovisioned.domain.sync.SyncEnvelope
import com.spockledorf.wellprovisioned.domain.sync.SyncFormat
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem
import kotlinx.coroutines.await
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get
import org.khronos.webgl.set
import kotlin.js.Promise

/**
 * The key for one gist: derived once from the passphrase and the gist's salt, then kept as a
 * CryptoKey the page can use but cannot read back. The passphrase itself is never stored.
 */
internal class SyncKey(val key: dynamic, val salt: String, val iterations: Int)

/**
 * The sync file (docs/SYNC_SPEC.md section 9) with the Web Crypto API: the same format, checks and
 * problems as the Android app's SyncCrypto. Throws [GistException].
 */
internal object WebCrypto {
    private val subtle: dynamic get() = js("globalThis.crypto.subtle")
    private const val MAX_PLAIN_BYTES = 50 * 1024 * 1024

    /** A new random salt, base64, for a new gist. */
    fun newSalt(): String = base64(randomBytes(SyncFormat.SALT_BYTES))

    /** Slow on purpose (PBKDF2, 600,000 rounds): about 130 ms on an iPhone 12. */
    suspend fun deriveKey(passphrase: String, salt: String, iterations: Int = SyncFormat.ITERATIONS): SyncKey {
        val raw = subtle.importKey("raw", utf8(passphrase), "PBKDF2", false, arrayOf("deriveKey")).unsafeCast<Promise<dynamic>>().await()
        val params: dynamic = js("({})")
        params.name = "PBKDF2"
        params.salt = unbase64(salt)
        params.iterations = iterations
        params.hash = "SHA-256"
        val aes: dynamic = js("({})")
        aes.name = "AES-GCM"
        aes.length = SyncFormat.KEY_BITS
        val key = subtle.deriveKey(params, raw, aes, false, arrayOf("encrypt", "decrypt")).unsafeCast<Promise<dynamic>>().await()
        return SyncKey(key, salt, iterations)
    }

    /** Reads and checks a sync file's header: what [deriveKey] needs to open it. */
    fun envelope(file: String): SyncEnvelope {
        val envelope = try {
            SyncEnvelope.decode(file)
        } catch (_: Exception) {
            throw GistException(SyncProblem.NOT_A_SYNC_FILE)
        }
        if (envelope.format != SyncFormat.FORMAT) throw GistException(SyncProblem.NOT_A_SYNC_FILE)
        if (envelope.version > SyncFormat.VERSION) throw GistException(SyncProblem.NEWER_VERSION)
        val known = envelope.kdf == SyncFormat.KDF && envelope.cipher == SyncFormat.CIPHER &&
            envelope.compression == SyncFormat.COMPRESSION &&
            envelope.iterations in SyncFormat.MIN_ITERATIONS..SyncFormat.MAX_ITERATIONS
        if (!known) throw GistException(SyncProblem.NOT_A_SYNC_FILE)
        if (unbase64(envelope.salt).length != SyncFormat.SALT_BYTES || unbase64(envelope.nonce).length != SyncFormat.NONCE_BYTES) {
            throw GistException(SyncProblem.NOT_A_SYNC_FILE)
        }
        return envelope
    }

    suspend fun encrypt(text: String, key: SyncKey): String {
        val nonce = randomBytes(SyncFormat.NONCE_BYTES)
        val sealed = subtle.encrypt(gcm(nonce), key.key, gzip(utf8(text))).unsafeCast<Promise<ArrayBuffer>>().await()
        val envelope = SyncEnvelope(
            SyncFormat.FORMAT, SyncFormat.VERSION, SyncFormat.KDF, key.iterations, key.salt, SyncFormat.CIPHER,
            base64(nonce), SyncFormat.COMPRESSION, base64(Uint8Array(sealed)),
        )
        return SyncEnvelope.encode(envelope)
    }

    /**
     * Opens [file] with [key]. A file sealed with another salt or round count (the gist was made
     * again elsewhere) needs the passphrase again: [SyncProblem.NEEDS_SETUP].
     */
    suspend fun decrypt(file: String, key: SyncKey): String {
        val envelope = envelope(file)
        if (envelope.salt != key.salt || envelope.iterations != key.iterations) throw GistException(SyncProblem.NEEDS_SETUP)
        val plain = try {
            subtle.decrypt(gcm(unbase64(envelope.nonce)), key.key, unbase64(envelope.ciphertext)).unsafeCast<Promise<ArrayBuffer>>().await()
        } catch (_: Throwable) {
            // AES-GCM's tag check failed: another passphrase, or a changed file.
            throw GistException(SyncProblem.WRONG_PASSPHRASE)
        }
        return js("new TextDecoder()").decode(gunzip(Uint8Array(plain))) as String
    }

    private fun gcm(nonce: Uint8Array): dynamic {
        val params: dynamic = js("({})")
        params.name = "AES-GCM"
        params.iv = nonce
        params.additionalData = utf8(SyncFormat.AAD)
        params.tagLength = SyncFormat.TAG_BITS
        return params
    }

    private suspend fun gzip(bytes: Uint8Array): Uint8Array {
        val stream: dynamic = js("new Blob([bytes]).stream().pipeThrough(new CompressionStream('gzip'))")
        val buffer = js("new Response(stream)").arrayBuffer().unsafeCast<Promise<ArrayBuffer>>().await()
        return Uint8Array(buffer)
    }

    /** Reads at most [MAX_PLAIN_BYTES], so a hostile file cannot fill the memory. */
    private suspend fun gunzip(bytes: Uint8Array): Uint8Array {
        val chunks = mutableListOf<Uint8Array>()
        var total = 0
        try {
            val reader: dynamic = js("new Blob([bytes]).stream().pipeThrough(new DecompressionStream('gzip')).getReader()")
            while (true) {
                val part: dynamic = reader.read().unsafeCast<Promise<dynamic>>().await()
                if (part.done == true) break
                val chunk = part.value.unsafeCast<Uint8Array>()
                total += chunk.length
                if (total > MAX_PLAIN_BYTES) {
                    reader.cancel()
                    throw GistException(SyncProblem.NOT_A_SYNC_FILE)
                }
                chunks += chunk
            }
        } catch (e: GistException) {
            throw e
        } catch (_: Throwable) {
            throw GistException(SyncProblem.NOT_A_SYNC_FILE)
        }
        val out = Uint8Array(total)
        var at = 0
        chunks.forEach { out.set(it, at); at += it.length }
        return out
    }

    private fun randomBytes(count: Int): Uint8Array =
        js("globalThis.crypto").getRandomValues(Uint8Array(count)).unsafeCast<Uint8Array>()

    private fun utf8(text: String): Uint8Array = js("new TextEncoder()").encode(text).unsafeCast<Uint8Array>()

    fun base64(bytes: Uint8Array): String {
        val binary = StringBuilder(bytes.length)
        for (i in 0 until bytes.length) binary.append((bytes[i].toInt() and 0xFF).toChar())
        return js("btoa")(binary.toString()) as String
    }

    /** Strict like Java's decoder: anything but padded base64 is not a sync file. */
    fun unbase64(text: String): Uint8Array {
        if (!BASE64.matches(text)) throw GistException(SyncProblem.NOT_A_SYNC_FILE)
        val binary = js("atob")(text) as String
        val out = Uint8Array(binary.length)
        for (i in binary.indices) out[i] = binary[i].code.toByte()
        return out
    }

    private val BASE64 = Regex("^(?:[A-Za-z0-9+/]{4})*(?:[A-Za-z0-9+/]{2}==|[A-Za-z0-9+/]{3}=)?$")
}
