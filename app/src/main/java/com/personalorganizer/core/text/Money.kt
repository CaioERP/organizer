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
        parts[0].replace(".", "") to parts[1]
    } else if ('.' in cleaned) {
        val parts = cleaned.split('.')
        if (parts.size == 2 && parts[1].length in 1..2 && parts[0].all(Char::isDigit) && parts[1].all(Char::isDigit)) {
            parts[0] to parts[1]
        } else {
            cleaned.replace(".", "") to ""
        }
    } else {
        cleaned to ""
    }

    if (intRaw.isEmpty() || !intRaw.all(Char::isDigit)) return null
    if (!fracRaw.all(Char::isDigit) || fracRaw.length > 2) return null

    val reais = intRaw.toLongOrNull() ?: return null
    val cents = when (fracRaw.length) {
        0 -> 0L
        1 -> fracRaw.toLong() * 10L
        2 -> fracRaw.toLong()
        else -> return null
    }
    return reais * 100L + cents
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
