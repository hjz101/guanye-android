package com.novelreader.app.core.providers

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class LegadoExecutionPoolAndWiFiTest {

    @Test
    fun executionPoolEnforcesRadarConcurrencyTimeoutAndCancelWritebackGuard() = runBlocking {
        val pool = LegadoExecutionPool()
        assertEquals(4, pool.workerLimit)
        assertEquals(3, pool.radarConcurrency)
        assertEquals(30_000L, pool.radarPerBookTimeoutMs)

        // 1. Verify peak radar concurrency never exceeds 3 across 9 books
        val inFlight = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val committed = CopyOnWriteArrayList<String>()

        val outcomes = pool.runUpdateRadar(
            bookIds = (1..9).map { "book-$it" },
            perBookTimeoutMs = 5_000L,
            onCommit = { id, _ -> committed.add(id) }
        ) { bookId, _ ->
            val current = inFlight.incrementAndGet()
            peak.updateAndGet { prev -> maxOf(prev, current) }
            delay(40)
            inFlight.decrementAndGet()
            "ok:$bookId"
        }

        assertEquals(9, outcomes.size)
        assertTrue(outcomes.all { it is RadarBookOutcome.Success })
        assertEquals(9, committed.size)
        assertTrue("Peak radar concurrency was ${peak.get()}, must be <= 3", peak.get() <= 3)

        // 2. Verify per-book timeout stops hanging check cleanly
        val timeoutOutcomes = pool.runUpdateRadar(
            bookIds = listOf("fast", "slow"),
            perBookTimeoutMs = 120L
        ) { id, _ ->
            if (id == "slow") delay(1_000L) else delay(10L)
            id
        }
        assertTrue(timeoutOutcomes[0] is RadarBookOutcome.Success)
        assertTrue(timeoutOutcomes[1] is RadarBookOutcome.TimedOut)

        // 3. Verify late-result writeback guard when privacy lock cancels active radar session
        val lateCommits = CopyOnWriteArrayList<String>()
        val job = launch {
            pool.runUpdateRadar(
                bookIds = listOf("b1", "b2", "b3"),
                perBookTimeoutMs = 5_000L,
                onCommit = { id, _ -> lateCommits.add(id) }
            ) { id, _ ->
                delay(120)
                id
            }
        }
        delay(30)
        pool.cancelActiveRadarSession()
        job.join()
        assertTrue("Cancelled radar session must never write back late results", lateCommits.isEmpty())
    }

    @Test
    fun wifiTransferServerValidatesAuthExtensionsAndRoundTripsUploads() {
        val uploadedRecords = CopyOnWriteArrayList<Pair<String, String>>()
        val server = WiFiTransferServer(maxUploadBytes = 1024 * 1024) { uploaded ->
            uploadedRecords.add(uploaded.fileName to uploaded.tempFile.readText(StandardCharsets.UTF_8))
            Result.success("已接收 ${uploaded.fileName}")
        }
        val started = server.start(preferredPort = 0, fixedToken = "wifitoken123")

        try {
            val port = started.port
            val token = started.token

            // 1. Missing token -> 401
            val unauth = sendHttp(port, "GET", "/")
            assertEquals(401, unauth.first)

            // 2. Valid GET /?t=token -> 200 HTML
            val page = sendHttp(port, "GET", "/?t=$token")
            assertEquals(200, page.first)
            assertTrue(page.second.contains("观页"))

            // 3. Disallowed extension (.exe) -> 415
            val badExt = sendHttp(port, "POST", "/upload?t=$token&filename=malware.exe", body = "nope")
            assertEquals(415, badExt.first)

            // 4. Zip-slip filename (../evil.txt) -> 400
            val badName = sendHttp(port, "POST", "/upload?t=$token&filename=..%2Fevil.txt", body = "nope")
            assertEquals(400, badName.first)

            // 5. Valid TXT and .qtheme uploads -> 200 OK
            val okTxt = sendHttp(port, "POST", "/upload?t=$token&filename=novel.txt", body = "第一章 启程")
            assertEquals(200, okTxt.first)
            assertTrue(okTxt.second.contains("\"ok\":true"))

            val okTheme = sendHttp(port, "POST", "/upload?t=$token&filename=custom.qtheme", body = "PK_FAKE_THEME")
            assertEquals(200, okTheme.first)

            assertEquals(2, uploadedRecords.size)
            assertEquals("novel.txt" to "第一章 启程", uploadedRecords[0])
            assertEquals("custom.qtheme" to "PK_FAKE_THEME", uploadedRecords[1])
        } finally {
            server.stop()
        }
    }

    private fun sendHttp(port: Int, method: String, path: String, body: String? = null): Pair<Int, String> {
        val conn = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 3000
        conn.readTimeout = 3000
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/octet-stream")
            conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
        }
        val code = conn.responseCode
        val stream = if (code >= 400) conn.errorStream else conn.inputStream
        val text = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()
        return code to text
    }
}
