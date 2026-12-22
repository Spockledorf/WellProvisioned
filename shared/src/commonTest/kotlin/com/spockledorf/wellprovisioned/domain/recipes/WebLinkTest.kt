package com.spockledorf.wellprovisioned.domain.recipes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Which recipe sources open in the browser (M12); anything else stays plain text. */
class WebLinkTest {

    @Test
    fun webAddressesOpenAsTheyAre() {
        assertEquals("https://example.com/chili?x=1#top", webLink("https://example.com/chili?x=1#top"))
        assertEquals("http://example.com", webLink("  http://example.com\n"))
        assertEquals("HTTPS://Example.com/a", webLink("HTTPS://Example.com/a"))
    }

    @Test
    fun anAddressTypedWithoutHttpsOpensOverHttps() {
        assertEquals("https://www.example.com/chili", webLink("www.example.com/chili"))
    }

    @Test
    fun otherTextIsNotALink() {
        listOf(null, "", "  ", "Grandma's cookbook, p. 12", "https://", "https:///chili", "www.", "see https://example.com")
            .forEach { assertNull(webLink(it), "$it") }
    }

    @Test
    fun onlyWebAddressesOpen() {
        listOf("javascript:alert(1)", "file:///sdcard/a", "intent://x#Intent;end", "tel:123", "data:text/html,x", "https://example.com/a b", "https://exa\u0000mple.com")
            .forEach { assertNull(webLink(it), it) }
    }
}
