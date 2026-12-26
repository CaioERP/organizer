package com.personalorganizer.feature.training.evolution

import com.personalorganizer.domain.workout.ChartMeasure
import com.personalorganizer.domain.workout.ChartPoint
import com.personalorganizer.domain.workout.ChartSeries
import com.personalorganizer.domain.workout.formatDuration
import com.personalorganizer.domain.workout.formatKg
import com.personalorganizer.ui.common.LinePoint
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val PtBr = Locale.forLanguageTag("pt-BR")
private val DayMonth = DateTimeFormatter.ofPattern("dd/MM", PtBr)
private val FullDate = DateTimeFormatter.ofPattern("dd/MM/yyyy", PtBr)
private val MonthName = DateTimeFormatter.ofPattern("MMMM", PtBr)
private val MonthNameYear = DateTimeFormatter.ofPattern("MMMM 'de' yyyy", PtBr)

private const val SINGLE_POINT_HINT_SENTENCE = "Faça mais um treino para ver a evolução."

/** Pontos do gráfico já agrupados em um ponto por dia, com o índice do recorde ajustado. */
data class MergedChartSeries(
    val points: List<LinePoint>,
    val recordIndex: Int?,
)

/**
 * Junta dois ou mais treinos no mesmo dia em um único ponto com o melhor valor do dia,
 * mantendo a ordem cronológica e atualizando [ChartSeries.recordIndex].
 */
fun mergeChartSeriesByDay(series: ChartSeries): MergedChartSeries {
    val byDay = linkedMapOf<LocalDate, MutableList<IndexedValue<ChartPoint>>>()
    series.points.withIndex().forEach { entry ->
        byDay.getOrPut(entry.value.day) { mutableListOf() }.add(entry)
    }
    var mergedRecordIndex: Int? = null
    val mergedPoints = byDay.entries.mapIndexed { mergedIndex, (day, entries) ->
        if (series.recordIndex != null && entries.any { it.index == series.recordIndex }) {
            mergedRecordIndex = mergedIndex
        }
        val best = entries.mapNotNull { it.value.value }.maxOrNull()
        LinePoint(day, best?.toChartFloat(series.measure))
    }
    return MergedChartSeries(mergedPoints, mergedRecordIndex)
}

fun formatChartMeasureValue(measure: ChartMeasure): (Float) -> String = { value ->
    if (!value.isFinite()) {
        ""
    } else {
        when (measure) {
            ChartMeasure.LOAD, ChartMeasure.EXTRA_LOAD -> "${formatFloatDecimals(value, 2)} kg"
            ChartMeasure.REPS -> "${value.roundToInt()} reps"
            ChartMeasure.TIME -> formatDuration(value.roundToInt())
            ChartMeasure.DISTANCE -> "${formatFloatDecimals(value, 2)} km"
        }
    }
}

/** Arredonda a força máxima estimada para até duas casas decimais, como o resto do app escreve carga. */
fun formatEstimatedMaxKg(grams: Int): String {
    val kg = BigDecimal.valueOf(grams.toLong(), 3)
        .setScale(2, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
        .replace('.', ',')
    return "$kg kg"
}

/** "18/12" no ano atual; "18/12/2025" em outros anos. */
fun formatEvolutionDate(day: LocalDate, today: LocalDate): String =
    (if (day.year == today.year) DayMonth else FullDate).format(day)

/** Texto completo que o TalkBack lê no nó único do gráfico de evolução do exercício. */
fun chartDescription(series: ChartSeries, today: LocalDate): String {
    val valid = series.points.filter { it.value != null }
    if (valid.isEmpty()) return ""
    val title = series.measure.spokenTitle()
    if (valid.size == 1) {
        val only = valid.single()
        val valueText = formatMeasureIntValue(series.measure, checkNotNull(only.value))
        val dateText = formatEvolutionDate(only.day, today)
        return "$title. $valueText em $dateText, 1 treino. $SINGLE_POINT_HINT_SENTENCE"
    }

    val first = valid.first()
    val last = valid.last()
    val firstText = formatMeasureIntValue(series.measure, checkNotNull(first.value))
    val lastText = formatMeasureIntValue(series.measure, checkNotNull(last.value))
    val sameMonth = YearMonth.from(first.day) == YearMonth.from(last.day)
    val periodFormatter = when {
        sameMonth -> if (first.day.year == today.year) DayMonth else FullDate
        first.day.year == today.year && last.day.year == today.year -> MonthName
        else -> MonthNameYear
    }
    val endBestValue = if (sameMonth) {
        valid.filter { it.day == last.day }.maxOf { checkNotNull(it.value) }
    } else {
        val lastMonth = YearMonth.from(last.day)
        valid.filter { YearMonth.from(it.day) == lastMonth }.maxOf { checkNotNull(it.value) }
    }
    val endBestText = formatMeasureIntValue(series.measure, endBestValue)
    val recordPoint = series.recordIndex?.let { series.points.getOrNull(it) }?.takeIf { it.value != null }
    val recordSentence = recordPoint?.let {
        val recordValue = formatMeasureIntValue(series.measure, checkNotNull(it.value))
        " Recorde $recordValue em ${formatEvolutionDate(it.day, today)}."
    }.orEmpty()
    val singleDayHint = if (valid.map { it.day }.distinct().size == 1) " $SINGLE_POINT_HINT_SENTENCE" else ""

    return "$title. De $firstText em ${periodFormatter.format(first.day)} " +
        "a $endBestText em ${periodFormatter.format(last.day)}, ${valid.size} treinos." +
        "$recordSentence Último, $lastText.$singleDayHint"
}

internal fun formatMeasureIntValue(measure: ChartMeasure, value: Int): String = when (measure) {
    ChartMeasure.LOAD, ChartMeasure.EXTRA_LOAD -> formatKg(value)
    ChartMeasure.REPS -> "$value reps"
    ChartMeasure.TIME -> formatDuration(value)
    ChartMeasure.DISTANCE -> "${formatKilometers(value)} km"
}

private fun Int.toChartFloat(measure: ChartMeasure): Float = when (measure) {
    ChartMeasure.LOAD, ChartMeasure.EXTRA_LOAD, ChartMeasure.DISTANCE -> this / 1_000f
    ChartMeasure.REPS, ChartMeasure.TIME -> this.toFloat()
}

private fun ChartMeasure.spokenTitle(): String = when (this) {
    ChartMeasure.LOAD -> "Maior carga por treino"
    ChartMeasure.EXTRA_LOAD -> "Maior carga extra por treino"
    ChartMeasure.REPS -> "Mais repetições por treino"
    ChartMeasure.TIME -> "Maior tempo por treino"
    ChartMeasure.DISTANCE -> "Maior distância por treino"
}

private fun formatFloatDecimals(value: Float, scale: Int): String {
    val factor = BigDecimal.TEN.pow(scale).toDouble()
    val scaled = (value.toDouble() * factor).roundToLong()
    return BigDecimal.valueOf(scaled, scale)
        .stripTrailingZeros()
        .toPlainString()
        .replace('.', ',')
}

private fun formatKilometers(meters: Int): String =
    BigDecimal.valueOf(meters.toLong(), 3)
        .setScale(2, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
        .replace('.', ',')
