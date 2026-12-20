package com.personalorganizer.feature.brain

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.personalorganizer.data.repo.Note
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalDate
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class DaySectionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val day = LocalDate.of(2026, 12, 17)

    @Test
    fun showsOnlyNonEmptySections() {
        val note = Note(
            id = 1L,
            day = day,
            title = "Retro do projeto",
            body = "O que funcionou",
            photos = emptyList(),
            tags = emptyList(),
            createdAt = 100L,
        )
        val doneTask = TaskItem(
            id = 2L,
            title = "Trocar a lâmpada",
            note = null,
            important = false,
            completedDay = day,
            tags = emptyList(),
            completedAt = 200L,
        )

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                Column {
                    BrainDaySectionsContent(
                        day = day,
                        notes = listOf(note),
                        links = emptyList(),
                        completedTasks = listOf(doneTask),
                        photoFile = { File(it) },
                        onOpenNote = {},
                        onOpenLink = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Notas").assertIsDisplayed()
        composeRule.onNodeWithText("Retro do projeto").assertIsDisplayed()
        composeRule.onNodeWithText("Links").assertDoesNotExist()
        composeRule.onNodeWithText("Tarefas concluídas").assertIsDisplayed()
        composeRule.onNodeWithText("✓ Trocar a lâmpada").assertIsDisplayed()
    }

    @Test
    fun addToThisDay_usesThatDay() {
        var addedNoteDay: LocalDate? = null
        var addedLinkDay: LocalDate? = null

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                Column {
                    BrainDaySectionsContent(
                        day = day,
                        notes = emptyList(),
                        links = emptyList(),
                        completedTasks = emptyList(),
                        photoFile = { File(it) },
                        onOpenNote = {},
                        onOpenLink = {},
                        onAddNote = { addedNoteDay = it },
                        onAddLink = { addedLinkDay = it },
                    )
                }
            }
        }

        composeRule.onNodeWithText("Adicionar a este dia").performClick()
        composeRule.onNodeWithText("Nota").performClick()
        assertEquals(day, addedNoteDay)

        composeRule.onNodeWithText("Adicionar a este dia").performClick()
        composeRule.onNodeWithText("Link").performClick()
        assertEquals(day, addedLinkDay)
    }
}
