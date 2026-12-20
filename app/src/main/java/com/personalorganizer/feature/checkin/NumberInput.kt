package com.personalorganizer.feature.checkin

import java.math.BigDecimal

private val decimalPattern = Regex("^-?\\d+([.,]\\d+)?$")

fun parseDecimalPtBr(input: String): Double? {
    val trimmed = input.trim()
    if (trimmed.isEmpty() || !decimalPattern.matches(trimmed)) return null
    return trimmed.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
}

fun formatNumber(value: Double): String {
    if (!value.isFinite()) return "0"
    val normalized = if (value == 0.0) 0.0 else value
    val bd = BigDecimal.valueOf(normalized).stripTrailingZeros()
    val plain = if (bd.compareTo(BigDecimal.ZERO) == 0) "0" else bd.toPlainString()
    return plain.replace('.', ',')
}
