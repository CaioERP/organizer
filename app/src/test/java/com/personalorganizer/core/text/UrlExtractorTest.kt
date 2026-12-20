package com.personalorganizer.core.text

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UrlExtractorTest {
    @Test
    fun extractsUrlFromMiddleOfText() {
        assertEquals(
            "https://x.com/abc",
            extractUrl("olha isso https://x.com/abc muito bom"),
        )
    }

    @Test
    fun stripsTrailingPunctuation() {
        assertEquals(
            "https://a.com/b",
            extractUrl("(https://a.com/b)."),
        )
        assertEquals(
            "https://a.com/c",
            extractUrl("veja https://a.com/c, incrível!"),
        )
        assertEquals(
            "https://a.com/d",
            extractUrl("conhece https://a.com/d?"),
        )
    }

    @Test
    fun wwwBecomesHttps() {
        assertEquals(
            "https://www.youtube.com/watch?v=1",
            extractUrl("olha www.youtube.com/watch?v=1"),
        )
    }

    @Test
    fun noUrl_isNull() {
        assertNull(extractUrl("só um texto sem endereço nenhum"))
        assertNull(extractUrl("   "))
    }

    @Test
    fun domainOf_stripsWww() {
        assertEquals("youtube.com", domainOf("https://www.youtube.com/watch?v=1"))
        assertEquals("example.org", domainOf("http://example.org/artigo"))
    }

    @Test
    fun preservesBalancedParentheses() {
        assertEquals(
            "https://en.wikipedia.org/wiki/Foo_(bar)",
            extractUrl("https://en.wikipedia.org/wiki/Foo_(bar)"),
        )
        assertEquals(
            "https://en.wikipedia.org/wiki/Foo_(bar)",
            extractUrl("veja (https://en.wikipedia.org/wiki/Foo_(bar))."),
        )
    }
}
