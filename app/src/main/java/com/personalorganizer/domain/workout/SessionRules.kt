package com.personalorganizer.domain.workout

const val STALE_AFTER_MS = 4 * 60 * 60 * 1000L
const val MAX_STOPWATCH_SECONDS = 24L * 60 * 60
private const val MAX_LOAD_GRAMS = 1_000_000

fun stopwatchElapsedSeconds(startedAt: Long, nowMillis: Long): Int =
    ((nowMillis - startedAt) / 1_000).coerceIn(0, MAX_STOPWATCH_SECONDS).toInt()

/**
 * A próxima série a abrir depois de [after]: a parceira do bi-set ainda pendente; depois o resto do bloco,
 * alternando o par; depois os blocos seguintes; depois os anteriores. Com [after] nulo, a primeira pendente.
 */
fun nextSetId(session: WorkoutSession, after: Long?): Long? {
    val blocks = blocksOfSession(session)
    val index = blocks.indexOfFirst { block -> block.any { exercise -> exercise.sets.any { it.id == after } } }
    if (after == null || index < 0) return blocks.firstNotNullOfOrNull { firstPending(inTurnOrder(it)) }

    val block = blocks[index]
    partnerSet(block, after)?.takeIf { it.confirmedAt == null }?.let { return it.id }

    val ordered = inTurnOrder(block)
    val position = ordered.indexOfFirst { it.id == after }
    return firstPending(ordered.drop(position + 1))
        ?: firstPending(ordered.take(position))
        ?: blocks.drop(index + 1).firstNotNullOfOrNull { firstPending(inTurnOrder(it)) }
        ?: blocks.take(index).firstNotNullOfOrNull { firstPending(inTurnOrder(it)) }
}

/** Descanso que a confirmação de [setId] inicia; null se for aquecimento, meio de bi-set ou descanso 0. */
fun restAfter(session: WorkoutSession, setId: Long): Int? {
    val block = blocksOfSession(session)
        .firstOrNull { block -> block.any { exercise -> exercise.sets.any { it.id == setId } } }
        ?: return null
    if (block.flatMap { it.sets }.first { it.id == setId }.warmup) return null
    val partner = partnerSet(block, setId)
    if (partner != null && partner.confirmedAt == null) return null
    // No bi-set vale o descanso do segundo exercício.
    return block.last().restSeconds.takeIf { it > 0 }
}

fun missingValue(type: ExerciseType, values: SetValues): MissingValue? {
    val noReps = (values.reps ?: 0) < 1
    val noTime = (values.seconds ?: 0) < 1
    return when (type) {
        ExerciseType.LOAD_REPS -> when {
            values.loadGrams == null -> MissingValue.LOAD
            noReps -> MissingValue.REPS
            else -> null
        }
        ExerciseType.BODYWEIGHT -> MissingValue.REPS.takeIf { noReps }
        ExerciseType.TIME -> MissingValue.TIME.takeIf { noTime }
        ExerciseType.CARDIO -> MissingValue.TIME.takeIf { noTime && (values.distanceMeters ?: 0) < 1 }
    }
}

/** Séries que superaram o histórico anterior ao treino e tudo o que foi confirmado antes delas hoje. */
fun recordsOf(exercise: SessionExercise): Map<Long, RecordKind> {
    var best = exercise.best ?: return emptyMap()
    val records = mutableMapOf<Long, RecordKind>()
    exercise.sets
        .filter { !it.warmup && it.confirmedAt != null }
        .sortedBy { it.confirmedAt }
        .forEach { set ->
            val load = set.values.loadGrams ?: 0
            val reps = set.values.reps ?: 0
            val seconds = set.values.seconds ?: 0
            val distance = set.values.distanceMeters ?: 0
            val heavier = load > best.loadGrams
            val moreReps = load == best.loadGrams && reps > best.reps
            // Sem marca anterior de tempo ou distância não há o que superar.
            val longer = best.seconds > 0 && seconds > best.seconds
            val farther = best.distanceMeters > 0 && distance > best.distanceMeters
            val kind = when (exercise.type) {
                ExerciseType.LOAD_REPS, ExerciseType.BODYWEIGHT -> when {
                    heavier -> RecordKind.LOAD
                    moreReps -> RecordKind.REPS
                    else -> null
                }
                ExerciseType.TIME -> RecordKind.TIME.takeIf { longer }
                ExerciseType.CARDIO -> when {
                    farther -> RecordKind.DISTANCE
                    longer -> RecordKind.TIME
                    else -> null
                }
            }
            if (kind != null) records[set.id] = kind
            best = ExerciseBest(
                loadGrams = if (heavier) load else best.loadGrams,
                reps = if (heavier || moreReps) reps else best.reps,
                seconds = if (longer) seconds else best.seconds,
                distanceMeters = if (farther) distance else best.distanceMeters,
            )
        }
    return records
}

/**
 * Carga sugerida quando a última vez chegou ao topo da faixa em todas as séries. Não é gravada: some quando a
 * carga das séries pendentes deixa de ser a da última vez, ou quando não há mais pendentes.
 */
fun suggestedLoadGrams(exercise: SessionExercise): Int? {
    val repsMax = exercise.repsMax ?: return null
    val last = exercise.lastTime?.sets?.takeIf { it.isNotEmpty() } ?: return null
    val work = exercise.sets.filterNot { it.warmup }
    if (last.size < work.size || last.any { (it.reps ?: 0) < repsMax }) return null

    val loads = work.withIndex()
        .filter { it.value.confirmedAt == null }
        .map { (index, set) -> set.values.loadGrams?.takeIf { it == last[index].loadGrams } ?: return null }
    val heaviest = loads.maxOrNull() ?: return null
    return (heaviest + exercise.loadStepGrams).takeIf { it <= MAX_LOAD_GRAMS }
}

/** Carga vezes repetições das séries confirmadas, sem aquecimento. */
fun volumeGrams(session: WorkoutSession): Long =
    session.exercises
        .flatMap { it.sets }
        .filter { !it.warmup && it.confirmedAt != null }
        .sumOf { (it.values.loadGrams ?: 0).toLong() * (it.values.reps ?: 0) }

/** Relógio atrasado dá diferença negativa e conta como não parado. */
fun isStale(session: WorkoutSession, nowMillis: Long): Boolean =
    nowMillis - session.lastActivityAt >= STALE_AFTER_MS

private fun blocksOfSession(session: WorkoutSession): List<List<SessionExercise>> =
    groupBlocks(session.exercises) { it.supersetWithNext }

/** A série da mesma rodada, e do mesmo tipo (aquecimento ou trabalho), no outro exercício do bi-set. */
private fun partnerSet(block: List<SessionExercise>, setId: Long): SessionSet? {
    if (block.size < 2) return null
    val own = block.first { exercise -> exercise.sets.any { it.id == setId } }
    val partner = block.first { it !== own }
    val set = own.sets.first { it.id == setId }
    return partner.sets.firstOrNull { it.warmup == set.warmup && it.round == set.round }
}

/** As séries do bloco na ordem em que são feitas: aquecimentos e depois as de trabalho, alternando o par. */
private fun inTurnOrder(block: List<SessionExercise>): List<SessionSet> =
    listOf(true, false).flatMap { warmup ->
        // A ordenação é estável: na mesma rodada, o primeiro exercício do par vem antes.
        block.flatMap { exercise -> exercise.sets.filter { it.warmup == warmup } }.sortedBy { it.round }
    }

private fun firstPending(sets: List<SessionSet>): Long? = sets.firstOrNull { it.confirmedAt == null }?.id
