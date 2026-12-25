package com.personalorganizer.feature.training.body

import android.content.res.Resources
import com.personalorganizer.R
import com.personalorganizer.data.repo.Measurement
import com.personalorganizer.domain.workout.BodyMetric
import com.personalorganizer.domain.workout.formatMeasurement
import com.personalorganizer.feature.today.monthPtBr
import com.personalorganizer.feature.training.labelRes
import com.personalorganizer.ui.common.LinePoint
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val PtBr = Locale.forLanguageTag("pt-BR")
private val DayMonth = DateTimeFormatter.ofPattern("dd/MM", PtBr)
private val FullDate = DateTimeFormatter.ofPattern("dd/MM/yyyy", PtBr)
private val MonthName = DateTimeFormatter.ofPattern("MMMM", PtBr)
private val MonthNameYear = DateTimeFormatter.ofPattern("MMMM 'de' yyyy", PtBr)

/** Quantas unidades guardadas (g ou mm) há em uma unidade mostrada (kg ou cm). */
private val BodyMetric.storedPerUnit: Int get() = if (this == BodyMetric.WEIGHT) 1_000 else 10

/** "Peso (kg)". */
internal fun Resources.metricWithUnit(metric: BodyMetric): String = getString(
    R.string.body_label_with_unit,
    getString(metric.labelRes),
    getString(if (metric == BodyMetric.WEIGHT) R.string.body_unit_kg else R.string.body_unit_cm),
)

/** O número sem a unidade, como a pessoa o digitaria: "82,5". */
internal fun inputText(metric: BodyMetric, value: Int): String =
    formatMeasurement(metric, value).substringBeforeLast(' ')

/** "18/12"; de outro ano, "18/12/2025". */
internal fun formatRowDate(day: LocalDate, today: LocalDate): String =
    (if (day.year == today.year) DayMonth else FullDate).format(day)

/** "18 de dezembro"; de outro ano, "18 de dezembro de 2025". */
internal fun Resources.formatPhotoDay(day: LocalDate, today: LocalDate): String = if (day.year == today.year) {
    getString(R.string.progress_photos_day, day.dayOfMonth, monthPtBr(day.month))
} else {
    getString(R.string.progress_photos_day_year, day.dayOfMonth, monthPtBr(day.month), day.year)
}

/** "18/12/2026". */
internal fun formatFullDate(day: LocalDate): String = FullDate.format(day)

internal fun chartPoints(measurements: List<Measurement>): List<LinePoint> =
    measurements.map { LinePoint(it.day, it.value.toFloat() / it.metric.storedPerUnit) }

/** Uma casa, como o que é guardado: as marcas do eixo caem em valores quebrados. */
internal fun formatChartValue(metric: BodyMetric, value: Float): String =
    formatMeasurement(metric, (value * 10).roundToInt() * (metric.storedPerUnit / 10))

/** Todo o texto do gráfico para o TalkBack. [measurements] vem da mais antiga para a mais nova. */
internal fun Resources.chartDescription(
    metric: BodyMetric,
    measurements: List<Measurement>,
    today: LocalDate,
): String {
    val first = measurements.first()
    val last = measurements.last()
    val name = getString(metric.labelRes)
    val lastValue = formatMeasurement(metric, last.value)
    val lastDate = formatRowDate(last.day, today)
    if (measurements.size == 1) {
        return getString(
            R.string.body_chart_description_single,
            name,
            lastValue,
            lastDate,
            getString(R.string.body_single_hint),
        )
    }
    // No mesmo mês, o nome dele se repetiria ("de ... em dezembro a ... em dezembro"): valem as datas.
    val period = when {
        YearMonth.from(first.day) == YearMonth.from(last.day) -> DayMonth
        first.day.year == last.day.year -> MonthName
        else -> MonthNameYear
    }
    return getString(
        R.string.body_chart_description,
        name,
        formatMeasurement(metric, first.value),
        period.format(first.day),
        lastValue,
        period.format(last.day),
        getQuantityString(R.plurals.body_measure_count, measurements.size, measurements.size),
        lastDate,
    )
}
