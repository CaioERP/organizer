package com.personalorganizer.feature.training.session

import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.MissingValue
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.formatKg
import com.personalorganizer.domain.workout.missingValue
import java.math.BigDecimal
import java.math.RoundingMode

internal const val MAX_LOAD_GRAMS = 1_000_000
internal const val MAX_DISTANCE_METERS = 1_000_000
internal const val MAX_REPS = 999
internal const val MIN_TIME_SECONDS = 5
internal const val MAX_TIME_SECONDS = 7_200
internal const val TIME_STEP_SECONDS = 5
internal const val MAX_CARDIO_MINUTES = 1_440
internal const val LOAD_LENGTH = 7
internal const val REPS_LENGTH = 3
internal const val CARDIO_MINUTES_LENGTH = 4
internal const val CARDIO_SECONDS_LENGTH = 2
internal const val DISTANCE_LENGTH = 7

internal fun filterLoadInput(text: String): String =
    text.filter { char -> char.isDigit() || char == ',' || char == '.' }.take(LOAD_LENGTH)

internal fun filterRepsInput(text: String): String =
    text.filter(Char::isDigit).take(REPS_LENGTH)

internal fun filterCardioMinutesInput(text: String): String =
    text.filter(Char::isDigit).take(CARDIO_MINUTES_LENGTH)

internal fun filterCardioSecondsInput(text: String): String =
    text.filter(Char::isDigit).take(CARDIO_SECONDS_LENGTH)

/** Aceita dígitos, uma vírgula ou ponto, e até duas casas decimais. */
internal fun filterDistanceInput(text: String): String {
    val out = StringBuilder()
    var decimals = -1
    for (ch in text) {
        when {
            ch.isDigit() -> {
                if (decimals >= 2) continue
                out.append(ch)
                if (decimals >= 0) decimals++
            }
            (ch == ',' || ch == '.') && decimals < 0 -> {
                out.append(ch)
                decimals = 0
            }
        }
        if (out.length >= DISTANCE_LENGTH) break
    }
    return out.toString()
}

/** "42,5" ou "42.5" → 42500; null se não é um número. */
internal fun loadGramsOf(text: String): Long? {
    val number = text.trim().replace(',', '.').removeSuffix(".")
    val complete = if (number.startsWith(".")) "0$number" else number
    return complete.toBigDecimalOrNull()?.movePointRight(3)?.setScale(0, RoundingMode.HALF_UP)?.toLong()
}

/** "3,25" ou "3.25" → 3250; acima de 1.000 km devolve `MAX_DISTANCE_METERS + 1`; null se não é um número. */
internal fun distanceMetersOf(text: String): Long? {
    val number = text.trim().replace(',', '.').removeSuffix(".")
    if (number.isEmpty()) return null
    val complete = if (number.startsWith(".")) "0$number" else number
    val meters = complete.toBigDecimalOrNull()?.movePointRight(3)?.setScale(0, RoundingMode.HALF_UP) ?: return null
    return if (meters > BigDecimal.valueOf(MAX_DISTANCE_METERS.toLong())) {
        MAX_DISTANCE_METERS + 1L
    } else {
        meters.toLong()
    }
}

internal fun stepLoadText(
    typedText: String?,
    storedGrams: Int?,
    stepGrams: Int,
    up: Boolean,
): String? {
    val current = if (typedText != null) loadGramsOf(typedText) else storedGrams?.toLong()
    if (current == null && !up) return null
    val step = if (up) stepGrams else -stepGrams
    val next = ((current ?: 0L) + step).coerceIn(0L, MAX_LOAD_GRAMS.toLong()).toInt()
    return formatKg(next).removeSuffix(" kg")
}

internal fun stepRepsText(
    typedText: String?,
    storedReps: Int?,
    up: Boolean,
): String? {
    val current = if (typedText != null) typedText.toIntOrNull() else storedReps
    if (current == null && !up) return null
    val next = ((current ?: 0) + if (up) 1 else -1).coerceIn(1, MAX_REPS)
    return next.toString()
}

internal fun stepTimeSeconds(current: Int, up: Boolean): Int {
    if ((current <= MIN_TIME_SECONDS && !up) || (current >= MAX_TIME_SECONDS && up)) return current
    return if (up) {
        ((current / TIME_STEP_SECONDS + 1) * TIME_STEP_SECONDS).coerceIn(MIN_TIME_SECONDS, MAX_TIME_SECONDS)
    } else {
        ((current - 1) / TIME_STEP_SECONDS * TIME_STEP_SECONDS).coerceIn(MIN_TIME_SECONDS, MAX_TIME_SECONDS)
    }
}

internal fun missingErrorKind(type: ExerciseType, what: MissingValue): FieldErrorKind =
    if (type == ExerciseType.CARDIO && what == MissingValue.TIME) {
        FieldErrorKind.MISSING_CARDIO
    } else {
        when (what) {
            MissingValue.LOAD -> FieldErrorKind.MISSING_LOAD
            MissingValue.REPS -> FieldErrorKind.MISSING_REPS
            MissingValue.TIME -> FieldErrorKind.MISSING_TIME
        }
    }

internal fun parseCardioSeconds(minText: String, secText: String): Pair<Int?, FieldErrorKind?> {
    val sec = if (secText.isBlank()) 0 else secText.toIntOrNull() ?: return null to FieldErrorKind.CARDIO_SECONDS_RANGE
    if (sec !in 0..59) return null to FieldErrorKind.CARDIO_SECONDS_RANGE
    val min = if (minText.isBlank()) 0 else minText.toIntOrNull() ?: return null to FieldErrorKind.CARDIO_TIME_RANGE
    if (min > MAX_CARDIO_MINUTES) return null to FieldErrorKind.CARDIO_TIME_RANGE
    return (min * 60 + sec).takeIf { it > 0 } to null
}

internal fun parseDistanceMeters(text: String): Pair<Int?, FieldErrorKind?> {
    val meters = if (text.isBlank()) {
        null
    } else {
        distanceMetersOf(text) ?: return null to FieldErrorKind.MISSING_CARDIO
    }
    if (meters != null && meters > MAX_DISTANCE_METERS) return null to FieldErrorKind.DISTANCE_RANGE
    return meters?.toInt()?.takeIf { it > 0 } to null
}

internal fun parseLoadGrams(text: String): Pair<Int?, FieldErrorKind?> {
    val grams = if (text.isBlank()) {
        null
    } else {
        loadGramsOf(text) ?: return null to FieldErrorKind.MISSING_LOAD
    }
    if (grams != null && grams > MAX_LOAD_GRAMS) return null to FieldErrorKind.LOAD_RANGE
    return grams?.toInt() to null
}

internal sealed interface SetParseResult {
    data class Valid(val values: SetValues) : SetParseResult
    data class Invalid(val error: FieldErrorKind) : SetParseResult
}

internal fun parseEditorSetValues(
    type: ExerciseType,
    loadText: String?,
    repsText: String,
    targetSeconds: Int?,
    minutesText: String,
    secondsText: String,
    distanceText: String,
): SetParseResult {
    val values = when (type) {
        ExerciseType.LOAD_REPS, ExerciseType.BODYWEIGHT -> {
            val (grams, loadErr) = if (loadText != null) parseLoadGrams(loadText) else (null to null)
            if (loadErr != null) return SetParseResult.Invalid(loadErr)
            val reps = repsText.toIntOrNull()?.takeIf { it > 0 }
            SetValues(loadGrams = grams, reps = reps)
        }
        ExerciseType.TIME -> {
            val seconds = targetSeconds?.takeIf { it in 1..MAX_TIME_SECONDS }
            SetValues(seconds = seconds)
        }
        ExerciseType.CARDIO -> {
            val (totalSeconds, timeErr) = parseCardioSeconds(minutesText, secondsText)
            if (timeErr != null) return SetParseResult.Invalid(timeErr)
            val (meters, distErr) = parseDistanceMeters(distanceText)
            if (distErr != null) return SetParseResult.Invalid(distErr)
            SetValues(seconds = totalSeconds, distanceMeters = meters)
        }
    }
    missingValue(type, values)?.let { return SetParseResult.Invalid(missingErrorKind(type, it)) }
    return SetParseResult.Valid(values)
}
