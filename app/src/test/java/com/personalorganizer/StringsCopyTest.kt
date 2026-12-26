package com.personalorganizer

import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Varre `res/values/strings.xml`: textos em pt-BR sem jargão, sem emoji de interface. */
class StringsCopyTest {

    private data class Entry(val name: String, val value: String)

    private fun entries(): List<Entry> {
        val roots = listOf(File("app/src/main/res/values/strings.xml"), File("src/main/res/values/strings.xml"))
        val file = roots.firstOrNull { it.isFile }
            ?: error("Could not locate strings.xml from ${File(".").absolutePath}")
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val result = mutableListOf<Entry>()
        val strings = doc.getElementsByTagName("string")
        for (i in 0 until strings.length) {
            val e = strings.item(i) as Element
            result += Entry(e.getAttribute("name"), e.textContent)
        }
        val plurals = doc.getElementsByTagName("plurals")
        for (i in 0 until plurals.length) {
            val p = plurals.item(i) as Element
            val items = p.getElementsByTagName("item")
            for (j in 0 until items.length) {
                result += Entry("${p.getAttribute("name")}#${(items.item(j) as Element).getAttribute("quantity")}", items.item(j).textContent)
            }
        }
        return result
    }

    private fun values() = entries().associate { it.name to it.value }

    @Test
    fun noBannedPhrases() {
        val banned = listOf("por aqui ainda", "Configurações", "resgate", "Marcar como pausa", "Preencher")
        val offenders = entries().flatMap { entry ->
            banned.filter { it in entry.value }.map { "${entry.name}: \"${entry.value}\" contém \"$it\"" }
        }
        assertEquals(emptyList(), offenders)
    }

    @Test
    fun emptyStatesSayWhatToDo() {
        val all = entries().map { it.value }
        assertTrue("Sem tarefas. Toque em + para anotar a primeira." in all)
        assertTrue("Nenhuma data ainda. Aniversários aparecem aqui com contagem regressiva." in all)
    }

    @Test
    fun recordAlwaysUsesTheSameFormat() {
        val format = Regex("""^Recorde: %(\d\$)?d dias$""")
        val offenders = entries()
            // O selo de uma série (recorde de carga, repetições...), a linha da Evolução e o título do resumo não são a sequência de dias.
            .filter {
                it.value.contains("recorde", ignoreCase = true) &&
                    it.name !in setOf("session_record_badge", "summary_records_title", "evolution_row_supporting")
            }
            .filterNot { format.matches(it.value) }
            .map { "${it.name}: \"${it.value}\"" }
        assertEquals(emptyList(), offenders)
    }

    @Test
    fun noFlameOrCheckGlyphsInUiStrings() {
        val offenders = entries()
            .filter { "🔥" in it.value || "✓" in it.value }
            .map { "${it.name}: \"${it.value}\"" }
        assertEquals(emptyList(), offenders)
    }

    @Test
    fun widgetDoneLabelHasNoGlyph() {
        assertEquals("Feito", values().getValue("widget_checkin_done"))
    }
}
