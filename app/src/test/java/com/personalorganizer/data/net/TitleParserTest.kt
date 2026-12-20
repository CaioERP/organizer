package com.personalorganizer.data.net

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TitleParserTest {
    @Test
    fun prefersOgTitle() {
        val html = """
            <html><head>
              <title>Título genérico</title>
              <meta name="twitter:title" content="Título Twitter" />
              <meta property="og:title" content="Título OpenGraph" />
            </head></html>
        """.trimIndent()
        assertEquals("Título OpenGraph", parseTitle(html))
    }

    @Test
    fun fallsBackToTitleTag() {
        val html = """
            <html><head>
              <title>  Receita de pão  </title>
            </head><body><p>Oi</p></body></html>
        """.trimIndent()
        assertEquals("Receita de pão", parseTitle(html))
    }

    @Test
    fun decodesEntities() {
        val html = """
            <html><head>
              <title>Tom &amp; Jerry &#39;Clássico&#39; &quot;100&#37;&quot;</title>
            </head></html>
        """.trimIndent()
        assertEquals("Tom & Jerry 'Clássico' \"100%\"", parseTitle(html))
    }

    @Test
    fun emptyTitle_isNull() {
        assertNull(parseTitle("<html><head><title>   </title></head></html>"))
        assertNull(parseTitle("<html><body>sem título</body></html>"))
    }
}
