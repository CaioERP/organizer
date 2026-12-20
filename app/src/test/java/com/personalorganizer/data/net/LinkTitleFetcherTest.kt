package com.personalorganizer.data.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class LinkTitleFetcherTest {
    private suspend fun serveOnce(
        contentType: String?,
        body: String,
        delayMs: Long = 0L,
        block: suspend (String) -> Unit,
    ) {
        val server = ServerSocket(0)
        val worker = thread(isDaemon = true) {
            runCatching {
                server.accept().use { socket ->
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    if (delayMs > 0) Thread.sleep(delayMs)
                    val bodyBytes = body.toByteArray(Charsets.UTF_8)
                    val headers = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        if (contentType != null) {
                            append("Content-Type: $contentType\r\n")
                        }
                        append("Content-Length: ${bodyBytes.size}\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    socket.getOutputStream().apply {
                        write(headers.toByteArray(Charsets.US_ASCII))
                        write(bodyBytes)
                        flush()
                    }
                }
            }
        }
        try {
            block("http://127.0.0.1:${server.localPort}/page")
        } finally {
            server.close()
            worker.join(1_000)
        }
    }

    @Test
    fun rejectsNonHtmlContentType() = runBlocking {
        val fetcher = HttpLinkTitleFetcher()
        serveOnce("application/pdf", "<title>Should Not Parse</title>") { url ->
            assertNull(fetcher.fetch(url))
        }
        serveOnce("image/png", "<title>Image</title>") { url ->
            assertNull(fetcher.fetch(url))
        }
        serveOnce(null, "<title>Missing Header</title>") { url ->
            assertNull(fetcher.fetch(url))
        }
    }

    @Test
    fun acceptsHtmlAndXhtmlContentTypes() = runBlocking {
        val fetcher = HttpLinkTitleFetcher()
        serveOnce("text/html; charset=utf-8", "<html><head><title>Página Teste</title></head></html>") { url ->
            assertEquals("Página Teste", fetcher.fetch(url))
        }
        serveOnce("application/xhtml+xml", "<html><head><title>XHTML</title></head></html>") { url ->
            assertEquals("XHTML", fetcher.fetch(url))
        }
    }

    @Test
    fun cancellationExceptionIsRethrown() = runBlocking {
        val fetcher = HttpLinkTitleFetcher()
        serveOnce("text/html", "<html><title>Slow</title></html>", delayMs = 2_000) { url ->
            val job = async { fetcher.fetch(url) }
            delay(50)
            job.cancel()
            assertFailsWith<CancellationException> { job.await() }
        }
    }
}
