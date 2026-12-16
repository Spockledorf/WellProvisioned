package com.spockledorf.wellprovisioned.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Reading the Gist API's answers, and gist ids typed or pasted by the user. */
class GistJsonTest {

    private fun gist(file: String = """"well-provisioned-sync.json": {"filename": "well-provisioned-sync.json", "truncated": false, "content": "{\"format\":\"well-provisioned-sync\"}", "raw_url": "https://gist.githubusercontent.com/someone/aa5a315d61ae9438b18d/raw/57a7/well-provisioned-sync.json"}""") =
        """
        {
          "url": "https://api.github.com/gists/aa5a315d61ae9438b18d",
          "id": "aa5a315d61ae9438b18d",
          "public": false,
          "files": { $file },
          "history": [
            {"version": "57a7f021a713b1c5a6a199b54cc514735d2d462f", "committed_at": "2026-12-16T02:15:15Z"},
            {"version": "1a2b3c4d5e6f1a2b3c4d5e6f1a2b3c4d5e6f1a2b", "committed_at": "2026-12-15T02:15:15Z"}
          ],
          "truncated": false
        }
        """.trimIndent()

    private fun problem(block: () -> Unit): SyncProblem? = try {
        block()
        null
    } catch (e: GistException) {
        e.problem
    }

    @Test
    fun readsTheFileAndTheVersions() {
        val parsed = GistJson.parse(gist())
        assertEquals("aa5a315d61ae9438b18d", parsed.file.gistId)
        assertEquals("57a7f021a713b1c5a6a199b54cc514735d2d462f", parsed.file.version)
        assertEquals(2, parsed.file.history.size)
        assertEquals("""{"format":"well-provisioned-sync"}""", parsed.file.content)
        assertNull(parsed.truncatedRawUrl)
    }

    @Test
    fun aTruncatedFileIsReadFromItsRawUrl() {
        val parsed = GistJson.parse(
            gist(""""well-provisioned-sync.json": {"truncated": true, "content": "{\"format\":", "raw_url": "https://gist.githubusercontent.com/someone/raw/x"}"""),
        )
        assertEquals("https://gist.githubusercontent.com/someone/raw/x", parsed.truncatedRawUrl)
    }

    @Test
    fun aGistWithoutTheSyncFileHasNoContent() {
        assertNull(GistJson.parse(gist(""""notes.txt": {"content": "hello"}""")).file.content)
    }

    @Test
    fun anythingElseIsAFailure() {
        assertEquals(SyncProblem.FAILED, problem { GistJson.parse("<html>Service unavailable</html>") })
        assertEquals(SyncProblem.FAILED, problem { GistJson.parse("""{"message": "Not Found"}""") })
    }

    @Test
    fun gistIdsFromIdsAndLinks() {
        assertEquals("aa5a315d61ae9438b18d", GistIds.parse("aa5a315d61ae9438b18d"))
        assertEquals("aa5a315d61ae9438b18d", GistIds.parse("  AA5A315D61AE9438B18D "))
        assertEquals("aa5a315d61ae9438b18d", GistIds.parse("https://gist.github.com/someone/aa5a315d61ae9438b18d"))
        assertEquals("aa5a315d61ae9438b18d", GistIds.parse("https://gist.github.com/someone/aa5a315d61ae9438b18d/"))
        assertEquals("aa5a315d61ae9438b18d", GistIds.parse("https://gist.github.com/aa5a315d61ae9438b18d#file-x"))
        assertEquals("aa5a315d61ae9438b18d", GistIds.parse("aa5a 315d 61ae\n9438 b18d"))
        assertEquals("aa5a 315d 61ae 9438 b18d", GistIds.grouped("aa5a315d61ae9438b18d"))
        assertEquals("aa5a315d61ae9438b18d", GistIds.parse(GistIds.grouped("aa5a315d61ae9438b18d")))
        assertNull(GistIds.parse("my gist"))
        assertNull(GistIds.parse("https://example.com/../etc"))
        assertNull(GistIds.parse(""))
    }

    private fun answer(code: Int, vararg headers: Pair<String, String>): SyncProblem {
        val map = headers.toMap()
        return GistJson.problemFor(code) { map[it] }
    }

    @Test
    fun anUnsuccessfulAnswerSaysWhatWentWrong() {
        assertEquals(SyncProblem.TOKEN_REFUSED, answer(401))
        assertEquals(SyncProblem.TOKEN_REFUSED, answer(403))
        assertEquals(SyncProblem.GIST_NOT_FOUND, answer(404))
        assertEquals(SyncProblem.FAILED, answer(500))
        assertEquals(SyncProblem.FAILED, answer(422))
    }

    @Test
    fun aClassicTokenWithoutTheGistScopeIsARefusedTokenNotAMissingGist() {
        assertEquals(SyncProblem.TOKEN_REFUSED, answer(404, "x-oauth-scopes" to "repo, user"))
        assertEquals(SyncProblem.TOKEN_REFUSED, answer(404, "x-oauth-scopes" to ""))
        assertEquals(SyncProblem.GIST_NOT_FOUND, answer(404, "x-oauth-scopes" to "gist"))
        assertEquals(SyncProblem.GIST_NOT_FOUND, answer(404, "x-oauth-scopes" to "repo, gist"))
    }

    @Test
    fun githubsRateLimitsAreNotARefusedToken() {
        assertEquals(SyncProblem.FAILED, answer(403, "x-ratelimit-remaining" to "0"))
        assertEquals(SyncProblem.FAILED, answer(403, "retry-after" to "60"))
        assertEquals(SyncProblem.FAILED, answer(429))
    }
}
