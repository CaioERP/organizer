package com.personalorganizer.widget

import com.personalorganizer.data.repo.DayState
import com.personalorganizer.domain.model.Answer
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.Category
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.GoalDirection
import com.personalorganizer.domain.streak.Streak
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.domain.workout.WorkoutSummary
import com.personalorganizer.domain.workout.suggestedWorkoutId
import java.math.BigDecimal
import java.time.LocalDate

sealed interface CheckInWidgetModel {
    data object NeedsOnboarding : CheckInWidgetModel

    data class Ready(
        val done: Boolean,
        val paused: Boolean,
        val answered: Int,
        val total: Int,
        val streak: Int,
    ) : CheckInWidgetModel
}

sealed interface CounterWidgetModel {
    data object NeedsOnboarding : CounterWidgetModel
    data object Archived : CounterWidgetModel

    data class Goal(
        val valueWithUnit: String,
        val direction: GoalDirection,
    )

    data class Ready(
        val categoryId: Long,
        val emoji: String,
        val name: String,
        val totalText: String,
        val unit: String,
        val goal: Goal?,
        val progress: Float?,
        val steps: List<Pair<String, Double>>,
    ) : CounterWidgetModel
}

sealed interface YesNoWidgetModel {
    data object NeedsOnboarding : YesNoWidgetModel
    data object Archived : YesNoWidgetModel

    data class Ready(
        val categoryId: Long,
        val emoji: String,
        val name: String,
        val checked: Boolean,
    ) : YesNoWidgetModel
}

sealed interface WorkoutWidgetModel {
    data object NeedsOnboarding : WorkoutWidgetModel
    data class Running(val name: String, val startedAt: Long) : WorkoutWidgetModel
    data class Suggested(val name: String, val exerciseCount: Int, val lastDoneDay: LocalDate?) : WorkoutWidgetModel
    data object Empty : WorkoutWidgetModel
}

fun workoutWidgetModel(
    onboardingDone: Boolean,
    running: WorkoutSession?,
    summaries: List<WorkoutSummary>,
): WorkoutWidgetModel {
    if (!onboardingDone) return WorkoutWidgetModel.NeedsOnboarding
    if (running != null && running.endedAt == null) {
        return WorkoutWidgetModel.Running(name = running.name, startedAt = running.startedAt)
    }
    val ready = summaries.filter { it.exerciseCount > 0 }
    val picked = ready.firstOrNull { it.suggested }
        ?: ready.firstOrNull { it.id == suggestedWorkoutId(ready) }
        ?: return WorkoutWidgetModel.Empty
    return WorkoutWidgetModel.Suggested(
        name = picked.name,
        exerciseCount = picked.exerciseCount,
        lastDoneDay = picked.lastDoneDay,
    )
}

object WidgetModels {
    fun checkIn(onboardingDone: Boolean, day: DayState, streak: Streak): CheckInWidgetModel {
        if (!onboardingDone) return CheckInWidgetModel.NeedsOnboarding
        return CheckInWidgetModel.Ready(
            done = day.completed,
            paused = day.paused,
            answered = day.answeredCount,
            total = day.categories.size,
            streak = streak.current,
        )
    }

    fun counter(onboardingDone: Boolean, category: Category?, answer: Answer?): CounterWidgetModel {
        if (!onboardingDone) return CounterWidgetModel.NeedsOnboarding
        if (category == null || category.isArchived) return CounterWidgetModel.Archived
        val config = category.config as? CategoryConfig.Number ?: return CounterWidgetModel.Archived

        val total = if (answer == null || answer.skipped) {
            0.0
        } else {
            (answer.value as? AnswerValue.Number)?.value ?: 0.0
        }

        val unit = config.unit.trim()
        val unitSuffix = if (unit.isEmpty()) "" else " $unit"
        val goal = config.goal
        val goalModel = goal?.let { g ->
            CounterWidgetModel.Goal(
                valueWithUnit = "${formatThousands(g)}$unitSuffix",
                direction = config.direction,
            )
        }
        val progress = if (goal != null && goal > 0.0) {
            (total / goal).toFloat().coerceIn(0f, 1f)
        } else {
            null
        }
        val rawSteps = config.quickSteps.take(3).ifEmpty { listOf(1.0) }
        val steps = rawSteps.map { step -> "+${formatThousands(step)}" to step }

        return CounterWidgetModel.Ready(
            categoryId = category.id,
            emoji = category.emoji,
            name = category.name,
            totalText = formatThousands(total),
            unit = unit,
            goal = goalModel,
            progress = progress,
            steps = steps,
        )
    }

    fun yesNo(onboardingDone: Boolean, category: Category?, answer: Answer?): YesNoWidgetModel {
        if (!onboardingDone) return YesNoWidgetModel.NeedsOnboarding
        if (category == null || category.isArchived || category.config !is CategoryConfig.YesNo) {
            return YesNoWidgetModel.Archived
        }
        val checked = answer != null && !answer.skipped && (answer.value as? AnswerValue.YesNo)?.yes == true
        return YesNoWidgetModel.Ready(
            categoryId = category.id,
            emoji = category.emoji,
            name = category.name,
            checked = checked,
        )
    }
}

fun formatThousands(value: Double): String {
    if (!value.isFinite()) return "0"
    val normalized = if (value == 0.0) 0.0 else value
    val bd = BigDecimal.valueOf(normalized).stripTrailingZeros()
    if (bd.compareTo(BigDecimal.ZERO) == 0) return "0"
    val plain = bd.toPlainString()
    val negative = plain.startsWith('-')
    val unsigned = if (negative) plain.substring(1) else plain
    val dotIndex = unsigned.indexOf('.')
    val intPart = if (dotIndex >= 0) unsigned.substring(0, dotIndex) else unsigned
    val fracPart = if (dotIndex >= 0) unsigned.substring(dotIndex + 1) else null

    val grouped = buildString {
        for (i in intPart.indices) {
            if (i > 0 && (intPart.length - i) % 3 == 0) append('.')
            append(intPart[i])
        }
    }
    return buildString {
        if (negative) append('-')
        append(grouped)
        if (fracPart != null) {
            append(',')
            append(fracPart)
        }
    }
}
