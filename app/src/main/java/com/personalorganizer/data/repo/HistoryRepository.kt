package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.core.text.normalizeKey
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.core.time.weekStart
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.DoneSetRow
import com.personalorganizer.data.db.ExerciseEntity
import com.personalorganizer.data.db.WorkoutSessionEntity
import com.personalorganizer.data.db.WorkoutSessionExerciseEntity
import com.personalorganizer.data.db.WorkoutSetEntity
import com.personalorganizer.domain.workout.CsvRow
import com.personalorganizer.domain.workout.ExerciseHistory
import com.personalorganizer.domain.workout.ExerciseHistoryRow
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SetOnDay
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.defaultTarget
import com.personalorganizer.domain.workout.groupBlocks
import com.personalorganizer.domain.workout.missingValue
import com.personalorganizer.domain.workout.recordSet
import com.personalorganizer.domain.workout.setsByMuscle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** O relógio do aparelho pode dormir ou ser mudado: a semana é conferida pelo menos com esta frequência. */
private const val MAX_WEEK_CHECK_MS = 60_000L

data class HistoryEntry(val id: Long, val name: String, val day: LocalDate, val startedAt: Long, val endedAt: Long)

/** [id] nulo é uma série nova. */
data class DraftSet(val id: Long?, val warmup: Boolean, val values: SetValues)

/** [id] nulo é um exercício acrescentado na correção. */
data class DraftExercise(
    val id: Long?,
    val exerciseId: Long,
    val name: String,
    val type: ExerciseType,
    val sets: List<DraftSet>,
)

/** Um treino encerrado em correção. [day] é o dia lógico; [start] e [end], o relógio. */
data class SessionDraft(
    val sessionId: Long,
    val day: LocalDate,
    val start: LocalTime,
    val end: LocalTime,
    val exercises: List<DraftExercise>,
)

sealed interface SaveDraftResult {
    data object Saved : SaveDraftResult

    /** O treino não existe mais, ou não está encerrado. */
    data object Gone : SaveDraftResult
    data class Invalid(val reason: DraftProblem) : SaveDraftResult
}

enum class DraftProblem { NO_SETS, MISSING_VALUE, FUTURE_DAY }

/** Os treinos encerrados: leitura, correção e exclusão. O treino em andamento é do [SessionRepository]. */
class HistoryRepository(private val db: AppDatabase, private val logicalDay: LogicalDay) {
    private val dao = db.history()
    private val sessions = db.sessions()

    /** Do mais recente ao mais antigo. */
    fun observeEntries(): Flow<List<HistoryEntry>> = dao.observeSessions()
        .map { rows -> rows.map { it.toHistoryEntry() } }
        .distinctUntilChanged()

    /** Dias lógicos com pelo menos um treino encerrado no intervalo [from]..[to]. */
    fun observeDaysWithWorkout(from: LocalDate, to: LocalDate): Flow<Set<LocalDate>> {
        if (from.isAfter(to)) return flowOf(emptySet())
        return dao.observeDaysWithWorkout(from.toEpochDay(), to.toEpochDay())
            .map { days -> days.mapTo(HashSet(days.size), LocalDate::ofEpochDay) }
            .distinctUntilChanged()
    }

    /** Treinos encerrados do dia lógico [day], por horário de início. */
    fun observeOn(day: LocalDate): Flow<List<HistoryEntry>> = dao.observeSessionsOn(day.toEpochDay())
        .map { rows -> rows.map { it.toHistoryEntry() } }
        .distinctUntilChanged()

    /** Null se o exercício nunca foi feito. As séries vêm da mais antiga para a mais nova, com os aquecimentos. */
    fun observeExercise(exerciseId: Long): Flow<ExerciseHistory?> = dao.observeSetsOfExercise(exerciseId)
        .map { rows ->
            rows.firstOrNull()?.let { first ->
                ExerciseHistory(exerciseId, first.name, first.muscle, first.type, rows.map { it.toSetOnDay() })
            }
        }
        .distinctUntilChanged()

    /** Os feitos por último primeiro; no mesmo dia, por nome. */
    fun observeExercisesDone(): Flow<List<ExerciseHistoryRow>> = dao.observeSets()
        .map { rows ->
            rows.groupBy { it.exerciseId }
                .map { (exerciseId, sets) ->
                    val exercise = sets.first()
                    ExerciseHistoryRow(
                        exerciseId = exerciseId,
                        name = exercise.name,
                        type = exercise.type,
                        lastDay = LocalDate.ofEpochDay(sets.maxOf { it.epochDay }),
                        record = recordSet(exercise.type, sets.map { it.toSetOnDay() })?.values,
                    )
                }
                .sortedWith(
                    compareByDescending<ExerciseHistoryRow> { it.lastDay }.thenBy { normalizeKey(it.name) },
                )
        }
        .distinctUntilChanged()

    /** Séries por músculo na semana do dia lógico atual; muda de semana na virada, sem reassinar. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeWeekSets(): Flow<Map<MuscleGroup, Int>> = observeWeekStart()
        .flatMapLatest { week ->
            dao.observeSetsBetween(week.toEpochDay(), week.plusDays(6).toEpochDay()).map { rows ->
                setsByMuscle(rows.map { it.sessionMuscle to it.toSetOnDay() }, week)
            }
        }
        .distinctUntilChanged()

    /** Null se o treino não existe ou ainda está em andamento. */
    suspend fun draftOf(sessionId: Long): SessionDraft? = db.withTransaction {
        val session = finished(sessionId) ?: return@withTransaction null
        val sets = sessions.getSets(sessionId).groupBy { it.sessionExerciseId }
        SessionDraft(
            sessionId = sessionId,
            day = LocalDate.ofEpochDay(session.epochDay),
            start = logicalDay.timeOf(Instant.ofEpochMilli(session.startedAt)),
            end = logicalDay.timeOf(Instant.ofEpochMilli(checkNotNull(session.endedAt))),
            exercises = sessions.getExercises(sessionId).map { row ->
                DraftExercise(
                    id = row.id,
                    exerciseId = row.exerciseId,
                    name = row.name,
                    type = row.type,
                    sets = sets[row.id].orEmpty().map { DraftSet(it.id, it.warmup, it.values()) },
                )
            },
        )
    }

    /**
     * Grava a correção inteira de uma vez, ou nada. O que o rascunho não muda fica como estava. Exercício sem
     * série sai do treino, e o par de bi-set que perde o parceiro é desfeito.
     */
    suspend fun save(draft: SessionDraft): SaveDraftResult = db.withTransaction {
        val session = finished(draft.sessionId) ?: return@withTransaction SaveDraftResult.Gone
        val day = draft.day.toEpochDay()
        if (day != session.epochDay && draft.day > logicalDay.today()) {
            return@withTransaction SaveDraftResult.Invalid(DraftProblem.FUTURE_DAY)
        }

        val rows = sessions.getExercises(session.id)
        val byId = rows.associateBy { it.id }
        // Cada exercício do rascunho com a linha que já existe, ou com a do exercício a acrescentar.
        val kept = draft.exercises.filter { it.sets.isNotEmpty() }.mapNotNull { exercise ->
            val row = byId[exercise.id]?.takeIf { it.exerciseId == exercise.exerciseId }
                ?: db.exercises().get(exercise.exerciseId)?.let { newRow(session.id, it) }
            row?.let { it to exercise.sets }
        }
        if (kept.isEmpty()) return@withTransaction SaveDraftResult.Invalid(DraftProblem.NO_SETS)
        if (kept.any { (row, sets) -> sets.any { missingValue(row.type, it.values) != null } }) {
            return@withTransaction SaveDraftResult.Invalid(DraftProblem.MISSING_VALUE)
        }

        val (startedAt, endedAt) = times(session, draft)
        val lastConfirmedAt = sessions.getSets(session.id).mapNotNull { it.confirmedAt }.maxOrNull()
        val newSetConfirmedAt = maxOf(endedAt, lastConfirmedAt ?: endedAt)
        sessions.updateSession(session.copy(epochDay = day, startedAt = startedAt, endedAt = endedAt))
        replaceExercises(rows, kept, confirmedAt = newSetConfirmedAt)
        SaveDraftResult.Saved
    }

    /** Apaga um treino encerrado, com exercícios e séries. */
    suspend fun delete(sessionId: Long) {
        db.withTransaction {
            val session = finished(sessionId) ?: return@withTransaction
            sessions.deleteSession(session)
        }
    }

    private suspend fun finished(id: Long): WorkoutSessionEntity? =
        sessions.getSession(id)?.takeIf { it.endedAt != null }

    /**
     * Início e fim em milissegundos. O que o rascunho não mudou fica exato; um fim num minuto anterior ao do
     * início é do dia seguinte.
     */
    private fun times(session: WorkoutSessionEntity, draft: SessionDraft): Pair<Long, Long> {
        val storedStart = Instant.ofEpochMilli(session.startedAt)
        val storedEnd = Instant.ofEpochMilli(checkNotNull(session.endedAt))
        val sameStart = draft.day.toEpochDay() == session.epochDay && draft.start == logicalDay.timeOf(storedStart)
        val start = if (sameStart) storedStart else logicalDay.instantOf(draft.day, draft.start)
        if (sameStart && draft.end == logicalDay.timeOf(storedEnd)) return session.startedAt to storedEnd.toEpochMilli()

        val startsAt = logicalDay.timeOf(start).truncatedTo(ChronoUnit.MINUTES)
        val nextDay = draft.end.truncatedTo(ChronoUnit.MINUTES) < startsAt
        val end = logicalDay.sameDayAt(start, draft.end, plusDays = if (nextDay) 1 else 0)
        return start.toEpochMilli() to maxOf(start, end).toEpochMilli()
    }

    /** [kept] são os exercícios que ficam, na ordem nova; linha com id 0 ainda não existe. */
    private suspend fun replaceExercises(
        rows: List<WorkoutSessionExerciseEntity>,
        kept: List<Pair<WorkoutSessionExerciseEntity, List<DraftSet>>>,
        confirmedAt: Long,
    ) {
        val partners = groupBlocks(rows) { it.supersetWithNext }.filter { it.size == 2 }.associate { it[0].id to it[1].id }
        val oldSets = rows.associate { it.id to sessions.getSetsOfExercise(it.id) }
        val keptIds = kept.map { it.first.id }.toSet()
        rows.filterNot { it.id in keptIds }.forEach { sessions.deleteExercise(it) }

        kept.forEachIndexed { position, (row, draftSets) ->
            val next = kept.getOrNull(position + 1)?.first
            val placed = row.copy(
                position = position,
                supersetWithNext = next != null && partners[row.id] == next.id,
            )
            val id = if (row.id == 0L) {
                sessions.insertExercise(placed)
            } else {
                sessions.updateExercises(listOf(placed))
                row.id
            }
            replaceSets(id, oldSets[row.id].orEmpty(), draftSets, confirmedAt)
        }
    }

    private suspend fun replaceSets(
        sessionExerciseId: Long,
        old: List<WorkoutSetEntity>,
        draft: List<DraftSet>,
        confirmedAt: Long,
    ) {
        val byId = old.associateBy { it.id }
        // Aquecimentos primeiro, como o resto do app espera das posições; a ordenação é estável.
        val sets = draft.sortedBy { !it.warmup }.mapIndexed { position, set ->
            val stored = byId[set.id] ?: WorkoutSetEntity(
                sessionExerciseId = sessionExerciseId,
                position = position,
                warmup = set.warmup,
                loadGrams = null,
                reps = null,
                seconds = null,
                distanceMeters = null,
                stopwatchStartedAt = null,
                confirmedAt = confirmedAt,
            )
            stored.copy(
                position = position,
                warmup = set.warmup,
                loadGrams = set.values.loadGrams,
                reps = set.values.reps,
                seconds = set.values.seconds,
                distanceMeters = set.values.distanceMeters,
            )
        }
        val (added, updated) = sets.partition { it.id == 0L }
        val updatedIds = updated.map { it.id }.toSet()
        sessions.deleteSets(old.filterNot { it.id in updatedIds })
        sessions.updateSets(updated)
        sessions.insertSets(added)
    }

    /** A cópia do exercício da lista, como num exercício acrescentado durante o treino. */
    private fun newRow(sessionId: Long, exercise: ExerciseEntity): WorkoutSessionExerciseEntity {
        val target = defaultTarget(exercise.type, exercise.defaultRestSeconds)
        return WorkoutSessionExerciseEntity(
            sessionId = sessionId,
            exerciseId = exercise.id,
            position = 0,
            name = exercise.name,
            muscle = exercise.muscle,
            type = exercise.type,
            targetRepsMin = target.repsMin,
            targetRepsMax = target.repsMax,
            targetSeconds = target.seconds,
            restSeconds = target.restSeconds,
            supersetWithNext = false,
        )
    }

    private fun observeWeekStart(): Flow<LocalDate> = flow {
        while (true) {
            emit(logicalDay.today().weekStart())
            val untilRollover = logicalDay.nextRollover().toEpochMilli() - logicalDay.nowMillis()
            delay(untilRollover.coerceIn(1, MAX_WEEK_CHECK_MS))
        }
    }.distinctUntilChanged()

    /**
     * Séries confirmadas dos treinos encerrados, do mais antigo ao mais novo, com grupo, tipo e nomes
     * gravados em cada treino.
     */
    suspend fun exportRows(
        muscleLabel: (MuscleGroup) -> String,
        typeLabel: (ExerciseType) -> String,
    ): List<CsvRow> = db.withTransaction {
        val rows = dao.getExportSets()
        var lastExerciseId = -1L
        var warmupNumber = 0
        var workNumber = 0
        rows.map { row ->
            if (row.sessionExerciseId != lastExerciseId) {
                lastExerciseId = row.sessionExerciseId
                warmupNumber = 0
                workNumber = 0
            }
            val setNumber = if (row.warmup) ++warmupNumber else ++workNumber
            CsvRow(
                day = LocalDate.ofEpochDay(row.epochDay),
                workout = row.workoutName,
                exercise = row.exerciseName,
                muscle = muscleLabel(row.muscle),
                type = typeLabel(row.type),
                setNumber = setNumber,
                warmup = row.warmup,
                values = SetValues(row.loadGrams, row.reps, row.seconds, row.distanceMeters),
            )
        }
    }
}

private fun DoneSetRow.toSetOnDay() = SetOnDay(
    sessionId = sessionId,
    day = LocalDate.ofEpochDay(epochDay),
    startedAt = startedAt,
    warmup = warmup,
    values = SetValues(loadGrams, reps, seconds, distanceMeters),
)

private fun WorkoutSetEntity.values() = SetValues(loadGrams, reps, seconds, distanceMeters)

private fun WorkoutSessionEntity.toHistoryEntry() =
    HistoryEntry(id, name, LocalDate.ofEpochDay(epochDay), startedAt, checkNotNull(endedAt))
