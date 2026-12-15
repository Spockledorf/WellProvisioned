package com.spockledorf.wellprovisioned.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HttpsRecipeFetcherTest {

    @Test
    fun linksAreFetchedOverHttpsOnly() {
        assertEquals("https://example.com/a?b=1", HttpsRecipeFetcher.toHttps("https://example.com/a?b=1").toString())
        assertEquals("https://example.com/soup", HttpsRecipeFetcher.toHttps("  http://example.com/soup ").toString())
        assertNull(HttpsRecipeFetcher.toHttps("ftp://example.com/x"))
        assertNull(HttpsRecipeFetcher.toHttps("file:///sdcard/recipe.html"))
        assertNull(HttpsRecipeFetcher.toHttps("example.com/soup"))
        assertNull(HttpsRecipeFetcher.toHttps("not a link"))
    }

    @Test
    fun aBadLinkMakesNoRequest() = kotlinx.coroutines.runBlocking {
        assertEquals(FetchResult.NotALink, HttpsRecipeFetcher().fetch("javascript:alert(1)"))
    }
}
