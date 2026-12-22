package com.novelreader.app.core.theme

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipOutputStream

/**
 * Adapter that detects and converts external third-party theme archives into native Guanye [ThemePack]s,
 * matching iOS `ExternalThemeImportAdapter.swift` 1:1:
 * 1. Red Reader `.red` archives (magic header `RED\x04` followed by ZIP payload)
 * 2. Leaflow `.qitheme` archives (ZIP containing `manifest.json` without `theme.json`)
 * 3. Leaflow `.qipreset` reader typography + paper preset archives (ZIP containing `manifest.json` with `preset` object)
 */
object ExternalThemeImportAdapter {
    private val RED_MAGIC_HEADER = byteArrayOf(0x52, 0x45, 0x44, 0x04) // "RED\x04"
    const val MAXIMUM_RED_ARCHIVE_BYTES = 80L * 1024L * 1024L

    private val imageExtensions = setOf("png", "jpg", "jpeg", "webp", "img")

    enum class DetectedFormat {
        RED_ARCHIVE,
        LEAFLOW_THEME,
        LEAFLOW_PRESET
    }

    fun isRedThemeFile(file: File): Boolean {
        if (!file.isFile || file.length() <= 4) return false
        val header = ByteArray(4)
        val read = runCatching { FileInputStream(file).use { it.read(header) } }.getOrDefault(0)
        return read == 4 && header.contentEquals(RED_MAGIC_HEADER)
    }

    /** Normalizes `#RGB`, `#RRGGBB`, or `#AARRGGBB` into uppercase `#RRGGBB`. */
    fun normalizeHexColor(raw: String?): String? {
        if (raw == null) return null
        val stripped = raw.trim().removePrefix("#")
        if (stripped.isEmpty() || !stripped.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return when (stripped.length) {
            3 -> "#" + stripped.map { "$it$it" }.joinToString("").uppercase()
            6 -> "#" + stripped.uppercase()
            8 -> "#" + stripped.takeLast(6).uppercase()
            else -> null
        }
    }

    // MARK: - Red (.red) Schema & Import

    @Serializable
    private data class RedThemeJson(
        val name: String = "",
        val light: RedModeColors = RedModeColors(),
        val dark: RedModeColors? = null
    )

    @Serializable
    private data class RedModeColors(
        val primaryColor: String? = null,
        val backgroundColor: String? = null,
        val foregroundColor: String? = null,
        val cardColor: String? = null,
        val borderColor: String? = null,
        val accentColor: String? = null,
        val backgroundImage: String? = null,
        val coverGalleryId: String? = null,
        val navbarPackId: String? = null,
        val readerColorSchemaId: String? = null,
        val customSplashId: String? = null,
        val cardRadius: Double? = null
    )

    @Serializable
    private data class RedReaderSchema(
        val backgroundColor: String? = null,
        val textColor: String? = null,
        val backgroundImage: String? = null
    )

    private val redTabToIconSlot = listOf(
        "bookshelf" to "tabBookshelf",
        "home" to "tabDiscover",
        "feature" to "tabSearch",
        "statistics" to "tabJournal",
        "settings" to "tabSettings"
    )

    fun importRedArchive(
        file: File,
        assetStore: ThemeAssetStore
    ): ThemeArchiveImportResult {
        require(file.isFile) { ".red 主题文件不存在: ${file.name}" }
        require(file.length() <= MAXIMUM_RED_ARCHIVE_BYTES) { ".red 主题包体积超过 80 MB 限制" }
        val rawData = file.readBytes()
        require(rawData.size > 4 && rawData.copyOfRange(0, 4).contentEquals(RED_MAGIC_HEADER)) {
            "无效的 .red 主题文件头"
        }

        val tempZip = Files.createTempFile("guanye_red_", ".zip").toFile()
        val extractDir = Files.createTempDirectory("guanye_red_extract_").toFile()
        try {
            tempZip.writeBytes(rawData.copyOfRange(4, rawData.size))
            ThemeArchiveService.safelyExtractArchive(tempZip, extractDir)

            val manifestFile = findFileNamed("theme.json", extractDir)
                ?: throw IllegalArgumentException(".red 主题包缺少 theme.json")
            val rootDir = manifestFile.parentFile ?: extractDir
            val redTheme = ThemePackJson.decodeFromString(RedThemeJson.serializer(), manifestFile.readText(StandardCharsets.UTF_8))

            var assetCount = 0
            var chrome = ChromeThemeConfig(
                accentHex = normalizeHexColor(redTheme.light.accentColor ?: redTheme.light.primaryColor),
                canvasTintHex = normalizeHexColor(redTheme.light.backgroundColor),
                cardSurfaceHex = normalizeHexColor(redTheme.light.cardColor),
                inkPrimaryHex = normalizeHexColor(redTheme.light.foregroundColor),
                cardBorderHex = normalizeHexColor(redTheme.light.borderColor),
                darkAccentHex = redTheme.dark?.let { normalizeHexColor(it.accentColor ?: it.primaryColor) },
                darkCanvasTintHex = redTheme.dark?.let { normalizeHexColor(it.backgroundColor) },
                darkCardSurfaceHex = redTheme.dark?.let { normalizeHexColor(it.cardColor) },
                darkInkPrimaryHex = redTheme.dark?.let { normalizeHexColor(it.foregroundColor) },
                darkCardBorderHex = redTheme.dark?.let { normalizeHexColor(it.borderColor) },
                cardCornerRadius = redTheme.light.cardRadius?.takeIf { it.isFinite() }?.coerceIn(6.0, 32.0) ?: 20.0
            )

            // Light & Dark global wallpapers
            importIfSafe(File(rootDir, "light/theme_bg.img"), extractDir, assetStore, isIcon = false)?.let { saved ->
                chrome = chrome.copy(backgroundImageFilename = saved, backgroundOverlayOpacity = 0.35)
                assetCount++
            }
            importIfSafe(File(rootDir, "dark/theme_bg.img"), extractDir, assetStore, isIcon = false)?.let { saved ->
                chrome = chrome.copy(darkBackgroundImageFilename = saved)
                assetCount++
            }

            // Cover gallery -> default cover pools
            redTheme.light.coverGalleryId?.let { coverId ->
                resolveAssetSubdir(rootDir, extractDir, "cover_gallery", coverId)?.let { dir ->
                    val covers = importImagesInDirectory(dir, extractDir, assetStore, limit = 12)
                    if (covers.isNotEmpty()) {
                        chrome = chrome.copy(defaultCoverLightFilenames = covers)
                        assetCount += covers.size
                    }
                }
            }
            redTheme.dark?.coverGalleryId?.let { coverId ->
                resolveAssetSubdir(rootDir, extractDir, "cover_gallery", coverId)?.let { dir ->
                    val covers = importImagesInDirectory(dir, extractDir, assetStore, limit = 12)
                    if (covers.isNotEmpty()) {
                        chrome = chrome.copy(defaultCoverDarkFilenames = covers)
                        assetCount += covers.size
                    }
                }
            }

            // Navbar pack -> tab icon overrides
            val iconOverrides = mutableMapOf<String, ThemeIconOverride>()
            redTheme.light.navbarPackId?.let { navId ->
                resolveAssetSubdir(rootDir, extractDir, "navbar_pack", navId)?.let { navDir ->
                    for ((redKey, slotKey) in redTabToIconSlot) {
                        val savedNormal = importIfSafe(File(navDir, "${redKey}_normal.png"), extractDir, assetStore, isIcon = true)
                        val savedSelected = importIfSafe(File(navDir, "${redKey}_selected.png"), extractDir, assetStore, isIcon = true)
                        if (savedNormal != null) assetCount++
                        if (savedSelected != null) assetCount++
                        if (savedNormal != null || savedSelected != null) {
                            iconOverrides[slotKey] = ThemeIconOverride(
                                symbolName = null,
                                imageFilename = savedNormal ?: savedSelected,
                                selectedImageFilename = savedSelected,
                                useOriginalColors = true
                            )
                        }
                    }
                }
            }

            // Reader color schemas
            var readerPaper = ReaderPaperThemeConfig()
            redTheme.light.readerColorSchemaId?.let { schemaId ->
                resolveAssetSubdir(rootDir, extractDir, "reader_schema", schemaId)?.let { schemaDir ->
                    decodeRedReaderSchema(schemaDir, extractDir)?.let { schema ->
                        var bgFile: String? = null
                        if (!schema.backgroundImage.isNullOrEmpty()) {
                            bgFile = importIfSafe(File(schemaDir, schema.backgroundImage), extractDir, assetStore, isIcon = false)
                            if (bgFile != null) assetCount++
                        }
                        readerPaper = readerPaper.copy(
                            linkPaperColors = true,
                            lightBackgroundHex = normalizeHexColor(schema.backgroundColor),
                            lightTextHex = normalizeHexColor(schema.textColor),
                            backgroundImageFilename = bgFile ?: readerPaper.backgroundImageFilename,
                            backgroundOverlayOpacity = if (bgFile != null) 0.25 else readerPaper.backgroundOverlayOpacity
                        )
                    }
                }
            }
            redTheme.dark?.readerColorSchemaId?.let { schemaId ->
                resolveAssetSubdir(rootDir, extractDir, "reader_schema", schemaId)?.let { schemaDir ->
                    decodeRedReaderSchema(schemaDir, extractDir)?.let { schema ->
                        var bgFile: String? = null
                        if (!schema.backgroundImage.isNullOrEmpty()) {
                            bgFile = importIfSafe(File(schemaDir, schema.backgroundImage), extractDir, assetStore, isIcon = false)
                            if (bgFile != null) assetCount++
                        }
                        readerPaper = readerPaper.copy(
                            linkPaperColors = true,
                            darkBackgroundHex = normalizeHexColor(schema.backgroundColor),
                            darkTextHex = normalizeHexColor(schema.textColor),
                            darkBackgroundImageFilename = bgFile ?: readerPaper.darkBackgroundImageFilename
                        )
                    }
                }
            }

            val cleanName = redTheme.name.trim().ifEmpty { "Red 导入主题" }
            val pack = ThemePack(
                id = UUID.randomUUID().toString(),
                version = ThemePack.SCHEMA_VERSION,
                name = cleanName,
                tagline = "从 .red 主题包转换导入",
                isBuiltIn = false,
                baseSkin = AppSkinKind.PURE_GLASS,
                chrome = chrome,
                readerPaper = readerPaper,
                iconOverrides = iconOverrides
            ).normalized()

            return ThemeArchiveImportResult(pack = pack, importedAssetCount = assetCount)
        } finally {
            tempZip.delete()
            extractDir.deleteRecursively()
        }
    }

    // MARK: - Leaflow (.qitheme / .qipreset) Schema, Import & Export

    @Serializable
    private data class LeaflowPresetManifest(
        val formatVersion: Int? = 1,
        val preset: LeaflowReaderTheme,
        val backgroundAssetFileName: String? = null
    )

    @Serializable
    private data class LeaflowReaderTheme(
        val name: String = "",
        val textColorHex: String? = null,
        val backgroundColorHex: String? = null,
        val isDark: Boolean? = null,
        val fontSize: Double? = null,
        val lineSpacing: Double? = null,
        val paragraphSpacing: Double? = null,
        val leftPageMargin: Double? = null,
        val rightPageMargin: Double? = null,
        val textIndent: Int? = null,
        val letterSpacing: Double? = null,
        val topInsetExtra: Double? = null,
        val bottomInsetExtra: Double? = null,
        val textAlignmentRaw: String? = null
    )

    @Serializable
    private data class LeaflowAppTheme(
        val name: String = "",
        val accentColorHex: String? = null,
        val darkAccentColorHex: String? = null,
        val primaryTextColorHex: String? = null,
        val darkPrimaryTextColorHex: String? = null,
        val disableGlassEffect: Boolean? = null,
        val enableFrostedGlass: Boolean? = null,
        val defaultBackground: TabBg? = null,
        val cardBackground: CardBg? = null,
        val tabIcons: TabIconSet? = null,
        val coverImageFiles: List<String>? = null,
        val darkCoverImageFiles: List<String>? = null,
        val forceDefaultCover: Boolean? = null,
        val splashImageFiles: List<String>? = null,
        val fontFiles: List<String>? = null
    ) {
        @Serializable
        data class TabBg(
            val lightPrimaryColorHex: String? = null,
            val darkPrimaryColorHex: String? = null,
            val backgroundImageFile: String? = null,
            val backgroundImageOpacity: Double? = null,
            val darkBackgroundImageFile: String? = null,
            val darkBackgroundImageOpacity: Double? = null
        )

        @Serializable
        data class NineSliceInsets(
            val top: Double? = null,
            val left: Double? = null,
            val bottom: Double? = null,
            val right: Double? = null
        )

        @Serializable
        data class NineSliceLayout(
            val sliceInsets: NineSliceInsets? = null,
            val opacity: Double? = null
        )

        @Serializable
        data class CardBg(
            val isEnabled: Boolean? = null,
            val backgroundImageFile: String? = null,
            val darkBackgroundImageFile: String? = null,
            val lightLayout: NineSliceLayout? = null,
            val lightImageMode: String? = null,
            val cornerRadius: Double? = null,
            val lightBackgroundColorHex: String? = null,
            val darkBackgroundColorHex: String? = null,
            val backgroundOpacity: Double? = null,
            val lightBorderColorHex: String? = null,
            val darkBorderColorHex: String? = null,
            val borderWidth: Double? = null
        )

        @Serializable
        data class TabIcon(
            val type: String? = null,
            val sfSymbolName: String? = null,
            val imageFileName: String? = null
        )

        @Serializable
        data class TabIconSet(
            val bookshelf: TabIcon? = null,
            val explore: TabIcon? = null,
            val search: TabIcon? = null,
            val stats: TabIcon? = null,
            val settings: TabIcon? = null
        )
    }

    /**
     * Imports a Leaflow `.qitheme` or `.qipreset` ZIP archive into a native [ThemePack].
     */
    fun importLeaflowArchive(
        archiveFile: File,
        assetStore: ThemeAssetStore,
        fontRegistry: CustomFontRegistry? = null
    ): ThemeArchiveImportResult {
        require(archiveFile.isFile) { "Leaflow 主题包不存在: ${archiveFile.name}" }
        val extractDir = Files.createTempDirectory("guanye_leaflow_").toFile()
        try {
            ThemeArchiveService.safelyExtractArchive(archiveFile, extractDir)
            val manifestFile = findFileNamed("manifest.json", extractDir)
                ?: throw IllegalArgumentException("Leaflow 主题包缺少 manifest.json")
            val rootDir = manifestFile.parentFile ?: extractDir
            return importLeaflowExtractedDirectory(rootDir, extractDir, assetStore, fontRegistry)
        } finally {
            extractDir.deleteRecursively()
        }
    }

    fun importLeaflowExtractedDirectory(
        rootDir: File,
        extractDir: File,
        assetStore: ThemeAssetStore,
        fontRegistry: CustomFontRegistry? = null
    ): ThemeArchiveImportResult {
        val manifestFile = File(rootDir, "manifest.json")
        val rawJson = manifestFile.readText(StandardCharsets.UTF_8)
        val rootObj = ThemePackJson.parseToJsonElement(rawJson).jsonObject

        // `.qipreset` contains top-level `"preset"` object
        if (rootObj["preset"] is JsonObject) {
            val presetManifest = ThemePackJson.decodeFromJsonElement(LeaflowPresetManifest.serializer(), rootObj)
            return buildPackFromLeaflowPreset(presetManifest, rootDir, extractDir, assetStore)
        }

        // `.qitheme`
        val leaflow = ThemePackJson.decodeFromJsonElement(LeaflowAppTheme.serializer(), rootObj)
        var assetCount = 0
        val glassStyle = when {
            leaflow.disableGlassEffect == true -> GlassMaterialStyle.SOLID
            leaflow.enableFrostedGlass == true -> GlassMaterialStyle.FROSTED
            else -> GlassMaterialStyle.CLEAR
        }

        var chrome = ChromeThemeConfig(
            accentHex = normalizeHexColor(leaflow.accentColorHex),
            darkAccentHex = normalizeHexColor(leaflow.darkAccentColorHex),
            inkPrimaryHex = normalizeHexColor(leaflow.primaryTextColorHex),
            darkInkPrimaryHex = normalizeHexColor(leaflow.darkPrimaryTextColorHex),
            glassStyle = glassStyle
        )

        leaflow.defaultBackground?.let { bg ->
            chrome = chrome.copy(
                canvasTintHex = normalizeHexColor(bg.lightPrimaryColorHex),
                darkCanvasTintHex = normalizeHexColor(bg.darkPrimaryColorHex)
            )
            bg.backgroundImageFile?.let { rel ->
                importRelativeAsset(rel, rootDir, extractDir, assetStore, isIcon = false)?.let { saved ->
                    val overlayOp = bg.backgroundImageOpacity?.let { (1.0 - it).coerceIn(0.1, 0.9) } ?: chrome.backgroundOverlayOpacity
                    chrome = chrome.copy(backgroundImageFilename = saved, backgroundOverlayOpacity = overlayOp)
                    assetCount++
                }
            }
            bg.darkBackgroundImageFile?.let { rel ->
                importRelativeAsset(rel, rootDir, extractDir, assetStore, isIcon = false)?.let { saved ->
                    chrome = chrome.copy(darkBackgroundImageFilename = saved)
                    assetCount++
                }
            }
        }

        leaflow.cardBackground?.let { card ->
            chrome = chrome.copy(
                cardCornerRadius = card.cornerRadius?.takeIf { it.isFinite() }?.coerceIn(6.0, 32.0) ?: chrome.cardCornerRadius,
                cardSurfaceHex = normalizeHexColor(card.lightBackgroundColorHex) ?: chrome.cardSurfaceHex,
                darkCardSurfaceHex = normalizeHexColor(card.darkBackgroundColorHex) ?: chrome.darkCardSurfaceHex,
                cardBorderHex = normalizeHexColor(card.lightBorderColorHex) ?: chrome.cardBorderHex,
                darkCardBorderHex = normalizeHexColor(card.darkBorderColorHex) ?: chrome.darkCardBorderHex
            )
            if (card.isEnabled == true) {
                val lightNine = card.backgroundImageFile?.let {
                    importRelativeAsset(it, rootDir, extractDir, assetStore, isIcon = false)
                }
                val darkNine = card.darkBackgroundImageFile?.let {
                    importRelativeAsset(it, rootDir, extractDir, assetStore, isIcon = false)
                }
                if (lightNine != null) assetCount++
                if (darkNine != null) assetCount++
                if (lightNine != null || darkNine != null) {
                    val insets = CardNineSliceInsets(
                        top = card.lightLayout?.sliceInsets?.top ?: 16.0,
                        left = card.lightLayout?.sliceInsets?.left ?: 16.0,
                        bottom = card.lightLayout?.sliceInsets?.bottom ?: 16.0,
                        right = card.lightLayout?.sliceInsets?.right ?: 16.0
                    )
                    val mode = CardNineSliceMode.entries.firstOrNull { it.rawValue == card.lightImageMode }
                        ?: CardNineSliceMode.NINE_SLICE
                    val ns = CardNineSliceConfig(
                        isEnabled = true,
                        lightImageFilename = lightNine,
                        darkImageFilename = darkNine,
                        mode = mode,
                        sliceInsets = insets,
                        opacity = card.lightLayout?.opacity ?: card.backgroundOpacity ?: 0.85
                    )
                    chrome = chrome.copy(settingsCard = chrome.settingsCard.copy(nineSlice = ns))
                }
            }
        }

        leaflow.coverImageFiles?.takeIf { it.isNotEmpty() }?.let { files ->
            val saved = files.take(12).mapNotNull { importRelativeAsset(it, rootDir, extractDir, assetStore, isIcon = false) }
            if (saved.isNotEmpty()) {
                chrome = chrome.copy(defaultCoverLightFilenames = saved)
                assetCount += saved.size
            }
        }
        leaflow.darkCoverImageFiles?.takeIf { it.isNotEmpty() }?.let { files ->
            val saved = files.take(12).mapNotNull { importRelativeAsset(it, rootDir, extractDir, assetStore, isIcon = false) }
            if (saved.isNotEmpty()) {
                chrome = chrome.copy(defaultCoverDarkFilenames = saved)
                assetCount += saved.size
            }
        }
        leaflow.forceDefaultCover?.let { force ->
            chrome = chrome.copy(forceDefaultCover = force)
        }

        val iconOverrides = mutableMapOf<String, ThemeIconOverride>()
        leaflow.tabIcons?.let { icons ->
            val mappings = listOf(
                icons.bookshelf to "tabBookshelf",
                icons.explore to "tabDiscover",
                icons.search to "tabSearch",
                icons.stats to "tabJournal",
                icons.settings to "tabSettings"
            )
            for ((icon, slotKey) in mappings) {
                if (icon == null) continue
                if (icon.type == "custom" && !icon.imageFileName.isNullOrEmpty()) {
                    importRelativeAsset(icon.imageFileName, rootDir, extractDir, assetStore, isIcon = true)?.let { saved ->
                        iconOverrides[slotKey] = ThemeIconOverride(imageFilename = saved, useOriginalColors = true)
                        assetCount++
                    }
                } else if (!icon.sfSymbolName.isNullOrEmpty()) {
                    iconOverrides[slotKey] = ThemeIconOverride(symbolName = icon.sfSymbolName, useOriginalColors = false)
                }
            }
        }

        val importedFontNames = mutableListOf<String>()
        val importedFonts = mutableListOf<ImportedFont>()
        if (fontRegistry != null && !leaflow.fontFiles.isNullOrEmpty()) {
            for (rel in leaflow.fontFiles.take(4)) {
                val fontFile = File(rootDir, rel)
                if (isSafeRegularFile(fontFile, extractDir)) {
                    runCatching { fontRegistry.importFont(fontFile) }.getOrNull()?.let { imported ->
                        importedFontNames.add(imported.displayName)
                        importedFonts.add(imported)
                    }
                }
            }
        }

        val cleanName = leaflow.name.trim().ifEmpty { "Leaflow 导入主题" }
        val pack = ThemePack(
            id = UUID.randomUUID().toString(),
            version = ThemePack.SCHEMA_VERSION,
            name = cleanName,
            tagline = "从 .qitheme 主题包转换导入",
            isBuiltIn = false,
            baseSkin = AppSkinKind.PURE_GLASS,
            chrome = chrome,
            iconOverrides = iconOverrides
        ).normalized()

        return ThemeArchiveImportResult(
            pack = pack,
            importedFontNames = importedFontNames,
            importedFonts = importedFonts,
            importedAssetCount = assetCount
        )
    }

    private fun buildPackFromLeaflowPreset(
        manifest: LeaflowPresetManifest,
        rootDir: File,
        extractDir: File,
        assetStore: ThemeAssetStore
    ): ThemeArchiveImportResult {
        val p = manifest.preset
        val isDark = p.isDark ?: false
        var assetCount = 0
        var readerPaper = if (isDark) {
            ReaderPaperThemeConfig(
                linkPaperColors = true,
                darkBackgroundHex = normalizeHexColor(p.backgroundColorHex),
                darkTextHex = normalizeHexColor(p.textColorHex)
            )
        } else {
            ReaderPaperThemeConfig(
                linkPaperColors = true,
                lightBackgroundHex = normalizeHexColor(p.backgroundColorHex),
                lightTextHex = normalizeHexColor(p.textColorHex)
            )
        }

        manifest.backgroundAssetFileName?.takeIf { it.isNotBlank() }?.let { assetName ->
            val saved = importRelativeAsset("assets/$assetName", rootDir, extractDir, assetStore, isIcon = false)
                ?: importRelativeAsset(assetName, rootDir, extractDir, assetStore, isIcon = false)
            if (saved != null) {
                assetCount++
                readerPaper = if (isDark) {
                    readerPaper.copy(darkBackgroundImageFilename = saved)
                } else {
                    readerPaper.copy(backgroundImageFilename = saved)
                }
            }
        }

        val typography = ThemeTypographyPreset(
            fontFamily = ReaderFontFamily.SONGTI,
            fontSize = p.fontSize ?: 19.0,
            lineSpacing = p.lineSpacing ?: 10.0,
            paragraphSpacing = p.paragraphSpacing ?: 14.0,
            horizontalMargin = p.leftPageMargin ?: 22.0,
            leftMargin = p.leftPageMargin,
            rightMargin = p.rightPageMargin,
            firstLineIndentEnabled = (p.textIndent ?: 2) > 0,
            letterSpacing = p.letterSpacing ?: 0.4,
            verticalMarginTop = (p.topInsetExtra ?: 14.0).coerceAtLeast(0.0),
            verticalMarginBottom = (p.bottomInsetExtra ?: 14.0).coerceAtLeast(0.0),
            textAlignment = if (p.textAlignmentRaw?.lowercase()?.contains("left") == true) {
                ReaderTextAlignmentMode.LEADING
            } else {
                ReaderTextAlignmentMode.JUSTIFIED
            }
        )

        val cleanName = p.name.trim().ifEmpty { "导入阅读预设" }
        val pack = ThemePack(
            id = UUID.randomUUID().toString(),
            version = ThemePack.SCHEMA_VERSION,
            name = cleanName,
            tagline = "从 .qipreset 阅读预设导入",
            isBuiltIn = false,
            baseSkin = AppSkinKind.PURE_GLASS,
            readerPaper = readerPaper,
            typographyPreset = typography
        ).normalized()
        return ThemeArchiveImportResult(pack = pack, importedAssetCount = assetCount)
    }

    /**
     * Exports a standalone Leaflow-compatible `.qipreset` reader typography + paper preset ZIP archive,
     * matching iOS `ThemeArchiveService.exportTypographyPreset(...)`.
     */
    fun exportTypographyPreset(
        name: String,
        typography: ThemeTypographyPreset,
        readerPaper: ReaderPaperThemeConfig,
        outputFile: File,
        isDark: Boolean = false,
        assetStore: ThemeAssetStore? = null
    ): File {
        outputFile.parentFile?.mkdirs()
        val rawBg = readerPaper.resolvedBackgroundImageFilename(isDark)
        val bgFile = rawBg?.let { assetStore?.fileFor(it) }
        val bgSafeName = bgFile?.name

        val manifest = LeaflowPresetManifest(
            formatVersion = 1,
            preset = LeaflowReaderTheme(
                name = name.trim().ifEmpty { "阅读排版预设" },
                textColorHex = if (isDark) readerPaper.darkTextHex else readerPaper.lightTextHex,
                backgroundColorHex = if (isDark) readerPaper.darkBackgroundHex else readerPaper.lightBackgroundHex,
                isDark = isDark,
                fontSize = typography.fontSize,
                lineSpacing = typography.lineSpacing,
                paragraphSpacing = typography.paragraphSpacing,
                leftPageMargin = typography.resolvedLeftMargin,
                rightPageMargin = typography.resolvedRightMargin,
                textIndent = if (typography.firstLineIndentEnabled) 2 else 0,
                letterSpacing = typography.letterSpacing,
                topInsetExtra = typography.verticalMarginTop,
                bottomInsetExtra = typography.verticalMarginBottom,
                textAlignmentRaw = if (typography.textAlignment == ReaderTextAlignmentMode.LEADING) "left" else "justified"
            ),
            backgroundAssetFileName = bgSafeName
        )

        val manifestBytes = ThemePackJson.encodeToString(LeaflowPresetManifest.serializer(), manifest)
            .toByteArray(StandardCharsets.UTF_8)

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { zos ->
            ThemeArchiveService.writeZipEntry(zos, "manifest.json", manifestBytes)
            if (bgFile != null && bgSafeName != null) {
                ThemeArchiveService.writeZipEntry(zos, "assets/$bgSafeName", bgFile.readBytes())
            }
        }
        return outputFile
    }

    /**
     * Auto-detects and imports `.qtheme`, `.json`, `.red`, `.qitheme`, `.qipreset`, or `.styles` into a [ThemeArchiveImportResult].
     */
    fun importAnySupportedFile(
        file: File,
        assetStore: ThemeAssetStore,
        fontRegistry: CustomFontRegistry? = null
    ): ThemeArchiveImportResult {
        if (isRedThemeFile(file)) {
            return importRedArchive(file, assetStore)
        }
        val ext = file.extension.lowercase()
        if (ext == "styles" || ext == "css") {
            val entries = ExternalStylesImporter.parse(file.readBytes(), file.nameWithoutExtension)
            val pack = ExternalStylesImporter.applyToThemePack(
                basePack = ThemePack(name = file.nameWithoutExtension.ifBlank { "导入样式主题" }, tagline = "从 .$ext 样式表转换导入"),
                entries = entries
            )
            return ThemeArchiveImportResult(pack = pack)
        }
        if (ext == "qitheme" || ext == "qipreset") {
            return importLeaflowArchive(file, assetStore, fontRegistry)
        }
        // Fallback: try native .qtheme/.json first, and if ZIP lacks theme.json try Leaflow manifest.json
        return runCatching {
            ThemeArchiveService.importArchive(file, assetStore, fontRegistry)
        }.getOrElse { nativeErr ->
            if (nativeErr is ThemeArchiveSecurityException) throw nativeErr
            runCatching { importLeaflowArchive(file, assetStore, fontRegistry) }
                .getOrElse { throw nativeErr }
        }
    }

    // MARK: - Private Security & File Helpers

    private fun isSafeRegularFile(candidate: File, extractRoot: File): Boolean {
        if (!candidate.exists() || !candidate.isFile) return false
        if (Files.isSymbolicLink(candidate.toPath())) return false
        val rootPath = extractRoot.canonicalFile.path.let {
            if (it.endsWith(File.separator)) it else it + File.separator
        }
        return candidate.canonicalFile.path.startsWith(rootPath)
    }

    private fun isSafeDirectory(candidate: File, extractRoot: File): Boolean {
        if (!candidate.exists() || !candidate.isDirectory) return false
        if (Files.isSymbolicLink(candidate.toPath())) return false
        val rootPath = extractRoot.canonicalFile.path.let {
            if (it.endsWith(File.separator)) it else it + File.separator
        }
        val resolved = candidate.canonicalFile.path
        return resolved == extractRoot.canonicalFile.path || resolved.startsWith(rootPath)
    }

    private fun importIfSafe(file: File, extractDir: File, assetStore: ThemeAssetStore, isIcon: Boolean): String? {
        if (!isSafeRegularFile(file, extractDir)) return null
        val bytes = runCatching { file.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        val ext = file.extension.lowercase().takeIf { it in setOf("png", "jpg", "jpeg", "webp") }
        return runCatching {
            if (isIcon) assetStore.saveIconImage(bytes, ext) else assetStore.saveImage(bytes, ext)
        }.getOrNull()
    }

    private fun importRelativeAsset(
        relativePath: String,
        rootDir: File,
        extractDir: File,
        assetStore: ThemeAssetStore,
        isIcon: Boolean
    ): String? {
        val cleaned = relativePath.trim().removePrefix("/")
        if (cleaned.isEmpty() || cleaned.contains("..") || cleaned.contains('\\')) return null
        val direct = File(rootDir, cleaned)
        importIfSafe(direct, extractDir, assetStore, isIcon)?.let { return it }
        val inAssets = File(rootDir, "assets/${File(cleaned).name}")
        return importIfSafe(inAssets, extractDir, assetStore, isIcon)
    }

    private fun findFileNamed(targetName: String, root: File): File? {
        val direct = File(root, targetName)
        if (direct.isFile) return direct
        return root.walkTopDown().firstOrNull { it.isFile && it.name.equals(targetName, ignoreCase = true) }
    }

    private fun resolveAssetSubdir(rootDir: File, extractDir: File, category: String, id: String): File? {
        val cleanId = id.trim()
        if (cleanId.isEmpty() || cleanId.contains("..") || cleanId.contains('\\') || cleanId.contains('/')) return null
        val candidates = listOf(
            File(rootDir, "$category/$cleanId"),
            File(rootDir, "assets/$category/$cleanId"),
            File(rootDir, cleanId)
        )
        return candidates.firstOrNull { isSafeDirectory(it, extractDir) }
    }

    private fun decodeRedReaderSchema(schemaDir: File, extractDir: File): RedReaderSchema? {
        val candidates = listOf(
            File(schemaDir, "schema.json"),
            File(schemaDir, "config.json"),
            File(schemaDir, "reader.json")
        ) + (schemaDir.listFiles()?.filter { it.extension.equals("json", ignoreCase = true) } ?: emptyList())
        for (file in candidates) {
            if (isSafeRegularFile(file, extractDir)) {
                val decoded = runCatching {
                    ThemePackJson.decodeFromString(RedReaderSchema.serializer(), file.readText(StandardCharsets.UTF_8))
                }.getOrNull()
                if (decoded != null) return decoded
            }
        }
        return null
    }

    private fun importImagesInDirectory(
        dir: File,
        extractDir: File,
        assetStore: ThemeAssetStore,
        limit: Int
    ): List<String> {
        val files = dir.listFiles()
            ?.filter { !it.name.startsWith(".") && it.extension.lowercase() in imageExtensions && isSafeRegularFile(it, extractDir) }
            ?.sortedBy { it.name.lowercase() }
            ?.take(limit)
            ?: return emptyList()
        return files.mapNotNull { importIfSafe(it, extractDir, assetStore, isIcon = false) }
    }
}

/**
 * Parses external `.styles` and `.css` files (JSON-wrapped multi-rule bundles and raw CSS stylesheets)
 * into scoped [ParsedEntry] blocks, matching iOS `ExternalStylesImporter.swift` 1:1.
 */
object ExternalStylesImporter {

    data class ParsedEntry(
        val id: String = UUID.randomUUID().toString(),
        val name: String,
        val css: String,
        val scope: ReaderCSSScope?
    )

    fun parse(data: ByteArray, defaultName: String = "导入样式"): List<ParsedEntry> {
        val text = decodeText(data)
            ?: throw IllegalArgumentException("无法读取该样式文件")
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "所选样式文件中未检测到可用的 CSS 规则" }
        val baseName = defaultName.trim().ifEmpty { "导入样式" }

        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val parsedJson = runCatching { ThemePackJson.parseToJsonElement(trimmed) }.getOrNull()
            if (parsedJson != null) {
                val jsonEntries = extractEntriesFromJson(parsedJson, baseName)
                if (jsonEntries.isNotEmpty()) return jsonEntries
            }
        }

        val entries = splitRawStylesText(trimmed, baseName)
        require(entries.isNotEmpty()) { "所选样式文件中未检测到可用的 CSS 规则" }
        return entries
    }

    fun pickBestCSS(entries: List<ParsedEntry>, scope: ReaderCSSScope): String {
        entries.firstOrNull { it.scope == scope }?.let { return it.css }
        if (entries.size == 1) return entries.first().css
        return entries.joinToString("\n\n") { it.css }
    }

    /** Applies parsed `.styles` entries onto [basePack]'s `chapterTitleCSS` / `commentBubbleCSS` / `godCommentCSS`. */
    fun applyToThemePack(basePack: ThemePack, entries: List<ParsedEntry>): ThemePack {
        val titleCss = entries.firstOrNull { it.scope == ReaderCSSScope.CHAPTER_TITLE }?.css
        val bubbleCss = entries.firstOrNull { it.scope == ReaderCSSScope.COMMENT_BUBBLE }?.css
        val godCss = entries.firstOrNull { it.scope == ReaderCSSScope.GOD_COMMENT }?.css
        val generalCss = entries.firstOrNull { it.scope == null }?.css
        return basePack.copy(
            chapterTitleCSS = titleCss ?: basePack.chapterTitleCSS ?: generalCss,
            commentBubbleCSS = bubbleCss ?: basePack.commentBubbleCSS,
            godCommentCSS = godCss ?: basePack.godCommentCSS
        )
    }

    fun inferScope(css: String, nameHint: String = ""): ReaderCSSScope? {
        val lowerCSS = css.lowercase()
        val lowerHint = nameHint.lowercase()
        if (lowerCSS.contains(".god-comment") || lowerCSS.contains(".hot-comment") ||
            lowerHint.contains("神评") || lowerHint.contains("god") || lowerHint.contains("hotcomment")
        ) {
            return ReaderCSSScope.GOD_COMMENT
        }
        if (lowerCSS.contains(".comment-bubble") || lowerCSS.contains("text-offset-") ||
            lowerHint.contains("气泡") || lowerHint.contains("段评") || lowerHint.contains("bubble")
        ) {
            return ReaderCSSScope.COMMENT_BUBBLE
        }
        if (lowerCSS.contains(".chapter-kicker") || lowerCSS.contains(".chapter-title") ||
            lowerCSS.contains("h1") || lowerHint.contains("章") || lowerHint.contains("标题") ||
            lowerHint.contains("chapter") || lowerHint.contains("title")
        ) {
            return ReaderCSSScope.CHAPTER_TITLE
        }
        return null
    }

    private fun decodeText(data: ByteArray): String? {
        if (data.isEmpty()) return ""
        if (data.size >= 2 && ((data[0] == 0xFF.toByte() && data[1] == 0xFE.toByte()) || (data[0] == 0xFE.toByte() && data[1] == 0xFF.toByte()))) {
            return runCatching { String(data, StandardCharsets.UTF_16) }.getOrNull()
        }
        val utf8 = String(data, StandardCharsets.UTF_8)
        if (!utf8.contains('\uFFFD')) return utf8.removePrefix("\uFEFF")
        return runCatching { String(data, Charset.forName("GB18030")) }.getOrDefault(utf8)
    }

    private fun extractEntriesFromJson(json: JsonElement, baseName: String): List<ParsedEntry> {
        val results = mutableListOf<ParsedEntry>()

        when (json) {
            is JsonObject -> {
                val groupTitle = (json["name"] ?: json["title"])?.jsonPrimitive?.contentOrNull?.trim()
                val prefix = groupTitle?.takeIf { it.isNotEmpty() } ?: baseName

                val keyedSlots = listOf(
                    Triple(listOf("chapterTitleCSS", "chapterTitle", "titleCSS", "heading", "h1"), "章节标题", ReaderCSSScope.CHAPTER_TITLE),
                    Triple(listOf("commentBubbleCSS", "commentBubble", "bubbleCSS", "bubble", "paragraphComment"), "段评气泡", ReaderCSSScope.COMMENT_BUBBLE),
                    Triple(listOf("godCommentCSS", "godComment", "hotCommentCSS", "hotComment"), "神评卡片", ReaderCSSScope.GOD_COMMENT),
                    Triple(listOf("css", "style", "customCSS", "content"), "样式", null)
                )
                for ((keys, suffix, slotScope) in keyedSlots) {
                    for (key in keys) {
                        val css = (json[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
                        if (!css.isNullOrEmpty()) {
                            val scope = slotScope ?: inferScope(css, key)
                            results.add(ParsedEntry(name = "$prefix · $suffix", css = css, scope = scope))
                            break
                        }
                    }
                }

                for (arrayKey in listOf("styles", "items", "rules", "presets")) {
                    val arr = json[arrayKey] as? JsonArray ?: continue
                    extractFromArray(arr, prefix, results)
                }
            }
            is JsonArray -> extractFromArray(json, baseName, results)
            else -> Unit
        }
        return results
    }

    private fun extractFromArray(arr: JsonArray, prefix: String, out: MutableList<ParsedEntry>) {
        arr.forEachIndexed { idx, element ->
            val item = element as? JsonObject ?: return@forEachIndexed
            val css = listOf("css", "content", "style")
                .firstNotNullOfOrNull { (item[it] as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?: return@forEachIndexed
            val itemName = listOf("name", "title")
                .firstNotNullOfOrNull { (item[it] as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim()?.takeIf { s -> s.isNotEmpty() } }
                ?: "$prefix #${idx + 1}"
            val hint = listOfNotNull(
                (item["scope"] as? JsonPrimitive)?.contentOrNull,
                (item["type"] as? JsonPrimitive)?.contentOrNull,
                itemName
            ).joinToString(" ")
            out.add(ParsedEntry(name = itemName, css = css, scope = inferScope(css, hint)))
        }
    }

    private fun splitRawStylesText(raw: String, baseName: String): List<ParsedEntry> {
        val lower = raw.lowercase()
        val hasChapter = lower.contains("h1") || lower.contains(".chapter") || lower.contains("chapter-title")
        val hasBubble = lower.contains(".comment-bubble") || lower.contains(".bubble") || lower.contains("paragraph-comment")
        val hasGod = lower.contains(".god-comment") || lower.contains(".hot-comment")
        val detectedCount = listOf(hasChapter, hasBubble, hasGod).count { it }
        if (detectedCount <= 1) {
            return listOf(ParsedEntry(name = baseName, css = raw, scope = inferScope(raw, baseName)))
        }

        val buckets = LinkedHashMap<ReaderCSSScope, MutableList<String>>()
        val generalBlocks = mutableListOf<String>()
        for (block in extractTopLevelBlocks(raw)) {
            val scope = inferScope(block, "")
            if (scope != null) {
                buckets.getOrPut(scope) { mutableListOf() }.add(block)
            } else {
                generalBlocks.add(block)
            }
        }

        val entries = mutableListOf<ParsedEntry>()
        val orderedScopes = listOf(
            ReaderCSSScope.CHAPTER_TITLE to "章节标题",
            ReaderCSSScope.COMMENT_BUBBLE to "段评气泡",
            ReaderCSSScope.GOD_COMMENT to "神评卡片"
        )
        for ((scope, label) in orderedScopes) {
            val parts = buckets[scope]
            if (!parts.isNullOrEmpty()) {
                entries.add(ParsedEntry(name = "$baseName · $label", css = parts.joinToString("\n\n"), scope = scope))
            }
        }
        if (generalBlocks.isNotEmpty()) {
            entries.add(ParsedEntry(name = "$baseName · 通用", css = generalBlocks.joinToString("\n\n"), scope = null))
        }
        return entries.ifEmpty {
            listOf(ParsedEntry(name = baseName, css = raw, scope = inferScope(raw, baseName)))
        }
    }

    private fun extractTopLevelBlocks(css: String): List<String> {
        val blocks = mutableListOf<String>()
        val current = StringBuilder()
        var depth = 0
        var inString: Char? = null
        var inComment = false
        var i = 0

        while (i < css.length) {
            val ch = css[i]
            val next = if (i + 1 < css.length) css[i + 1] else null
            current.append(ch)

            if (inComment) {
                if (ch == '*' && next == '/') {
                    current.append('/')
                    inComment = false
                    i += 2
                    continue
                }
                i++
                continue
            }
            if (inString != null) {
                if (ch == '\\' && next != null) {
                    current.append(next)
                    i += 2
                    continue
                }
                if (ch == inString) inString = null
                i++
                continue
            }
            if (ch == '/' && next == '*') {
                current.append('*')
                inComment = true
                i += 2
                continue
            }
            if (ch == '"' || ch == '\'') {
                inString = ch
                i++
                continue
            }
            if (ch == '{') {
                depth++
            } else if (ch == '}') {
                depth = (depth - 1).coerceAtLeast(0)
                if (depth == 0) {
                    val trimmed = current.toString().trim()
                    if (trimmed.isNotEmpty()) blocks.add(trimmed)
                    current.setLength(0)
                }
            }
            i++
        }
        val leftover = current.toString().trim()
        if (leftover.isNotEmpty()) blocks.add(leftover)
        return blocks
    }
}
