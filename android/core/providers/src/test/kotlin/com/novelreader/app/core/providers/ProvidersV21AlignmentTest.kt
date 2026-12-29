package com.novelreader.app.core.providers

import com.novelreader.app.core.theme.ThemeStoreClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class ProvidersV21AlignmentTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun legadoJsSandboxSupportsAesSourceKvAndUrlOpenConnection() {
        val running = AtomicBoolean(true)
        val server = ServerSocket(0)
        val port = server.localPort

        val serverThread = Thread {
            while (running.get() && !server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { client ->
                    val input = BufferedInputStream(client.getInputStream())
                    val buf = ByteArrayOutputStream()
                    while (true) {
                        val b = input.read()
                        if (b == -1) break
                        if (b == '\n'.code) {
                            val line = buf.toString(StandardCharsets.UTF_8.name()).trimEnd('\r')
                            buf.reset()
                            if (line.isEmpty()) break
                        } else {
                            buf.write(b)
                        }
                    }
                    val body = "line1-hello\nline2-world".toByteArray(StandardCharsets.UTF_8)
                    val head = "HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nX-Test-Tag: guanye-ok\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                    client.getOutputStream().write(head.toByteArray(StandardCharsets.UTF_8))
                    client.getOutputStream().write(body)
                    client.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val sandbox = LegadoJsSandbox()
            val source = LegadoBookSource(
                bookSourceUrl = "https://crypto.example.com",
                bookSourceName = "AES测试源"
            )
            val cookieJar = LegadoCookieJar()
            val netClient = LegadoNetworkClient(cookieJar = cookieJar, allowLoopbackForTesting = true)
            val ctx = LegadoJsContext(
                result = "",
                rawContent = "",
                baseUrl = source.bookSourceUrl,
                source = source,
                networkClient = netClient
            )

            // 1. AES Base64 + Hex round-trip in QuickJS (ECB + CBC)
            val aesOut = sandbox.evaluate(
                """
                var key = "1234567890abcdef";
                var iv = "fedcba0987654321";
                var encB64 = java.aesBase64EncodeToString("观页AES测试", key, "AES/CBC/PKCS5Padding", iv);
                var decB64 = java.aesBase64DecodeToString(encB64, key, "AES/CBC/PKCS5Padding", iv);
                var encHex = java.aesEncodeToString("ECB_OK", key, "AES/ECB/PKCS5Padding", "");
                var decHex = java.aesDecodeToString(encHex, key, "AES/ECB/PKCS5Padding", "");
                decB64 + "|" + decHex;
                """.trimIndent(),
                ctx
            )
            assertEquals("观页AES测试|ECB_OK", aesOut)

            // 2. source.put / source.get / source.putVariable KV persistence across evaluations
            sandbox.evaluate(
                """
                source.put("apiHost", "https://mirror.example.com");
                source.putVariable("v2-token");
                source.putLoginHeader('{"Authorization":"Bearer secret123"}');
                """.trimIndent(),
                ctx
            )
            val persisted = sandbox.evaluate(
                """source.get("apiHost") + "|" + source.getVariable() + "|" + source.getLoginHeader();""",
                ctx
            )
            assertEquals("""https://mirror.example.com|v2-token|{"Authorization":"Bearer secret123"}""", persisted)

            // 3. URL.openConnection() + InputStreamReader + BufferedReader shim
            val connOut = sandbox.evaluate(
                """
                var u = new java.net.URL("http://127.0.0.1:$port/probe");
                var conn = u.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                var code = conn.getResponseCode();
                var tag = conn.getHeaderField("X-Test-Tag");
                var br = new java.io.BufferedReader(new java.io.InputStreamReader(conn.getInputStream(), "UTF-8"));
                var first = br.readLine();
                var second = br.readLine();
                br.close();
                conn.disconnect();
                code + "|" + tag + "|" + first + "|" + second;
                """.trimIndent(),
                ctx
            )
            assertEquals("200|guanye-ok|line1-hello|line2-world", connOut)
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }
    }

    @Test
    fun legadoLoginHeaderCookieProtectionDeepLinkAndTemplateExploreUrlsWork() = runBlocking {
        val capturedAuth = AtomicReference<String>("")
        val running = AtomicBoolean(true)
        val server = ServerSocket(0)
        val port = server.localPort

        val serverThread = Thread {
            while (running.get() && !server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { client ->
                    val input = BufferedInputStream(client.getInputStream())
                    val headers = mutableListOf<String>()
                    val buf = ByteArrayOutputStream()
                    while (true) {
                        val b = input.read()
                        if (b == -1) break
                        if (b == '\n'.code) {
                            val line = buf.toString(StandardCharsets.UTF_8.name()).trimEnd('\r')
                            buf.reset()
                            if (line.isEmpty()) break
                            headers.add(line)
                        } else {
                            buf.write(b)
                        }
                    }
                    headers.firstOrNull { it.startsWith("Authorization:", true) }
                        ?.substringAfter(':')?.trim()?.let { capturedAuth.set(it) }
                    val body = """{"ok":true}""".toByteArray(StandardCharsets.UTF_8)
                    val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                    client.getOutputStream().write(head.toByteArray(StandardCharsets.UTF_8))
                    client.getOutputStream().write(body)
                    client.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val cookieJar = LegadoCookieJar()
            val sourceKey = "http://127.0.0.1:$port"
            cookieJar.setRawCookieString(sourceKey, sourceKey, "sid=valid_token")
            // HTML modal / about:blank / empty cookie must NOT overwrite valid cookies (commit 13b5ef6)
            cookieJar.setRawCookieString(sourceKey, "about:blank", "sid=poisoned")
            cookieJar.setRawCookieString(sourceKey, sourceKey, "<html><div>modal</div></html>")
            cookieJar.setRawCookieString(sourceKey, sourceKey, "")
            assertEquals("sid=valid_token", cookieJar.getCookieHeader(sourceKey, sourceKey))

            // loginHeader is injected automatically on requests
            cookieJar.setLoginHeader(sourceKey, """{"Authorization":"Bearer login_hdr_99"}""")
            val net = LegadoNetworkClient(cookieJar = cookieJar, allowLoopbackForTesting = true)
            net.fetch("/ping", baseUrl = sourceKey, sourceKey = sourceKey, enabledCookieJar = true)
            assertEquals("Bearer login_hdr_99", capturedAuth.get())

            // Purge removes both cookies & loginHeader
            cookieJar.purgeSourceState(sourceKey)
            assertEquals("", cookieJar.getCookieHeader(sourceKey, sourceKey))
            assertEquals("", cookieJar.getLoginHeader(sourceKey))

            // legado://import/bookSource URI parsing (commit f7bb786)
            val remoteImport = LegadoDeepLinkParser.parseImportBookSourceUri(
                "legado://import/bookSource?src=https%3A%2F%2Fexample.com%2Fsources.json"
            )
            assertNotNull(remoteImport)
            assertEquals("https://example.com/sources.json", remoteImport!!.sourceUrl)

            val inlineImport = LegadoDeepLinkParser.parseImportBookSourceUri(
                "legado://import/bookSource?src=%5B%7B%22bookSourceUrl%22%3A%22https%3A%2F%2Fa.com%22%7D%5D"
            )
            assertNotNull(inlineImport?.inlineJson)

            // Template explore URL preservation vs pure JS action buttons (commit 7c85e0a)
            assertFalse(LegadoProvider.isPureJsActionUrl("{{jmBase()}}/latest?page={{page}}"))
            assertTrue(LegadoProvider.isPureJsActionUrl("{{java.startBrowser('https://a.com','登录')}}"))
            val categories = LegadoProvider.parseExploreCategories(
                """
                登录::{{java.startBrowser('https://a.com','登录')}}
                最新更新::{{jmBase()}}/latest?page={{page}}
                热门排行::/rank?p={{page}}
                """.trimIndent()
            )
            assertEquals(2, categories.size)
            assertEquals("最新更新", categories[0].first)
            assertEquals("{{jmBase()}}/latest?page={{page}}", categories[0].second)
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }
    }

    @Test
    fun cloudSpaceAndBooklistPlazaClientsWorkAgainstLoopbackServer() = runBlocking {
        val uploadCount = AtomicInteger(0)
        val capturedInvite = AtomicReference<String>("")
        val storedSnapshot = AtomicReference<String>("")
        val running = AtomicBoolean(true)
        val server = ServerSocket(0)
        val port = server.localPort

        val serverThread = Thread {
            while (running.get() && !server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { client ->
                    val input = BufferedInputStream(client.getInputStream())
                    val headers = mutableListOf<String>()
                    val lineBuf = ByteArrayOutputStream()
                    while (true) {
                        val b = input.read()
                        if (b == -1) break
                        if (b == '\n'.code) {
                            val line = lineBuf.toString(StandardCharsets.UTF_8.name()).trimEnd('\r')
                            lineBuf.reset()
                            if (line.isEmpty()) break
                            headers.add(line)
                        } else {
                            lineBuf.write(b)
                        }
                    }
                    val reqLine = headers.firstOrNull() ?: return@use
                    val method = reqLine.split(' ').getOrNull(0).orEmpty()
                    val path = reqLine.split(' ').getOrNull(1).orEmpty()
                    val len = headers.firstOrNull { it.startsWith("Content-Length:", true) }
                        ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
                    val bodyBytes = ByteArray(len)
                    var off = 0
                    while (off < len) {
                        val n = input.read(bodyBytes, off, len - off)
                        if (n <= 0) break
                        off += n
                    }
                    val reqBody = String(bodyBytes, StandardCharsets.UTF_8)
                    headers.firstOrNull { it.startsWith("INVITE_CODE:", true) }
                        ?.substringAfter(':')?.trim()?.let { capturedInvite.set(it) }

                    val respJson = when {
                        path == "/api/v1/cloud-sync/status" -> {
                            val has = storedSnapshot.get().isNotEmpty()
                            """{"hasSnapshot":$has,"updatedAt":"2026-12-28T01:00:00Z","deviceName":"Pixel","schemaVersion":4,"payloadBytes":${storedSnapshot.get().length},"sha256":"sha_remote_1"}"""
                        }
                        path == "/api/v1/cloud-sync/snapshot" && method == "PUT" -> {
                            uploadCount.incrementAndGet()
                            storedSnapshot.set(reqBody)
                            """{"updatedAt":"2026-12-28T01:00:00Z","deviceName":"Pixel","payloadBytes":${bodyBytes.size},"sha256":"sha_remote_1"}"""
                        }
                        path == "/api/v1/cloud-sync/snapshot" && method == "GET" -> storedSnapshot.get()
                        path.startsWith("/api/v1/booklists") && method == "GET" && !path.contains("/bl-1") ->
                            """{"booklists":[{"id":"bl-1","authorName":"书虫","title":"仙侠口碑榜","tagline":"慢热精品","tags":["仙侠"],"items":[{"title":"凡人修仙传","author":"忘语","rating":9.5,"review":"经典"}],"booksCount":1,"likesCount":42,"importsCount":15}]}"""
                        path == "/api/v1/booklists" && method == "POST" ->
                            """{"booklist":{"id":"bl-new","authorName":"我","title":"历史神作","tagline":"架空历史","tags":["历史"],"items":[{"title":"绍宋","author":"榴弹怕水","rating":9.8,"review":"必读"}],"booksCount":1,"likesCount":1,"importsCount":0}}"""
                        path == "/api/v1/booklists/bl-1/like" && method == "POST" ->
                            """{"liked":true,"likesCount":43}"""
                        path == "/api/v1/booklists/bl-1/import" && method == "POST" ->
                            """{"ok":true}"""
                        else -> """{"ok":true}"""
                    }
                    val outBytes = respJson.toByteArray(StandardCharsets.UTF_8)
                    val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${outBytes.size}\r\nConnection: close\r\n\r\n"
                    client.getOutputStream().write(head.toByteArray(StandardCharsets.UTF_8))
                    client.getOutputStream().write(outBytes)
                    client.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val catalogUrl = "http://127.0.0.1:$port/catalog.json"
            val storeClient = ThemeStoreClient().apply { setSessionToken(catalogUrl, "sess_cloud_1") }

            // 1. GuanyeCloudSpaceService upload + incremental skip + download
            val cloud = GuanyeCloudSpaceService(storeClient)
            val snapPayload = """{"schemaVersion":4,"books":[{"title":"雪中悍刀行"}]}"""
            val firstUpload = cloud.uploadSnapshotJson(snapPayload, "Pixel", catalogUrl, inviteCode = "CLOUD-INV-7")
            assertFalse(firstUpload.skippedIncremental)
            assertEquals("CLOUD-INV-7", capturedInvite.get())
            assertEquals(1, uploadCount.get())

            val status = cloud.fetchStatus(catalogUrl)
            assertTrue(status.hasSnapshot)
            val secondUpload = cloud.uploadSnapshotJson(snapPayload, "Pixel", catalogUrl, knownRemoteStatus = status)
            assertTrue(secondUpload.skippedIncremental)
            assertEquals(1, uploadCount.get())

            assertEquals(snapPayload, cloud.downloadSnapshotJson(catalogUrl))

            // 2. BooklistPlazaService browse, publish, like, import & deep link
            val plaza = BooklistPlazaService(storeClient)
            val lists = plaza.fetchBooklists(BooklistPlazaSort.LIKED, query = "仙侠", catalogUrl = catalogUrl)
            assertEquals(1, lists.size)
            assertEquals("仙侠口碑榜", lists[0].title)

            val created = plaza.publishBooklist(
                title = "历史神作",
                tagline = "架空历史",
                tags = listOf("历史"),
                items = listOf(CommunityBooklistItem("绍宋", "榴弹怕水", 9.8, "必读")),
                catalogUrl = catalogUrl
            )
            assertEquals("bl-new", created.id)
            assertEquals(43, plaza.toggleLike("bl-1", catalogUrl).likesCount)
            assertTrue(plaza.recordImport("bl-1", catalogUrl))
            assertEquals("bl-99", BooklistPlazaService.parseDeepLinkBooklistId("guanye://booklist?id=bl-99"))
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }
    }

    @Test
    fun globalKnowledgeBrainSeriesUniverseTaxonomyAndHubStoresWork() {
        // 1. Cross-book BM25 RAG with strict per-book spoiler ceilings
        val books = listOf(
            KnowledgeBrainBookInput(
                id = "b1",
                title = "诡秘之主",
                currentChapterIndex = 2,
                cachedChapters = listOf(
                    AiChapterContextSlice(0, "第一章 绯红", "周明瑞在绯红月光下醒来，桌上有左轮手枪。"),
                    AiChapterContextSlice(5, "第六章 未来剧透", "未来未读章节中的左轮手枪隐藏剧透。")
                )
            ),
            KnowledgeBrainBookInput(id = "b2", title = "宿命之环", currentChapterIndex = 1)
        )
        val docs = GlobalKnowledgeBrainService.collectDocuments(
            books = books,
            characters = listOf(
                KnowledgeBrainCharacterInput("c1", "b1", "克莱恩", "周明瑞", "愚者先生，擅长占卜与左轮射击。", 0, 2),
                KnowledgeBrainCharacterInput("c2", "b1", "未来角色", "", "未读章节人物", 10, 12)
            ),
            worldbuilding = listOf(
                KnowledgeBrainCodexInput("w1", "b1", "序列等级", "占卜家途径", "序列9占卜家起步，神秘学核心途径。", 0)
            ),
            strictSpoilerFree = true
        )
        assertFalse("Unread chapter 5 must be excluded by spoiler ceiling", docs.any { it.body.contains("未来未读") })
        assertFalse("Future character must be excluded", docs.any { it.title.contains("未来角色") })

        val hits = GlobalKnowledgeBrainService.search("占卜家途径", docs)
        assertTrue(hits.isNotEmpty())
        assertEquals("world-w1", hits.first().id)

        // 2. SeriesUniverseKnowledgeService shared-universe + cross-book foreshadowing payoff echo
        val siblings = SeriesUniverseKnowledgeService.resolveSharedSiblingBookIds(
            bookId = "b2",
            collectionBookIdGroups = listOf(listOf("b1", "b2"))
        )
        assertEquals(listOf("b1"), siblings)
        val echoes = SeriesUniverseKnowledgeService.findCrossBookForeshadowingEchoes(
            bookId = "b2",
            currentChapterText = "卢米安听见了愚者先生在灰雾之上的低语。",
            currentChapterIndex = 1,
            siblingBookIds = siblings,
            booksById = mapOf(
                "b1" to SeriesBookMeta("b1", "诡秘之主", currentChapterIndex = 2),
                "b2" to SeriesBookMeta("b2", "宿命之环", currentChapterIndex = 1)
            ),
            cluesByBookId = mapOf(
                "b1" to listOf(
                    KnowledgeBrainClueInput("cl1", "b1", 1, "第二章", "灰雾之上", "灰雾之上的神秘宫殿"),
                    KnowledgeBrainClueInput("cl-future", "b1", 99, "第一百章", "卢米安", "不应泄露的未读伏笔")
                )
            )
        )
        assertEquals(1, echoes.size)
        assertTrue(echoes.single().isCrossBook)
        assertEquals("灰雾之上", echoes.single().clue.title)

        // 3. WorldbuildingTaxonomy genre detection + adaptive labels + prompt builder (commit 21072fa)
        assertEquals(BookWorldbuildingGenre.HISTORICAL, BookWorldbuildingGenre.detect("绍宋", "南宋北伐朝堂官家"))
        assertEquals(BookWorldbuildingGenre.XIANXIA, BookWorldbuildingGenre.detect("凡人修仙传", "炼气筑基金丹宗门"))
        assertEquals(BookWorldbuildingGenre.SCIFI, BookWorldbuildingGenre.detect("三体星际舰队", "光年量子殖民"))
        assertEquals(BookWorldbuildingGenre.MYSTERY, BookWorldbuildingGenre.detect("白夜刑侦推理", "密室证物凶手"))
        assertEquals("官职爵阶", WorldbuildingTaxonomyCategory.REALM.displayName(BookWorldbuildingGenre.HISTORICAL))
        assertEquals("境界阶梯", WorldbuildingTaxonomyCategory.REALM.displayName(BookWorldbuildingGenre.XIANXIA))
        val (sysPrompt, _) = WorldbuildingTaxonomy.buildAiExtractionPrompt(BookWorldbuildingGenre.HISTORICAL, "绍宋", "赵玖登基")
        assertTrue(sysPrompt.contains("官职爵阶"))

        // 4. ButlerStore, MemoryStore, UsageStore & `.guanyearchive` round-trip
        val recs = DailyBookRecommendation.parse("1. 《绍宋》｜榴弹怕水｜历史｜文笔极佳的南宋架空历史佳作")
        assertEquals(1, recs.size)
        assertEquals("绍宋", recs[0].title)

        val butler = AiCompanionButlerStore()
        assertNotNull(butler.evaluateReminder(continuousReadingMinutes = 50, currentHour = 14, currentMinute = 0))

        val memoryStore = AiCompanionMemoryStore(File(tempFolder.root, "ai-mem"))
        memoryStore.saveDigest("b1", AiCompanionPlotDigest(startChapterIndex = 0, endChapterIndex = 2, summary = "前3章剧情摘要"))
        memoryStore.saveDigest("b1", AiCompanionPlotDigest(startChapterIndex = 3, endChapterIndex = 5, summary = "未来摘要"))
        assertEquals(1, memoryStore.digests("b1", throughChapterIndex = 2).size)

        val usageStore = AiCompanionUsageStore(File(tempFolder.root, "usage.json"))
        usageStore.record(bookId = "b1", bookTitle = "诡秘之主", modelName = "gpt-4o-mini", taskTag = "recap", inputTokens = 400, outputTokens = 120)
        assertEquals(520, usageStore.totalTokens)
        assertTrue(AiCompanionTokenEstimator.estimate("观页 AI 伴读助手") > 0)

        val archiveJson = GuanyeArchivePackageService.exportPackageJson(
            bookTitle = "诡秘之主",
            bookAuthor = "爱潜水的乌贼",
            throughChapterIndex = 2,
            characters = listOf(
                GuanyeArchiveCharacterDto("c1", "克莱恩", firstSeenChapterIndex = 0),
                GuanyeArchiveCharacterDto("c-future", "未出场人物", firstSeenChapterIndex = 10)
            ),
            clues = listOf(GuanyeArchiveClueDto("cl1", 1, "灰雾之上")),
            worldbuilding = listOf(GuanyeArchiveCodexDto("w1", "REALM", "占卜家", firstChapterIndex = 0)),
            digests = memoryStore.digests("b1", throughChapterIndex = 2)
        )
        val decodedPkg = GuanyeArchivePackageService.decodePackageJson(archiveJson)
        assertEquals(1, decodedPkg.characters.size)
        assertEquals("克莱恩", decodedPkg.characters.single().name)
    }
}
