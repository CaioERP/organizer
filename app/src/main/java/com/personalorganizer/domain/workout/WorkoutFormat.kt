package com.personalorganizer.domain.workout

import java.math.BigDecimal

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
