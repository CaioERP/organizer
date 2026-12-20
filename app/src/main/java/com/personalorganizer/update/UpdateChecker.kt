package com.personalorganizer.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

sealed interface CheckResult {
    data class Available(val release: ReleaseInfo) : CheckResult
    data object UpToDate : CheckResult
    data object NotConfigured : CheckResult
    data object NotFound : CheckResult
    data object Unauthorized : CheckResult
    data object Offline : CheckResult
    data class Failed(val code: Int?) : CheckResult
}

interface ReleaseApi {
    suspend fun latest(repo: String, token: String?): Pair<Int, String?>
}

class HttpReleaseApi : ReleaseApi {
    override suspend fun latest(repo: String, token: String?): Pair<Int, String?> {
        val result = withTimeoutOrNull(TIMEOUT_MS) {
            withContext(Dispatchers.IO) {
                runInterruptible {
                    fetchLatest(repo, token)
                }
            }
        }
        return result ?: throw IOException("Request timed out")
    }

    private fun fetchLatest(repo: String, token: String?): Pair<Int, String?> {
        val url = URL("https://api.github.com/repos/$repo/releases/latest")
        val conn = (url.openConnection() as? HttpURLConnection)
            ?: throw IOException("Unable to open HTTP connection")
        try {
            conn.connectTimeout = (TIMEOUT_MS / 2).toInt()
            conn.readTimeout = (TIMEOUT_MS / 2).toInt()
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            conn.setRequestProperty("User-Agent", "PersonalOrganizer")
            if (!token.isNullOrBlank()) {
                conn.setRequestProperty("Authorization", "Bearer $token")
            }

            val rawCode = conn.responseCode
            val code = if (rawCode == 403 && conn.getHeaderField("X-RateLimit-Remaining") == "0") 429 else rawCode
            val body = if (code in 200..299) {
                readLimited(conn.inputStream, MAX_BYTES)
            } else {
                null
            }
            return code to body
        } finally {
            conn.disconnect()
        }
    }

    private fun readLimited(input: InputStream, maxBytes: Int): String {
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
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        const val TIMEOUT_MS = 10_000L
        private const val MAX_BYTES = 1024 * 1024
    }
}
