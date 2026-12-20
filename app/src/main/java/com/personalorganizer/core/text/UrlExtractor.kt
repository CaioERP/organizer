package com.personalorganizer.core.text

import java.net.URI
import java.util.Locale

private val URL_REGEX = Regex(
    pattern = """(?i)(https?://[^\s<>"]+|(?<![\w./@])www\.[^\s<>"]+)""",
)
private const val TRAILING_PUNCTUATION = ").,!?;\'\"]:}"

fun extractUrl(text: String): String? {
    val match = URL_REGEX.find(text) ?: return null
    var candidate = match.value
    while (candidate.isNotEmpty() && candidate.last() in TRAILING_PUNCTUATION) {
        candidate = candidate.dropLast(1)
    }
    if (candidate.isEmpty()) return null
    val normalized = if (candidate.lowercase(Locale.ROOT).startsWith("www.")) {
        "https://$candidate"
    } else {
        candidate
    }
    val host = runCatching { URI(normalized).host }.getOrNull()
    if (host.isNullOrBlank() || !host.contains('.')) return null
    return normalized
}

fun domainOf(url: String): String {
    val withScheme = if (url.contains("://")) url else "https://$url"
    val host = runCatching { URI(withScheme).host }.getOrNull()
        ?.lowercase(Locale.ROOT)
        ?.removePrefix("www.")
    return host?.takeIf { it.isNotBlank() } ?: url
}
