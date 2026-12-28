package com.novelreader.app.core.theme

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
import java.util.concurrent.atomic.AtomicReference

class ThemeV21AlignmentTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun themeIconSlotContainsAll100V0317Slots() {
        assertEquals(100, ThemeIconSlot.entries.size)
        assertEquals(6, ThemeIconSlot.slotsIn(ThemeIconGroup.TAB_BAR).size)
        assertEquals(30, ThemeIconSlot.slotsIn(ThemeIconGroup.BOOKSHELF).size)
        assertEquals(23, ThemeIconSlot.slotsIn(ThemeIconGroup.READER_HUD).size)
        assertEquals(27, ThemeIconSlot.slotsIn(ThemeIconGroup.SETTINGS).size)
        assertEquals(14, ThemeIconSlot.slotsIn(ThemeIconGroup.THEME_STUDIO).size)

        // Spot-check key v0.3.17 additions
        assertEquals(ThemeIconSlot.TAB_AI_COMPANION, ThemeIconSlot.fromRawValue("tabAICompanion"))
        assertEquals(ThemeIconSlot.BOOKSHELF_PRIVATE_VAULT, ThemeIconSlot.fromRawValue("bookshelfPrivateVault"))
        assertEquals(ThemeIconSlot.BOOKSHELF_FATTEN_GOAL, ThemeIconSlot.fromRawValue("bookshelfFattenGoal"))
        assertEquals(ThemeIconSlot.DISCOVER_BOOKLIST_PLAZA, ThemeIconSlot.fromRawValue("discoverBooklistPlaza"))
        assertEquals(ThemeIconSlot.COMPANION_KNOWLEDGE_BRAIN, ThemeIconSlot.fromRawValue("companionKnowledgeBrain"))
        assertEquals(ThemeIconSlot.SETTINGS_CLOUD_SPACE, ThemeIconSlot.fromRawValue("settingsCloudSpace"))
        assertEquals(ThemeIconSlot.THEME_ONLINE_STORE, ThemeIconSlot.fromRawValue("themeOnlineStore"))
        assertEquals(ThemeIconSlot.AUDIO_PODCAST, ThemeIconSlot.fromRawValue("audioPodcast"))
        assertEquals(ThemeIconSlot.AUDIO_SUBTITLES, ThemeIconSlot.fromRawValue("audioSubtitles"))
    }

    @Test
    fun freeCanvasAutoHydratesClassicSlotsNilFontPreservesCustomAndAllAssetsRemapOnRestore() {
        // 1. Auto-hydrate empty freeCanvas widgets from classic slots on decode/normalize (73e8b5a)
        val rawJson = """
            {
              "name": "自由画布主题",
              "baseSkin": "pureGlass",
              "headerFooter": {
                "layoutMode": "freeCanvas",
                "headerLeft": "chapterTitle",
                "footerRight": "pageNumber",
                "freeWidgets": [],
                "useSeparateFirstPageLayout": true,
                "firstPageWidgets": []
              },
              "typographyPreset": {
                "fontSize": 20.5,
                "lineSpacing": 12.0
              }
            }
        """.trimIndent()
        val decoded = ThemePack.fromJson(rawJson)
        assertEquals(ReaderMarginLayoutMode.FREE_CANVAS, decoded.headerFooter.layoutMode)
        assertTrue(decoded.headerFooter.freeWidgets.isNotEmpty())
        assertTrue(decoded.headerFooter.freeWidgets.any { it.kind == ReaderFreeWidgetKind.CHAPTER_TITLE })
        assertTrue(decoded.headerFooter.firstPageWidgets.isNotEmpty())
        // First page strips top chapter title automatically
        assertFalse(decoded.headerFooter.firstPageWidgets.any { it.yRatio < 0.1 && it.kind == ReaderFreeWidgetKind.CHAPTER_TITLE })

        // 2. Nil fontFamily preserves user's custom reading font (d303667)
        val preset = decoded.typographyPreset!!
        assertEquals(null, preset.fontFamily)
        val (keptFamily, keptCustom) = preset.resolveFontChoice(
            currentFamily = ReaderFontFamily.KAITI,
            currentCustomFont = "LXGWWenKai-Regular"
        )
        assertEquals(ReaderFontFamily.KAITI, keptFamily)
        assertEquals("LXGWWenKai-Regular", keptCustom)

        val explicitPreset = ThemeTypographyPreset(fontFamily = ReaderFontFamily.SONGTI)
        val (newFamily, newCustom) = explicitPreset.resolveFontChoice(ReaderFontFamily.KAITI, "LXGWWenKai-Regular")
        assertEquals(ReaderFontFamily.SONGTI, newFamily)
        assertEquals(null, newCustom)

        // 3. Full asset slot remap with local fallback on restore (bccaf6d)
        val richPack = ThemePack(
            id = "rich-1",
            name = "全量资源主题",
            chrome = ChromeThemeConfig(
                backgroundImageFilename = "bg_light.png",
                darkBackgroundImageFilename = "bg_dark.png",
                landscapeBackgroundImageFilename = "land_light.png",
                darkLandscapeBackgroundImageFilename = "land_dark.png",
                themeBadgeImageFilename = "badge.png",
                tabWallpaperOverrides = mapOf("bookshelf" to TabWallpaperOverride("tab_l.png", "tab_d.png")),
                settingsCard = SettingsCardThemeConfig(
                    backgroundImageFilename = "tex.png",
                    nineSlice = CardNineSliceConfig(isEnabled = true, lightImageFilename = "ns_l.png", darkImageFilename = "ns_d.png")
                ),
                defaultCoverLightFilenames = listOf("cov_l.png"),
                defaultCoverDarkFilenames = listOf("cov_d.png")
            ),
            readerPaper = ReaderPaperThemeConfig(
                backgroundImageFilename = "paper_l.png",
                darkBackgroundImageFilename = "paper_d.png"
            ),
            iconOverrides = mapOf(
                "tabAICompanion" to ThemeIconOverride(imageFilename = "ic_ai.png", darkImageFilename = "ic_ai_d.png")
            )
        )
        val restored = richPack.remappingAssetFilenamesWithFallback(existingLocal = richPack) { filename, _ ->
            if (filename == "badge.png") null else "restored_$filename"
        }
        assertEquals("restored_bg_light.png", restored.chrome.backgroundImageFilename)
        assertEquals("restored_land_dark.png", restored.chrome.darkLandscapeBackgroundImageFilename)
        assertEquals("badge.png", restored.chrome.themeBadgeImageFilename) // fell back to existing local
        assertEquals("restored_ns_d.png", restored.chrome.settingsCard.nineSlice?.darkImageFilename)
        assertEquals("restored_paper_d.png", restored.readerPaper.darkBackgroundImageFilename)
        assertEquals("restored_ic_ai_d.png", restored.iconOverrides["tabAICompanion"]?.darkImageFilename)
    }

    @Test
    fun themeStoreClientCatalogDownloadUpdateCheckOtpSocialAndPublishWork() = runBlocking {
        // Prepare a real valid `.qtheme` archive on disk to serve over loopback HTTP
        val assetStore = ThemeAssetStore(File(tempFolder.root, "assets"))
        val samplePack = ThemePack(id = "remote-pack-1", name = "云海青瓷", tagline = "测试主题")
        val sampleArchive = File(tempFolder.root, "sample.qtheme")
        ThemeArchiveService.exportArchive(samplePack, assetStore, sampleArchive)
        val archiveBytes = sampleArchive.readBytes()
        val archiveSha256 = ThemeStoreClient.sha256Hex(archiveBytes)

        val capturedPublishInvite = AtomicReference<String>("")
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
                    val parts = reqLine.split(' ')
                    val method = parts.getOrNull(0).orEmpty()
                    val path = parts.getOrNull(1).orEmpty()
                    val contentLen = headerLines.firstOrNull { it.startsWith("Content-Length:", true) }
                        ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
                    var rem = contentLen
                    val discard = ByteArray(4096)
                    while (rem > 0) {
                        val n = input.read(discard, 0, minOf(discard.size, rem))
                        if (n <= 0) break
                        rem -= n
                    }
                    val inviteHeader = headerLines.firstOrNull { it.startsWith("INVITE_CODE:", true) }
                        ?.substringAfter(':')?.trim().orEmpty()
                    if (path == "/api/v1/themes" && method == "POST") {
                        capturedPublishInvite.set(inviteHeader)
                    }

                    val out = client.getOutputStream()
                    when {
                        path == "/catalog.json" -> {
                            val json = """
                                {
                                  "catalogVersion": 1,
                                  "hubName": "测试主题广场",
                                  "themes": [
                                    {
                                      "id": "theme-celadon",
                                      "kind": "theme",
                                      "name": "云海青瓷",
                                      "tagline": "清透护眼",
                                      "author": "槐橘",
                                      "tags": ["护眼", "清透"],
                                      "revision": 3,
                                      "changelog": "新增 100 图标槽位",
                                      "downloadURL": "/files/celadon.qtheme",
                                      "fileSizeBytes": ${archiveBytes.size},
                                      "sha256": "$archiveSha256",
                                      "downloads": 500,
                                      "likesCount": 88,
                                      "updatedAt": "2026-12-27T12:00:00Z"
                                    },
                                    {
                                      "id": "widget-1",
                                      "kind": "widget",
                                      "name": "复古日历组件",
                                      "tagline": "手帐专用",
                                      "author": "墨客",
                                      "tags": ["手帐"],
                                      "revision": 1,
                                      "downloadURL": "/files/widget.json",
                                      "fileSizeBytes": 100,
                                      "sha256": "",
                                      "downloads": 120,
                                      "likesCount": 120,
                                      "updatedAt": "2026-12-26T12:00:00Z"
                                    }
                                  ]
                                }
                            """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                            writeHttp(out, 200, "application/json", json)
                        }
                        path == "/files/celadon.qtheme" -> {
                            writeHttp(out, 200, "application/octet-stream", archiveBytes)
                        }
                        path == "/api/v1/auth/email/send-otp" -> {
                            writeHttp(out, 200, "application/json", """{"message":"验证码已发送","devCode":"654321"}""".toByteArray())
                        }
                        path == "/api/v1/auth/email/verify" -> {
                            writeHttp(
                                out, 200, "application/json",
                                """{"user":{"id":"u1","email":"test@example.com","displayName":"观页用户","role":"creator"}}""".toByteArray(),
                                extraHeaders = listOf("Set-Cookie: guanye_hub_session=tok_abc999; Path=/; HttpOnly")
                            )
                        }
                        path == "/api/v1/themes/theme-celadon/like" -> {
                            writeHttp(out, 200, "application/json", """{"liked":true,"likesCount":89}""".toByteArray())
                        }
                        path == "/api/v1/themes/theme-celadon/comments" && method == "POST" -> {
                            writeHttp(out, 200, "application/json", """{"comment":{"id":"cm1","themeId":"theme-celadon","userId":"u1","authorName":"观页用户","body":"配色很舒服","createdAt":"刚刚"}}""".toByteArray())
                        }
                        path == "/api/v1/themes/theme-celadon/comments" && method == "GET" -> {
                            writeHttp(out, 200, "application/json", """{"comments":[{"id":"cm1","themeId":"theme-celadon","userId":"u1","authorName":"观页用户","body":"配色很舒服","createdAt":"刚刚"}]}""".toByteArray())
                        }
                        path == "/api/v1/themes" && method == "POST" -> {
                            writeHttp(out, 200, "application/json", """{"theme":{"id":"pub-1","kind":"theme","name":"云海青瓷","tagline":"测试主题","author":"观页用户","revision":1,"downloadURL":"/files/pub-1.qtheme","fileSizeBytes":${archiveBytes.size},"sha256":"$archiveSha256","downloads":0,"updatedAt":"2026-12-28T00:00:00Z"}}""".toByteArray())
                        }
                        else -> writeHttp(out, 404, "application/json", """{"error":"not found"}""".toByteArray())
                    }
                    out.flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val catalogUrl = "http://127.0.0.1:$port/catalog.json"
            val client = ThemeStoreClient()

            // Catalog fetch + filter + sort
            val allByLikes = client.fetchCatalog(catalogUrl, sort = ThemeStoreSort.LIKES)
            assertEquals(2, allByLikes.themes.size)
            assertEquals("widget-1", allByLikes.themes[0].id)

            val themesOnly = client.fetchCatalog(catalogUrl, kind = ThemeStoreResourceKind.THEME, author = "槐橘")
            assertEquals(1, themesOnly.themes.size)
            val remoteTheme = themesOnly.themes.single()

            // 1-tap download + SHA-256 verification + import
            val importStore = ThemeAssetStore(File(tempFolder.root, "imported-assets"))
            val imported = client.downloadAndImportThemePack(
                item = remoteTheme,
                assetStore = importStore,
                tempDirectory = File(tempFolder.root, "tmp"),
                catalogUrl = catalogUrl
            )
            assertEquals("云海青瓷", imported.pack.name)
            assertEquals("theme-celadon", imported.pack.remoteSource?.remoteId)
            assertEquals(3, imported.pack.remoteSource?.installedRevision)

            // Update check detects outdated local pack revision
            val outdatedLocal = imported.pack.copy(
                remoteSource = imported.pack.remoteSource!!.copy(installedRevision = 2)
            )
            val updates = ThemeStoreClient.checkAvailableUpdates(listOf(outdatedLocal), allByLikes.themes, catalogUrl)
            assertEquals(1, updates.size)
            assertEquals(3, updates.single().remoteItem.revision)

            // OTP login + session token extraction
            val otpMsg = client.sendEmailOtp("test@example.com", inviteCode = "INV-2026", catalogUrl = catalogUrl)
            assertTrue(otpMsg.contains("654321"))
            val user = client.verifyEmailOtp("test@example.com", "654321", "观页用户", "INV-2026", catalogUrl)
            assertEquals("u1", user.id)
            assertEquals("tok_abc999", client.getSessionToken(catalogUrl))

            // Likes + comments + publish with INVITE_CODE header
            val likeRes = client.toggleLike("theme-celadon", catalogUrl)
            assertTrue(likeRes.liked)
            assertEquals(89, likeRes.likesCount)

            val posted = client.postComment("theme-celadon", "配色很舒服", catalogUrl)
            assertEquals("cm1", posted.id)
            assertEquals(1, client.fetchComments("theme-celadon", catalogUrl).size)

            val published = client.publishThemePack(
                pack = samplePack,
                assetStore = assetStore,
                tempDirectory = File(tempFolder.root, "pub-tmp"),
                catalogUrl = catalogUrl,
                inviteCode = "VIP-INVITE-99"
            )
            assertNotNull(published)
            assertEquals("pub-1", published.id)
            assertEquals("VIP-INVITE-99", capturedPublishInvite.get())
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }
    }

    private fun writeHttp(
        out: java.io.OutputStream,
        status: Int,
        contentType: String,
        body: ByteArray,
        extraHeaders: List<String> = emptyList()
    ) {
        val head = buildString {
            append("HTTP/1.1 ").append(status).append(" OK\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            for (h in extraHeaders) append(h).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(head.toByteArray(StandardCharsets.UTF_8))
        out.write(body)
    }
}
