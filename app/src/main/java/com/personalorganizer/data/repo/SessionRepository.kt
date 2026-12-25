package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.HistorySetRow
import com.personalorganizer.data.db.WorkoutSessionEntity
import com.personalorganizer.data.db.WorkoutSessionExerciseEntity
import com.personalorganizer.data.db.WorkoutSetEntity
import com.personalorganizer.domain.workout.ConfirmResult
import com.personalorganizer.domain.workout.ExerciseBest
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.LastTime
import com.personalorganizer.domain.workout.MAX_STOPWATCH_SECONDS
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.SessionExercise
import com.personalorganizer.domain.workout.SessionSet
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.StartResult
import com.personalorganizer.domain.workout.WorkoutSession
import com.personalorganizer.domain.workout.WorkoutTarget
import com.personalorganizer.domain.workout.defaultTarget
import com.personalorganizer.domain.workout.groupBlocks
import com.personalorganizer.domain.workout.missingValue
import com.personalorganizer.domain.workout.nextSetId
import com.personalorganizer.domain.workout.restAfter
import com.personalorganizer.domain.workout.stopwatchElapsedSeconds
import com.personalorganizer.domain.workout.suggestedLoadGrams
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate

private const val AD_HOC_NAME = "Treino avulso"

/** Uma série de um treino em andamento, como o timer precisa dela. */
data class OpenSetState(val sessionId: Long, val values: SetValues, val targetSeconds: Int?, val confirmed: Boolean)

/** Dados do exercício no treino em andamento para a lista de troca. */
data class SessionExerciseSwapInfo(val sessionId: Long, val exerciseId: Long, val muscle: MuscleGroup)

/**
 * O treino em andamento. Cada toque é gravado na hora e em ordem; depois de encerrado, nada aqui o altera.
 * O treino montado nunca muda por causa do treino do dia.
 */
class SessionRepository(
    private val db: AppDatabase,
    private val logicalDay: LogicalDay,
    private val exercises: ExerciseRepository,
) {
    private val dao = db.sessions()
    private val mutex = Mutex()

    fun observeActiveId(): Flow<Long?> = dao.observeActiveId().distinctUntilChanged()

    fun observeSession(id: Long): Flow<WorkoutSession?> =
        db.invalidationTracker
            .createFlow("workout_sessions", "workout_session_exercises", "workout_sets", "exercises")
            // Uma leitura só, numa transação, para nunca emitir metade de uma gravação.
            .map { db.withTransaction { load(id) } }
            .distinctUntilChanged()

    /** Null se a série ou o treino em andamento dela já não existem. */
    suspend fun openSetState(setId: Long): OpenSetState? = write {
        openSet(setId)?.let { (set, exercise, session) ->
            OpenSetState(session.id, set.values(), exercise.targetSeconds, set.confirmedAt != null)
        }
    }

    suspend fun swapInfo(sessionExerciseId: Long): SessionExerciseSwapInfo? = write {
        val exercise = dao.getExercise(sessionExerciseId) ?: return@write null
        openSession(exercise.sessionId) ?: return@write null
        SessionExerciseSwapInfo(exercise.sessionId, exercise.exerciseId, exercise.muscle)
    }

    /** [workoutId] nulo começa um treino avulso, vazio. */
    suspend fun start(workoutId: Long?): StartResult = write {
        dao.activeId()?.let { return@write StartResult.AlreadyRunning(it) }
        val workouts = db.workouts()
        val workout = workoutId?.let { requireNotNull(workouts.getWorkout(it)) { "Treino não existe mais" } }
        val now = logicalDay.nowMillis()
        val session = WorkoutSessionEntity(
            workoutId = workout?.id,
            name = workout?.name ?: AD_HOC_NAME,
            epochDay = logicalDay.dayOf(Instant.ofEpochMilli(now)).toEpochDay(),
            startedAt = now,
            endedAt = null,
            lastActivityAt = now,
        )
        val saved = session.copy(id = dao.insertSession(session))
        if (workout != null) {
            var position = 0
            for (item in workouts.getItems(workout.id)) {
                val exercise = exercises.get(item.exerciseId) ?: continue
                val target = WorkoutTarget(
                    sets = item.sets,
                    warmupSets = item.warmupSets,
                    repsMin = item.targetRepsMin,
                    repsMax = item.targetRepsMax,
                    seconds = item.targetSeconds,
                    restSeconds = item.restSeconds,
                )
                insertExercise(saved, exercise, target, position++, item.supersetWithNext)
            }
        }
        StartResult.Started(saved.id)
    }

    /** Numa série já confirmada, um valor que a deixaria incompleta não é gravado. */
    suspend fun updateValues(setId: Long, values: SetValues) = editSet(setId) { set, exercise ->
        if (set.confirmedAt != null && missingValue(exercise.type, values) != null) return@editSet false
        dao.updateSets(listOf(set.with(values)))
        true
    }

    suspend fun confirm(setId: Long): ConfirmResult = write {
        val (stored, exercise, session) = openSet(setId) ?: return@write ConfirmResult.Unchanged
        if (stored.confirmedAt != null) return@write ConfirmResult.Unchanged
        val set = withStopwatchTime(stored)
        missingValue(exercise.type, set.values())?.let { return@write ConfirmResult.Missing(it) }

        markConfirmed(set)
        touched(session)
        val updated = checkNotNull(load(session.id))
        ConfirmResult.Confirmed(restAfter(updated, setId), nextSetId(updated, setId))
    }

    suspend fun unconfirm(setId: Long) = editSet(setId) { set, _ ->
        if (set.confirmedAt == null) return@editSet false
        dao.updateSets(listOf(set.copy(confirmedAt = null)))
        true
    }

    /** O aquecimento entra depois dos aquecimentos; a série de trabalho, no fim. */
    suspend fun addSet(sessionExerciseId: Long, warmup: Boolean) = editExercise(sessionExerciseId) { exercise, session ->
        val sets = dao.getSetsOfExercise(exercise.id)
        val sameKind = sets.filter { it.warmup == warmup }
        val last = lastSets(historyOf(session, listOf(exercise.exerciseId)), warmup)
        val values = last.getOrNull(sameKind.size)
            ?: sameKind.lastOrNull()?.values()
            ?: prefill(last, sameKind.size, exercise.type, exercise.targetRepsMin, exercise.targetSeconds)
        val index = if (warmup) sameKind.size else sets.size
        val first = sets.firstPosition()
        dao.updateSets(sets.drop(index).mapIndexed { offset, set -> set.copy(position = first + index + offset + 1) })
        dao.insertSets(listOf(newSet(exercise.id, first + index, warmup, values)))
        true
    }

    suspend fun removeSet(setId: Long) = editSet(setId) { set, exercise ->
        val first = dao.getSetsOfExercise(exercise.id).firstPosition()
        dao.deleteSets(listOf(set))
        reindexSets(dao.getSetsOfExercise(exercise.id), first)
        true
    }

    /** Soma o passo de carga a cada série de trabalho pendente; não faz nada se não houver sugestão. */
    suspend fun applySuggestedLoad(sessionExerciseId: Long) = editExercise(sessionExerciseId) { exercise, session ->
        val loaded = checkNotNull(load(session.id)).exercises.first { it.id == exercise.id }
        if (suggestedLoadGrams(loaded) == null) return@editExercise false
        val pending = dao.getSetsOfExercise(exercise.id).filter { !it.warmup && it.confirmedAt == null }
        dao.updateSets(pending.map { it.copy(loadGrams = it.loadGrams?.plus(loaded.loadStepGrams)) })
        true
    }

    suspend fun addExercises(sessionId: Long, exerciseIds: List<Long>) = editSession(sessionId) { session ->
        var position = dao.getExercises(session.id).size
        var added = false
        for (exerciseId in exerciseIds) {
            val exercise = exercises.get(exerciseId) ?: continue
            val target = defaultTarget(exercise.type, exercise.defaultRestSeconds)
            insertExercise(session, exercise, target, position++, supersetWithNext = false)
            added = true
        }
        added
    }

    /**
     * Sem série confirmada, o novo exercício entra no lugar. Com alguma, o antigo fica com elas, sozinho,
     * logo antes do bloco, e o novo assume o lugar (e o par) com as séries que faltavam.
     */
    suspend fun swap(sessionExerciseId: Long, newExerciseId: Long) =
        editExercise(sessionExerciseId) { old, session ->
            if (old.exerciseId == newExerciseId) return@editExercise false
            val new = exercises.get(newExerciseId) ?: return@editExercise false
            val sets = dao.getSetsOfExercise(old.id)
            val (confirmed, pending) = sets.partition { it.confirmedAt != null }
            val first = sets.firstPosition()
            // As séries novas começam na rodada seguinte à última já feita, para o bi-set continuar casado.
            val newFirst = first + confirmed.count { !it.warmup }
            // O alvo só continua valendo para um exercício do mesmo tipo; o descanso e o par continuam sempre.
            val sameType = new.type == old.type
            val default = defaultTarget(new.type, old.restSeconds)
            val replacement = old.copy(
                exerciseId = new.id,
                name = new.name,
                muscle = new.muscle,
                type = new.type,
                targetRepsMin = if (sameType) old.targetRepsMin else default.repsMin,
                targetRepsMax = if (sameType) old.targetRepsMax else default.repsMax,
                targetSeconds = if (sameType) old.targetSeconds else default.seconds,
            )
            var kinds = pending.map { it.warmup }
            // Se todas já estavam confirmadas, o novo ainda entra com uma série de trabalho.
            if (kinds.isEmpty() && confirmed.isNotEmpty()) kinds = listOf(false)

            val newId = if (confirmed.isEmpty()) {
                dao.updateExercises(listOf(replacement))
                dao.deleteSets(sets)
                old.id
            } else {
                val blocks = groupBlocks(dao.getExercises(session.id)) { it.supersetWithNext }
                val insertedId = dao.insertExercise(replacement.copy(id = 0))
                val reordered = blocks.flatMap { block ->
                    if (block.none { it.id == old.id }) {
                        block
                    } else {
                        listOf(old.copy(supersetWithNext = false)) +
                            block.map { if (it.id == old.id) replacement.copy(id = insertedId) else it }
                    }
                }
                dao.updateExercises(reordered.mapIndexed { position, row -> row.copy(position = position) })
                dao.deleteSets(pending)
                reindexSets(confirmed, first)
                insertedId
            }

            val history = historyOf(session, listOf(new.id))
            val rounds = mutableMapOf<Boolean, Int>()
            val replacementSets = kinds.mapIndexed { position, warmup ->
                val round = rounds.getOrDefault(warmup, 0)
                rounds[warmup] = round + 1
                val values = prefill(
                    lastSets(history, warmup),
                    round,
                    new.type,
                    replacement.targetRepsMin,
                    replacement.targetSeconds,
                )
                newSet(newId, newFirst + position, warmup, values)
            }
            dao.insertSets(replacementSets)
            true
        }

    suspend fun removeExercise(sessionExerciseId: Long) = editExercise(sessionExerciseId) { exercise, session ->
        removeExercises(session.id, setOf(exercise.id))
        true
    }

    suspend fun startStopwatch(setId: Long) = editSet(setId) { set, _ ->
        if (set.confirmedAt != null || set.stopwatchStartedAt != null) return@editSet false
        dao.updateSets(listOf(set.copy(stopwatchStartedAt = logicalDay.nowMillis())))
        true
    }

    /** Preenche o tempo, sem confirmar. Mais de 24 h é cortado em 24 h. */
    suspend fun stopStopwatch(setId: Long) = editSet(setId) { set, _ ->
        val startedAt = set.stopwatchStartedAt ?: return@editSet false
        val elapsed = elapsedSeconds(startedAt)
        val seconds = if (elapsed > 0) elapsed else set.seconds
        dao.updateSets(listOf(set.copy(seconds = seconds, stopwatchStartedAt = null)))
        true
    }

    /** Confirma todas as pendentes que têm o obrigatório e devolve quantas ficaram de fora. */
    suspend fun confirmAll(sessionId: Long): Int = write {
        val session = openSession(sessionId) ?: return@write 0
        val types = dao.getExercises(sessionId).associate { it.id to it.type }
        var skipped = 0
        var confirmed = false
        // Relê cada série porque confirmar uma preenche a carga das seguintes.
        for (id in dao.getSets(sessionId).map { it.id }) {
            val stored = dao.getSet(id) ?: continue
            if (stored.confirmedAt != null) continue
            val set = withStopwatchTime(stored)
            if (missingValue(types.getValue(set.sessionExerciseId), set.values()) != null) {
                skipped++
                continue
            }
            markConfirmed(set)
            confirmed = true
        }
        if (confirmed) touched(session)
        skipped
    }

    /**
     * Encerra o treino guardando só o que foi confirmado. Sem nenhuma série confirmada não faz nada e devolve
     * false. [endedAt] nulo é agora.
     */
    suspend fun finish(id: Long, endedAt: Long? = null): Boolean = write {
        val session = openSession(id) ?: return@write false
        val now = logicalDay.nowMillis()
        close(session, endedAt ?: now, lastActivityAt = now)
    }

    /**
     * Depois de restaurar um backup: o treino que veio em andamento nele é encerrado na última série confirmada, ou
     * apagado se não tem nenhuma. Um começado depois de [startedUpTo] já é deste aparelho.
     */
    suspend fun closeRestored(startedUpTo: Long) = write {
        for (session in dao.openSessions(startedUpTo)) {
            val endedAt = dao.getSets(session.id).mapNotNull { it.confirmedAt }.maxOrNull()
            if (endedAt == null) dao.deleteSession(session) else close(session, endedAt, lastActivityAt = endedAt)
        }
    }

    suspend fun touch(id: Long) = editSession(id) { true }

    suspend fun discard(id: Long) {
        write {
            val session = openSession(id) ?: return@write
            dao.deleteSession(session)
        }
    }

    /** Encerra guardando só as séries confirmadas; false, sem mudar nada, se não há nenhuma. */
    private suspend fun close(session: WorkoutSessionEntity, endedAt: Long, lastActivityAt: Long): Boolean {
        val (confirmed, pending) = dao.getSets(session.id).partition { it.confirmedAt != null }
        if (confirmed.isEmpty()) return false

        dao.deleteSets(pending)
        val kept = confirmed.groupBy { it.sessionExerciseId }
        // Encerrado não há mais rodadas a casar: as posições voltam a começar em 0.
        kept.values.forEach { reindexSets(it, first = 0) }
        removeExercises(session.id, dao.getExercises(session.id).map { it.id }.filterNot { it in kept }.toSet())
        dao.updateSession(session.copy(endedAt = endedAt, lastActivityAt = lastActivityAt))
        return true
    }

    private suspend fun <T> write(block: suspend () -> T): T = mutex.withLock { db.withTransaction { block() } }

    private suspend fun openSession(id: Long): WorkoutSessionEntity? =
        dao.getSession(id)?.takeIf { it.endedAt == null }

    private data class OpenSet(
        val set: WorkoutSetEntity,
        val exercise: WorkoutSessionExerciseEntity,
        val session: WorkoutSessionEntity,
    )

    private suspend fun openSet(setId: Long): OpenSet? {
        val set = dao.getSet(setId) ?: return null
        val exercise = dao.getExercise(set.sessionExerciseId) ?: return null
        val session = openSession(exercise.sessionId) ?: return null
        return OpenSet(set, exercise, session)
    }

    // As três funções `edit` só mexem em treino em andamento; [block] devolve se gravou algo.

    private suspend fun editSession(id: Long, block: suspend (WorkoutSessionEntity) -> Boolean) {
        write {
            val session = openSession(id) ?: return@write
            if (block(session)) touched(session)
        }
    }

    private suspend fun editExercise(
        sessionExerciseId: Long,
        block: suspend (WorkoutSessionExerciseEntity, WorkoutSessionEntity) -> Boolean,
    ) {
        write {
            val exercise = dao.getExercise(sessionExerciseId) ?: return@write
            val session = openSession(exercise.sessionId) ?: return@write
            if (block(exercise, session)) touched(session)
        }
    }

    private suspend fun editSet(
        setId: Long,
        block: suspend (WorkoutSetEntity, WorkoutSessionExerciseEntity) -> Boolean,
    ) {
        write {
            val (set, exercise, session) = openSet(setId) ?: return@write
            if (block(set, exercise)) touched(session)
        }
    }

    private suspend fun touched(session: WorkoutSessionEntity) {
        dao.updateSession(session.copy(lastActivityAt = logicalDay.nowMillis()))
    }

    private fun elapsedSeconds(startedAt: Long): Int =
        stopwatchElapsedSeconds(startedAt, logicalDay.nowMillis())

    /** Confirmar com o cronômetro rodando anota o tempo medido, de pelo menos 1 s. */
    private fun withStopwatchTime(set: WorkoutSetEntity): WorkoutSetEntity {
        val startedAt = set.stopwatchStartedAt ?: return set
        return set.copy(seconds = elapsedSeconds(startedAt).coerceAtLeast(1), stopwatchStartedAt = null)
    }

    /** Confirma e passa a carga para as séries de trabalho seguintes que ainda estão sem. */
    private suspend fun markConfirmed(set: WorkoutSetEntity) {
        dao.updateSets(listOf(set.copy(confirmedAt = logicalDay.nowMillis(), stopwatchStartedAt = null)))
        val load = set.loadGrams ?: return
        if (set.warmup) return
        val following = dao.getSetsOfExercise(set.sessionExerciseId).filter {
            it.position > set.position && !it.warmup && it.confirmedAt == null && it.loadGrams == null
        }
        dao.updateSets(following.map { it.copy(loadGrams = load) })
    }

    private suspend fun insertExercise(
        session: WorkoutSessionEntity,
        exercise: Exercise,
        target: WorkoutTarget,
        position: Int,
        supersetWithNext: Boolean,
    ) {
        val id = dao.insertExercise(
            WorkoutSessionExerciseEntity(
                sessionId = session.id,
                exerciseId = exercise.id,
                position = position,
                name = exercise.name,
                muscle = exercise.muscle,
                type = exercise.type,
                targetRepsMin = target.repsMin,
                targetRepsMax = target.repsMax,
                targetSeconds = target.seconds,
                restSeconds = target.restSeconds,
                supersetWithNext = supersetWithNext,
            ),
        )
        val history = historyOf(session, listOf(exercise.id))
        val sets = listOf(true to target.warmupSets, false to target.sets).flatMap { (warmup, count) ->
            val last = lastSets(history, warmup)
            List(count) { warmup to prefill(last, it, exercise.type, target.repsMin, target.seconds) }
        }
        dao.insertSets(sets.mapIndexed { index, (warmup, values) -> newSet(id, index, warmup, values) })
    }

    /** Tira os exercícios, refaz as posições e desfaz o par que ficou sem parceiro. */
    private suspend fun removeExercises(sessionId: Long, ids: Set<Long>) {
        if (ids.isEmpty()) return
        val rows = dao.getExercises(sessionId)
        val kept = groupBlocks(rows) { it.supersetWithNext }.flatMap { block ->
            val survivors = block.filterNot { it.id in ids }
            survivors.mapIndexed { index, row -> row.copy(supersetWithNext = survivors.size == 2 && index == 0) }
        }
        rows.filter { it.id in ids }.forEach { dao.deleteExercise(it) }
        dao.updateExercises(kept.mapIndexed { position, row -> row.copy(position = position) })
    }

    private suspend fun reindexSets(sets: List<WorkoutSetEntity>, first: Int) {
        dao.updateSets(sets.mapIndexed { index, set -> set.copy(position = first + index) })
    }

    private suspend fun historyOf(session: WorkoutSessionEntity, exerciseIds: List<Long>): List<HistorySetRow> =
        dao.history(exerciseIds, session.epochDay, session.startedAt)

    private suspend fun load(id: Long): WorkoutSession? {
        val session = dao.getSession(id) ?: return null
        val rows = dao.getExercises(id)
        val exerciseIds = rows.map { it.exerciseId }.distinct()
        val sets = dao.getSets(id).groupBy { it.sessionExerciseId }
        val library = db.workouts().getExercisesByIds(exerciseIds).associateBy { it.id }
        val history = historyOf(session, exerciseIds).groupBy { it.exerciseId }
        return WorkoutSession(
            id = session.id,
            workoutId = session.workoutId,
            name = session.name,
            day = LocalDate.ofEpochDay(session.epochDay),
            startedAt = session.startedAt,
            endedAt = session.endedAt,
            lastActivityAt = session.lastActivityAt,
            exercises = rows.map { row ->
                val exercise = library.getValue(row.exerciseId)
                val past = history[row.exerciseId].orEmpty()
                SessionExercise(
                    id = row.id,
                    exerciseId = row.exerciseId,
                    name = row.name,
                    muscle = row.muscle,
                    type = row.type,
                    equipment = exercise.equipment,
                    loadStepGrams = exercise.loadStepGrams,
                    note = exercise.note,
                    repsMin = row.targetRepsMin,
                    repsMax = row.targetRepsMax,
                    targetSeconds = row.targetSeconds,
                    restSeconds = row.restSeconds,
                    supersetWithNext = row.supersetWithNext,
                    sets = sessionSets(sets[row.id].orEmpty()),
                    lastTime = lastTimeOf(past),
                    best = bestOf(past),
                )
            },
        )
    }
}

/**
 * As posições são seguidas, com os aquecimentos primeiro, e começam acima de 0 no exercício que entrou por
 * troca: a posição menos os aquecimentos é a rodada da série de trabalho.
 */
private fun sessionSets(sets: List<WorkoutSetEntity>): List<SessionSet> {
    val warmups = sets.count { it.warmup }
    return sets.mapIndexed { index, set ->
        val round = if (set.warmup) index else set.position - warmups
        SessionSet(set.id, set.warmup, set.values(), set.stopwatchStartedAt, set.confirmedAt, round)
    }
}

private fun List<WorkoutSetEntity>.firstPosition(): Int = minOfOrNull { it.position } ?: 0

/** As séries do treino mais recente que teve série de trabalho do exercício. */
private fun lastSession(history: List<HistorySetRow>): List<HistorySetRow> {
    val last = history.lastOrNull { !it.warmup } ?: return emptyList()
    return history.filter { it.sessionId == last.sessionId }
}

private fun lastSets(history: List<HistorySetRow>, warmup: Boolean): List<SetValues> =
    lastSession(history).filter { it.warmup == warmup }.map { it.values() }

private fun lastTimeOf(history: List<HistorySetRow>): LastTime? {
    val day = lastSession(history).firstOrNull()?.epochDay ?: return null
    return LastTime(LocalDate.ofEpochDay(day), lastSets(history, warmup = false))
}

private fun bestOf(history: List<HistorySetRow>): ExerciseBest? {
    val work = history.filterNot { it.warmup }
    if (work.isEmpty()) return null
    val heaviest = work.maxWith(compareBy<HistorySetRow> { it.loadGrams ?: 0 }.thenBy { it.reps ?: 0 })
    return ExerciseBest(
        loadGrams = heaviest.loadGrams ?: 0,
        reps = heaviest.reps ?: 0,
        seconds = work.maxOf { it.seconds ?: 0 },
        distanceMeters = work.maxOf { it.distanceMeters ?: 0 },
    )
}

/** A série [index] da última vez, ou a última delas; sem histórico, o alvo com a carga vazia. */
private fun prefill(last: List<SetValues>, index: Int, type: ExerciseType, repsMin: Int?, seconds: Int?): SetValues =
    last.getOrNull(index) ?: last.lastOrNull() ?: when (type) {
        ExerciseType.LOAD_REPS, ExerciseType.BODYWEIGHT -> SetValues(reps = repsMin)
        ExerciseType.TIME, ExerciseType.CARDIO -> SetValues(seconds = seconds)
    }

private fun newSet(sessionExerciseId: Long, position: Int, warmup: Boolean, values: SetValues) = WorkoutSetEntity(
    sessionExerciseId = sessionExerciseId,
    position = position,
    warmup = warmup,
    loadGrams = values.loadGrams,
    reps = values.reps,
    seconds = values.seconds,
    distanceMeters = values.distanceMeters,
    stopwatchStartedAt = null,
    confirmedAt = null,
)

private fun WorkoutSetEntity.values() = SetValues(loadGrams, reps, seconds, distanceMeters)

private fun WorkoutSetEntity.with(values: SetValues) = copy(
    loadGrams = values.loadGrams,
    reps = values.reps,
    seconds = values.seconds,
    distanceMeters = values.distanceMeters,
)

private fun HistorySetRow.values() = SetValues(loadGrams, reps, seconds, distanceMeters)
