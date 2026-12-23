package com.personalorganizer.feature.brain

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.personalorganizer.data.db.DebtEntity
import com.personalorganizer.data.db.ReminderAction
import com.personalorganizer.data.db.ReminderEntity
import com.personalorganizer.data.db.ReminderLogEntity
import com.personalorganizer.data.db.WatchItemEntity
import com.personalorganizer.data.photos.StoredPhoto
import com.personalorganizer.data.repo.Note
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.debts.DebtDirection
import com.personalorganizer.domain.reminders.Repeat
import com.personalorganizer.domain.watch.WatchKind
import com.personalorganizer.domain.watch.WatchStatus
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
        composeRule.onNodeWithText("Trocar a lâmpada").assertIsDisplayed()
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

    @Test
    fun emptyPhotoNote_hidesZeroPhotosFallback_andUsesPlurals() {
        val emptyNote = Note(
            id = 1L,
            day = day,
            title = null,
            body = "",
            photos = emptyList(),
            tags = emptyList(),
            createdAt = 100L,
        )
        val onePhotoNote = Note(
            id = 2L,
            day = day,
            title = null,
            body = "",
            photos = listOf(StoredPhoto("a.jpg", 100, 100)),
            tags = emptyList(),
            createdAt = 200L,
        )
        val twoPhotosNote = Note(
            id = 3L,
            day = day,
            title = null,
            body = "",
            photos = listOf(StoredPhoto("b.jpg", 100, 100), StoredPhoto("c.jpg", 100, 100)),
            tags = emptyList(),
            createdAt = 300L,
        )

        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                Column {
                    BrainDaySectionsContent(
                        day = day,
                        notes = listOf(emptyNote, onePhotoNote, twoPhotosNote),
                        links = emptyList(),
                        completedTasks = emptyList(),
                        photoFile = { File(it) },
                        onOpenNote = {},
                        onOpenLink = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("0 fotos").assertDoesNotExist()
        composeRule.onNodeWithText("1 foto").assertIsDisplayed()
        composeRule.onNodeWithText("2 fotos").assertIsDisplayed()
    }

    @Test
    fun futureDay_showsScheduledReminders() {
        val futureDay = day.plusDays(3)
        val rem = ReminderEntity(
            id = 1L,
            title = "Dentista",
            note = null,
            repeat = Repeat.ONCE,
            anchorEpochDay = futureDay.toEpochDay(),
            minuteOfDay = null,
            nextDueEpochDay = futureDay.toEpochDay(),
            createdAt = 1L,
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                Column {
                    BrainDaySectionsContent(
                        day = futureDay,
                        notes = emptyList(),
                        links = emptyList(),
                        completedTasks = emptyList(),
                        photoFile = { File(it) },
                        onOpenNote = {},
                        onOpenLink = {},
                        scheduledReminders = listOf(rem),
                    )
                }
            }
        }
        composeRule.onNodeWithText("Lembretes").assertIsDisplayed()
        composeRule.onNodeWithText("Dentista").assertIsDisplayed()
    }

    @Test
    fun pastDay_showsDoneAndFinishedAndDebts() {
        val log = ReminderLogEntity(
            id = 1L,
            reminderId = 1L,
            dueEpochDay = day.toEpochDay(),
            action = ReminderAction.DONE,
            actionEpochDay = day.toEpochDay(),
            at = 1L,
        )
        val watch = WatchItemEntity(
            id = 2L,
            title = "Duna",
            kind = WatchKind.BOOK,
            status = WatchStatus.DONE,
            note = null,
            rating = 5,
            addedEpochDay = day.minusDays(5).toEpochDay(),
            finishedEpochDay = day.toEpochDay(),
        )
        val debt = DebtEntity(
            id = 3L,
            direction = DebtDirection.OWED_TO_ME,
            person = "Ana",
            personKey = "ana",
            amountCents = 5000L,
            description = "almoço",
            epochDay = day.toEpochDay(),
            paidEpochDay = null,
        )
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
                        reminderLogs = listOf(log to "Vitamina"),
                        finishedWatch = listOf(watch),
                        debtsOnDay = listOf(debt),
                    )
                }
            }
        }
        composeRule.onNodeWithText("Vitamina").assertIsDisplayed()
        composeRule.onNodeWithText("Duna").assertIsDisplayed()
        composeRule.onNodeWithText("Terminou").assertIsDisplayed()
        composeRule.onNodeWithText("Ana: R$ 50,00 (almoço)").assertIsDisplayed()
    }
}
