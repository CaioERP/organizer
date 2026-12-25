package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.appJson
import java.time.LocalDate
import kotlin.math.max

private const val EXERCISE_KEY = "exercicio"
private const val GYM_OPTION = "Academia"
private const val MILLIS_PER_MINUTE = 60_000L

/** Marca o hábito "Exercício" do check-in quando um treino termina. */
open class WorkoutCheckIn(
    private val db: AppDatabase,
    private val checkIns: CheckInRepository,
    private val categories: CategoryRepository,
) {
    /**
     * Marca o hábito "Exercício" no dia do treino encerrado. Devolve se marcou. O dia é o gravado na sessão, não o
     * de hoje; um "sim" já respondido fica como está.
     */
    open suspend fun markFinished(sessionId: Long): Boolean = db.withTransaction {
        val session = db.sessions().getSession(sessionId) ?: return@withTransaction false
        val endedAt = session.endedAt ?: return@withTransaction false
        val day = LocalDate.ofEpochDay(session.epochDay)

        val habitId = db.categories().getByKey(EXERCISE_KEY)?.id ?: return@withTransaction false
        val habit = categories.get(habitId) ?: return@withTransaction false
        if (habit.isArchived || !habit.appliesOn(day) || !checkIns.canEditAnswers(day)) {
            return@withTransaction false
        }
        val config = habit.config as? CategoryConfig.YesDetail ?: return@withTransaction false

        val existing = db.entries().get(session.epochDay, habitId)
        val current = existing?.takeUnless { it.skipped }?.valueJson?.let { appJson.decodeFromString<AnswerValue>(it) }
        if ((current as? AnswerValue.YesDetail)?.yes == true) return@withTransaction false

        checkIns.answer(
            day,
            habitId,
            AnswerValue.YesDetail(
                yes = true,
                option = GYM_OPTION.takeIf { it in config.options },
                number = workoutMinutes(session.startedAt, endedAt).takeIf { config.numberChoices.isNotEmpty() },
            ),
        )
        true
    }
}

/** Minutos arredondados, no mínimo 1; um relógio atrasado também dá 1. */
fun workoutMinutes(startedAt: Long, endedAt: Long): Int =
    max(1L, (endedAt - startedAt + MILLIS_PER_MINUTE / 2).floorDiv(MILLIS_PER_MINUTE)).toInt()

/** Opções da pergunta mais o valor gravado, sem repetir, em ordem crescente quando ele não está na lista. */
fun numberChoicesWith(choices: List<Int>, current: Int?): List<Int> =
    if (current == null || current in choices) choices else (choices + current).sorted()
