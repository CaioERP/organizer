package com.personalorganizer.domain.model

import kotlinx.serialization.encodeToString
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CategoryTest {
    private fun baseCategory(
        createdDay: LocalDate = LocalDate.of(2026, 12, 1),
        frequency: Frequency = Frequency.Daily,
        archivedRanges: List<DayRange> = emptyList(),
        config: CategoryConfig = CategoryConfig.YesNo,
    ) = Category(
        id = 1L,
        catalogKey = null,
        name = "Teste",
        emoji = "✅",
        colorIndex = 0,
        prompt = "Fez?",
        config = config,
        frequency = frequency,
        sortOrder = 0,
        createdDay = createdDay,
        archivedRanges = archivedRanges,
    )

    @Test
    fun appliesOn_falseBeforeCreatedDay() {
        val cat = baseCategory(createdDay = LocalDate.of(2026, 12, 10))
        assertFalse(cat.appliesOn(LocalDate.of(2026, 12, 9)))
        assertTrue(cat.appliesOn(LocalDate.of(2026, 12, 10)))
    }

    @Test
    fun appliesOn_falseInsideArchivedRange() {
        val cat = baseCategory(
            archivedRanges = listOf(DayRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12))),
        )
        assertTrue(cat.appliesOn(LocalDate.of(2026, 12, 9)))
        assertFalse(cat.appliesOn(LocalDate.of(2026, 12, 10)))
        assertFalse(cat.appliesOn(LocalDate.of(2026, 12, 11)))
        assertFalse(cat.appliesOn(LocalDate.of(2026, 12, 12)))
        assertTrue(cat.appliesOn(LocalDate.of(2026, 12, 13)))
        assertFalse(cat.isArchived)
    }

    @Test
    fun appliesOn_falseWhileOpenArchive() {
        val cat = baseCategory(
            archivedRanges = listOf(DayRange(LocalDate.of(2026, 12, 15), null)),
        )
        assertFalse(cat.appliesOn(LocalDate.of(2026, 12, 20)))
        assertTrue(cat.isArchived)
    }

    @Test
    fun appliesOn_specificDays_onlyThoseDays() {
        val cat = baseCategory(frequency = Frequency.SpecificDays(setOf(1, 3, 5)))
        assertTrue(cat.appliesOn(LocalDate.of(2026, 12, 14))) // Monday
        assertFalse(cat.appliesOn(LocalDate.of(2026, 12, 15))) // Tuesday
        assertTrue(cat.appliesOn(LocalDate.of(2026, 12, 16))) // Wednesday
        assertTrue(cat.appliesOn(LocalDate.of(2026, 12, 18))) // Friday
    }

    @Test
    fun appliesOn_timesPerWeek_everyDay() {
        val cat = baseCategory(frequency = Frequency.TimesPerWeek(3))
        for (d in 13..19) {
            assertTrue(cat.appliesOn(LocalDate.of(2026, 12, d)))
        }
    }

    @Test
    fun json_roundTrip_allConfigsAndValues() {
        val configs: List<CategoryConfig> = listOf(
            CategoryConfig.YesNo,
            CategoryConfig.Number("ml", 2000.0, GoalDirection.AT_LEAST, listOf(250.0, 500.0)),
            CategoryConfig.Scale(listOf("Péssimo", "Ruim", "Normal", "Bem", "Ótimo")),
            CategoryConfig.Text(140),
            CategoryConfig.Choice(listOf("A", "B")),
            CategoryConfig.YesDetail("O quê?", listOf("Corrida"), "Tempo", "min", listOf(15, 30)),
        )
        for (cfg in configs) {
            val encoded = appJson.encodeToString<CategoryConfig>(cfg)
            val decoded = appJson.decodeFromString<CategoryConfig>(encoded)
            assertEquals(cfg, decoded)
        }

        val values: List<AnswerValue> = listOf(
            AnswerValue.YesNo(true),
            AnswerValue.Number(1500.5),
            AnswerValue.Scale(4),
            AnswerValue.Text("Dia bom"),
            AnswerValue.Choice("A"),
            AnswerValue.YesDetail(true, "Corrida", 30),
        )
        for (value in values) {
            val encoded = appJson.encodeToString<AnswerValue>(value)
            val decoded = appJson.decodeFromString<AnswerValue>(encoded)
            assertEquals(value, decoded)
        }

        val frequencies: List<Frequency> = listOf(
            Frequency.Daily,
            Frequency.TimesPerWeek(3),
            Frequency.SpecificDays(setOf(1, 3, 5)),
        )
        for (freq in frequencies) {
            val encoded = appJson.encodeToString<Frequency>(freq)
            val decoded = appJson.decodeFromString<Frequency>(encoded)
            assertEquals(freq, decoded)
        }

        val ranges = listOf(
            DayRange(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 12)),
            DayRange(LocalDate.of(2026, 12, 15), null),
        )
        val encodedRanges = appJson.encodeToString(ranges)
        assertEquals(ranges, appJson.decodeFromString<List<DayRange>>(encodedRanges))
    }
}
