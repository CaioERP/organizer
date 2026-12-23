package com.personalorganizer.feature.today

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.personalorganizer.AppContainer
import com.personalorganizer.data.db.LinkStatus
import com.personalorganizer.data.repo.DayState
import com.personalorganizer.data.repo.DueReminder
import com.personalorganizer.data.repo.HabitStreak
import com.personalorganizer.data.repo.UpcomingDate
import com.personalorganizer.data.repo.Link
import com.personalorganizer.data.repo.Note
import com.personalorganizer.data.repo.OnThisDay
import com.personalorganizer.data.repo.OnThisDayCount
import com.personalorganizer.data.repo.OnThisDayKind
import com.personalorganizer.data.repo.StreakSummary
import com.personalorganizer.data.repo.TaskItem
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.streak.Streak
import com.personalorganizer.domain.streak.StreakUnit
import com.personalorganizer.feature.brain.BrainItem
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class TodayScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 12, 19)

    private fun sampleCategory(id: Long = 1L, name: String = "Água", emoji: String = "💧") = Category(
        id = id,
        catalogKey = null,
        name = name,
        emoji = emoji,
        colorIndex = 1,
        prompt = "Bebeu água?",
        config = CategoryConfig.YesNo,
        frequency = Frequency.Daily,
        sortOrder = id.toInt(),
        createdDay = today,
        archivedRanges = emptyList(),
    )

    private fun emptyStreaks() = StreakSummary(
        checkIn = Streak(0, 0, StreakUnit.DAYS),
        habits = emptyList(),
    )

    @Test
    fun showsPreencherAgora_whenNothingAnswered() {
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(sampleCategory()), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = state,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                )
            }
        }
        composeRule.onNodeWithText("Preencher agora").assertIsDisplayed()
    }

    @Test
    fun showsCheckInFeito_whenCompleted() {
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(sampleCategory()), emptyMap(), completed = true, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = state,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                )
            }
        }
        composeRule.onNodeWithText("Check-in feito").assertIsDisplayed()
        composeRule.onNodeWithText("Editar").assertIsDisplayed()
    }

    @Test
    fun noCategories_showsEmptyStateAndNoCheckInButton() {
        val state = TodayUiState(
            today = today,
            day = DayState(today, emptyList(), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = state,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                )
            }
        }
        composeRule.onNodeWithText("Nenhuma categoria para hoje").assertIsDisplayed()
        composeRule.onNodeWithText("Escolher categorias").assertIsDisplayed()
        composeRule.onNodeWithText("Preencher agora").assertDoesNotExist()
        composeRule.onNodeWithText("Continuar").assertDoesNotExist()
    }

    @Test
    fun streakChips_checkInFirst() {
        val water = sampleCategory(1L, "Água", "💧")
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(water), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = StreakSummary(
                checkIn = Streak(current = 12, best = 12, unit = StreakUnit.DAYS),
                habits = listOf(HabitStreak(water, Streak(current = 5, best = 5, unit = StreakUnit.DAYS))),
            ),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = state,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                )
            }
        }
        val checkInBounds = composeRule.onNodeWithText("🔥 12 check-in").assertIsDisplayed().getUnclippedBoundsInRoot()
        val waterBounds = composeRule.onNodeWithText("💧 5 água").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(checkInBounds.left < waterBounds.left)
    }

    @Test
    fun onThisDayCard_shownWhenPresent() {
        val pastDay = LocalDate.of(2025, 12, 19)
        var openedDay: LocalDate? = null
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(sampleCategory()), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
            onThisDay = OnThisDay(
                day = pastDay,
                kind = OnThisDayKind.ONE_YEAR,
                moodLevel = 4,
                moodLabel = "Bem",
                summary = "Dia ótimo com a família",
                extraCounts = listOf(
                    OnThisDayCount("nota", "notas", 2),
                    OnThisDayCount("link", "links", 1),
                ),
            ),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = state,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                    onOpenDay = { openedDay = it },
                )
            }
        }
        composeRule.onNodeWithText("Há 1 ano").assertIsDisplayed()
        composeRule.onNodeWithText("Bem").assertIsDisplayed()
        composeRule.onNodeWithText("Dia ótimo com a família").assertIsDisplayed()
        composeRule.onNodeWithText("2 notas · 1 link").assertIsDisplayed()
        composeRule.onNodeWithText("Há 1 ano").performClick()
        kotlin.test.assertEquals(pastDay, openedDay)
    }

    @Test
    fun onThisDayCard_hiddenWhenNull() {
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(sampleCategory()), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
            onThisDay = null,
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = state,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                )
            }
        }
        composeRule.onNodeWithText("Há 1 ano").assertDoesNotExist()
        composeRule.onNodeWithText("Há 1 mês").assertDoesNotExist()
    }

    @Test
    fun salvoHoje_listsNotesLinksAndCompletedTasks() {
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(sampleCategory()), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
            savedToday = listOf(
                BrainItem.NoteItem(
                    Note(1L, today, "Ideia pro presente", "Curso de cerâmica", emptyList(), emptyList(), 300L),
                ),
                BrainItem.LinkItem(
                    Link(2L, today, "https://example.com", "Guia de treino", "Ler depois", LinkStatus.TO_READ, emptyList(), 200L),
                ),
                BrainItem.TaskDone(
                    TaskItem(3L, "Trocar a lâmpada", null, false, today, emptyList(), completedAt = 100L),
                ),
            ),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = state,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                )
            }
        }
        composeRule.onNodeWithText("Salvo hoje").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Ideia pro presente").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Guia de treino").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Trocar a lâmpada").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun salvoHoje_hiddenWhenEmpty() {
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(sampleCategory()), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
            savedToday = emptyList(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = state,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                )
            }
        }
        composeRule.onNodeWithText("Salvo hoje").assertDoesNotExist()
    }

    @Test
    fun paraHoje_showsOverdueWithBadge_andCheckboxMarksDone() {
        var doneId: Long? = null
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(sampleCategory()), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
            dueReminders = listOf(
                DueReminder(
                    id = 42L,
                    title = "Regar plantas",
                    note = null,
                    due = today.minusDays(2),
                    time = null,
                    overdueDays = 2,
                ),
            ),
            upcomingDates = listOf(
                UpcomingDate(
                    id = 7L,
                    title = "Aniversário da mãe",
                    month = 12,
                    day = 24,
                    year = 1968,
                    note = null,
                    alertDaysBefore = setOf(0, 3, 7),
                    occurrence = LocalDate.of(2026, 12, 24),
                    daysUntil = 5,
                    age = 58,
                ),
            ),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = state,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                    onMarkReminderDone = { doneId = it },
                )
            }
        }
        composeRule.onNodeWithText("Para hoje").assertIsDisplayed()
        composeRule.onNodeWithText("Regar plantas").assertIsDisplayed()
        composeRule.onNodeWithText("atrasado 2d").assertIsDisplayed()
        composeRule.onNodeWithText("Aniversário da mãe em 5 dias · faz 58 anos").assertIsDisplayed()

        composeRule.onNode(androidx.compose.ui.test.isToggleable()).performClick()
        kotlin.test.assertEquals(42L, doneId)
    }

    @Test
    fun paraHoje_hiddenWhenEmpty() {
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(sampleCategory()), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = state,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                )
            }
        }
        composeRule.onNodeWithText("Para hoje").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun quickCaptureDebt_opensDebtEditorSheet() {
        val container = AppContainer(ApplicationProvider.getApplicationContext())
        try {
            composeRule.setContent {
                OrganizerTheme(ThemeMode.LIGHT) {
                    TodayScreen(
                        container = container,
                        onOpenCheckIn = {},
                        onOpenCategories = {},
                    )
                }
            }
            composeRule.onNodeWithContentDescription("Adicionar").performClick()
            composeRule.onNodeWithText("Acerto").performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("Novo acerto").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Novo acerto").assertExists()
        } finally {
            container.db.close()
        }
    }


    @Test
    fun title_showsGreetingWhenUserNameSet() {
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(sampleCategory()), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = state,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                    userName = "Ana",
                )
            }
        }
        composeRule.onNodeWithText("Olá, Ana").assertIsDisplayed()
        composeRule.onNodeWithText("Hoje").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Ajustes").assertDoesNotExist()
    }

    @Test
    fun title_showsHojeWithoutUserName() {
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(sampleCategory()), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = state,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                    userName = null,
                )
            }
        }
        composeRule.onNodeWithText("Hoje").assertIsDisplayed()
    }
}
