package com.personalorganizer.feature.today

import com.personalorganizer.testing.CloseAfterUiRule
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp

import com.personalorganizer.ui.theme.DarkOrganizerColors
import org.robolectric.annotation.GraphicsMode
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
import com.personalorganizer.domain.insights.WeekSummary
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.streak.Streak
import com.personalorganizer.domain.streak.StreakUnit
import com.personalorganizer.feature.brain.BrainItem
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class TodayScreenTest {
    @get:Rule(order = 0)
    val closeAfterUi = CloseAfterUiRule()

    @get:Rule(order = 1)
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

    private fun weekState(week: WeekSummary?) = TodayUiState(
        today = LocalDate.of(2026, 12, 20),
        day = DayState(LocalDate.of(2026, 12, 20), listOf(sampleCategory()), emptyMap(), completed = true, paused = false),
        missedDays = emptyList(),
        streaks = emptyStreaks(),
        week = week,
    )

    private fun showWeek(week: WeekSummary?) {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = weekState(week),
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                )
            }
        }
    }

    @Test
    fun weekCard_onlyOnSunday() {
        showWeek(
            WeekSummary(
                start = LocalDate.of(2026, 12, 14),
                end = LocalDate.of(2026, 12, 20),
                moodAverage = 4.0,
                habitsDone = 18,
                habitsTotal = 21,
                bestDay = LocalDate.of(2026, 12, 16),
            ),
        )
        composeRule.onNodeWithText("Sua semana").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Humor médio: Bem").assertIsDisplayed()
        composeRule.onNodeWithText("18 de 21 hábitos").assertIsDisplayed()
        composeRule.onNodeWithText("Melhor dia: quarta").assertIsDisplayed()
    }

    @Test
    fun weekCard_hiddenWhenWeekIsNull() {
        showWeek(null)
        composeRule.onNodeWithText("Sua semana").assertDoesNotExist()
    }

    @Test
    fun weekCard_withoutMoodShowsOnlyHabits() {
        showWeek(
            WeekSummary(
                start = LocalDate.of(2026, 12, 14),
                end = LocalDate.of(2026, 12, 20),
                moodAverage = null,
                habitsDone = 5,
                habitsTotal = 9,
                bestDay = LocalDate.of(2026, 12, 15),
            ),
        )
        composeRule.onNodeWithText("Sua semana").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("5 de 9 hábitos").assertIsDisplayed()
        composeRule.onNodeWithText("Humor médio", substring = true).assertDoesNotExist()
    }

    @Test
    fun showsResponderAgora_whenNothingAnswered() {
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
        composeRule.onNodeWithText("Responder agora").assertIsDisplayed()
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
        composeRule.onNodeWithText("Responder agora").assertDoesNotExist()
        composeRule.onNodeWithText("Continuar").assertDoesNotExist()
    }

    @Test
    fun streakRow_isSingleLine_andOpensProgress() {
        val water = sampleCategory(1L, "Água", "💧")
        var opened = 0
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(water), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = StreakSummary(
                checkIn = Streak(current = 16, best = 16, unit = StreakUnit.DAYS),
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
                    onOpenProgress = { opened++ },
                )
            }
        }
        composeRule.onAllNodesWithText("16 dias seguidos").assertCountEquals(1)
        composeRule.onNodeWithText("16 dias seguidos").assertIsDisplayed()
        // Os chips por hábito não existem mais.
        composeRule.onNodeWithText("💧 5 água").assertDoesNotExist()
        composeRule.onNodeWithText("16 dias seguidos").performClick()
        kotlin.test.assertEquals(1, opened)
    }

    @Test
    fun streakRow_hiddenWithoutActiveStreak() {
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
        composeRule.onNodeWithText("0 dias seguidos").assertDoesNotExist()
        composeRule.onNodeWithTag("streak_row").assertDoesNotExist()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun pendingCheckInCard_inDarkTheme_usesSurfaceHigh() {
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(sampleCategory()), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.DARK) {
                TodayContent(
                    state = state,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                )
            }
        }
        val card = composeRule.onNodeWithTag("pending_checkin_card")
        val bitmap = card.captureToImage().asAndroidBitmap()
        // Faixa sem texto: no centro horizontal, 6 dp acima da borda inferior.
        val px = bitmap.getPixel(bitmap.width / 2, bitmap.height - (6 * bitmap.density / 160))
        kotlin.test.assertEquals(
            DarkOrganizerColors.surfaceHigh.toArgb(),
            px,
            "No escuro o cartão do check-in usa surfaceHigh (não a placa clara de primary)",
        )
        // E não é o elemento mais claro da tela.
        kotlin.test.assertTrue(DarkOrganizerColors.surfaceHigh.luminance() < DarkOrganizerColors.ink.luminance())
    }

    @Test
    fun pendingCheckInCard_inLightTheme_isActionFilled() {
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
        composeRule.onNodeWithTag("pending_checkin_card").assertIsDisplayed()
        composeRule.onNodeWithText("Responder agora").assertIsDisplayed()
    }

    @Test
    fun fab_is56dp_andLabelledAdicionar() {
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
                    onQuickAdd = {},
                )
            }
        }
        val fab = composeRule.onNodeWithTag("quick_add_fab")
        fab.assertWidthIsEqualTo(56.dp)
        fab.assertHeightIsEqualTo(56.dp)
        fab.assertContentDescriptionEquals("Adicionar")
    }

    @Test
    fun paraHoje_checkboxIsAlignedToScreenMargin() {
        val state = TodayUiState(
            today = today,
            day = DayState(today, listOf(sampleCategory()), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
            dueReminders = listOf(
                DueReminder(id = 1L, title = "Regar plantas", note = null, due = today, time = null, overdueDays = 0),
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
        val title = composeRule.onNodeWithText("Para hoje").getUnclippedBoundsInRoot()
        // A linha inteira é o alvo de toque (começa antes da margem); o desenho da caixa (20 dp,
        // centralizado na área de 48 dp) tem de começar na margem do título.
        val box = composeRule.onNodeWithTag("reminder_checkbox", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val drawnLeft = box.left + (box.right - box.left - 20.dp) / 2
        kotlin.test.assertEquals(title.left.value, drawnLeft.value, 0.6f)
    }

    private fun reminderState(week: WeekSummary? = null) = TodayUiState(
        today = LocalDate.of(2026, 12, 20),
        day = DayState(LocalDate.of(2026, 12, 20), listOf(sampleCategory()), emptyMap(), completed = true, paused = false),
        missedDays = emptyList(),
        streaks = emptyStreaks(),
        dueReminders = listOf(
            DueReminder(id = 5L, title = "Pagar aluguel", note = null, due = LocalDate.of(2026, 12, 20), time = null, overdueDays = 0),
        ),
        week = week,
    )

    @Test
    fun paraHoje_comesBeforeSuaSemana() {
        val week = WeekSummary(
            start = LocalDate.of(2026, 12, 14),
            end = LocalDate.of(2026, 12, 20),
            moodAverage = 4.0,
            habitsDone = 18,
            habitsTotal = 21,
            bestDay = LocalDate.of(2026, 12, 16),
        )
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = reminderState(week),
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                )
            }
        }
        val forToday = composeRule.onNodeWithText("Para hoje").getBoundsInRoot()
        val weekTitle = composeRule.onNodeWithText("Sua semana").getBoundsInRoot()
        assertTrue("Para hoje deve vir antes de Sua semana", forToday.top < weekTitle.top)
    }

    @Test
    fun paraHoje_tappingTheReminderTextCompletesAndOffersUndo() {
        var doneId: Long? = null
        var undone = 0
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = reminderState(),
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                    onMarkReminderDone = { id, _ -> doneId = id },
                    onUndoReminder = { undone++ },
                )
            }
        }
        composeRule.onNodeWithText("Pagar aluguel").performClick()
        kotlin.test.assertEquals(5L, doneId)
        composeRule.onNodeWithText("Lembrete feito").assertIsDisplayed()
        composeRule.onNodeWithText("Desfazer").assertIsDisplayed()
        kotlin.test.assertEquals(0, undone)

        composeRule.onNodeWithText("Desfazer").performClick()
        composeRule.waitForIdle()
        kotlin.test.assertEquals(1, undone)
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
                    onMarkReminderDone = { id, _ -> doneId = id },
                )
            }
        }
        composeRule.onNodeWithText("Para hoje").assertIsDisplayed()
        composeRule.onNodeWithText("Regar plantas").assertIsDisplayed()
        composeRule.onNodeWithText("atrasado 2d").assertIsDisplayed()
        composeRule.onNodeWithText("Aniversário da mãe em 5 dias · faz 58 anos").assertIsDisplayed()

        composeRule.onNode(isToggleable()).performClick()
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
        val container = closeAfterUi.register(AppContainer(ApplicationProvider.getApplicationContext()))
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
        composeRule.onNodeWithContentDescription("Ajustes").assertIsDisplayed()
    }

    @Test
    fun settingsIcon_callsOnOpenSettings() {
        var opened = false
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
                    onOpenSettings = { opened = true },
                )
            }
        }
        composeRule.onNodeWithContentDescription("Ajustes").performClick()
        assertTrue(opened)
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

    @Test
    fun screenTitleIsAHeading() {
        showWeek(null)
        composeRule.onNode(hasText("Hoje") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun quickCaptureAndTaskSheetSurviveRotation() {
        val container = closeAfterUi.register(AppContainer(ApplicationProvider.getApplicationContext()))
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayScreen(
                    container = container,
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("Adicionar").performClick()
        composeRule.onNodeWithText("Algo para fazer sem data fixa").assertExists()

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Algo para fazer sem data fixa").assertExists()
        composeRule.onNodeWithText("Tarefa").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Nova tarefa").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("Pagar a conta")

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Nova tarefa").assertExists()
        composeRule.onNodeWithText("Pagar a conta").assertExists()
    }

    @Test
    fun updateSheetDoesNotReopenAfterRestorationWhenTheUpdateIsNotKnownYet() {
        val container = closeAfterUi.register(AppContainer(ApplicationProvider.getApplicationContext()))
        // A fonte de verdade da atualização é um MutableStateFlow privado do repositório.
        val field = container.updates.javaClass.getDeclaredField("_available").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val available = field.get(container.updates) as kotlinx.coroutines.flow.MutableStateFlow<com.personalorganizer.update.ReleaseInfo?>
        val release = com.personalorganizer.update.ReleaseInfo(
            version = "9.9.9", notes = "Notas da versão", apkUrl = "u", apkApiUrl = "a", sizeBytes = 1L,
        )
        available.value = release
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayScreen(container = container, onOpenCheckIn = {}, onOpenCategories = {})
            }
        }
        composeRule.onNodeWithText("Ver novidades").performClick()
        composeRule.onNodeWithText("Novidades da versão 9.9.9").assertExists()

        // Processo recriado: a checagem ainda não terminou, então não há atualização conhecida.
        available.value = null
        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Novidades da versão 9.9.9").assertCountEquals(0)

        // Quando a checagem termina, só o banner aparece; a folha não abre sozinha.
        available.value = release
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Versão 9.9.9 disponível").assertExists()
        composeRule.onAllNodesWithText("Novidades da versão 9.9.9").assertCountEquals(0)
    }

    @Test
    fun today_cardOnlyWhenActive() {
        val base = TodayUiState(
            today = today,
            day = DayState(today, listOf(sampleCategory()), emptyMap(), completed = false, paused = false),
            missedDays = emptyList(),
            streaks = emptyStreaks(),
        )
        var openedSession: Long? = null
        val activeState = androidx.compose.runtime.mutableStateOf<com.personalorganizer.feature.training.ActiveWorkoutSummary?>(null)
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                TodayContent(
                    state = base.copy(activeWorkout = activeState.value),
                    onOpenCheckIn = {},
                    onOpenCategories = {},
                    onSetPaused = {},
                    onOpenWorkoutSession = { openedSession = it },
                )
            }
        }

        composeRule.onAllNodesWithText("Treino em andamento").assertCountEquals(0)

        activeState.value = com.personalorganizer.feature.training.ActiveWorkoutSummary(
            id = 77L,
            name = "Treino A",
            startedAt = 1_000L,
            lastActivityAt = 1_000L,
            lastConfirmedAt = null,
        )
        composeRule.onNodeWithText("Treino em andamento").assertIsDisplayed()
        composeRule.onNodeWithText("Treino A", substring = true).assertIsDisplayed()
        val cardBounds = composeRule.onNodeWithText("Treino em andamento").getUnclippedBoundsInRoot()
        val checkInBounds = composeRule.onNodeWithTag("pending_checkin_card").getUnclippedBoundsInRoot()
        assertTrue("Active workout card must be above check-in card", cardBounds.bottom <= checkInBounds.top)

        composeRule.onNodeWithText("Continuar").performClick()
        kotlin.test.assertEquals(77L, openedSession)
    }
}
