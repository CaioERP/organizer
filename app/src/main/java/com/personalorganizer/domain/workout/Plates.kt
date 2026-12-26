package com.personalorganizer.domain.workout

/** Anilhas disponíveis, da maior para a menor. */
val PLATES_GRAMS: List<Int> = listOf(25_000, 20_000, 15_000, 10_000, 5_000, 2_500, 1_250)

/** [perSide] vai da maior anilha para a menor; [totalGrams] é a barra mais os dois lados. */
data class PlateResult(val perSide: List<Int>, val totalGrams: Int, val exact: Boolean)

/**
 * Anilhas de cada lado para chegar o mais perto de [loadGrams] com a barra de [barGrams].
 * Cada lado anda em múltiplos da menor anilha; no empate, fica com o peso menor.
 * Carga menor que a barra devolve a barra vazia.
 */
fun platesFor(loadGrams: Int, barGrams: Int): PlateResult {
    val step = PLATES_GRAMS.last()
    val bothSides = (loadGrams - barGrams).coerceAtLeast(0)
    var remaining = (bothSides + step - 1) / (2 * step) * step
    val perSide = buildList {
        for (plate in PLATES_GRAMS) {
            while (remaining >= plate) {
                add(plate)
                remaining -= plate
            }
        }
    }
    val total = barGrams + 2 * perSide.sum()
    return PlateResult(perSide, total, total == loadGrams)
}
