package com.novelreader.app.core.providers

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.model.BookmarkEntity
import com.novelreader.app.core.model.ChapterEntity
import com.novelreader.app.core.model.ChapterMeta
import com.novelreader.app.core.model.ReaderNoteEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.ServerSocket
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class Phase3ProvidersTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun chapterCommentsFiltersSpaNoiseSupports1To5GodCommentsAndRemoval() {
        // 1. Exact SPA UI noise filter (commit 5771a74)
        val noiseSamples = listOf(
            "加载更多", "展开更多", "收起", "查看全部", "点击加载更多评论",
            "暂无评论", "123", "共 28 条评论", "8条回复", "加载中", "没有更多了"
        )
        for (sample in noiseSamples) {
            assertTrue("Expected noise: $sample", ChapterCommentsService.isUiNoiseText(sample))
        }
        assertFalse(ChapterCommentsService.isUiNoiseText("这段伏笔埋得太深了，前后呼应绝了！"))

        // 2. XHR/fetch captured JSON + HTML parsing strips noise & deduplicates
        val capturedPayloads = listOf(
            """
            {
              "data": {
                "commentList": [
                  {"id": "c1", "nickName": "清风", "content": "加载更多评论", "likeCount": 999},
                  {"id": "c2", "nickName": "墨客", "content": "第一段伏笔太精彩了，竟然在三百章前就埋下了！", "likeCount": 128, "isGod": true},
                  {"id": "c3", "nickName": "山河", "content": "<b>收起</b>", "likeCount": 10}
                ]
              }
            }
            """.trimIndent(),
            """
            {
              "list": [
                {"id": "c2-dup", "user": {"nickname": "墨客"}, "content": "第一段伏笔太精彩了，竟然在三百章前就埋下了！", "likes": 128},
                {"id": "c4", "user": {"nickname": "北凉"}, "content": "这一剑风采绝代，看哭了。", "likes": 85}
              ]
            }
            """.trimIndent()
        )
        val parsed = ChapterCommentsService.parseCapturedNetworkPayloads(capturedPayloads)
        assertEquals(2, parsed.size)
        assertEquals("墨客", parsed[0].author)
        assertEquals(128, parsed[0].likes)
        assertTrue(parsed[0].isGodComment)
        assertEquals("北凉", parsed[1].author)

        val htmlPayload = """
            <div class="comment-list">
              <li><div class="content">展开更多</div><button>加载更多</button></li>
              <li><span class="author">书虫</span><p class="content">HTML 里的真实书评内容。</p><span class="likes">42赞</span></li>
            </div>
        """.trimIndent()
        val htmlParsed = ChapterCommentsService.parseComments(htmlPayload)
        assertEquals(1, htmlParsed.size)
        assertEquals("书虫", htmlParsed[0].author)
        assertEquals(42, htmlParsed[0].likes)

        // 3. 1-5 god comments per paragraph, truncation upgrade, dedup, cap=5, single-item removal (commit af903c0)
        val initialBundle = ChapterCommentsBundle(
            anchors = listOf(
                CommentAnchor(id = "p0", paragraphIndex = 0, kind = CommentAnchorKind.PARAGRAPH, count = 20, remoteUrl = "https://example.com/p/0"),
                CommentAnchor(id = "g0", paragraphIndex = 0, kind = CommentAnchorKind.GOD_COMMENT, count = 50, previewText = "这段伏笔埋得太深了..."),
                CommentAnchor(
                    id = "ch",
                    paragraphIndex = -1,
                    kind = CommentAnchorKind.CHAPTER,
                    count = 1,
                    nativeComments = listOf(ChapterCommentItem(id = "ch1", author = "章评书友", content = "本章节奏封神！", likes = 66))
                )
            )
        )

        val extra = mapOf(
            0 to listOf(
                ChapterCommentItem(id = "e1", author = "甲", content = "这段伏笔埋得太深了，二刷才看懂主角的布局。", likes = 200, isGodComment = true),
                ChapterCommentItem(id = "e2", author = "乙", content = "第二条神评，情绪渲染拉满。", likes = 150, isGodComment = true),
                ChapterCommentItem(id = "e3", author = "丙", content = "第三条神评，细节考据非常到位。", likes = 120, isGodComment = false),
                ChapterCommentItem(id = "e4", author = "丁", content = "第四条神评，笑死我了这个反转。", likes = 90, isGodComment = false),
                ChapterCommentItem(id = "e5", author = "戊", content = "第五条神评，人物弧光太完整了。", likes = 80, isGodComment = false),
                ChapterCommentItem(id = "e6", author = "己", content = "第六条应该被 5 条上限截断。", likes = 10, isGodComment = false),
                ChapterCommentItem(id = "noise", author = "系统", content = "查看全部", likes = 999, isGodComment = true)
            )
        )
        val merged = initialBundle.withAppendedGodComments(extra, maxPerParagraph = 8) // clamped to 5
        val godList = merged.godCommentsByParagraphIndex[0].orEmpty()
        assertEquals(5, godList.size)
        // Truncated preview was upgraded in place
        assertEquals("这段伏笔埋得太深了，二刷才看懂主角的布局。", godList[0].previewText)
        assertEquals(200, godList[0].count)

        // Single-item removal removes only targeted god comment
        val afterRemove = merged.removingGodComment(paragraphIndex = 0, indexInParagraph = 1)
        assertEquals(4, afterRemove.godCommentsByParagraphIndex[0]?.size)
        assertFalse(afterRemove.godCommentsByParagraphIndex[0]!!.any { it.previewText.contains("第二条神评") })

        // Contract wire compatibility: JSON field name uses `remoteURL`
        val encodedBundle = LegadoBookSource.legadoJson.encodeToString(ChapterCommentsBundle.serializer(), afterRemove)
        assertTrue(encodedBundle.contains("\"remoteURL\":\"https://example.com/p/0\""))

        // hotCommentPreviews strictly uses chapter comments + local notes (never inline god comments)
        val previews = afterRemove.hotCommentPreviews(limit = 3, localNotes = listOf("我的本地读书笔记"))
        assertEquals(2, previews.size)
        assertEquals("本章节奏封神！", previews[0].content)
        assertEquals("我的本地读书笔记", previews[1].content)

        // 4. AudioCommentsService identifier extraction + JSON parsing
        val ids = AudioCommentsService.extractIdentifiers(
            bookUrl = "https://www.ximalaya.com/album/12345678",
            chapterUrl = "https://www.ximalaya.com/sound/87654321?albumId=12345678"
        )
        assertEquals("12345678", ids.albumId)
        assertEquals("87654321", ids.trackId)

        val audioPage = AudioCommentsService.parseCommentsJson(
            """
            {
              "data": {
                "totalCount": 2,
                "maxPage": 2,
                "albumScore": 9.6,
                "comments": [
                  {"id": "a1", "nickname": "听书人", "content": "主播配音太有代入感了！", "likes": 33, "replies": [{"id": "r1", "nickname": "同感", "content": "确实好听", "likes": 5}]},
                  {"id": "a2", "nickname": "按钮", "content": "加载更多", "likes": 1}
                ]
              }
            }
            """.trimIndent(),
            page = 1
        )
        assertEquals(1, audioPage.items.size)
        assertEquals(1, audioPage.items[0].replies.size)
        assertTrue(audioPage.hasMore)
        assertEquals(9.6, audioPage.albumScore!!, 0.001)
    }

    @Test
    fun localLibrarySearchScansTxtByteRangesCachedChaptersBookmarksAndNotes() = runBlocking {
        // Create a real byte-indexed local TXT file (chapter 0 UTF-8, chapter 1 GB18030)
        val txtFile = File(tempFolder.root, "book1.txt")
        val ch0Bytes = "第一段开篇。\n北凉铁骑踏破幽州城门，雪中悍刀行名震江湖。".toByteArray(StandardCharsets.UTF_8)
        val ch1Bytes = "第二章风雪夜归人，北凉世子徐凤年游历江湖。".toByteArray(Charset.forName("GB18030"))
        txtFile.writeBytes(ch0Bytes + ch1Bytes)

        val book1 = BookEntity(
            id = "local-1",
            title = "雪中悍刀行",
            sourceTypeRaw = BookSourceType.LOCAL_TXT.rawValue
        )
        val book1Chapters = listOf(
            ChapterEntity(bookId = book1.id, index = 0, title = "第一章 幽州", byteOffset = 0L, byteLength = ch0Bytes.size),
            ChapterEntity(bookId = book1.id, index = 1, title = "第二章 归人", byteOffset = ch0Bytes.size.toLong(), byteLength = ch1Bytes.size)
        )
        val book1Bookmarks = listOf(
            BookmarkEntity(bookId = book1.id, chapterIndex = 0, chapterTitle = "第一章 幽州", charOffset = 10, excerpt = "北凉铁骑", note = "经典北凉名场面")
        )
        val book1Notes = listOf(
            ReaderNoteEntity(bookId = book1.id, chapterIndex = 1, paragraphIndex = 0, paragraphExcerpt = "北凉世子", content = "北凉伏笔批注", chapterTitle = "第二章 归人")
        )

        val book2 = BookEntity(
            id = "online-2",
            title = "剑来",
            sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue
        )
        val book2Chapters = listOf(
            ChapterEntity(bookId = book2.id, index = 0, title = "第一章 惊蛰", cachedContent = "骊珠洞天少年陈平安，听闻北方北凉旧事。")
        )

        val service = LocalLibrarySearchService()
        val hits = service.search(
            query = "北凉",
            books = listOf(
                LocalLibraryBookSearchSource(book1, book1Chapters, book1Bookmarks, book1Notes, txtFile),
                LocalLibraryBookSearchSource(book2, book2Chapters)
            )
        )

        // Expect: 1 note + 1 bookmark + 2 TXT chapters + 1 cached online chapter = 5 hits
        assertEquals(5, hits.size)
        // Ranking puts NOTE first, BOOKMARK second, CONTENT third
        assertEquals(LocalLibraryMatchKind.NOTE, hits[0].matchKind)
        assertEquals(LocalLibraryMatchKind.BOOKMARK, hits[1].matchKind)
        assertTrue(hits.drop(2).all { it.matchKind == LocalLibraryMatchKind.CONTENT })
        assertTrue(hits.any { it.bookId == "online-2" && it.snippet.contains("北凉") })

        // Verify snippet highlight slice matches keyword exactly
        for (hit in hits) {
            val highlighted = hit.snippet.substring(hit.highlightStart, hit.highlightEnd)
            assertEquals("北凉", highlighted)
        }

        // Verify maxTotalResults budget
        val capped = service.search("北凉", listOf(LocalLibraryBookSearchSource(book1, book1Chapters, book1Bookmarks, book1Notes, txtFile)), maxTotalResults = 2)
        assertEquals(2, capped.size)

        // Verify coroutine cancellation works cleanly
        var cancelled = false
        val job = launch {
            cancel("abort search")
            try {
                service.search("北凉", listOf(LocalLibraryBookSearchSource(book1, book1Chapters, localTxtFile = txtFile)))
            } catch (_: CancellationException) {
                cancelled = true
            }
        }
        job.join()
        assertTrue(cancelled)
    }

    @Test
    fun gmsFreeTranslatorMangaBubblePipelineAndSentenceSyncWork() = runBlocking {
        val translateCalls = AtomicInteger(0)
        val visionCalls = AtomicInteger(0)
        val running = AtomicBoolean(true)
        val server = ServerSocket(0)
        val port = server.localPort

        val serverThread = Thread {
            while (running.get() && !server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { client ->
                    val input = java.io.BufferedInputStream(client.getInputStream())
                    val headerLines = mutableListOf<String>()
                    val lineBuf = java.io.ByteArrayOutputStream()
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
                    val contentLength = headerLines
                        .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                        ?.substringAfter(':')
                        ?.trim()
                        ?.toIntOrNull() ?: 0
                    var remaining = contentLength
                    val discard = ByteArray(1024)
                    while (remaining > 0) {
                        val n = input.read(discard, 0, minOf(discard.size, remaining))
                        if (n <= 0) break
                        remaining -= n
                    }

                    val respJson = when (path) {
                        "/v1/translate" -> {
                            translateCalls.incrementAndGet()
                            """
                            {
                              "choices": [
                                {
                                  "message": {
                                    "content": "```json\n{\"translations\":{\"0\":\"早上好！\",\"1\":\"我们出发吧。\"}}\n```"
                                  }
                                }
                              ]
                            }
                            """.trimIndent()
                        }
                        "/v1/vision" -> {
                            visionCalls.incrementAndGet()
                            """
                            {
                              "choices": [
                                {
                                  "message": {
                                    "content": "{\"regions\":[{\"text\":\"おはよう\",\"box\":[0.70,0.10,0.78,0.22]},{\"text\":\"！\",\"box\":[0.66,0.12,0.70,0.20]},{\"text\":\"行こう\",\"box\":[0.15,0.50,0.28,0.62]}]}"
                                  }
                                }
                              ]
                            }
                            """.trimIndent()
                        }
                        else -> "{}"
                    }
                    val bytes = respJson.toByteArray(StandardCharsets.UTF_8)
                    val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                    client.getOutputStream().write(head.toByteArray(StandardCharsets.UTF_8))
                    client.getOutputStream().write(bytes)
                    client.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val cache = BilingualDiskCache(File(tempFolder.root, "bilingual"))
            val translator = OpenAiCompatibleTranslator(
                config = BilingualTranslatorConfig(
                    endpointUrl = "http://127.0.0.1:$port/v1/translate",
                    apiKey = "test-key",
                    model = "gpt-4o-mini"
                ),
                diskCache = cache
            )

            val paragraphs = mapOf(0 to "Good morning!", 1 to "Let's go.")
            val first = translator.translateParagraphs(paragraphs, BilingualTargetLanguage.SIMPLIFIED_CHINESE, bookId = "b1", chapterHash = "hash1")
            assertEquals("早上好！", first[0])
            assertEquals("我们出发吧。", first[1])
            assertEquals(1, translateCalls.get())

            // Second call hits disk cache with zero network requests
            val cached = translator.translateParagraphs(paragraphs, BilingualTargetLanguage.SIMPLIFIED_CHINESE, bookId = "b1", chapterHash = "hash1")
            assertEquals(first, cached)
            assertEquals(1, translateCalls.get())

            // MangaBubbleTranslationPipeline (AiVisionOcrEngine -> MangaBubbleClusterer -> Translator -> disk cache)
            val visionOcr = AiVisionOcrEngine(
                config = BilingualTranslatorConfig(endpointUrl = "http://127.0.0.1:$port/v1/vision", apiKey = "k")
            )
            val pipeline = MangaBubbleTranslationPipeline(
                ocrEngine = visionOcr,
                translator = translator,
                cacheDir = File(tempFolder.root, "manga-ocr")
            )
            val overlays = pipeline.translatePage(
                imageBytes = byteArrayOf(1, 2, 3, 4),
                imageKey = "page-1",
                targetLanguage = BilingualTargetLanguage.SIMPLIFIED_CHINESE
            )
            // 3 raw OCR boxes cluster into 2 speech bubbles (top-right vertical pair merged, bottom-left separate)
            assertEquals(2, overlays.size)
            assertEquals("おはよう！", overlays[0].sourceText)
            assertEquals("早上好！", overlays[0].translatedText)
            assertEquals("行こう", overlays[1].sourceText)
            assertEquals("我们出发吧。", overlays[1].translatedText)
            assertEquals(1, visionCalls.get())

            // Second pipeline call uses disk cache
            val overlaysCached = pipeline.translatePage(byteArrayOf(1, 2, 3, 4), "page-1", BilingualTargetLanguage.SIMPLIFIED_CHINESE)
            assertEquals(overlays, overlaysCached)
            assertEquals(1, visionCalls.get())

            // OnnxOcrEngineStub checks .onnx files cleanly without bundled weights
            val onnxDir = File(tempFolder.root, "onnx-models").apply { mkdirs() }
            val emptyStub = OnnxOcrEngineStub(onnxDir)
            assertFalse(emptyStub.isAvailable)
            File(onnxDir, "det.onnx").writeBytes(byteArrayOf(0x08))
            val wiredStub = OnnxOcrEngineStub(onnxDir) { _, models ->
                listOf(OcrTextRegion("model=${models.first().name}", NormalizedRect(0.1f, 0.1f, 0.5f, 0.2f)))
            }
            assertTrue(wiredStub.isAvailable)
            assertEquals("model=det.onnx", wiredStub.recognizeTextRegions(byteArrayOf(1)).first().text)

            // CrossMediaSentenceSyncEngine LRC parsing & fuzzy alignment
            val lrcCues = CrossMediaSentenceSyncEngine.parseLrc(
                """
                [00:01.50]清晨的风吹过青石板路
                [00:05.20]少年推开了木门
                """.trimIndent()
            )
            assertEquals(2, lrcCues.size)
            val chapterText = "清晨的风吹过青石板路。远处的山峦笼罩着薄雾。少年轻轻推开了木门，迎着朝阳走去。"
            val syncEngine = CrossMediaSentenceSyncEngine()
            val aligned = syncEngine.alignTranscript(lrcCues, chapterText)
            assertEquals(0, aligned[0].charOffset)
            assertTrue(aligned[1].charOffset > 15)
            assertEquals(aligned[1], CrossMediaSentenceSyncEngine.activeCue(aligned, playbackTimeSeconds = 6.0))
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }
    }

    @Test
    fun multimodalCacheServicesHandleMangaAudioAndVideoSubtitles() = runBlocking {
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
                    val (mime, payload) = when {
                        path.endsWith(".jpg") -> "image/jpeg" to ByteArray(2048) { (it % 127).toByte() }
                        path.endsWith(".mp3") -> "audio/mpeg" to ByteArray(2048) { 0x55 }
                        path.endsWith(".mp4") -> "video/mp4" to ByteArray(2048) { 0x33 }
                        else -> "text/plain" to ByteArray(0)
                    }
                    val head = "HTTP/1.1 200 OK\r\nContent-Type: $mime\r\nContent-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
                    client.getOutputStream().write(head.toByteArray(StandardCharsets.UTF_8))
                    client.getOutputStream().write(payload)
                    client.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            // 1. MangaOfflineCacheManager prefetch + LRU eviction
            val mangaCache = MangaOfflineCacheManager(
                rootDir = File(tempFolder.root, "manga-cache"),
                maxDiskBytes = 4096L // fits 2 pages (2048B each), evicts oldest on 3rd
            )
            val progress = mutableListOf<Pair<Int, Int>>()
            val pages = mangaCache.prefetchChapter(
                bookId = "m1",
                chapterIndex = 0,
                imageUrls = listOf(
                    "http://127.0.0.1:$port/p0.jpg",
                    "http://127.0.0.1:$port/p1.jpg",
                    "http://127.0.0.1:$port/p2.jpg"
                ),
                onProgress = { c, t -> progress.add(c to t) }
            )
            assertEquals(3, pages.size)
            assertEquals(listOf(1 to 3, 2 to 3, 3 to 3), progress)
            assertTrue("LRU eviction keeps bytes <= 4096, got ${mangaCache.totalBytes()}", mangaCache.totalBytes() <= 4096L)
            assertTrue(0 in mangaCache.cachedChapterIndices("m1"))
            val key = MangaOfflineCacheManager.chapterKey(
                BookDescriptor("m1", "漫画", BookSourceType.LEGADO_MANGA, "https://m.example", "https://m.example/b/1"),
                ChapterMeta(0, "第1话", "/c/0")
            )
            assertTrue(key.startsWith("m1:"))

            // 2. AudioEpisodeCache download + HLS rejection + active-playback pin protection
            val audioCache = AudioEpisodeCache(rootDir = File(tempFolder.root, "audio-cache"))
            assertFalse(AudioEpisodeCache.isCacheableSingleFileStream("https://cdn.example/live.m3u8"))
            assertNull(audioCache.downloadEpisode("a1", 0, "http://127.0.0.1:$port/ep0.m3u8"))
            val ep0 = audioCache.downloadEpisode("a1", 0, "http://127.0.0.1:$port/ep0.mp3")
            assertNotNull(ep0)
            assertTrue(0 in audioCache.cachedIndices("a1"))
            audioCache.pinForPlayback(ep0!!)
            audioCache.clearBook("a1")
            // Pinned file survives clearBook while playing
            assertTrue(ep0.exists())
            audioCache.unpinFromPlayback(ep0)
            audioCache.clearBook("a1")
            assertFalse(ep0.exists())

            // 3. VideoSubtitleCache SRT/ASS parsing + activeCue + MP4 episode caching + HLS guard
            val videoCache = VideoSubtitleCache(rootDir = File(tempFolder.root, "video-cache"))
            val srt = """
                1
                00:00:01,000 --> 00:00:03,500
                <i>第一句字幕</i>

                2
                00:00:04,000 --> 00:00:06,000
                第二句字幕
            """.trimIndent()
            assertEquals(2, videoCache.saveSubtitle("v1", 0, "ep0.srt", srt))
            val loadedSub = videoCache.loadSubtitle("v1", 0)
            assertNotNull(loadedSub)
            assertEquals("第一句字幕", VideoSubtitleCache.activeCue(loadedSub!!.cues, 2.0)?.text)
            assertEquals("第二句字幕", VideoSubtitleCache.activeCue(loadedSub.cues, 5.0)?.text)
            assertNull(VideoSubtitleCache.activeCue(loadedSub.cues, 3.8))

            val ass = """
                [Events]
                Dialogue: 0,0:00:02.00,0:00:04.50,Default,,0,0,0,,{\an8}短剧台词\N第二行
            """.trimIndent()
            val assCues = VideoSubtitleCache.parseSubtitle(ass)
            assertEquals(1, assCues.size)
            assertEquals("短剧台词\n第二行", assCues[0].text)

            val epFile = videoCache.cacheEpisode("v1", 0, "第1集", "http://127.0.0.1:$port/ep1.mp4")
            assertTrue(epFile.exists())
            assertEquals(epFile.absolutePath, videoCache.cachedEpisodeFile("v1", 0)?.absolutePath)
            assertEquals(1, videoCache.cachedEpisodes("v1").size)

            var hlsRejected = false
            try {
                videoCache.cacheEpisode("v1", 1, "第2集", "http://127.0.0.1:$port/ep2.m3u8")
            } catch (_: BookProviderException.ParseError) {
                hlsRejected = true
            }
            assertTrue(hlsRejected)
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }
    }
}
