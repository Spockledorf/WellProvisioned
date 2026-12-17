package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.sync.GistException
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

/** Async tests: Node.js runs a returned promise to the end. */
@OptIn(DelicateCoroutinesApi::class)
internal fun runAsync(block: suspend () -> Unit) = GlobalScope.promise { block() }

/** Sync files both apps must open (docs/SYNC_SPEC.md section 9). 1,000 rounds, to keep tests fast. */
internal object Fixtures {
    const val PASSPHRASE = "correct horse battery staple"

    /** Made with Web Crypto; the Android app's SyncCryptoTest opens the same file. */
    const val WEB_MADE = """{"format":"well-provisioned-sync","version":1,"kdf":"PBKDF2-HMAC-SHA256","iterations":1000,""" +
        """"salt":"AAECAwQFBgcICQoLDA0ODw==","cipher":"AES-256-GCM","nonce":"ZGVmZ2hpamtsbW5v","compression":"gzip",""" +
        """"ciphertext":"+hrr7rB7BycZnf4Nq6O/GjprZkg94wr2Uc0y28qbaMuhATc7vKVTjNCwts3FBbos0pkUWLmaKxlJblKj3B+H2VhRv059BOb4FA4U""" +
        """+md9audPjt7VneKnu7uBPu5IWNNgeoLX6zzksS1SRQ=="}"""

    /** Made by the Android app's SyncCrypto (javax.crypto, GZIPOutputStream). */
    const val ANDROID_MADE = """{"format":"well-provisioned-sync","version":1,"kdf":"PBKDF2-HMAC-SHA256","iterations":1000,""" +
        """"salt":"Dw4NDAsKCQgHBgUEAwIBAA==","cipher":"AES-256-GCM","nonce":"VzhzYD+G8JpxotQX","compression":"gzip",""" +
        """"ciphertext":"RLqitFePmSjsggfQC4XwnAqjsjCeDMEkk4xg9zvhWRy8p28/mx6bd8s43eCotf7g7Pw4CYDLa1NY+hFGga8lvCsmh05XGR51ihIAUU717w96/EIjPqM4lb0="}"""
}

class WebCryptoTest {

    private suspend fun keyFor(file: String, passphrase: String = Fixtures.PASSPHRASE): SyncKey {
        val envelope = WebCrypto.envelope(file)
        return WebCrypto.deriveKey(passphrase, envelope.salt, envelope.iterations)
    }

    private suspend fun problem(block: suspend () -> Unit): SyncProblem {
        try {
            block()
        } catch (e: GistException) {
            return e.problem
        }
        error("No problem raised")
    }

    @Test
    fun opens_a_file_the_android_app_made() = runAsync {
        val text = WebCrypto.decrypt(Fixtures.ANDROID_MADE, keyFor(Fixtures.ANDROID_MADE))
        assertEquals("""{"made":"on Android","note":"Crème brûlée, ½ cup"}""", text)
    }

    @Test
    fun opens_the_web_made_file_android_also_opens() = runAsync {
        val text = WebCrypto.decrypt(Fixtures.WEB_MADE, keyFor(Fixtures.WEB_MADE))
        assertEquals("""{"format":"well-provisioned-backup","note":"Crème brûlée, ½ cup"}""", text)
    }

    @Test
    fun round_trip_with_a_new_nonce_each_time() = runAsync {
        val key = WebCrypto.deriveKey(Fixtures.PASSPHRASE, WebCrypto.newSalt(), 1000)
        val text = """{"recipes":["Crème brûlée"]}""".repeat(50)
        val first = WebCrypto.encrypt(text, key)
        val second = WebCrypto.encrypt(text, key)
        assertNotEquals(WebCrypto.envelope(first).nonce, WebCrypto.envelope(second).nonce)
        assertEquals(text, WebCrypto.decrypt(first, key))
        assertEquals(text, WebCrypto.decrypt(second, key))
        assertEquals(key.salt, WebCrypto.envelope(first).salt)
    }

    @Test
    fun a_wrong_passphrase_or_a_changed_file_is_refused() = runAsync {
        assertEquals(SyncProblem.WRONG_PASSPHRASE, problem { WebCrypto.decrypt(Fixtures.ANDROID_MADE, keyFor(Fixtures.ANDROID_MADE, "wrong")) })
        val tampered = Fixtures.ANDROID_MADE.replace("RLqitFeP", "RLqitFeQ")
        assertEquals(SyncProblem.WRONG_PASSPHRASE, problem { WebCrypto.decrypt(tampered, keyFor(Fixtures.ANDROID_MADE)) })
    }

    @Test
    fun what_is_not_a_sync_file() = runAsync {
        assertEquals(SyncProblem.NOT_A_SYNC_FILE, problem { WebCrypto.envelope("hello") })
        assertEquals(SyncProblem.NOT_A_SYNC_FILE, problem { WebCrypto.envelope("""{"format":"something-else"}""") })
        assertEquals(SyncProblem.NOT_A_SYNC_FILE, problem { WebCrypto.envelope(Fixtures.WEB_MADE.replace("\"iterations\":1000", "\"iterations\":1")) })
        assertEquals(SyncProblem.NOT_A_SYNC_FILE, problem { WebCrypto.envelope(Fixtures.WEB_MADE.replace("AAECAwQF", "AAEC!wQF")) })
        assertEquals(SyncProblem.NEWER_VERSION, problem { WebCrypto.envelope(Fixtures.WEB_MADE.replace("\"version\":1", "\"version\":2")) })
    }

    @Test
    fun a_file_with_another_salt_needs_the_passphrase_again() = runAsync {
        val otherKey = WebCrypto.deriveKey(Fixtures.PASSPHRASE, WebCrypto.newSalt(), 1000)
        assertEquals(SyncProblem.NEEDS_SETUP, problem { WebCrypto.decrypt(Fixtures.ANDROID_MADE, otherKey) })
    }

    @Test
    fun base64_is_strict_and_round_trips_every_byte() {
        val bytes = org.khronos.webgl.Uint8Array(256)
        for (i in 0 until 256) bytes.asDynamic()[i] = i
        val back = WebCrypto.unbase64(WebCrypto.base64(bytes))
        assertEquals(256, back.length)
        for (i in 0 until 256) assertEquals(i, (back.asDynamic()[i] as Number).toInt())
        assertFailsWith<GistException> { WebCrypto.unbase64("abc") }
        assertFailsWith<GistException> { WebCrypto.unbase64("ab c=") }
    }
}
