package com.novelreader.app.core.providers

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.model.ChapterEntity
import com.novelreader.app.core.model.ChapterMeta
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class LegadoProviderAndPhase2ServicesTest {

    @Test
    fun legadoProviderEndToEndSearchInfoTocContentAndDebuggerTrace() = runBlocking {
        val running = AtomicBoolean(true)
        val server = ServerSocket(0)
        val port = server.localPort

        val serverThread = Thread {
            while (running.get() && !server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { client ->
                    val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))
                    val reqLine = reader.readLine() ?: return@use
                    val path = reqLine.split(' ').getOrNull(1).orEmpty()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }

                    val (contentType, bodyBytes, setCookie) = when {
                        path.startsWith("/search") -> Triple(
                            "text/html; charset=utf-8",
                            """
                            <div class="list">
                              <div class="item">
                                <a href="/book/1">【精品】雪中悍刀行</a>
                                <span class="author">烽火戏诸侯</span>
                                <p class="intro">江湖是一张珠帘</p>
                              </div>
                            </div>
                            """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                            "sid=abc123; Path=/"
                        )
                        path == "/book/1" -> Triple(
                            "text/html; charset=utf-8",
                            """
                            <div class="detail">
                              <h1>雪中悍刀行</h1>
                              <span class="author">烽火戏诸侯</span>
                              <div class="tags">奇幻,连载中,男生月票榜 No.1</div>
                              <a class="toc" href="/book/1/toc?p=1">目录</a>
                            </div>
                            """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                            null
                        )
                        path == "/book/1/toc?p=1" -> Triple(
                            "text/html; charset=utf-8",
                            """
                            <ul id="toc">
                              <li><a href="/chap/1">第一章 小二上酒</a></li>
                            </ul>
                            <a class="next-toc" href="/book/1/toc?p=2">下一页</a>
                            """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                            null
                        )
                        path == "/book/1/toc?p=2" -> Triple(
                            "text/html; charset=utf-8",
                            """
                            <ul id="toc">
                              <li><a href="/chap/2">第二章 北凉世子</a></li>
                            </ul>
                            """.trimIndent().toByteArray(StandardCharsets.UTF_8),
                            null
                        )
                        path == "/chap/1" -> Triple(
                            "text/html; charset=gbk",
                            """
                            <div id="content"><p>第一页正文。广告删除词</p></div>
                            <a class="next-page" href="/chap/1_2">下页</a>
                            """.trimIndent().toByteArray(Charset.forName("GB18030")),
                            null
                        )
                        path == "/chap/1_2" -> Triple(
                            "text/html; charset=utf-8",
                            """<div id="content"><p>第二页正文。</p></div>""".toByteArray(StandardCharsets.UTF_8),
                            null
                        )
                        else -> Triple("text/plain", "not found".toByteArray(StandardCharsets.UTF_8), null)
                    }

                    val respHead = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: ").append(contentType).append("\r\n")
                        if (setCookie != null) append("Set-Cookie: ").append(setCookie).append("\r\n")
                        append("Content-Length: ").append(bodyBytes.size).append("\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    client.getOutputStream().write(respHead.toByteArray(StandardCharsets.UTF_8))
                    client.getOutputStream().write(bodyBytes)
                    client.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val source = LegadoBookSource(
                bookSourceUrl = "http://127.0.0.1:$port",
                bookSourceName = "测试书源",
                enabledCookieJar = true,
                jsLib = "function stripTag(s){ return String(s).replace(/^【.*?】/, '').trim(); }",
                searchUrl = "/search?q={{key}}",
                ruleSearch = LegadoRuleSearch(
                    bookList = ".list .item",
                    name = "a@text@js:stripTag(result)",
                    author = ".author@text",
                    intro = ".intro@text",
                    bookUrl = "a@href"
                ),
                ruleBookInfo = LegadoRuleBookInfo(
                    initRule = ".detail",
                    name = "h1@text",
                    author = ".author@text",
                    kind = ".tags@text",
                    tocUrl = "a.toc@href"
                ),
                ruleToc = LegadoRuleToc(
                    chapterList = "#toc li",
                    chapterName = "a@text",
                    chapterUrl = "a@href",
                    nextTocUrl = "a.next-toc@href"
                ),
                ruleContent = LegadoRuleContent(
                    content = "#content p@text",
                    nextContentUrl = "a.next-page@href",
                    replaceRegex = "##广告删除词##"
                )
            )

            val networkClient = LegadoNetworkClient(allowLoopbackForTesting = true)
            val provider = LegadoProvider(source, networkClient = networkClient)

            // Search + cookie persistence
            val hits = provider.search("雪中")
            assertEquals(1, hits.size)
            assertEquals("雪中悍刀行", hits[0].title)
            assertEquals("sid=abc123", networkClient.cookieJar.getCookieHeader(source.bookSourceUrl, source.bookSourceUrl))

            // BookInfo tags / status / rank badge
            val info = provider.fetchBookInfo(hits[0].bookUrl)
            assertEquals("连载中", info.parsedStatus)
            assertEquals("男生月票榜 No.1", info.parsedRankBadge)

            // TOC (2 pages merged) + Content (GB18030 page 1 + UTF-8 page 2 + replaceRegex)
            val descriptor = BookDescriptor(
                id = "b1",
                title = hits[0].title,
                sourceType = BookSourceType.LEGADO_SOURCE,
                sourceIdentifier = source.bookSourceUrl,
                bookUrl = hits[0].bookUrl
            )
            val chapters = provider.fetchChapters(descriptor)
            assertEquals(2, chapters.size)
            assertEquals("第二章 北凉世子", chapters[1].title)

            val prose = provider.fetchContent(descriptor, chapters[0])
            assertEquals("第一页正文。\n第二页正文。", prose)

            // 4-stage live debugger trace
            val trace = provider.debugSource("雪中")
            assertEquals(4, trace.size)
            assertTrue(trace.all { it.success })

            // Aggregated multi-source search grouping
            val groups = LegadoProvider.aggregatedSearch(listOf(source, source.copy(bookSourceName = "镜像源")), "雪中", networkClient = networkClient)
            assertEquals(1, groups.size)
            assertEquals(2, groups[0].hits.size)
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }
    }

    @Test
    fun networkClientOptionParserWebViewFetcherAndUiBridgeWork() = runBlocking {
        val (url, opt) = LegadoNetworkClient.parseUrlSpec(
            """https://api.example.com/s,{"method":"POST","body":"k={{key}}","charset":"gbk","webView":true,"headers":{"X-App":"Guanye"}}"""
        )
        assertEquals("https://api.example.com/s", url)
        assertEquals("POST", opt?.method)
        assertEquals("gbk", opt?.charset)
        assertEquals(true, opt?.webView)
        assertEquals("Guanye", opt?.headers?.get("X-App"))

        val fakeWebView = LegadoBackstageWebViewFetcher { req ->
            LegadoBackstageWebViewResult(
                finalUrl = req.url,
                body = "<html><body>WEBVIEW_RENDERED</body></html>",
                cookies = "wv_token=xyz"
            )
        }
        val net = LegadoNetworkClient(webViewFetcher = fakeWebView)
        val resp = net.fetch(
            urlSpec = """https://spa.example.com/c,{"webView":true}""",
            baseUrl = "https://spa.example.com",
            enabledCookieJar = true
        )
        assertTrue(resp.body.contains("WEBVIEW_RENDERED"))
        assertEquals("wv_token=xyz", net.cookieJar.getCookieHeader("https://spa.example.com", "https://spa.example.com/c"))

        // UI Bridge login prompt -> submit flow
        val bridge = LegadoUIBridge()
        val deferred = async {
            bridge.requestLogin("示例源", "https://demo.example.com", null, listOf(LegadoLoginUIItem("账号", "text")))
        }
        delay(20)
        val prompt = bridge.activePrompt.value as LegadoUiPrompt.LoginForm
        bridge.submitLoginValues(prompt.requestId, mapOf("账号" to "reader@guanye.app"))
        assertEquals(mapOf("账号" to "reader@guanye.app"), deferred.await())
    }

    @Test
    fun queryTtfDecodesSwappedGlyphContours() {
        val contourA = byteArrayOf(0, 1, 0, 10, 0, 10, 0, 50, 0, 50, 1, 2, 3, 4)
        val contourB = byteArrayOf(0, 2, 0, 20, 0, 20, 0, 80, 0, 80, 9, 8, 7, 6)

        // Reference font: '天' -> contourA, '地' -> contourB
        val refBytes = buildMinimalTtf(mapOf('天'.code to contourA, '地'.code to contourB))
        // Obfuscated font: '天' -> contourB, '地' -> contourA (swapped!)
        val obfBytes = buildMinimalTtf(mapOf('天'.code to contourB, '地'.code to contourA))

        val refFont = LegadoQueryTTF.fromBytes(refBytes)
        val obfFont = LegadoQueryTTF.fromBytes(obfBytes)
        assertNotNull(refFont)
        assertNotNull(obfFont)
        assertEquals(2, refFont!!.glyphCount)

        val decoded = obfFont!!.translate("天地玄黄", refFont)
        assertEquals("地天玄黄", decoded)
    }

    @Test
    fun bookshelfUpdateRadarConcurrencyPrecacheAndPrivacyAbort() = runBlocking {
        val pool = LegadoExecutionPool(workerLimit = 4, radarConcurrency = 3, radarPerBookTimeoutMs = 5_000L)
        val radar = BookshelfUpdateRadarService(pool = pool, clockMs = { 1_700_000_000_000L })

        val inFlight = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val committed = CopyOnWriteArrayList<com.novelreader.app.core.model.DirectoryMergeResult>()

        val jobs = (1..6).map { idx ->
            val book = BookEntity(
                id = "book-$idx",
                title = "书$idx",
                sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue,
                sourceIdentifier = "https://src.example.com",
                bookURL = "https://src.example.com/b/$idx"
            )
            val existing = listOf(ChapterEntity(id = "ch-$idx-0", bookId = book.id, index = 0, title = "第一章", url = "/c/0"))
            val provider = object : BookContentProvider {
                override suspend fun fetchChapters(book: BookDescriptor): List<ChapterMeta> {
                    val c = inFlight.incrementAndGet()
                    peak.updateAndGet { maxOf(it, c) }
                    delay(35)
                    inFlight.decrementAndGet()
                    return listOf(
                        ChapterMeta(0, "第一章", "/c/0"),
                        ChapterMeta(1, "第二章 新章", "/c/1")
                    )
                }

                override suspend fun fetchContent(book: BookDescriptor, chapter: ChapterMeta): String =
                    "预缓存的最新章节正文内容 ${chapter.title}"
            }
            RadarBookJob(book, existing, provider)
        }

        val finalState = radar.runCheck(jobs, autoPrecacheLatestChapter = true) { merge ->
            committed.add(merge)
        }

        assertFalse(finalState.isRunning)
        assertEquals(6, finalState.succeededCount)
        assertEquals(6, finalState.totalNewChapters)
        assertTrue("Peak radar concurrency ${peak.get()} must be <= 3", peak.get() <= 3)
        assertEquals(6, committed.size)
        // Verify latest chapter was precached and unreadChapterCount updated
        assertTrue(committed.all { it.book.lastNewChapterAt == 1_700_000_000_000L })
        assertTrue(committed.all { it.chapters.last().cachedContent?.contains("预缓存") == true })

        // Privacy lock aborts in-flight radar and prevents stale commits
        val staleCommits = CopyOnWriteArrayList<String>()
        val slowJob = jobs.first().copy(
            provider = object : BookContentProvider {
                override suspend fun fetchChapters(book: BookDescriptor): List<ChapterMeta> {
                    delay(200)
                    return listOf(ChapterMeta(0, "第一章", "/c/0"), ChapterMeta(1, "第二章", "/c/1"))
                }
                override suspend fun fetchContent(book: BookDescriptor, chapter: ChapterMeta): String = ""
            }
        )
        val runner = launch {
            radar.runCheck(listOf(slowJob)) { staleCommits.add(it.book.id) }
        }
        delay(30)
        radar.setPrivacyLocked(true)
        runner.join()
        assertTrue(staleCommits.isEmpty())
        assertEquals(1, radar.state.value.cancelledCount)
    }

    @Test
    fun offlineDownloadManagerCircuitBreakerAndSilentFailoverWork() = runBlocking {
        // 1. OfflineDownloadManager queue + pause/resume + retry + activePlayback protection
        val manager = OfflineDownloadManager(maxConcurrent = 2)
        val failOnceAttempts = AtomicInteger(0)
        manager.configureRunner { task ->
            delay(15)
            if (task.title == "fail-once" && failOnceAttempts.incrementAndGet() == 1) error("transient error")
            1024L
        }
        manager.enqueue(
            listOf(
                OfflineDownloadTask.create(OfflineDownloadKind.CHAPTER, "b1", "书1", "fail-once", 0),
                OfflineDownloadTask.create(OfflineDownloadKind.CHAPTER, "b1", "书1", "ch-2", 1)
            )
        )
        delay(120)
        assertEquals(1, manager.snapshot.value.failedCount)
        assertEquals(1, manager.snapshot.value.completedCount)
        assertEquals(1, manager.retryAllFailed())
        delay(120)
        assertEquals(2, manager.snapshot.value.completedCount)

        manager.activePlaybackBookId = "b1"
        assertFalse(manager.clearCacheForBook("b1") {})
        manager.activePlaybackBookId = null
        assertTrue(manager.clearCacheForBook("b1") {})

        // 2. SourceCircuitBreakerStore
        val breaker = SourceCircuitBreakerStore(failureThreshold = 3, cooldownMillis = 60_000L)
        val s1 = LegadoBookSource(bookSourceUrl = "https://bad.example.com", bookSourceName = "坏源")
        val s2 = LegadoBookSource(bookSourceUrl = "https://good.example.com", bookSourceName = "好源")
        repeat(3) { breaker.recordFailure(s1.bookSourceUrl, "timeout", nowEpochMs = 1000L) }
        assertTrue(breaker.isCircuitOpen(s1.bookSourceUrl, nowEpochMs = 2000L))
        val part = breaker.partitionForAggregate(listOf(s1, s2), nowEpochMs = 2000L)
        assertEquals(listOf(s2), part.active)
        assertEquals(1, part.skippedCount)
        breaker.recordSuccess(s1.bookSourceUrl)
        assertFalse(breaker.isCircuitOpen(s1.bookSourceUrl, nowEpochMs = 2000L))

        // 3. SilentSourceFailoverEngine
        val tracker = SilentFailoverTracker()
        val healthyProse = "这是一段足够长的正常小说章节正文内容，用来验证静音换源在主源失败时能够无缝借章并返回高质量文本。"
        val decision1 = SilentSourceFailoverEngine.attemptBorrow(
            bookId = "b1",
            bookTitle = "诡秘之主",
            bookAuthor = "爱潜水的乌贼",
            currentSourceUrl = "https://primary.example.com",
            chapterIndex = 5,
            chapterTitle = "第六章 非凡者",
            enabledSources = listOf(s2),
            tracker = tracker,
            circuitBreaker = breaker
        ) { _, _, _, _, title -> title to healthyProse }
        assertTrue(decision1 is SilentFailoverDecision.BorrowedChapter)
        assertEquals("好源", (decision1 as SilentFailoverDecision.BorrowedChapter).sourceName)

        // Second attempt on same chapter trips session circuit breaker
        val decision2 = SilentSourceFailoverEngine.attemptBorrow(
            bookId = "b1",
            bookTitle = "诡秘之主",
            bookAuthor = "爱潜水的乌贼",
            currentSourceUrl = "https://primary.example.com",
            chapterIndex = 5,
            chapterTitle = "第六章 非凡者",
            enabledSources = listOf(s2),
            tracker = tracker
        ) { _, _, _, _, title -> title to healthyProse }
        assertEquals(SilentFailoverDecision.CircuitBreakerTripped, decision2)
    }

    /** Synthesizes a valid minimal TrueType binary (`head`, `maxp`, `cmap` format 4, `loca` long, `glyf`). */
    private fun buildMinimalTtf(codepointToContour: Map<Int, ByteArray>): ByteArray {
        val sorted = codepointToContour.entries.sortedBy { it.key }
        val numGlyphs = 1 + sorted.size // glyph 0 = .notdef

        // head (54 bytes, indexToLocFormat = 1 at offset 50)
        val head = ByteArray(54)
        ByteBuffer.wrap(head).order(ByteOrder.BIG_ENDIAN).putShort(50, 1)

        // maxp (6 bytes, numGlyphs at offset 4)
        val maxp = ByteArray(6)
        ByteBuffer.wrap(maxp).order(ByteOrder.BIG_ENDIAN).putShort(4, numGlyphs.toShort())

        // glyf + loca (long 32-bit offsets)
        val glyfOut = ByteArrayOutputStream()
        val loca = ByteBuffer.allocate((numGlyphs + 1) * 4).order(ByteOrder.BIG_ENDIAN)
        loca.putInt(0) // glyph 0 empty
        loca.putInt(0) // glyph 1 start
        for ((_, contour) in sorted) {
            glyfOut.write(contour)
            while (glyfOut.size() % 4 != 0) glyfOut.write(0)
            loca.putInt(glyfOut.size())
        }
        val glyfBytes = glyfOut.toByteArray()
        val locaBytes = loca.array()

        // cmap with 1 format-4 subtable (platform 3, encoding 1)
        val segCount = sorted.size + 1
        val segCountX2 = segCount * 2
        val subtableLen = 14 + segCountX2 * 4 + 2
        val cmap = ByteBuffer.allocate(4 + 8 + subtableLen).order(ByteOrder.BIG_ENDIAN)
        cmap.putShort(0) // version
        cmap.putShort(1) // numTables
        cmap.putShort(3) // platformID (Windows)
        cmap.putShort(1) // encodingID (Unicode BMP)
        cmap.putInt(12)  // subtable offset
        cmap.putShort(4) // format 4
        cmap.putShort(subtableLen.toShort())
        cmap.putShort(0) // language
        cmap.putShort(segCountX2.toShort())
        cmap.putShort(2) // searchRange
        cmap.putShort(0) // entrySelector
        cmap.putShort(0) // rangeShift
        for ((cp, _) in sorted) cmap.putShort(cp.toShort())
        cmap.putShort(0xFFFF.toShort())
        cmap.putShort(0) // reservedPad
        for ((cp, _) in sorted) cmap.putShort(cp.toShort())
        cmap.putShort(0xFFFF.toShort())
        sorted.forEachIndexed { idx, (cp, _) ->
            val glyphId = idx + 1
            cmap.putShort(((glyphId - cp) and 0xFFFF).toShort())
        }
        cmap.putShort(1)
        repeat(segCount) { cmap.putShort(0) } // idRangeOffset = 0
        val cmapBytes = cmap.array()

        val tables = listOf("cmap" to cmapBytes, "glyf" to glyfBytes, "head" to head, "loca" to locaBytes, "maxp" to maxp)
        val headerSize = 12 + tables.size * 16
        var offset = headerSize
        val totalSize = headerSize + tables.sumOf { ((it.second.size + 3) / 4) * 4 }
        val out = ByteBuffer.allocate(totalSize).order(ByteOrder.BIG_ENDIAN)
        out.putInt(0x00010000)
        out.putShort(tables.size.toShort())
        out.putShort(0); out.putShort(0); out.putShort(0)
        for ((tag, bytes) in tables) {
            out.put(tag.toByteArray(StandardCharsets.US_ASCII))
            out.putInt(0)
            out.putInt(offset)
            out.putInt(bytes.size)
            offset += ((bytes.size + 3) / 4) * 4
        }
        for ((_, bytes) in tables) {
            out.put(bytes)
            val pad = ((bytes.size + 3) / 4) * 4 - bytes.size
            repeat(pad) { out.put(0) }
        }
        return out.array()
    }
}
