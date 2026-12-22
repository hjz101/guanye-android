package com.novelreader.app.core.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CompanionAndExternalArchiveTest {

    private val tinyPng = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
    )

    @Test
    fun guanyesplashHtmlAndMediaRoundTrip() {
        val tempDir = Files.createTempDirectory("splash_codec_").toFile()
        try {
            // HTML bundle round-trip
            val htmlItem = LaunchAnimationItem(
                name = "水墨启幕",
                author = "观页",
                tagline = "自定义 HTML 启动动画",
                kind = LaunchAnimationKind.HTML_BUNDLE,
                htmlContent = "<html><body><h1>观页</h1></body></html>",
                suggestedDuration = 2.4
            )
            val htmlBytes = LaunchAnimationCodec.exportPackage(htmlItem)
            val decodedHtml = LaunchAnimationCodec.importPackage(htmlBytes, tempDir)
            assertEquals("水墨启幕", decodedHtml.name)
            assertEquals(LaunchAnimationKind.HTML_BUNDLE, decodedHtml.kind)
            assertEquals(2.4, decodedHtml.suggestedDuration, 0.001)
            assertEquals(htmlItem.htmlContent, decodedHtml.htmlContent)

            // Animated image round-trip
            val imgFile = File(tempDir, "src_splash.png").apply { writeBytes(tinyPng) }
            val imgItem = LaunchAnimationItem(
                name = "星尘动图",
                kind = LaunchAnimationKind.ANIMATED_IMAGE,
                mediaFilename = imgFile.name,
                suggestedDuration = 3.0
            )
            val pkgBytes = LaunchAnimationCodec.exportPackage(imgItem, mediaDirectory = tempDir)
            val outDir = File(tempDir, "imported")
            val importedImg = LaunchAnimationCodec.importPackage(pkgBytes, outDir)
            assertEquals("星尘动图", importedImg.name)
            assertNotNull(importedImg.mediaFilename)
            assertTrue(File(outDir, importedImg.mediaFilename!!).readBytes().contentEquals(tinyPng))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun guanyeloaderCustomStickerAndHtmlRoundTrip() {
        val tempDir = Files.createTempDirectory("loader_codec_").toFile()
        try {
            val stickerFile = File(tempDir, "cat.png").apply { writeBytes(tinyPng) }
            val stickerItem = LoadingAnimationItem(
                name = "跳动小猫",
                author = "插画师",
                kind = LoadingAnimationKind.CUSTOM_STICKER,
                mediaFilename = stickerFile.name,
                stickerMotion = LoadingStickerMotion.SPIN
            )
            val pkgBytes = LoadingAnimationCodec.exportPackage(stickerItem, mediaDirectory = tempDir)
            val outDir = File(tempDir, "imported")
            val imported = LoadingAnimationCodec.importPackage(pkgBytes, outDir)
            assertEquals("跳动小猫", imported.name)
            assertEquals(LoadingAnimationKind.CUSTOM_STICKER, imported.kind)
            assertEquals(LoadingStickerMotion.SPIN, imported.stickerMotion)
            assertNotNull(imported.mediaFilename)
            assertTrue(File(outDir, imported.mediaFilename!!).readBytes().contentEquals(tinyPng))

            val htmlLoader = LoadingAnimationItem(
                name = "旋转墨环",
                kind = LoadingAnimationKind.HTML_BUNDLE,
                htmlContent = "<svg viewBox='0 0 24 24'><circle cx='12' cy='12' r='8'/></svg>"
            )
            val htmlBytes = LoadingAnimationCodec.exportPackage(htmlLoader)
            val importedHtml = LoadingAnimationCodec.importPackage(htmlBytes, outDir)
            assertEquals(htmlLoader.htmlContent, importedHtml.htmlContent)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun guanyewidgetDeclarativeHtmlRoundTripAndValidation() {
        val declarative = JournalWidgetDefinition(
            id = "widget.daily",
            name = "今日打卡",
            author = "观页",
            summary = "展示今日阅读时长与连续天数",
            engine = JournalWidgetEngineKind.DECLARATIVE,
            supportedSizes = listOf(JournalWidgetSize.SMALL, JournalWidgetSize.MEDIUM),
            defaultSize = JournalWidgetSize.MEDIUM,
            accentHex = "#0D9488",
            blocks = listOf(
                JournalDeclarativeBlock(id = "b1", kind = JournalDeclarativeBlockKind.METRIC, field = JournalMetricField.TODAY_MINUTES, title = "今日阅读"),
                JournalDeclarativeBlock(id = "b2", kind = JournalDeclarativeBlockKind.PROGRESS_RING, field = JournalMetricField.GOAL_PROGRESS)
            )
        )
        val json = JournalWidgetCodec.exportJson(declarative)
        val decoded = JournalWidgetCodec.importJson(json)
        assertEquals("今日打卡", decoded.name)
        assertEquals(2, decoded.blocks.size)
        assertEquals(JournalMetricField.TODAY_MINUTES, decoded.blocks[0].field)
        assertEquals(JournalWidgetSize.MEDIUM, decoded.normalizedSize(JournalWidgetSize.LARGE))

        // Reject missing name & empty declarative blocks
        try {
            JournalWidgetCodec.importJson("""{"name": "", "engine": "declarative", "blocks": []}""")
            fail("Expected validation error for empty widget name")
        } catch (_: IllegalArgumentException) {
            // expected
        }
        try {
            JournalWidgetCodec.importJson("""{"name": "空HTML", "engine": "html", "htmlTemplate": "   "}""")
            fail("Expected validation error for empty HTML template")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun externalRedArchiveImportMapsColorsWallpapersCoversIconsAndPaper() {
        val tempDir = Files.createTempDirectory("red_adapter_").toFile()
        try {
            val zipOut = ByteArrayOutputStream()
            ZipOutputStream(zipOut).use { zos ->
                fun put(name: String, bytes: ByteArray) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(bytes)
                    zos.closeEntry()
                }
                put(
                    "theme.json",
                    """
                    {
                      "name": "朱砂红主题",
                      "light": {
                        "primaryColor": "#FF8B2E24",
                        "backgroundColor": "#FAF5EE",
                        "foregroundColor": "#221A15",
                        "cardColor": "#FFFFFF",
                        "borderColor": "#E5D7C6",
                        "cardRadius": 18,
                        "coverGalleryId": "g1",
                        "navbarPackId": "nav1",
                        "readerColorSchemaId": "rs1"
                      },
                      "dark": {
                        "accentColor": "#E67E66",
                        "backgroundColor": "#120F0E"
                      }
                    }
                    """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                )
                put("light/theme_bg.img", tinyPng)
                put("cover_gallery/g1/cover_1.png", tinyPng)
                put("navbar_pack/nav1/bookshelf_normal.png", tinyPng)
                put("navbar_pack/nav1/bookshelf_selected.png", tinyPng)
                put(
                    "reader_schema/rs1/schema.json",
                    """{"backgroundColor":"#F6F0E4","textColor":"#261E18","backgroundImage":"paper.png"}"""
                        .toByteArray(StandardCharsets.UTF_8)
                )
                put("reader_schema/rs1/paper.png", tinyPng)
            }

            val redFile = File(tempDir, "cinnabar.red")
            FileOutputStream(redFile).use { fos ->
                fos.write(byteArrayOf(0x52, 0x45, 0x44, 0x04)) // RED\x04
                fos.write(zipOut.toByteArray())
            }
            assertTrue(ExternalThemeImportAdapter.isRedThemeFile(redFile))

            val assetStore = ThemeAssetStore(File(tempDir, "assets"))
            val result = ExternalThemeImportAdapter.importAnySupportedFile(redFile, assetStore)
            val pack = result.pack

            assertEquals("朱砂红主题", pack.name)
            assertEquals("#8B2E24", pack.chrome.accentHex)
            assertEquals("#E67E66", pack.chrome.darkAccentHex)
            assertEquals("#FAF5EE", pack.chrome.canvasTintHex)
            assertEquals(18.0, pack.chrome.cardCornerRadius, 0.001)
            assertNotNull(pack.chrome.backgroundImageFilename)
            assertEquals(1, pack.chrome.defaultCoverLightFilenames.size)
            assertNotNull(pack.iconOverrides["tabBookshelf"]?.imageFilename)
            assertNotNull(pack.iconOverrides["tabBookshelf"]?.selectedImageFilename)
            assertTrue(pack.readerPaper.linkPaperColors)
            assertEquals("#F6F0E4", pack.readerPaper.lightBackgroundHex)
            assertEquals("#261E18", pack.readerPaper.lightTextHex)
            assertNotNull(pack.readerPaper.backgroundImageFilename)
            assertTrue(result.importedAssetCount >= 5)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun leaflowQithemeAndQipresetImportAndExportRoundTrip() {
        val tempDir = Files.createTempDirectory("leaflow_adapter_").toFile()
        try {
            // 1. Leaflow .qitheme archive
            val qithemeFile = File(tempDir, "celadon.qitheme")
            ZipOutputStream(FileOutputStream(qithemeFile)).use { zos ->
                fun put(name: String, bytes: ByteArray) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(bytes)
                    zos.closeEntry()
                }
                put(
                    "manifest.json",
                    """
                    {
                      "name": "青岚 Leaflow",
                      "accentColorHex": "#0D9488",
                      "darkAccentColorHex": "#2DD4BF",
                      "enableFrostedGlass": true,
                      "defaultBackground": {
                        "lightPrimaryColorHex": "#F2F8F5",
                        "backgroundImageFile": "assets/bg.png",
                        "backgroundImageOpacity": 0.4
                      },
                      "cardBackground": {
                        "isEnabled": true,
                        "backgroundImageFile": "assets/card9.png",
                        "lightImageMode": "nineSlice",
                        "cornerRadius": 16,
                        "lightLayout": { "sliceInsets": { "top": 12, "left": 12, "bottom": 12, "right": 12 }, "opacity": 0.9 }
                      },
                      "tabIcons": {
                        "bookshelf": { "type": "custom", "imageFileName": "assets/tab_shelf.png" },
                        "settings": { "type": "symbol", "sfSymbolName": "gearshape" }
                      }
                    }
                    """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                )
                put("assets/bg.png", tinyPng)
                put("assets/card9.png", tinyPng)
                put("assets/tab_shelf.png", tinyPng)
            }

            val assetStore = ThemeAssetStore(File(tempDir, "assets"))
            val qithemeRes = ExternalThemeImportAdapter.importAnySupportedFile(qithemeFile, assetStore)
            assertEquals("青岚 Leaflow", qithemeRes.pack.name)
            assertEquals(GlassMaterialStyle.FROSTED, qithemeRes.pack.chrome.glassStyle)
            assertTrue(qithemeRes.pack.chrome.settingsCard.nineSlice?.isEnabled == true)
            assertEquals(12.0, qithemeRes.pack.chrome.settingsCard.nineSlice?.sliceInsets?.top ?: 0.0, 0.001)
            assertNotNull(qithemeRes.pack.iconOverrides["tabBookshelf"]?.imageFilename)
            assertEquals("gearshape", qithemeRes.pack.iconOverrides["tabSettings"]?.symbolName)

            // 2. .qipreset export -> import round-trip
            val paperBg = assetStore.saveImage(tinyPng, "png")
            val presetFile = File(tempDir, "warm_reading.qipreset")
            ExternalThemeImportAdapter.exportTypographyPreset(
                name = "护眼暖纸",
                typography = ThemeTypographyPreset(
                    fontSize = 21.0,
                    lineSpacing = 12.0,
                    paragraphSpacing = 16.0,
                    leftMargin = 24.0,
                    rightMargin = 20.0,
                    firstLineIndentEnabled = true,
                    letterSpacing = 0.6,
                    textAlignment = ReaderTextAlignmentMode.LEADING
                ),
                readerPaper = ReaderPaperThemeConfig(
                    linkPaperColors = true,
                    lightBackgroundHex = "#F7F1E3",
                    lightTextHex = "#282018",
                    backgroundImageFilename = paperBg
                ),
                outputFile = presetFile,
                isDark = false,
                assetStore = assetStore
            )

            val importStore = ThemeAssetStore(File(tempDir, "preset_assets"))
            val presetRes = ExternalThemeImportAdapter.importAnySupportedFile(presetFile, importStore)
            assertEquals("护眼暖纸", presetRes.pack.name)
            assertEquals("#F7F1E3", presetRes.pack.readerPaper.lightBackgroundHex)
            assertEquals("#282018", presetRes.pack.readerPaper.lightTextHex)
            assertNotNull(presetRes.pack.readerPaper.backgroundImageFilename)
            val typo = presetRes.pack.typographyPreset!!
            assertEquals(21.0, typo.fontSize, 0.001)
            assertEquals(24.0, typo.resolvedLeftMargin, 0.001)
            assertEquals(20.0, typo.resolvedRightMargin, 0.001)
            assertEquals(ReaderTextAlignmentMode.LEADING, typo.textAlignment)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun externalStylesImporterParsesJsonBundlesAndMultiScopeRawCss() {
        val jsonBundle = """
            {
              "name": "古风套组",
              "chapterTitleCSS": ".chapter-title { font-size: 24px; color: #8B2E24; }",
              "commentBubbleCSS": ".comment-bubble { border-radius: 999px; }",
              "godCommentCSS": ".god-comment { border-left: 3px solid var(--accent); }"
            }
        """.trimIndent()
        val jsonEntries = ExternalStylesImporter.parse(jsonBundle.toByteArray(StandardCharsets.UTF_8), "fallback")
        assertEquals(3, jsonEntries.size)
        assertEquals(ReaderCSSScope.CHAPTER_TITLE, jsonEntries[0].scope)
        assertEquals(ReaderCSSScope.COMMENT_BUBBLE, jsonEntries[1].scope)
        assertEquals(ReaderCSSScope.GOD_COMMENT, jsonEntries[2].scope)

        val applied = ExternalStylesImporter.applyToThemePack(ThemePack(name = "Test"), jsonEntries)
        assertNotNull(applied.chapterTitleCSS)
        assertNotNull(applied.commentBubbleCSS)
        assertNotNull(applied.godCommentCSS)

        val rawMultiScopeCss = """
            .chapter-title { font-size: 22px; text-align: center; }
            .comment-bubble { background-color: #FFE4B5; border-radius: 8px; }
            .god-comment { padding: 6px 12px; }
        """.trimIndent()
        val rawEntries = ExternalStylesImporter.parse(rawMultiScopeCss.toByteArray(StandardCharsets.UTF_8), "多段样式")
        assertEquals(3, rawEntries.size)
        assertFalse(ExternalStylesImporter.pickBestCSS(rawEntries, ReaderCSSScope.COMMENT_BUBBLE).isBlank())
        assertTrue(ExternalStylesImporter.pickBestCSS(rawEntries, ReaderCSSScope.CHAPTER_TITLE).contains("22px"))
    }
}
