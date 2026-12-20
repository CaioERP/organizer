package com.personalorganizer.core.text

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

private val PT_BR_SYMBOLS = DecimalFormatSymbols(Locale.forLanguageTag("pt-BR")).apply {
    groupingSeparator = '.'
    decimalSeparator = ','
}

fun parseMoneyPtBr(input: String): Long? {
    val cleaned = input
        .replace("R$", "", ignoreCase = true)
        .replace("\\s+".toRegex(), "")
        .trim()
    if (cleaned.isEmpty() || cleaned.startsWith("-")) return null

    val hasComma = ',' in cleaned
    val (intRaw, fracRaw) = if (hasComma) {
        val parts = cleaned.split(',')
        if (parts.size != 2) return null
        val intPart = if ('.' in parts[0]) {
            parseThousandsGroups(parts[0]) ?: return null
        } else {
            parts[0]
        }
        intPart to parts[1]
    } else if ('.' in cleaned) {
        val parts = cleaned.split('.')
        if (parts.size == 2 && parts[1].length in 1..2 && parts[0].all(Char::isDigit) && parts[1].all(Char::isDigit)) {
            parts[0] to parts[1]
        } else {
            val intPart = parseThousandsGroups(cleaned) ?: return null
            intPart to ""
        }
    } else {
        cleaned to ""
    }

    if ((intRaw.isEmpty() && fracRaw.isEmpty()) || !intRaw.all(Char::isDigit)) return null
    if (!fracRaw.all(Char::isDigit) || fracRaw.length > 2) return null

    val reais = if (intRaw.isEmpty()) 0L else intRaw.toLongOrNull() ?: return null
    val cents = when (fracRaw.length) {
        0 -> 0L
        1 -> fracRaw.toLong() * 10L
        2 -> fracRaw.toLong()
        else -> return null
    }
    return try {
        Math.addExact(Math.multiplyExact(reais, 100L), cents)
    } catch (_: ArithmeticException) {
        null
    }
}

private fun parseThousandsGroups(raw: String): String? {
    val groups = raw.split('.')
    if (groups.size < 2) return null
    val first = groups.first()
    if (first.length !in 1..3 || !first.all(Char::isDigit)) return null
    if (groups.drop(1).any { it.length != 3 || !it.all(Char::isDigit) }) return null
    return groups.joinToString("")
}

fun formatMoney(cents: Long): String {
    val negative = cents < 0
    val absCents = abs(cents)
    val reais = absCents / 100L
    val frac = (absCents % 100L).toInt()
    val intFormatter = DecimalFormat("#,##0", PT_BR_SYMBOLS)
    val formattedInt = intFormatter.format(reais)
    val formattedFrac = frac.toString().padStart(2, '0')
    val prefix = if (negative) "-R$ " else "R$ "
    return "$prefix$formattedInt,$formattedFrac"
}
