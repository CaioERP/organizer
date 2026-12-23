package com.personalorganizer.data.catalog

import kotlin.test.assertNull
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.GoalDirection
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CatalogTest {
    @Test
    fun catalog_has19Templates() {
        assertEquals(19, Catalog.all.size)
    }

    @Test
    fun keysAreUnique() {
        assertEquals(Catalog.all.size, Catalog.all.map { it.key }.toSet().size)
    }

    @Test
    fun groupsHaveExpectedCounts() {
        assertEquals(7, Catalog.all.count { it.group == CatalogGroup.BODY })
        assertEquals(6, Catalog.all.count { it.group == CatalogGroup.MIND })
        assertEquals(6, Catalog.all.count { it.group == CatalogGroup.ROUTINE })
    }

    @Test
    fun agua_isMl2000AtLeastWithSteps() {
        val agua = assertNotNull(Catalog.byKey("agua"))
        assertEquals(
            CategoryConfig.Number("ml", 2000.0, GoalDirection.AT_LEAST, listOf(250.0, 500.0)),
            agua.config,
        )
    }

    @Test
    fun tempoTela_isAtMost3() {
        val tela = assertNotNull(Catalog.byKey("tempo_tela"))
        assertEquals(
            CategoryConfig.Number("h", 3.0, GoalDirection.AT_MOST, listOf(0.5, 1.0)),
            tela.config,
        )
    }

    @Test
    fun humor_labelsInOrder() {
        val humor = assertNotNull(Catalog.byKey("humor"))
        assertEquals(
            CategoryConfig.Scale(listOf("Péssimo", "Ruim", "Normal", "Bem", "Ótimo")),
            humor.config,
        )
    }

    @Test
    fun defaultSelection_existsInCatalog() {
        assertEquals(setOf("humor", "resumo", "agua", "exercicio"), Catalog.defaultSelection)
        for (key in Catalog.defaultSelection) {
            assertTrue(Catalog.byKey(key) != null, "Missing key $key")
        }
    }


    @Test
    fun noteLabelFor_returnsLabelsForThreeCategories() {
        assertEquals("Cardápio do dia", Catalog.noteLabelFor("alimentacao"))
        assertEquals("Com quem?", Catalog.noteLabelFor("social"))
        assertEquals("Com o quê?", Catalog.noteLabelFor("gastos"))
        assertNull(Catalog.noteLabelFor("agua"))
        assertNull(Catalog.noteLabelFor(null))
    }


    @Test
    fun daySummary_isLastInCatalog() {
        assertEquals(DAY_SUMMARY_KEY, Catalog.all.last().key)
        assertEquals("resumo", DAY_SUMMARY_KEY)
    }
}
