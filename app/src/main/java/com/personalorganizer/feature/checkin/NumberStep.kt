package com.personalorganizer.feature.checkin

import com.personalorganizer.domain.model.CategoryConfig
import kotlin.math.max
import kotlin.math.round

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

/** Soma ou subtrai [step] de [current] (nulo conta como 0), sem passar de 0 para baixo nem deixar resíduo de ponto flutuante. */
fun stepNumber(current: Double?, step: Double, up: Boolean): Double {
    val raw = (current ?: 0.0) + if (up) step else -step
    return round(max(0.0, raw) * 100.0) / 100.0
}
