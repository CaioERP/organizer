package com.personalorganizer.domain.workout

import java.math.BigDecimal

private const val MILLIS_PER_MINUTE = 60_000L

/** Minutos arredondados, no mínimo 1; um relógio atrasado também dá 1. */
fun workoutMinutes(startedAt: Long, endedAt: Long): Int =
    maxOf(1L, (endedAt - startedAt + MILLIS_PER_MINUTE / 2).floorDiv(MILLIS_PER_MINUTE)).toInt()

/** Quanto falta para [workoutMinutes] mudar, dado o tempo decorrido; o cronômetro do treino acorda nesse instante. */
fun millisUntilNextWorkoutMinute(elapsedMillis: Long): Long =
    MILLIS_PER_MINUTE - (elapsedMillis.coerceAtLeast(0L) + MILLIS_PER_MINUTE / 2) % MILLIS_PER_MINUTE

fun defaultLoadStepGrams(equipment: Equipment?): Int =
    if (equipment == Equipment.DUMBBELL) DUMBBELL_LOAD_STEP_GRAMS else DEFAULT_LOAD_STEP_GRAMS

/** 2500 → "2,5 kg". */
fun formatKg(grams: Int): String = formatKg(grams.toLong())

/** 2500 → "2,5 kg". */
fun formatKg(grams: Long): String {
    val kg = BigDecimal.valueOf(grams, 3).stripTrailingZeros().toPlainString()
    return "${kg.replace('.', ',')} kg"
}

/** 45 → "45s"; 65 → "1min05"; 120 → "2min". */
fun formatDuration(seconds: Int): String {
    val minutes = seconds / 60
    val rest = seconds % 60
    return when {
        minutes == 0 -> "${rest}s"
        rest == 0 -> "${minutes}min"
        else -> "${minutes}min${rest.toString().padStart(2, '0')}"
    }
}
