package com.personalorganizer.data.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.util.Locale

interface LinkTitleFetcher {
    suspend fun fetch(url: String): String?
}

private val META_TAG_REGEX = Regex("""(?is)<meta\b[^>]*>""")
private val ATTR_REGEX = Regex("""(?is)([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""")
private val TITLE_TAG_REGEX = Regex("""(?is)<title\b[^>]*>(.*?)</title>""")
private val HTML_ENTITY_REGEX = Regex("""&(?:#(\d+)|#x([0-9a-fA-F]+)|([a-zA-Z]+));""")
private val WHITESPACE_REGEX = Regex("""\s+""")
private val CHARSET_REGEX = Regex("""(?i)charset\s*=\s*"?([A-Za-z0-9._-]+)"?""")

fun parseTitle(html: String): String? {
    var ogTitle: String? = null
    var twitterTitle: String? = null

    for (match in META_TAG_REGEX.findAll(html)) {
        val attrs = HashMap<String, String>()
        for (attr in ATTR_REGEX.findAll(match.value)) {
            val key = attr.groupValues[1].lowercase(Locale.ROOT)
            val value = attr.groupValues[2].ifEmpty {
                attr.groupValues[3].ifEmpty { attr.groupValues[4] }
            }
            attrs[key] = value
        }
        val prop = (attrs["property"] ?: attrs["name"])?.lowercase(Locale.ROOT)
        val content = attrs["content"]
        if (prop == "og:title" && ogTitle == null && !content.isNullOrBlank()) {
            ogTitle = content
        } else if (prop == "twitter:title" && twitterTitle == null && !content.isNullOrBlank()) {
            twitterTitle = content
        }
    }

    val raw = ogTitle
        ?: twitterTitle
        ?: TITLE_TAG_REGEX.find(html)?.groupValues?.getOrNull(1)
        ?: return null

    val decoded = decodeHtmlEntities(raw)
        .replace(WHITESPACE_REGEX, " ")
        .trim()
    return decoded.takeIf { it.isNotEmpty() }
}

private fun decodeHtmlEntities(text: String): String =
    HTML_ENTITY_REGEX.replace(text) { match ->
        val decimal = match.groupValues[1]
        val hex = match.groupValues[2]
        val named = match.groupValues[3]
        when {
            decimal.isNotEmpty() -> {
                val cp = decimal.toIntOrNull()
                if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else match.value
            }
            hex.isNotEmpty() -> {
                val cp = hex.toIntOrNull(16)
                if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else match.value
            }
            else -> when (named.lowercase(Locale.ROOT)) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "nbsp" -> " "
                "ndash" -> "–"
                "mdash" -> "—"
                else -> match.value
            }
        }
    }

class HttpLinkTitleFetcher : LinkTitleFetcher {
    override suspend fun fetch(url: String): String? = withTimeoutOrNull(TIMEOUT_MS.toLong()) {
        withContext(Dispatchers.IO) {
            try {
                fetchInternal(url)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }
    }

    private fun fetchInternal(initialUrl: String): String? {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS + 1) {
            val parsed = URL(currentUrl)
            val protocol = parsed.protocol.lowercase(Locale.ROOT)
            if (protocol != "http" && protocol != "https") return null

            val conn = (parsed.openConnection() as? HttpURLConnection) ?: return null
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = TIMEOUT_MS
                conn.readTimeout = TIMEOUT_MS
                conn.requestMethod = "GET"
                conn.setRequestProperty("User-Agent", "PersonalOrganizer/1.0")
                conn.setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")

                val code = conn.responseCode
                if (code in REDIRECT_CODES) {
                    val location = conn.getHeaderField("Location") ?: return null
                    currentUrl = URL(parsed, location).toString()
                    return@repeat
                }
                if (code !in 200..299) return null

                val rawContentType = conn.contentType
                if (!isHtmlContentType(rawContentType)) return null

                val charset = parseCharset(rawContentType)
                val bytes = readLimited(conn.inputStream, MAX_BYTES)
                val html = String(bytes, charset)
                return parseTitle(html)
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    private fun isHtmlContentType(contentType: String?): Boolean {
        val mediaType = contentType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?: return false
        return mediaType == "text/html" || mediaType == "application/xhtml+xml"
    }

    private fun parseCharset(contentType: String?): Charset {
        val name = contentType?.let { CHARSET_REGEX.find(it)?.groupValues?.getOrNull(1) }
        return if (!name.isNullOrBlank()) {
            try {
                Charset.forName(name)
            } catch (_: Throwable) {
                Charsets.UTF_8
            }
        } else {
            Charsets.UTF_8
        }
    }

    private fun readLimited(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var remaining = maxBytes
        input.use { stream ->
            while (remaining > 0) {
                val read = stream.read(buf, 0, minOf(buf.size, remaining))
                if (read <= 0) break
                out.write(buf, 0, read)
                remaining -= read
            }
        }
        return out.toByteArray()
    }

    companion object {
        const val TIMEOUT_MS = 5_000
        const val MAX_BYTES = 256 * 1024
        private const val MAX_REDIRECTS = 5
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
