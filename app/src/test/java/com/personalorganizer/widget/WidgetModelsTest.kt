package com.personalorganizer.widget

import com.personalorganizer.data.repo.DayState
import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.DayRange
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.GoalDirection
import com.personalorganizer.domain.streak.Streak
import com.personalorganizer.domain.streak.StreakUnit
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.domain.workout.WorkoutSummary
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertIs

class WidgetModelsTest {
    private val today = LocalDate.of(2026, 12, 20)

    private fun numberCategory(
        id: Long = 1L,
        name: String = "Água",
        emoji: String = "💧",
        unit: String = "ml",
        goal: Double? = 2000.0,
        direction: GoalDirection = GoalDirection.AT_LEAST,
        quickSteps: List<Double> = listOf(250.0, 500.0),
        archived: Boolean = false,
    ) = Category(
        id = id,
        catalogKey = "agua",
        name = name,
        emoji = emoji,
        colorIndex = 1,
        prompt = "Quanta água?",
        config = CategoryConfig.Number(
            unit = unit,
            goal = goal,
            direction = direction,
            quickSteps = quickSteps,
        ),
        frequency = Frequency.Daily,
        sortOrder = 0,
        createdDay = today.minusDays(5),
        archivedRanges = if (archived) listOf(DayRange(today, null)) else emptyList(),
    )

    private fun yesNoCategory(
        id: Long = 2L,
        name: String = "Vitaminas",
        emoji: String = "💊",
        archived: Boolean = false,
    ) = Category(
        id = id,
        catalogKey = null,
        name = name,
        emoji = emoji,
        colorIndex = 2,
        prompt = "Tomou vitaminas?",
        config = CategoryConfig.YesNo,
        frequency = Frequency.Daily,
        sortOrder = 1,
        createdDay = today.minusDays(5),
        archivedRanges = if (archived) listOf(DayRange(today, null)) else emptyList(),
    )

    @Test
    fun formatThousands_formatsIntegersAndDecimalsPtBr() {
        assertEquals("0", formatThousands(0.0))
        assertEquals("250", formatThousands(250.0))
        assertEquals("1.250", formatThousands(1250.0))
        assertEquals("2.000", formatThousands(2000.0))
        assertEquals("1.000.000", formatThousands(1_000_000.0))
        assertEquals("1,5", formatThousands(1.5))
        assertEquals("1.250,5", formatThousands(1250.5))
    }

    @Test
    fun counter_showsTotalGoalAndSteps() {
        val cat = numberCategory()
        val answer = Answer(AnswerValue.Number(1250.0), skipped = false)

        val model = WidgetModels.counter(onboardingDone = true, category = cat, answer = answer)

        val ready = assertIs<CounterWidgetModel.Ready>(model)
        assertEquals(1L, ready.categoryId)
        assertEquals("💧", ready.emoji)
        assertEquals("Água", ready.name)
        assertEquals("1.250", ready.totalText)
        assertEquals("ml", ready.unit)
        assertEquals(CounterWidgetModel.Goal("2.000 ml", GoalDirection.AT_LEAST), ready.goal)
        assertEquals(0.625f, ready.progress)
        assertEquals(listOf("+250" to 250.0, "+500" to 500.0), ready.steps)
    }

    @Test
    fun counter_noSteps_plusOne() {
        val cat = numberCategory(quickSteps = emptyList(), goal = null, unit = "páginas")
        val model = WidgetModels.counter(onboardingDone = true, category = cat, answer = null)

        val ready = assertIs<CounterWidgetModel.Ready>(model)
        assertEquals("0", ready.totalText)
        assertEquals(null, ready.goal)
        assertEquals(null, ready.progress)
        assertEquals(listOf("+1" to 1.0), ready.steps)
    }

    @Test
    fun counter_limitsStepsToThree() {
        val cat = numberCategory(quickSteps = listOf(100.0, 250.0, 500.0, 1000.0))
        val model = WidgetModels.counter(onboardingDone = true, category = cat, answer = null)

        val ready = assertIs<CounterWidgetModel.Ready>(model)
        assertEquals(
            listOf("+100" to 100.0, "+250" to 250.0, "+500" to 500.0),
            ready.steps,
        )
    }

    @Test
    fun counter_atMost_showsMax() {
        val cat = numberCategory(
            name = "Telas",
            unit = "h",
            goal = 3.0,
            direction = GoalDirection.AT_MOST,
            quickSteps = listOf(0.5, 1.0),
        )
        val answer = Answer(AnswerValue.Number(1.5), skipped = false)

        val model = WidgetModels.counter(onboardingDone = true, category = cat, answer = answer)

        val ready = assertIs<CounterWidgetModel.Ready>(model)
        assertEquals("1,5", ready.totalText)
        assertEquals(CounterWidgetModel.Goal("3 h", GoalDirection.AT_MOST), ready.goal)
        assertEquals(0.5f, ready.progress)
    }

    @Test
    fun counter_archived() {
        val cat = numberCategory(archived = true)
        val model = WidgetModels.counter(onboardingDone = true, category = cat, answer = null)
        assertEquals(CounterWidgetModel.Archived, model)
    }

    @Test
    fun counter_nullCategory_isArchived() {
        val model = WidgetModels.counter(onboardingDone = true, category = null, answer = null)
        assertEquals(CounterWidgetModel.Archived, model)
    }

    @Test
    fun yesNo_checkedFromAnswer() {
        val cat = yesNoCategory()
        val checked = WidgetModels.yesNo(
            onboardingDone = true,
            category = cat,
            answer = Answer(AnswerValue.YesNo(true), skipped = false),
        )
        val unchecked = WidgetModels.yesNo(
            onboardingDone = true,
            category = cat,
            answer = Answer(AnswerValue.YesNo(false), skipped = false),
        )
        val noAnswer = WidgetModels.yesNo(onboardingDone = true, category = cat, answer = null)
        val archived = WidgetModels.yesNo(
            onboardingDone = true,
            category = yesNoCategory(archived = true),
            answer = null,
        )

        assertEquals(
            YesNoWidgetModel.Ready(2L, "💊", "Vitaminas", checked = true),
            checked,
        )
        assertEquals(
            YesNoWidgetModel.Ready(2L, "💊", "Vitaminas", checked = false),
            unchecked,
        )
        assertEquals(
            YesNoWidgetModel.Ready(2L, "💊", "Vitaminas", checked = false),
            noAnswer,
        )
        assertEquals(YesNoWidgetModel.Archived, archived)
    }

    @Test
    fun checkIn_pendingAndStreak() {
        val day = DayState(
            day = today,
            categories = listOf(numberCategory(), yesNoCategory()),
            answers = mapOf(1L to Answer(AnswerValue.Number(500.0), skipped = false)),
            completed = false,
            paused = false,
        )
        val streak = Streak(current = 12, best = 15, unit = StreakUnit.DAYS)

        val model = WidgetModels.checkIn(onboardingDone = true, day = day, streak = streak)

        assertEquals(
            CheckInWidgetModel.Ready(
                done = false,
                paused = false,
                answered = 1,
                total = 2,
                streak = 12,
            ),
            model,
        )
    }

    @Test
    fun beforeOnboarding_allNeedOnboarding() {
        val day = DayState(today, emptyList(), emptyMap(), completed = false, paused = false)
        val streak = Streak(0, 0, StreakUnit.DAYS)

        assertEquals(
            CheckInWidgetModel.NeedsOnboarding,
            WidgetModels.checkIn(onboardingDone = false, day = day, streak = streak),
        )
        assertEquals(
            CounterWidgetModel.NeedsOnboarding,
            WidgetModels.counter(onboardingDone = false, category = numberCategory(), answer = null),
        )
        assertEquals(
            YesNoWidgetModel.NeedsOnboarding,
            WidgetModels.yesNo(onboardingDone = false, category = yesNoCategory(), answer = null),
        )
    }

    private fun sampleSession(name: String = "Treino A", startedAt: Long = 1_000L, endedAt: Long? = null) =
        WorkoutSession(
            id = 10L,
            workoutId = 1L,
            name = name,
            day = today,
            startedAt = startedAt,
            endedAt = endedAt,
            lastActivityAt = startedAt,
            exercises = emptyList(),
        )

    private fun sampleSummary(
        id: Long,
        name: String,
        exerciseCount: Int = 5,
        lastDoneDay: LocalDate? = today.minusDays(3),
        suggested: Boolean = false,
    ) = WorkoutSummary(
        id = id,
        name = name,
        exerciseCount = exerciseCount,
        lastDoneDay = lastDoneDay,
        suggested = suggested,
    )

    @Test
    fun running_winsOverSuggestion() {
        val running = sampleSession(name = "Treino B", startedAt = 12_345L)
        val summaries = listOf(sampleSummary(1L, "Treino A", suggested = true))

        val model = workoutWidgetModel(onboardingDone = true, running = running, summaries = summaries)

        assertEquals(WorkoutWidgetModel.Running("Treino B", 12_345L), model)
    }

    @Test
    fun suggested_usesFlaggedWorkout() {
        val summaries = listOf(
            sampleSummary(1L, "Treino A", exerciseCount = 4, lastDoneDay = today.minusDays(1), suggested = false),
            sampleSummary(2L, "Treino B", exerciseCount = 6, lastDoneDay = today.minusDays(6), suggested = true),
        )

        val model = workoutWidgetModel(onboardingDone = true, running = null, summaries = summaries)

        assertEquals(
            WorkoutWidgetModel.Suggested("Treino B", exerciseCount = 6, lastDoneDay = today.minusDays(6)),
            model,
        )
    }

    @Test
    fun neverDone_hasNoLastDay() {
        val summaries = listOf(sampleSummary(1L, "Treino A", exerciseCount = 4, lastDoneDay = null, suggested = true))

        val model = workoutWidgetModel(onboardingDone = true, running = null, summaries = summaries)

        assertEquals(WorkoutWidgetModel.Suggested("Treino A", exerciseCount = 4, lastDoneDay = null), model)
    }

    @Test
    fun noWorkouts_isEmpty() {
        val model = workoutWidgetModel(onboardingDone = true, running = null, summaries = emptyList())
        assertEquals(WorkoutWidgetModel.Empty, model)
    }

    @Test
    fun onlyWorkoutsWithoutExercises_isEmpty() {
        val summaries = listOf(
            sampleSummary(1L, "Vazio 1", exerciseCount = 0, suggested = true),
            sampleSummary(2L, "Vazio 2", exerciseCount = 0, suggested = false),
        )

        val model = workoutWidgetModel(onboardingDone = true, running = null, summaries = summaries)

        assertEquals(WorkoutWidgetModel.Empty, model)
    }

    @Test
    fun needsOnboarding_first() {
        val model = workoutWidgetModel(
            onboardingDone = false,
            running = sampleSession(),
            summaries = listOf(sampleSummary(1L, "Treino A", suggested = true)),
        )

        assertEquals(WorkoutWidgetModel.NeedsOnboarding, model)
    }
}
