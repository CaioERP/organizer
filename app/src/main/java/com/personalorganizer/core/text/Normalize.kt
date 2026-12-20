package com.personalorganizer.core.text

import java.text.Normalizer
import java.util.Locale

private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")
private val COMBINING_MARKS = Regex("\\p{Mn}+")

fun normalizeKey(text: String): String =
    Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .lowercase(PT_BR)
        .trim()
