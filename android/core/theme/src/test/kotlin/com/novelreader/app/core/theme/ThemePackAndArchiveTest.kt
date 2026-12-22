package com.novelreader.app.core.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ThemePackAndArchiveTest {

    private fun resolveRepoThemesDir(): File? {
        val candidates = listOf(
            File("../../../Themes"),
            File("../../Themes"),
            File("../Themes"),
            File("Themes")
        )
        return candidates.firstOrNull { it.isDirectory }
    }

    @Test
    fun parsesV4JsonWithLenientUnknownEnums() {
        val legacyV4Json = """
            {
              "id": "legacy-v4-pack",
              "version": 4,
              "name": "老版本主题",
              "baseSkin": "frostedCloud",
              "chrome": {
                "accentHex": "#C2410C",
                "glassStyle": "unknownFutureGlass",
                "cardCornerRadius": 999,
                "cardOpacity": 1.8,
                "titleFontStyle": "futureFont",
                "listDensity": "ultraWide",
                "settingsCard": {
                  "iconBadgeStyle": "neonGlow",
                  "borderWidth": 12.0
                }
              },
              "readerPaper": {
                "texture": "silkWeave",
                "linkPaperColors": true,
                "lightBackgroundHex": "#FAF6EE",
                "lightTextHex": "#26211B"
              },
              "chapterTitle": {
                "alignment": "right",
                "decoration": "goldLeaf",
                "sizeDelta": 100
              },
              "commentStyle": {
                "bubbleStyle": "hexagon",
                "godCommentMaxCount": 99,
                "godCommentMaxLines": 20
              },
              "unknownFutureRootField": { "nested": true }
            }
        """.trimIndent()

        val pack = ThemePack.fromJson(legacyV4Json)
        assertEquals("老版本主题", pack.name)
        assertEquals(AppSkinKind.PURE_GLASS, pack.baseSkin)
        assertEquals(GlassMaterialStyle.CLEAR, pack.chrome.glassStyle)
        assertEquals(100.0, pack.chrome.cardCornerRadius, 0.001)
        assertEquals(1.0, pack.chrome.cardOpacity, 0.001)
        assertEquals(ThemeTitleFontStyle.SYSTEM_MODERN, pack.chrome.titleFontStyle)
        assertEquals(ThemeListDensity.STANDARD, pack.chrome.listDensity)
        assertEquals(SettingsIconBadgeStyle.TINTED_ROUNDED, pack.chrome.settingsCard.iconBadgeStyle)
        assertEquals(3.0, pack.chrome.settingsCard.borderWidth, 0.001)
        assertEquals(ReaderPaperTexture.NONE, pack.readerPaper.texture)
        assertEquals(ChapterTitleAlignment.LEFT, pack.chapterTitle.alignment)
        assertEquals(ChapterTitleDecoration.NONE, pack.chapterTitle.decoration)
        assertEquals(40.0, pack.chapterTitle.sizeDelta, 0.001)
        assertEquals(CommentBubbleStyle.BRACKETS, pack.commentStyle.bubbleStyle)
        assertEquals(5, pack.commentStyle.godCommentMaxCount)
        assertEquals(6, pack.commentStyle.godCommentMaxLines)
    }

    @Test
    fun rejectsJsonWithoutAnyThemePackIdentifyingFields() {
        try {
            ThemePack.fromJson("""{"hello": "world", "count": 42}""")
            fail("Expected IllegalArgumentException for unrelated JSON")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("主题包"))
        }
    }

    @Test
    fun importsRealQthemeArchivesDirectlyFromRepoThemesDirectory() {
        val themesDir = resolveRepoThemesDir()
        assumeTrue("Optional external Themes/ directory not present", themesDir != null)
        val realArchives = listOf(
            File(themesDir, "AsuraGodTangSan/修罗神唐三.qtheme"),
            File(themesDir, "BlueSilverGrass/蓝银草.qtheme"),
            File(themesDir, "ChristmasJoy/圣诞啦.qtheme"),
            File(themesDir, "CinnamorollCloud/玉桂狗.qtheme"),
            File(themesDir, "JianlaiInk/剑来水墨江湖.qtheme")
        )
        assertTrue("Expected at least 3 real .qtheme files", realArchives.count { it.isFile } >= 3)

        val tempRoot = Files.createTempDirectory("real_qtheme_test_").toFile()
        try {
            for (archive in realArchives.filter { it.isFile }) {
                val assetDir = File(tempRoot, archive.nameWithoutExtension)
                val assetStore = ThemeAssetStore(assetDir)
                val result = ThemeArchiveService.importArchive(archive, assetStore)

                assertFalse("Imported pack should not be built-in", result.pack.isBuiltIn)
                assertTrue("Imported pack should have non-empty name", result.pack.name.isNotBlank())
                assertEquals(ThemePack.SCHEMA_VERSION, result.pack.version)
                assertTrue("Real .qtheme ${archive.name} should import assets", result.importedAssetCount > 0)

                // Verify every remapped asset file actually exists in ThemeAssetStore
                for (filename in result.pack.referencedAssetFilenames) {
                    assertNotNull(
                        "Referenced asset $filename from ${archive.name} must exist in assetStore",
                        assetStore.fileFor(filename)
                    )
                }

                // Verify full light + dark palette compilation and CSS resolution succeed
                val snapshot = CompiledThemeSnapshot(result.pack)
                assertNotNull(snapshot.light.palette)
                assertNotNull(snapshot.dark.palette)
                assertNotNull(snapshot.light.readerCSS.chapterTitle)
                assertNotNull(snapshot.dark.readerCSS.commentBubble)
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun exportAndReimportQthemeAndQthemesetRoundTrip() {
        val tempRoot = Files.createTempDirectory("qtheme_roundtrip_").toFile()
        try {
            val sourceStore = ThemeAssetStore(File(tempRoot, "src_assets"))
            val pngStub = byteArrayOf(
                0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
            )
            val bgFile = sourceStore.saveImage(pngStub, "png")
            val iconFile = sourceStore.saveIconImage(pngStub, "png")

            val original = ThemePack(
                name = "江南烟雨",
                tagline = "青瓦白墙液态玻璃",
                baseSkin = AppSkinKind.MIST_CELADON,
                chrome = ChromeThemeConfig(
                    accentHex = "#0D9488",
                    backgroundImageFilename = bgFile,
                    glassStyle = GlassMaterialStyle.FROSTED,
                    cardCornerRadius = 18.0
                ),
                iconOverrides = mapOf(
                    "tabBookshelf" to ThemeIconOverride(imageFilename = iconFile, useOriginalColors = true)
                ),
                chapterTitleCSS = "color: var(--accent); font-size: 24px;",
                surfaceTokens = ThemeSurfaceTokens(specularHighlightEnabled = true, specularRimIntensity = 0.35)
            )

            val qthemeOut = File(tempRoot, "rain.qtheme")
            ThemeArchiveService.exportArchive(original, sourceStore, qthemeOut)
            assertTrue(qthemeOut.isFile && qthemeOut.length() > 0)

            val destStore = ThemeAssetStore(File(tempRoot, "dest_assets"))
            val imported = ThemeArchiveService.importArchive(qthemeOut, destStore)
            assertEquals("江南烟雨", imported.pack.name)
            assertEquals(AppSkinKind.MIST_CELADON, imported.pack.baseSkin)
            assertEquals(GlassMaterialStyle.FROSTED, imported.pack.chrome.glassStyle)
            assertEquals(2, imported.importedAssetCount)
            assertNotNull(imported.pack.chrome.backgroundImageFilename?.let(destStore::fileFor))
            assertNotNull(imported.pack.iconOverrides["tabBookshelf"]?.imageFilename?.let(destStore::fileFor))

            // Collection (.qthemeset) round-trip
            val setOut = File(tempRoot, "collection.qthemeset")
            ThemeCollectionArchiveService.exportCollection(listOf(original), sourceStore, setOut)
            val colStore = ThemeAssetStore(File(tempRoot, "col_assets"))
            val colPacks = ThemeCollectionArchiveService.importCollection(setOut, colStore)
            assertEquals(1, colPacks.size)
            assertEquals("江南烟雨", colPacks[0].name)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun zipSlipArchivesAreRejected() {
        val tempRoot = Files.createTempDirectory("zipslip_test_").toFile()
        try {
            val evilZip = File(tempRoot, "evil.qtheme")
            ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
                zos.putNextEntry(ZipEntry("../../pwned.txt"))
                zos.write("malicious".toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }

            val store = ThemeAssetStore(File(tempRoot, "assets"))
            try {
                ThemeArchiveService.importArchive(evilZip, store)
                fail("Expected ThemeArchiveSecurityException for zip-slip archive")
            } catch (expected: ThemeArchiveSecurityException) {
                assertTrue(expected.message!!.contains("不安全的路径"))
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun customFontRegistryValidatesAndResolvesFallbacks() {
        val tempRoot = Files.createTempDirectory("font_registry_").toFile()
        try {
            val registry = CustomFontRegistry(File(tempRoot, "fonts"))

            // Without custom fonts, Songti -> SERIF and System -> SANS_SERIF
            assertEquals(
                ResolvedFontDescriptor.System(SystemFontFallback.SERIF),
                registry.resolveFont(ReaderFontFamily.SONGTI)
            )
            assertEquals(
                ResolvedFontDescriptor.System(SystemFontFallback.SANS_SERIF),
                registry.resolveFont(ReaderFontFamily.SYSTEM)
            )

            // Reject invalid magic bytes
            val fakeTtf = File(tempRoot, "fake.ttf").apply { writeText("not a real font file at all") }
            try {
                registry.importFont(fakeTtf)
                fail("Expected IllegalArgumentException for invalid font magic")
            } catch (_: IllegalArgumentException) {
                // expected
            }

            // Valid OpenType magic ("OTTO")
            val validOtf = File(tempRoot, "SourceHanSerif.otf").apply {
                writeBytes(byteArrayOf('O'.code.toByte(), 'T'.code.toByte(), 'T'.code.toByte(), 'O'.code.toByte(), 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0))
            }
            val imported = registry.importFont(validOtf)
            assertEquals("SourceHanSerif", imported.displayName)
            assertEquals(1, registry.listFonts().size)

            val resolved = registry.resolveFont(ReaderFontFamily.SONGTI, imported.postScriptName)
            assertTrue(resolved is ResolvedFontDescriptor.CustomFile)
            assertTrue(registry.deleteFont(imported.id))
            assertTrue(registry.listFonts().isEmpty())
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
