package com.personalorganizer.domain.workout

import java.time.LocalDate

private const val MAX_ESTIMATE_REPS = 12

/** Uma série de um treino encerrado, com o treino e o dia dele. */
data class SetOnDay(
    val sessionId: Long,
    val day: LocalDate,
    val startedAt: Long,
    val warmup: Boolean,
    val values: SetValues,
)

data class ExerciseHistory(
    val exerciseId: Long,
    val name: String,
    val muscle: MuscleGroup,
    val type: ExerciseType,
    val sets: List<SetOnDay>,
)

data class ExerciseHistoryRow(
    val exerciseId: Long,
    val name: String,
    val type: ExerciseType,
    val lastDay: LocalDate,
    val record: SetValues?,
)

enum class ChartMeasure { LOAD, EXTRA_LOAD, REPS, TIME, DISTANCE }

/** [value] nulo = treino sem esse dado: interrompe a linha. */
data class ChartPoint(val sessionId: Long, val day: LocalDate, val value: Int?)

data class ChartSeries(val measure: ChartMeasure, val points: List<ChartPoint>, val recordIndex: Int?)

// Nenhuma destas contas considera as séries de aquecimento, e nada do que calculam é gravado.

/**
 * Um ponto por treino, do mais antigo ao mais novo, com o maior valor do dia. Cardio tem distância e tempo, nessa
 * ordem; uma série sem dado em treino nenhum fica de fora.
 */
fun chartSeries(history: ExerciseHistory): List<ChartSeries> {
    val work = oldestFirst(history.sets)
    val sessions = work.groupBy { it.sessionId }.values
    val measures = when (history.type) {
        ExerciseType.LOAD_REPS -> listOf(ChartMeasure.LOAD)
        ExerciseType.BODYWEIGHT ->
            if (work.any { (it.values.loadGrams ?: 0) > 0 }) {
                listOf(ChartMeasure.EXTRA_LOAD)
            } else {
                listOf(ChartMeasure.REPS)
            }
        ExerciseType.TIME -> listOf(ChartMeasure.TIME)
        ExerciseType.CARDIO -> listOf(ChartMeasure.DISTANCE, ChartMeasure.TIME)
    }
    return measures.mapNotNull { measure ->
        val points = sessions.map { sets ->
            ChartPoint(sets.first().sessionId, sets.first().day, sets.mapNotNull { measure.valueOf(it.values) }.maxOrNull())
        }
        if (points.all { it.value == null }) return@mapNotNull null
        // Com cargas iguais o recorde é o de mais repetições, que pode não ser o primeiro ponto mais alto.
        val recordIndex = if (measure == ChartMeasure.LOAD || measure == ChartMeasure.EXTRA_LOAD) {
            val record = recordSet(history.type, work)?.sessionId
            points.indexOfFirst { it.sessionId == record }
        } else {
            val highest = points.maxOf { it.value ?: 0 }
            points.indexOfFirst { it.value == highest }
        }
        ChartSeries(measure, points, recordIndex.takeIf { it >= 0 })
    }
}

/**
 * A série do recorde, a mais antiga em caso de empate: maior carga e depois mais repetições; maior tempo; no
 * cardio, maior distância (o recorde de tempo do cardio se pede com [ExerciseType.TIME]).
 */
fun recordSet(type: ExerciseType, sets: List<SetOnDay>): SetOnDay? {
    val work = oldestFirst(sets)
    val byTime = compareBy<SetOnDay> { it.values.seconds ?: 0 }
    val order = when (type) {
        ExerciseType.LOAD_REPS, ExerciseType.BODYWEIGHT ->
            compareBy<SetOnDay> { it.values.loadGrams ?: 0 }.thenBy { it.values.reps ?: 0 }
        ExerciseType.TIME -> byTime
        ExerciseType.CARDIO ->
            if (work.any { (it.values.distanceMeters ?: 0) > 0 }) {
                compareBy { it.values.distanceMeters ?: 0 }
            } else {
                byTime
            }
    }
    // Entre iguais, `maxWithOrNull` devolve o primeiro, que aqui é o mais antigo.
    return work.maxWithOrNull(order)
}

/** Fórmula de Epley, até 12 repetições. Com 1 repetição é a própria carga. */
fun estimatedMaxGrams(loadGrams: Int, reps: Int): Int? = when {
    loadGrams <= 0 || reps !in 1..MAX_ESTIMATE_REPS -> null
    reps == 1 -> loadGrams
    // carga × (1 + reps / 30), arredondada, sem passar por ponto flutuante.
    else -> ((loadGrams.toLong() * (30 + reps) + 15) / 30).toInt()
}

/** A maior força estimada de todo o histórico; só existe em carga e repetições. */
fun bestEstimatedMax(history: ExerciseHistory): Int? {
    if (history.type != ExerciseType.LOAD_REPS) return null
    return history.sets
        .filterNot { it.warmup }
        .mapNotNull { estimatedMaxGrams(it.values.loadGrams ?: 0, it.values.reps ?: 0) }
        .maxOrNull()
}

/** Séries de trabalho por grupo na semana que começa em [weekStart]; grupo sem série não aparece. */
fun setsByMuscle(sets: List<Pair<MuscleGroup, SetOnDay>>, weekStart: LocalDate): Map<MuscleGroup, Int> {
    val week = weekStart..weekStart.plusDays(6)
    return sets
        .filter { (_, set) -> !set.warmup && set.day in week }
        .groupingBy { (muscle, _) -> muscle }
        .eachCount()
}

/** As séries de trabalho na ordem em que os treinos aconteceram. */
private fun oldestFirst(sets: List<SetOnDay>): List<SetOnDay> =
    sets.filterNot { it.warmup }.sortedWith(compareBy<SetOnDay> { it.day }.thenBy { it.startedAt }.thenBy { it.sessionId })

/** Carga zero é um valor; repetições, tempo e distância zerados são falta de dado. */
private fun ChartMeasure.valueOf(values: SetValues): Int? = when (this) {
    ChartMeasure.LOAD -> values.loadGrams
    ChartMeasure.EXTRA_LOAD -> values.loadGrams ?: 0
    ChartMeasure.REPS -> values.reps?.takeIf { it > 0 }
    ChartMeasure.TIME -> values.seconds?.takeIf { it > 0 }
    ChartMeasure.DISTANCE -> values.distanceMeters?.takeIf { it > 0 }
}
