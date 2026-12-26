package com.personalorganizer.domain.workout

import java.math.BigDecimal
import java.math.RoundingMode

private val NUMBER = Regex("""\d{1,6}([.,]\d{0,6})?|[.,]\d{1,6}""")
private val DECIMAL = Regex("""\d+([.,]\d*)?|[.,]\d+""")

/**
 * O valor digitado, na unidade guardada: gramas para o peso, milímetros para as circunferências. Aceita
 * vírgula ou ponto e arredonda para uma casa. Nulo se for inválido ou estiver fora da faixa (peso de 20 a
 * 400 kg; circunferências de 10 a 300 cm).
 */
fun parseMeasurement(metric: BodyMetric, text: String): Int? {
    val trimmed = text.trim()
    if (!NUMBER.matches(trimmed)) return null
    val typed = BigDecimal(trimmed.replace(',', '.')).setScale(1, RoundingMode.HALF_UP)
    val range = if (metric == BodyMetric.WEIGHT) 20..400 else 10..300
    if (typed < range.first.toBigDecimal() || typed > range.last.toBigDecimal()) return null
    return typed.movePointRight(if (metric == BodyMetric.WEIGHT) 3 else 1).intValueExact()
}

/** Indica se o texto digitado já passa do limite superior da medida (mesmo antes de sair do campo). */
fun isAboveMaximum(metric: BodyMetric, text: String): Boolean {
    val trimmed = text.trim()
    if (!DECIMAL.matches(trimmed)) return false
    val typed = BigDecimal(trimmed.replace(',', '.')).setScale(1, RoundingMode.HALF_UP)
    val max = if (metric == BodyMetric.WEIGHT) 400 else 300
    return typed > max.toBigDecimal()
}

/** "82,5 kg", "91 cm". */
fun formatMeasurement(metric: BodyMetric, value: Int): String {
    if (metric == BodyMetric.WEIGHT) return formatKg(value)
    val centimeters = value.toBigDecimal().movePointLeft(1).stripTrailingZeros().toPlainString().replace('.', ',')
    return "$centimeters cm"
}
