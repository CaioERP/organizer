package com.personalorganizer.feature.checkin

import com.personalorganizer.domain.model.CategoryConfig
import java.math.BigDecimal
import java.math.RoundingMode

/** Passo dos botões − e +: o menor `quickStep`, ou um padrão pela unidade. */
fun numberStepFor(config: CategoryConfig.Number): Double {
    config.quickSteps.filter { it > 0.0 }.minOrNull()?.let { return it }
    return when (config.unit.trim().lowercase()) {
        "h" -> 0.5
        "ml" -> 250.0
        "passos" -> 1000.0
        "min" -> 5.0
        else -> 1.0
    }
}

/**
 * Soma ou subtrai [step] de [current] (nulo conta como 0), sem passar de 0 para baixo nem deixar resíduo de
 * ponto flutuante. A conta é decimal e guarda até 3 casas, para não perder valores como `1,125 + 0,5`.
 */
fun stepNumber(current: Double?, step: Double, up: Boolean): Double {
    val base = BigDecimal.valueOf(current ?: 0.0)
    val delta = BigDecimal.valueOf(step)
    val raw = if (up) base.add(delta) else base.subtract(delta)
    return raw.max(BigDecimal.ZERO).setScale(3, RoundingMode.HALF_UP).toDouble()
}

/**
 * Valor de partida dos botões −, + e dos atalhos: o texto do campo se for um número, 0 se o campo foi
 * apagado (texto em branco) e o valor já gravado quando o texto não é um número.
 */
fun numberBase(text: String, stored: Double?): Double? =
    if (text.isBlank()) 0.0 else parseDecimalPtBr(text) ?: stored
