package com.novelreader.app.core.providers

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.ReadingActivityKind
import com.novelreader.app.core.model.ReadingSessionEntity
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class Phase4ProvidersTest {

    @Test
    fun aiReadingCompanionStreamsSseTestsConnectionAndEnforcesSpoilerFreeBarrier() = runBlocking {
        val capturedRequestBody = AtomicReference<String>("")
        val running = AtomicBoolean(true)
        val server = ServerSocket(0)
        val port = server.localPort

        val serverThread = Thread {
            while (running.get() && !server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { client ->
                    val input = BufferedInputStream(client.getInputStream())
                    val headerLines = mutableListOf<String>()
                    val lineBuf = ByteArrayOutputStream()
                    while (true) {
                        val b = input.read()
                        if (b == -1) break
                        if (b == '\n'.code) {
                            val line = lineBuf.toString(StandardCharsets.UTF_8.name()).trimEnd('\r')
                            lineBuf.reset()
                            if (line.isEmpty()) break
                            headerLines.add(line)
                        } else {
                            lineBuf.write(b)
                        }
                    }
                    val reqLine = headerLines.firstOrNull() ?: return@use
                    val path = reqLine.split(' ').getOrNull(1).orEmpty()
                    val contentLen = headerLines
                        .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                        ?.substringAfter(':')
                        ?.trim()
                        ?.toIntOrNull() ?: 0
                    val bodyBytes = ByteArray(contentLen)
                    var offset = 0
                    while (offset < contentLen) {
                        val n = input.read(bodyBytes, offset, contentLen - offset)
                        if (n <= 0) break
                        offset += n
                    }
                    val reqBody = String(bodyBytes, StandardCharsets.UTF_8)
                    if (reqBody.contains("请总结")) {
                        capturedRequestBody.set(reqBody)
                    }

                    val out = client.getOutputStream()
                    when {
                        path.endsWith("/chat/completions") && reqBody.contains("\"stream\":true") -> {
                            val ssePayload = buildString {
                                append("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"先核对已读进度\"}}]}\n\n")
                                append("data: {\"choices\":[{\"delta\":{\"content\":\"主角刚刚\"}}]}\n\n")
                                append("data: {\"choices\":[{\"delta\":{\"content\":\"踏入青云城。\"}}]}\n\n")
                                append("data: [DONE]\n\n")
                            }.toByteArray(StandardCharsets.UTF_8)
                            val head = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream; charset=utf-8\r\nContent-Length: ${ssePayload.size}\r\nConnection: close\r\n\r\n"
                            out.write(head.toByteArray(StandardCharsets.UTF_8))
                            out.write(ssePayload)
                        }
                        path.endsWith("/chat/completions") && reqBody.contains("前情回顾") -> {
                            val recallJson = """
                                {"choices":[{"message":{"content":"```json\n{\"recapSummary\":\"少年离开村落来到青云城。\",\"keyCharacters\":[\"陈平安（少年）\"],\"openPlotThreads\":[\"神秘玉佩的来历\"]}\n```"}}]}
                            """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                            val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${recallJson.size}\r\nConnection: close\r\n\r\n"
                            out.write(head.toByteArray(StandardCharsets.UTF_8))
                            out.write(recallJson)
                        }
                        else -> {
                            val pingJson = """{"choices":[{"message":{"content":"OK"}}]}""".toByteArray(StandardCharsets.UTF_8)
                            val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${pingJson.size}\r\nConnection: close\r\n\r\n"
                            out.write(head.toByteArray(StandardCharsets.UTF_8))
                            out.write(pingJson)
                        }
                    }
                    out.flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val ch0 = AiChapterContextSlice(0, "第一章 出山", "少年陈平安背起竹箱走出山村，随身带着一枚神秘玉佩。")
            val ch1Prefix = "第二章开篇：陈平安终于踏入青云城门。"
            val ch1Unread = "SECRET_UNREAD_TWIST_CH1：城主其实是最终反派。"
            val ch1 = AiChapterContextSlice(1, "第二章 青云城", ch1Prefix + ch1Unread)
            val ch2Future = AiChapterContextSlice(2, "第三章 未来章节", "SECRET_FUTURE_SPOILER_CH2：结局揭晓真相。")

            val readingContext = AiReadingContext(
                bookTitle = "测试仙侠",
                author = "观页作者",
                currentChapterIndex = 1,
                currentChapterTitle = "第二章 青云城",
                currentCharOffset = ch1Prefix.length,
                readChapters = listOf(ch0, ch1, ch2Future)
            )

            // Strict spoiler-free boundary on builder
            val systemPrompt = AiReadingContextBuilder.buildSystemPrompt(readingContext, spoilerFreeGuardEnabled = true)
            assertTrue(systemPrompt.contains("少年陈平安"))
            assertTrue(systemPrompt.contains("踏入青云城门"))
            assertFalse("Unread tail of current chapter must NEVER leak!", systemPrompt.contains("SECRET_UNREAD_TWIST_CH1"))
            assertFalse("Unread future chapter must NEVER leak!", systemPrompt.contains("SECRET_FUTURE_SPOILER_CH2"))

            val config = AiEndpointConfig(
                endpointUrl = "http://127.0.0.1:$port/v1",
                apiKey = "sk-test-secret-12345678",
                model = "gpt-4o-mini"
            )
            val service = AiReadingCompanionService()

            // SSE streaming test
            val events = service.streamChat(
                config = config,
                messages = listOf(AiChatMessage(role = AiChatRole.USER, content = "请总结当前剧情")),
                context = readingContext
            ).toList()

            assertTrue(events.any { it is AiStreamEvent.ReasoningDelta && it.text == "先核对已读进度" })
            val deltas = events.filterIsInstance<AiStreamEvent.Delta>().joinToString("") { it.text }
            assertEquals("主角刚刚踏入青云城。", deltas)
            val completed = events.filterIsInstance<AiStreamEvent.Completed>().single()
            assertEquals("主角刚刚踏入青云城。", completed.fullText)
            assertEquals("先核对已读进度", completed.reasoning)

            // Assert actual HTTP payload sent over wire also obeys spoiler barrier
            val wireBody = capturedRequestBody.get()
            assertTrue(wireBody.contains("踏入青云城门"))
            assertFalse(wireBody.contains("SECRET_UNREAD_TWIST_CH1"))
            assertFalse(wireBody.contains("SECRET_FUTURE_SPOILER_CH2"))

            // testConnection
            val ping = service.testConnection(config)
            assertTrue(ping.isSuccess)
            assertTrue(ping.getOrThrow().contains("OK"))

            // SpoilerFreeRecallService AI recall + first-appearance search strictly capped at ceiling
            val recallService = SpoilerFreeRecallService(service)
            val recall = recallService.generateRecall(config, readingContext)
            assertTrue(recall.usedAi)
            assertEquals("少年离开村落来到青云城。", recall.recapSummary)
            assertEquals(listOf("陈平安（少年）"), recall.keyCharacters)
            assertEquals(listOf("神秘玉佩的来历"), recall.openPlotThreads)

            val hits = recallService.searchFirstAppearances(
                query = "真相",
                ceilingChapterIndex = 1,
                chapters = listOf(ch0, ch1, ch2Future)
            )
            assertTrue("Future chapter 2 must not be scanned when ceiling=1", hits.isEmpty())

            val validHits = recallService.searchFirstAppearances(
                query = "陈平安",
                ceilingChapterIndex = 1,
                chapters = listOf(ch0, ch1, ch2Future)
            )
            assertEquals(2, validHits.size)
            assertEquals(0, validHits.first().chapterIndex)
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }
    }

    @Test
    fun bookSourceAiDiagnosticServiceSupportsAiAndOfflineHeuristics() = runBlocking {
        val brokenSource = LegadoBookSource(
            bookSourceUrl = "https://broken.example.com",
            bookSourceName = "故障源",
            enabledCookieJar = false,
            searchUrl = "/search?q={{key}}",
            ruleSearch = LegadoRuleSearch(bookList = ".old-list"),
            ruleToc = null,
            ruleContent = null
        )
        val steps = listOf(
            DebugTraceStep(
                stage = "搜索 (ruleSearch)",
                success = false,
                summary = "搜索请求失败",
                detail = "HTTP 403 Forbidden - Cloudflare challenge",
                durationMs = 120
            )
        )

        val diagnosticService = BookSourceAiDiagnosticService()
        val offlineReport = diagnosticService.diagnose(brokenSource, steps, config = null)
        assertFalse(offlineReport.usedAi)
        assertTrue(offlineReport.summary.contains("403"))
        assertTrue(offlineReport.suggestedRuleFixes.any { it.fieldPath == "enabledCookieJar" })
        assertTrue(offlineReport.suggestedRuleFixes.any { it.fieldPath == "ruleToc.chapterList" })
        assertTrue(offlineReport.suggestedRuleFixes.any { it.fieldPath == "ruleContent.content" })

        // Verify AI JSON parser handles fenced diagnostic report
        val parsedAi = BookSourceAiDiagnosticService.parseAiReport(
            """
            ```json
            {
              "summary": "更新搜索列表选择器并开启 Cookie",
              "rootCause": "站点 DOM 改版为 .book-grid > li",
              "failedStage": "搜索",
              "suggestedRuleFixes": [
                {"fieldPath": "ruleSearch.bookList", "currentValue": ".old-list", "suggestedValue": ".book-grid > li", "reason": "匹配新 DOM"}
              ]
            }
            ```
            """.trimIndent()
        )
        assertTrue(parsedAi != null && parsedAi.usedAi)
        assertEquals("搜索", parsedAi!!.failedStage)
        assertEquals(".book-grid > li", parsedAi.suggestedRuleFixes.single().suggestedValue)
    }

    @Test
    fun monthlyReportCalculatorComputesHeatmapStreaksPeakHourAndTopBooks() {
        val utc = ZoneOffset.UTC
        fun epoch(year: Int, month: Int, day: Int, hour: Int): Long =
            LocalDateTime.of(year, month, day, hour, 0).toInstant(utc).toEpochMilli()

        val books = listOf(
            BookEntity(id = "b1", title = "雪中悍刀行 | 精校全本"),
            BookEntity(id = "b2", title = "剑来 (1_1_7_8全)")
        )
        val sessions = listOf(
            // 4-day streak Dec 1..4 (longest streak = 4)
            ReadingSessionEntity(bookId = "b1", bookTitle = "雪中悍刀行", dayKey = "2026-12-01", durationSeconds = 1800, startedAt = epoch(2026, 12, 1, 22)),
            ReadingSessionEntity(bookId = "b1", bookTitle = "雪中悍刀行", dayKey = "2026-12-02", durationSeconds = 2400, startedAt = epoch(2026, 12, 2, 22)),
            ReadingSessionEntity(bookId = "b2", bookTitle = "剑来", dayKey = "2026-12-03", durationSeconds = 1200, startedAt = epoch(2026, 12, 3, 9), activityKindRaw = ReadingActivityKind.LISTENING.rawValue),
            ReadingSessionEntity(bookId = "b1", bookTitle = "雪中悍刀行", dayKey = "2026-12-04", durationSeconds = 1800, startedAt = epoch(2026, 12, 4, 22)),
            // Gap on Dec 5..19, then 3-day current streak Dec 20..22
            ReadingSessionEntity(bookId = "b2", bookTitle = "剑来", dayKey = "2026-12-20", durationSeconds = 900, startedAt = epoch(2026, 12, 20, 22)),
            ReadingSessionEntity(bookId = "b1", bookTitle = "雪中悍刀行", dayKey = "2026-12-21", durationSeconds = 1500, startedAt = epoch(2026, 12, 21, 22)),
            ReadingSessionEntity(bookId = "b1", bookTitle = "雪中悍刀行", dayKey = "2026-12-22", durationSeconds = 1200, startedAt = epoch(2026, 12, 22, 22)),
            // Earlier month session for annual aggregation
            ReadingSessionEntity(bookId = "b2", bookTitle = "剑来", dayKey = "2026-11-15", durationSeconds = 3600, startedAt = epoch(2026, 11, 15, 14))
        )

        val monthly = MonthlyReportCalculator.calculateMonthlyReport(
            year = 2026,
            month = 12,
            sessions = sessions,
            books = books,
            referenceDayKey = "2026-12-22",
            zoneId = utc
        )
        assertEquals("2026-12", monthly.monthKey)
        assertEquals(7, monthly.sessionCount)
        assertEquals(7, monthly.activeDays)
        assertEquals(10800, monthly.totalSeconds)
        assertEquals(180, monthly.totalMinutes)
        assertEquals(3.0, monthly.totalHours, 0.001)
        assertEquals(1200, monthly.listeningSeconds)
        assertEquals(9600, monthly.readingSeconds)
        assertEquals(3, monthly.currentStreakDays)
        assertEquals(4, monthly.longestStreakDays)
        assertEquals(22, monthly.peakReadingHour)
        assertEquals(40, monthly.dailyHeatmapMinutes["2026-12-02"])
        assertEquals(2, monthly.topBooks.size)
        assertEquals("雪中悍刀行", monthly.topBooks[0].title)
        assertEquals("剑来", monthly.topBooks[1].title)

        val annual = MonthlyReportCalculator.calculateAnnualReport(
            year = 2026,
            sessions = sessions,
            books = books,
            referenceDayKey = "2026-12-22",
            zoneId = utc
        )
        assertEquals(2026, annual.year)
        assertEquals(14400, annual.totalSeconds)
        assertEquals("2026-12", annual.peakMonthKey)
        assertEquals(60, annual.monthlyMinutes["2026-11"])
        assertEquals(180, annual.monthlyMinutes["2026-12"])
    }

    @Test
    fun appDiagnosticLogStoreEnforcesRingBufferFiltersAndRedactsSecrets() {
        var now = 1_700_000_000_000L
        val store = AppDiagnosticLogStore(maxEntries = 3, clockMs = { now += 1000L; now })

        store.info(DiagnosticLogCategory.SYSTEM, "oldest entry dropped")
        store.warn(
            DiagnosticLogCategory.SYNC,
            "WebDAV auth failed with Authorization: Basic dXNlcjpwYXNz",
            detail = "password=SuperSecretPassword123&token=my_secret_token_99"
        )
        store.error(
            DiagnosticLogCategory.AI,
            "OpenAI call rejected with Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig",
            detail = "{\"apiKey\":\"sk-proj-abc123456789xyz\"}"
        )
        store.info(DiagnosticLogCategory.PROVIDER, "Legado search finished cleanly")

        // Ring buffer keeps newest 3 entries
        assertEquals(3, store.entries.value.size)
        assertFalse(store.entries.value.any { it.message.contains("oldest entry") })

        // Filtering works by category, level, and query
        assertEquals(1, store.filtered(category = DiagnosticLogCategory.AI).size)
        assertEquals(1, store.filtered(level = DiagnosticLogLevel.WARN).size)
        assertEquals(1, store.filtered(query = "Legado").size)

        // Export strictly redacts all secrets
        val report = store.exportRedactedReport(
            headerMetadata = mapOf("AuthHeader" to "Bearer top-secret-bearer-token")
        )
        assertFalse(report.contains("dXNlcjpwYXNz"))
        assertFalse(report.contains("SuperSecretPassword123"))
        assertFalse(report.contains("my_secret_token_99"))
        assertFalse(report.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(report.contains("sk-proj-abc123456789xyz"))
        assertFalse(report.contains("top-secret-bearer-token"))
        assertTrue(report.contains("[REDACTED]"))

        store.clear()
        assertTrue(store.entries.value.isEmpty())
    }
}
