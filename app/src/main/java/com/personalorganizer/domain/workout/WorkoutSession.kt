package com.personalorganizer.domain.workout

import java.time.LocalDate

/** O que a pessoa anota numa série. Carga em gramas, distância em metros, tempo em segundos. */
data class SetValues(
    val loadGrams: Int? = null,
    val reps: Int? = null,
    val seconds: Int? = null,
    val distanceMeters: Int? = null,
)

data class SessionSet(
    val id: Long,
    val warmup: Boolean,
    val values: SetValues,
    val stopwatchStartedAt: Long?,
    val confirmedAt: Long?,
    /**
     * Número da série dentro do seu tipo, a partir de 0; no bi-set, séries de mesma rodada são pares. Nas de
     * trabalho de um exercício que entrou por troca, começa depois das rodadas já feitas no antigo. No
     * aquecimento é só a ordem entre os aquecimentos.
     */
    val round: Int,
)

/** A última vez em que o exercício foi feito, só com as séries de trabalho. */
data class LastTime(val day: LocalDate, val sets: List<SetValues>)

/** Melhores marcas antes deste treino. [loadGrams] e [reps] são da mesma série. */
data class ExerciseBest(val loadGrams: Int, val reps: Int, val seconds: Int, val distanceMeters: Int)

data class SessionExercise(
    val id: Long,
    val exerciseId: Long,
    val name: String,
    val muscle: MuscleGroup,
    val type: ExerciseType,
    val equipment: Equipment?,
    val loadStepGrams: Int,
    val note: String?,
    val repsMin: Int?,
    val repsMax: Int?,
    val targetSeconds: Int?,
    val restSeconds: Int,
    val supersetWithNext: Boolean,
    val sets: List<SessionSet>,
    val lastTime: LastTime?,
    val best: ExerciseBest?,
)

/** Um treino do dia. Em andamento enquanto [endedAt] for nulo. */
data class WorkoutSession(
    val id: Long,
    val workoutId: Long?,
    val name: String,
    val day: LocalDate,
    val startedAt: Long,
    val endedAt: Long?,
    val lastActivityAt: Long,
    val exercises: List<SessionExercise>,
)

enum class RecordKind { LOAD, REPS, TIME, DISTANCE }

/** O que falta preencher para a série poder ser confirmada. */
enum class MissingValue { LOAD, REPS, TIME }

sealed interface StartResult {
    data class Started(val id: Long) : StartResult
    data class AlreadyRunning(val id: Long) : StartResult
}

sealed interface ConfirmResult {
    data class Missing(val what: MissingValue) : ConfirmResult
    data class Confirmed(val restSeconds: Int?, val nextSetId: Long?) : ConfirmResult

    /** Já confirmada, apagada ou treino encerrado. */
    data object Unchanged : ConfirmResult
}
