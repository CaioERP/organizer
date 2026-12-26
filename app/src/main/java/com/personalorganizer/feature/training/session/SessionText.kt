package com.personalorganizer.feature.training.session

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.LastTime
import com.personalorganizer.domain.workout.RecordKind
import com.personalorganizer.domain.workout.SetValues
import com.personalorganizer.domain.workout.formatDuration
import com.personalorganizer.domain.workout.formatKg
import com.personalorganizer.ui.theme.appendNumeric
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Os textos do treino em andamento, em pt-BR, sem `Resources`: assim têm teste puro. */

private const val EMPTY = "–"

/** "40 kg × 10", "– × 8", "45s", "20min, 3,2 km". */
fun setText(type: ExerciseType, values: SetValues): String {
    val load = values.loadGrams?.let(::formatKg)
    val reps = values.reps
    return when (type) {
        ExerciseType.LOAD_REPS -> "${load ?: EMPTY} × ${reps ?: EMPTY}"
        ExerciseType.BODYWEIGHT -> when {
            load != null -> "$load × ${reps ?: EMPTY}"
            reps != null -> "$reps reps"
            else -> EMPTY
        }
        ExerciseType.TIME -> values.seconds?.let(::formatDuration) ?: EMPTY
        ExerciseType.CARDIO -> listOfNotNull(
            values.seconds?.let(::formatDuration),
            values.distanceMeters?.let { "${kilometers(it)} km" },
        ).joinToString(", ").ifEmpty { EMPTY }
    }
}

/** O que o TalkBack lê numa série: rótulo, valores por extenso, estado e recorde. */
fun setDescription(
    label: String,
    type: ExerciseType,
    values: SetValues,
    confirmed: Boolean,
    record: RecordKind?,
): String {
    val load = values.loadGrams?.let { spokenCount(formatKg(it).removeSuffix(" kg"), "quilo", "quilos") }
    val reps = values.reps?.let { spokenCount("$it", "repetição", "repetições") }
    val time = values.seconds?.let(::spokenDuration)
    val distance = values.distanceMeters?.let { spokenCount(kilometers(it), "quilômetro", "quilômetros") }
    val spoken = when (type) {
        ExerciseType.LOAD_REPS -> listOf(load ?: "sem carga", reps ?: "sem repetições")
        ExerciseType.BODYWEIGHT -> listOfNotNull(load, reps ?: "sem repetições")
        ExerciseType.TIME -> listOf(time ?: "sem tempo")
        ExerciseType.CARDIO -> listOfNotNull(time, distance).ifEmpty { listOf("sem tempo") }
    }
    val state = if (confirmed) "confirmada" else "não confirmada"
    return (listOf(label) + spoken + state + listOfNotNull(record?.let(::recordText))).joinToString(", ")
}

/** O campo da carga para o leitor de tela: "carga, 40 quilos", "carga, vazia". */
fun loadFieldDescription(text: String): String {
    val number = text.trimEnd(',', '.').replace('.', ',')
    return "carga, " + if (number.isEmpty()) "vazia" else spokenCount(number, "quilo", "quilos")
}

/** "repetições, 10", "repetições, vazias". */
fun repsFieldDescription(text: String): String = "repetições, " + text.ifEmpty { "vazias" }

/** "minutos, 20", "minutos, vazios". */
fun minutesFieldDescription(text: String): String = "minutos, " + if (text.isEmpty()) "vazios" else spokenCount(text, "minuto", "minutos")

/** "segundos, 30", "segundos, vazios". */
fun secondsFieldDescription(text: String): String = "segundos, " + if (text.isEmpty()) "vazios" else spokenCount(text, "segundo", "segundos")

/** "distância, 3,2 quilômetros", "distância, vazia". */
fun distanceFieldDescription(text: String): String {
    val number = text.trimEnd(',', '.').replace('.', ',')
    return "distância, " + if (number.isEmpty()) "vazia" else spokenCount(number, "quilômetro", "quilômetros")
}

/** 45 → "45 s"; 90 → "1min30". */
fun timedTargetText(seconds: Int): String = if (seconds < 60) "$seconds s" else formatDuration(seconds)

/** 90 → "1:30"; 3605 → "1:00:05". */
fun stopwatchClockText(seconds: Int): String = if (seconds >= 3_600) {
    "${seconds / 3_600}:${((seconds % 3_600) / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}"
} else {
    clockText(seconds)
}

/** 3200 → "3,2". */
fun distanceInputText(meters: Int): String = kilometers(meters)

/** "Última vez (18/12): 40 kg × 10, 10, 8"; com cargas diferentes, cada série por inteiro. */
fun lastTimeText(lastTime: LastTime?, type: ExerciseType, today: LocalDate): String {
    val sets = lastTime?.sets.orEmpty()
    if (lastTime == null || sets.isEmpty()) return "Primeira vez neste exercício"
    val pattern = if (lastTime.day.year == today.year) "dd/MM" else "dd/MM/yyyy"
    val day = lastTime.day.format(DateTimeFormatter.ofPattern(pattern))
    return "Última vez ($day): ${summary(sets, type)}"
}

fun recordText(kind: RecordKind): String = "recorde de " + when (kind) {
    RecordKind.LOAD -> "carga"
    RecordKind.REPS -> "repetições"
    RecordKind.TIME -> "tempo"
    RecordKind.DISTANCE -> "distância"
}

/** 65 → "1 minuto e 5 segundos". */
fun spokenDuration(seconds: Int): String {
    val minutes = seconds / 60
    val rest = seconds % 60
    val spokenMinutes = spokenCount("$minutes", "minuto", "minutos")
    val spokenSeconds = spokenCount("$rest", "segundo", "segundos")
    return when {
        minutes == 0 -> spokenSeconds
        rest == 0 -> spokenMinutes
        else -> "$spokenMinutes e $spokenSeconds"
    }
}

/** Como se diz um descanso: 90 → "1 minuto e 30". */
fun spokenRest(seconds: Int): String {
    val spoken = spokenDuration(seconds)
    return if (seconds > 60 && seconds % 60 != 0) spoken.substringBeforeLast(' ') else spoken
}

/** 90 → "1:30". */
fun clockText(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

private fun summary(sets: List<SetValues>, type: ExerciseType): String = when (type) {
    ExerciseType.LOAD_REPS, ExerciseType.BODYWEIGHT -> {
        val load = sets.first().loadGrams
        if (sets.any { it.loadGrams != load }) {
            sets.joinToString(", ") { setText(type, it) }
        } else {
            val reps = sets.joinToString(", ") { it.reps?.toString() ?: EMPTY }
            when {
                load != null -> "${formatKg(load)} × $reps"
                type == ExerciseType.BODYWEIGHT -> "$reps reps"
                else -> "$EMPTY × $reps"
            }
        }
    }
    ExerciseType.TIME -> sets.joinToString(", ") { setText(type, it) }
    // Cada série de cardio já tem vírgula (tempo, distância).
    ExerciseType.CARDIO -> sets.joinToString("; ") { setText(type, it) }
}

private fun spokenCount(number: String, one: String, many: String) = "$number ${if (number == "1") one else many}"

/** Algarismos em `numeric`: o zero da Atkinson é cortado. */
fun numericDigits(text: String): AnnotatedString = buildAnnotatedString {
    var start = 0
    for (match in Regex("""\d+(?:[,/]\d+)*""").findAll(text)) {
        append(text.substring(start, match.range.first))
        appendNumeric(match.value)
        start = match.range.last + 1
    }
    append(text.substring(start))
}

/** 3200 → "3,2". */
private fun kilometers(meters: Int): String =
    BigDecimal.valueOf(meters.toLong(), 3)
        .setScale(2, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
        .replace('.', ',')
