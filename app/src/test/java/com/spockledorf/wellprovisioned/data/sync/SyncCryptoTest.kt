package com.spockledorf.wellprovisioned.data.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** docs/SYNC_SPEC.md section 9: the encrypted file in the gist. */
class SyncCryptoTest {

    private val crypto = SyncCrypto(iterations = 1_000)
    private val passphrase = "correct horse battery staple"

    /**
     * Made with the Web Crypto API and CompressionStream in Node.js (as the M11 web app will):
     * salt bytes 0..15, nonce bytes 100..111, 1,000 iterations. Android must open it.
     */
    private val webMadeFile = """{"format":"well-provisioned-sync","version":1,"kdf":"PBKDF2-HMAC-SHA256","iterations":1000,""" +
        """"salt":"AAECAwQFBgcICQoLDA0ODw==","cipher":"AES-256-GCM","nonce":"ZGVmZ2hpamtsbW5v","compression":"gzip",""" +
        """"ciphertext":"+hrr7rB7BycZnf4Nq6O/GjprZkg94wr2Uc0y28qbaMuhATc7vKVTjNCwts3FBbos0pkUWLmaKxlJblKj3B+H2VhRv059BOb4FA4U""" +
        """+md9audPjt7VneKnu7uBPu5IWNNgeoLX6zzksS1SRQ=="}"""

    private fun reason(block: () -> Unit): SyncCryptoException.Reason {
        try {
            block()
        } catch (e: SyncCryptoException) {
            return e.reason
        }
        fail("expected SyncCryptoException")
        error("unreachable")
    }

    @Test
    fun opensAFileMadeByTheWebCryptoApi() {
        val opened = crypto.decrypt(webMadeFile, passphrase)
        assertEquals("""{"format":"well-provisioned-backup","note":"Crème brûlée, ½ cup"}""", opened.text)
        assertArrayEquals(ByteArray(16) { it.toByte() }, opened.salt)
    }

    @Test
    fun roundTripKeepsTheSaltAndUsesANewNonceEachTime() {
        val salt = crypto.newSalt()
        val text = """{"recipes":["Crème brûlée"]}""".repeat(50)
        val first = crypto.encrypt(text, passphrase, salt)
        val second = crypto.encrypt(text, passphrase, salt)
        assertNotEquals(first, second)
        val opened = crypto.decrypt(first, passphrase)
        assertEquals(text, opened.text)
        assertArrayEquals(salt, opened.salt)
        assertEquals(text, crypto.decrypt(second, passphrase).text)
    }

    @Test
    fun theFileDoesNotContainThePlainText() {
        val file = crypto.encrypt("Grandma's secret chili", passphrase, crypto.newSalt())
        assertFalse(file.contains("chili"))
        assertTrue(file.contains("\"format\":\"well-provisioned-sync\""))
    }

    @Test
    fun aWrongPassphraseIsReportedAsSuch() {
        assertEquals(SyncCryptoException.Reason.WRONG_PASSPHRASE, reason { crypto.decrypt(webMadeFile, "Correct horse battery staple") })
    }

    @Test
    fun aChangedFileDoesNotOpen() {
        val tampered = webMadeFile.replace("+hrr7", "+hrr8")
        assertEquals(SyncCryptoException.Reason.WRONG_PASSPHRASE, reason { crypto.decrypt(tampered, passphrase) })
    }

    @Test
    fun otherFilesAreRecognised() {
        assertEquals(SyncCryptoException.Reason.NOT_A_SYNC_FILE, reason { crypto.decrypt("hello", passphrase) })
        assertEquals(SyncCryptoException.Reason.NOT_A_SYNC_FILE, reason { crypto.decrypt("""{"format":"something-else"}""", passphrase) })
        assertEquals(
            SyncCryptoException.Reason.NOT_A_SYNC_FILE,
            reason { crypto.decrypt(webMadeFile.replace("\"iterations\":1000", "\"iterations\":1"), passphrase) },
        )
        assertEquals(
            SyncCryptoException.Reason.NEWER_VERSION,
            reason { crypto.decrypt(webMadeFile.replace("\"version\":1", "\"version\":2"), passphrase) },
        )
    }
}
