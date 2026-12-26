package com.personalorganizer.ui.common

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** Um ponto do gráfico de linha. [value] nulo é dado ausente naquele dia, nunca zero. */
data class LinePoint(val day: LocalDate, val value: Float?)

/** Escala dos passos do eixo Y: numérica decimal ou segundos redondos para tempo. */
enum class AxisScale { NUMERIC, TIME_SECONDS }

/** Verdadeiro quando o ponto tem valor finito desenhável; `NaN` e infinito contam como ausentes. */
internal fun LinePoint.hasFiniteValue(): Boolean = value != null && value.isFinite()

/** Acima disso, os pontos somem e ficam só o recorde e o último. */
private const val MAX_DOTS = 30

/** Casas decimais consideradas nos valores; define o menor passo que o eixo pode usar. */
private const val MAX_DECIMALS = 2

/** Passos redondos dentro de uma década. */
private val NiceSteps = doubleArrayOf(1.0, 2.0, 2.5, 5.0)

/** Passos redondos em segundos: 1, 2, 5, 10, 15, 30 s; 1, 2, 5, 10, 15, 30 min; 1, 2, 5 h. */
private val BaseTimeStepsSeconds = doubleArrayOf(
    1.0, 2.0, 5.0, 10.0, 15.0, 30.0,
    60.0, 120.0, 300.0, 600.0, 900.0, 1_800.0,
    3_600.0, 7_200.0, 18_000.0,
)
private const val TEN_HOURS_SECONDS = 36_000.0

/**
 * Valores redondos (passos 1, 2, 2,5 ou 5 × 10ⁿ), de 3 a 4, cobrindo todos os pontos, nunca
 * negativos. O passo nunca é mais fino que os próprios dados (inteiros não ganham marca quebrada),
 * então quem consegue formatar os valores consegue formatar o eixo sem repetir rótulos.
 * Com todos os valores iguais, o valor fica na marca do meio.
 */
fun axisTicks(values: List<Float>, scale: AxisScale = AxisScale.NUMERIC): List<Float> {
    val finite = values.filter { it.isFinite() }
    if (finite.isEmpty()) return emptyList()
    val top = max(finite.max(), 0f)
    // Pela escrita decimal: converter o Float direto traria 40,1 como 40,099998.
    val min = max(finite.min(), 0f).toString().toDouble()
    val max = top.toString().toDouble()

    val resolution = 10.0.pow(-finite.maxOf(::decimals))
    // Com números enormes, um passo menor que isso não muda o Float e repetiria marcas.
    val smallest = max(resolution, 2.0 * Math.ulp(top))

    if (min == max) {
        // Folga de uns 5%. Prefere um passo redondo perto disso que divida o valor para ele ficar
        // na marca do meio; se o valor for quebrado demais, centraliza no passo de ~5%.
        val room = max(smallest, max * 0.05)
        val candidates = stepsFor(scale, smallest).takeWhile { it <= room * (1 + EPSILON) }.toList()
        val exactStep = candidates.lastOrNull { isMultiple(max, it) }
            ?.takeIf { max == 0.0 || it >= room * 0.2 }
        if (exactStep != null) {
            val low = max(0.0, floor(max / exactStep + EPSILON) - 1)
            return List(3) { ((low + it) * exactStep).toFloat() }
        }
        val step = candidates.lastOrNull() ?: stepsFor(scale, smallest).first()
        val midIndex = kotlin.math.round(max / step).toLong()
        val low = max(0.0, (midIndex - 1).toDouble())
        return List(3) { ((low + it) * step).toFloat() }
    }

    for (step in stepsFor(scale, smallest)) {
        val low = floor(min / step + EPSILON)
        var high = ceil(max / step - EPSILON)
        if (high - low > 3) continue
        if (high - low < 2) high = low + 2
        return List((high - low).toInt() + 1) { ((low + it) * step).toFloat() }
    }
    return emptyList() // Inalcançável: os passos crescem até caber.
}

private const val EPSILON = 1e-6

private fun decimals(value: Float): Int =
    value.toString().toBigDecimal().stripTrailingZeros().scale().coerceIn(0, MAX_DECIMALS)

private fun isMultiple(value: Double, step: Double): Boolean {
    val times = value / step
    return kotlin.math.abs(times - Math.round(times)) < EPSILON
}

private fun stepsFor(scale: AxisScale, smallest: Double): Sequence<Double> = when (scale) {
    AxisScale.NUMERIC -> niceSteps(smallest)
    AxisScale.TIME_SECONDS -> timeSteps(smallest)
}

/** Passos de tempo em segundos a partir de [smallest], continuando em múltiplos de 10 h. */
private fun timeSteps(smallest: Double): Sequence<Double> = sequence {
    yieldAll(BaseTimeStepsSeconds.asSequence())
    var decade = TEN_HOURS_SECONDS
    while (true) {
        for (multiplier in doubleArrayOf(1.0, 2.0, 5.0)) {
            yield(multiplier * decade)
        }
        decade *= 10.0
    }
}.filter { it >= smallest * (1 - EPSILON) }

/** Passos redondos a partir de [smallest], em ordem crescente, só os que são múltiplos dele. */
private fun niceSteps(smallest: Double): Sequence<Double> {
    val resolution = 10.0.pow(floor(log10(smallest) + EPSILON))
    return generateSequence(resolution) { it * 10 }
        .flatMap { decade -> NiceSteps.asSequence().map { it * decade } }
        .filter { it >= smallest * (1 - EPSILON) && isMultiple(it, resolution) }
}

/** Posição de [day] entre [first] e [last], de 0 a 1, proporcional à data. */
fun xFraction(day: LocalDate, first: LocalDate, last: LocalDate): Float {
    val span = ChronoUnit.DAYS.between(first, last)
    if (span <= 0) return 0.5f
    return (ChronoUnit.DAYS.between(first, day).toFloat() / span).coerceIn(0f, 1f)
}

/** Trechos contínuos (índices de [points]); um valor nulo interrompe a linha. */
fun segments(points: List<LinePoint>): List<List<Int>> {
    val result = mutableListOf<MutableList<Int>>()
    var open = false
    points.forEachIndexed { index, point ->
        if (!point.hasFiniteValue()) {
            open = false
        } else {
            if (!open) result.add(mutableListOf())
            result.last().add(index)
            open = true
        }
    }
    return result
}

/**
 * Índices que ganham ponto. Acima de 30 valores, só o recorde e o último, além dos isolados entre
 * duas lacunas, que sem o ponto sumiriam por não terem linha.
 */
fun visibleDots(points: List<LinePoint>, recordIndex: Int?): Set<Int> {
    val present = points.indices.filter { points[it].hasFiniteValue() }
    if (present.size <= MAX_DOTS) return present.toSet()
    val isolated = segments(points).filter { it.size == 1 }.map { it.single() }
    return buildSet {
        addAll(isolated)
        if (recordIndex != null && points.getOrNull(recordIndex)?.hasFiniteValue() == true) add(recordIndex)
        add(present.last())
    }
}
