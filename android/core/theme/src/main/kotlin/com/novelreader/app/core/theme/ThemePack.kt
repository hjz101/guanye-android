package com.novelreader.app.core.theme

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.util.UUID

/**
 * Shared lenient [Json] instance for Schema v5 (and backward-compatible Schema v4) `.qtheme` manifests.
 */
val ThemePackJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    encodeDefaults = true
    explicitNulls = false
}

/**
 * Unified theme package matching iOS `ThemePack.swift` (Schema v5, backward-compatible with v4 JSON).
 * Only 3 lightweight code-defined built-in packs (`pureGlass`, `mistCeladon`, `midnightPrism`) are bundled.
 */
@Serializable
data class ThemePack(
    val id: String = UUID.randomUUID().toString(),
    val version: Int = SCHEMA_VERSION,
    val name: String = "自定义主题",
    val tagline: String = "自定义液态玻璃主题",
    val isBuiltIn: Boolean = false,
    val baseSkin: AppSkinKind = AppSkinKind.PURE_GLASS,
    val chrome: ChromeThemeConfig = ChromeThemeConfig.DEFAULT,
    val readerPaper: ReaderPaperThemeConfig = ReaderPaperThemeConfig.DEFAULT,
    val chapterTitle: ChapterTitleThemeConfig = ChapterTitleThemeConfig.DEFAULT,
    val commentStyle: CommentStyleThemeConfig = CommentStyleThemeConfig.DEFAULT,
    val headerFooter: ReaderHeaderFooterConfig = ReaderHeaderFooterConfig.DEFAULT,
    val typographyPreset: ThemeTypographyPreset? = null,
    val iconOverrides: Map<String, ThemeIconOverride> = emptyMap(),
    val chapterTitleCSS: String? = null,
    val commentBubbleCSS: String? = null,
    val godCommentCSS: String? = null,
    val surfaceTokens: ThemeSurfaceTokens? = null,
    val bookDetail: BookDetailThemeConfig? = null,
    val remoteSource: ThemeRemoteSourceMetadata? = null
) {
    val resolvedBookDetail: BookDetailThemeConfig
        get() = bookDetail ?: BookDetailThemeConfig.DEFAULT

    val resolvedSurfaceTokens: ThemeSurfaceTokens
        get() = ThemeSurfaceTokens.resolved(this)

    fun resolvedReaderCSS(isDark: Boolean): ResolvedReaderCSS =
        ReaderCSSStyleSheet.resolve(
            titleCSS = chapterTitleCSS,
            bubbleCSS = commentBubbleCSS,
            godCSS = godCommentCSS,
            legacyTitle = chapterTitle,
            legacyComments = commentStyle,
            isDark = isDark
        )

    fun normalized(): ThemePack = copy(
        id = id.ifBlank { UUID.randomUUID().toString() },
        name = name.ifBlank { "自定义主题" },
        tagline = tagline.ifBlank { "自定义液态玻璃主题" },
        chrome = chrome.normalized(),
        readerPaper = readerPaper.normalized(),
        chapterTitle = chapterTitle.normalized(),
        commentStyle = commentStyle.normalized(),
        headerFooter = headerFooter.normalized(),
        typographyPreset = typographyPreset?.normalized(),
        surfaceTokens = surfaceTokens?.normalized(),
        bookDetail = bookDetail?.normalized()
    )

    sealed interface AssetSlot {
        val isIcon: Boolean get() = this is Icon
        val assetKind: ThemeAssetKind
            get() = when (this) {
                GlobalLightWallpaper, GlobalDarkWallpaper,
                GlobalLandscapeLightWallpaper, GlobalLandscapeDarkWallpaper,
                is TabWallpaperLight, is TabWallpaperDark,
                ReaderLightWallpaper, ReaderDarkWallpaper,
                is DefaultCoverLight, is DefaultCoverDark -> ThemeAssetKind.WALLPAPER
                SettingsCardTexture, SettingsCardNineSliceLight, SettingsCardNineSliceDark -> ThemeAssetKind.TEXTURE
                is Icon, ThemeBadge -> ThemeAssetKind.ICON
            }

        data object GlobalLightWallpaper : AssetSlot
        data object GlobalDarkWallpaper : AssetSlot
        data object GlobalLandscapeLightWallpaper : AssetSlot
        data object GlobalLandscapeDarkWallpaper : AssetSlot
        data object ThemeBadge : AssetSlot
        data class TabWallpaperLight(val tabKey: String) : AssetSlot
        data class TabWallpaperDark(val tabKey: String) : AssetSlot
        data object SettingsCardTexture : AssetSlot
        data object SettingsCardNineSliceLight : AssetSlot
        data object SettingsCardNineSliceDark : AssetSlot
        data class DefaultCoverLight(val index: Int) : AssetSlot
        data class DefaultCoverDark(val index: Int) : AssetSlot
        data object ReaderLightWallpaper : AssetSlot
        data object ReaderDarkWallpaper : AssetSlot
        data class Icon(val slotKey: String) : AssetSlot
    }

    data class AssetReference(val slot: AssetSlot, val filename: String)

    /** Single source of truth enumerating every non-empty image asset referenced by this pack. */
    val assetReferences: List<AssetReference>
        get() {
            val refs = mutableListOf<AssetReference>()
            chrome.backgroundImageFilename?.takeIf { it.isNotEmpty() }?.let {
                refs.add(AssetReference(AssetSlot.GlobalLightWallpaper, it))
            }
            chrome.darkBackgroundImageFilename?.takeIf { it.isNotEmpty() }?.let {
                refs.add(AssetReference(AssetSlot.GlobalDarkWallpaper, it))
            }
            chrome.landscapeBackgroundImageFilename?.takeIf { it.isNotEmpty() }?.let {
                refs.add(AssetReference(AssetSlot.GlobalLandscapeLightWallpaper, it))
            }
            chrome.darkLandscapeBackgroundImageFilename?.takeIf { it.isNotEmpty() }?.let {
                refs.add(AssetReference(AssetSlot.GlobalLandscapeDarkWallpaper, it))
            }
            chrome.themeBadgeImageFilename?.takeIf { it.isNotEmpty() }?.let {
                refs.add(AssetReference(AssetSlot.ThemeBadge, it))
            }
            for (tabKey in chrome.tabWallpaperOverrides.keys.sorted()) {
                val ov = chrome.tabWallpaperOverrides[tabKey] ?: continue
                ov.lightImageFilename?.takeIf { it.isNotEmpty() }?.let {
                    refs.add(AssetReference(AssetSlot.TabWallpaperLight(tabKey), it))
                }
                ov.darkImageFilename?.takeIf { it.isNotEmpty() }?.let {
                    refs.add(AssetReference(AssetSlot.TabWallpaperDark(tabKey), it))
                }
            }
            chrome.settingsCard.backgroundImageFilename?.takeIf { it.isNotEmpty() }?.let {
                refs.add(AssetReference(AssetSlot.SettingsCardTexture, it))
            }
            chrome.settingsCard.nineSlice?.lightImageFilename?.takeIf { it.isNotEmpty() }?.let {
                refs.add(AssetReference(AssetSlot.SettingsCardNineSliceLight, it))
            }
            chrome.settingsCard.nineSlice?.darkImageFilename?.takeIf { it.isNotEmpty() }?.let {
                refs.add(AssetReference(AssetSlot.SettingsCardNineSliceDark, it))
            }
            chrome.defaultCoverLightFilenames.forEachIndexed { idx, cover ->
                if (cover.isNotEmpty()) refs.add(AssetReference(AssetSlot.DefaultCoverLight(idx), cover))
            }
            chrome.defaultCoverDarkFilenames.forEachIndexed { idx, cover ->
                if (cover.isNotEmpty()) refs.add(AssetReference(AssetSlot.DefaultCoverDark(idx), cover))
            }
            readerPaper.backgroundImageFilename?.takeIf { it.isNotEmpty() }?.let {
                refs.add(AssetReference(AssetSlot.ReaderLightWallpaper, it))
            }
            readerPaper.darkBackgroundImageFilename?.takeIf { it.isNotEmpty() }?.let {
                refs.add(AssetReference(AssetSlot.ReaderDarkWallpaper, it))
            }
            for (slotKey in iconOverrides.keys.sorted()) {
                val ov = iconOverrides[slotKey] ?: continue
                for (img in ov.allImageFilenames) {
                    refs.add(AssetReference(AssetSlot.Icon(slotKey), img))
                }
            }
            return refs
        }

    val referencedAssetFilenames: Set<String>
        get() = assetReferences.map { it.filename }.toSet()

    /** Returns a copy of this pack with every image asset filename transformed through [transform]. */
    fun remappingAssetFilenames(
        pruneEmptyIconOverrides: Boolean = false,
        transform: (filename: String, slot: AssetSlot) -> String?
    ): ThemePack {
        fun mapField(value: String?, slot: AssetSlot): String? {
            if (value.isNullOrEmpty()) return null
            return transform(value, slot)
        }

        val remappedTabs = buildMap {
            for ((tabKey, ov) in chrome.tabWallpaperOverrides) {
                val mapped = ov.copy(
                    lightImageFilename = mapField(ov.lightImageFilename, AssetSlot.TabWallpaperLight(tabKey)),
                    darkImageFilename = mapField(ov.darkImageFilename, AssetSlot.TabWallpaperDark(tabKey))
                )
                if (mapped.hasAnyImage) put(tabKey, mapped)
            }
        }

        val remappedNineSlice = chrome.settingsCard.nineSlice?.let { ns ->
            ns.copy(
                lightImageFilename = mapField(ns.lightImageFilename, AssetSlot.SettingsCardNineSliceLight),
                darkImageFilename = mapField(ns.darkImageFilename, AssetSlot.SettingsCardNineSliceDark)
            )
        }

        val remappedSettingsCard = chrome.settingsCard.copy(
            backgroundImageFilename = mapField(chrome.settingsCard.backgroundImageFilename, AssetSlot.SettingsCardTexture),
            nineSlice = remappedNineSlice
        )

        val remappedChrome = chrome.copy(
            backgroundImageFilename = mapField(chrome.backgroundImageFilename, AssetSlot.GlobalLightWallpaper),
            darkBackgroundImageFilename = mapField(chrome.darkBackgroundImageFilename, AssetSlot.GlobalDarkWallpaper),
            landscapeBackgroundImageFilename = mapField(chrome.landscapeBackgroundImageFilename, AssetSlot.GlobalLandscapeLightWallpaper),
            darkLandscapeBackgroundImageFilename = mapField(chrome.darkLandscapeBackgroundImageFilename, AssetSlot.GlobalLandscapeDarkWallpaper),
            themeBadgeImageFilename = mapField(chrome.themeBadgeImageFilename, AssetSlot.ThemeBadge),
            tabWallpaperOverrides = remappedTabs,
            settingsCard = remappedSettingsCard,
            defaultCoverLightFilenames = chrome.defaultCoverLightFilenames.mapIndexedNotNull { idx, name ->
                mapField(name, AssetSlot.DefaultCoverLight(idx))
            },
            defaultCoverDarkFilenames = chrome.defaultCoverDarkFilenames.mapIndexedNotNull { idx, name ->
                mapField(name, AssetSlot.DefaultCoverDark(idx))
            }
        )

        val remappedPaper = readerPaper.copy(
            backgroundImageFilename = mapField(readerPaper.backgroundImageFilename, AssetSlot.ReaderLightWallpaper),
            darkBackgroundImageFilename = mapField(readerPaper.darkBackgroundImageFilename, AssetSlot.ReaderDarkWallpaper)
        )

        val remappedIcons = buildMap {
            for ((slotKey, ov) in iconOverrides) {
                val slot = AssetSlot.Icon(slotKey)
                val mapped = ov.copy(
                    imageFilename = mapField(ov.imageFilename, slot),
                    selectedImageFilename = mapField(ov.selectedImageFilename, slot),
                    darkImageFilename = mapField(ov.darkImageFilename, slot),
                    darkSelectedImageFilename = mapField(ov.darkSelectedImageFilename, slot)
                )
                if (!pruneEmptyIconOverrides || mapped.hasAnyImage || !mapped.symbolName.isNullOrEmpty()) {
                    put(slotKey, mapped)
                }
            }
        }

        return copy(
            chrome = remappedChrome,
            readerPaper = remappedPaper,
            iconOverrides = remappedIcons
        )
    }

    /**
     * Remaps every asset slot across the entire theme pack using [resolveRestored], falling back to
     * [existingLocal]'s matching asset slot when an asset wasn't bundled in the backup (commit `bccaf6d`).
     */
    fun remappingAssetFilenamesWithFallback(
        existingLocal: ThemePack?,
        pruneEmptyIconOverrides: Boolean = true,
        resolveRestored: (filename: String, slot: AssetSlot) -> String?
    ): ThemePack {
        val existingBySlot: Map<AssetSlot, String> = existingLocal?.assetReferences
            ?.associate { it.slot to it.filename }
            .orEmpty()
        return remappingAssetFilenames(pruneEmptyIconOverrides = pruneEmptyIconOverrides) { filename, slot ->
            resolveRestored(filename, slot) ?: existingBySlot[slot]
        }
    }

    /** Strips all local file-backed image references while preserving symbol icon overrides. */
    fun strippingLocalAssetFilenames(): ThemePack {
        val stripped = remappingAssetFilenames(pruneEmptyIconOverrides = true) { _, _ -> null }
        val cleanIcons = stripped.iconOverrides.mapValues { (_, ov) ->
            if (!ov.symbolName.isNullOrEmpty()) {
                ThemeIconOverride(symbolName = ov.symbolName, imageFilename = null, useOriginalColors = false)
            } else {
                ov
            }
        }
        return stripped.copy(iconOverrides = cleanIcons)
    }

    companion object {
        const val SCHEMA_VERSION = 5

        private val identifyingKeys = setOf(
            "baseSkin", "chrome", "readerPaper", "chapterTitle", "commentStyle",
            "headerFooter", "typographyPreset", "iconOverrides", "chapterTitleCSS",
            "commentBubbleCSS", "godCommentCSS", "surfaceTokens", "bookDetail"
        )

        /**
         * Decodes a Schema v5 or backward-compatible v4 JSON string into a normalized [ThemePack],
         * validating that at least one identifying ThemePack field is present (matching iOS `ThemePack.init(from:)`).
         */
        fun fromJson(jsonString: String): ThemePack {
            val element = ThemePackJson.parseToJsonElement(jsonString)
            val obj = element as? JsonObject
                ?: throw IllegalArgumentException("主题 JSON 必须是对象")
            if (identifyingKeys.none { it in obj }) {
                throw IllegalArgumentException("JSON 不含任何主题包字段")
            }
            return ThemePackJson.decodeFromJsonElement(serializer(), obj).normalized()
        }

        fun toJson(pack: ThemePack): String = ThemePackJson.encodeToString(serializer(), pack)

        fun builtInId(skin: AppSkinKind): String = "builtin.${skin.rawValue}"

        /**
         * The 3 lightweight code-defined built-in themes matching iOS `ThemePack.builtInPacks`
         * (`pureGlass`, `mistCeladon`, `midnightPrism`). Zero bundled `.qtheme` archives or CJK font files.
         */
        val builtInPacks: List<ThemePack> = listOf(
            ThemePack(
                id = builtInId(AppSkinKind.PURE_GLASS),
                name = AppSkinKind.PURE_GLASS.displayName,
                tagline = AppSkinKind.PURE_GLASS.tagline,
                isBuiltIn = true,
                baseSkin = AppSkinKind.PURE_GLASS,
                chrome = ChromeThemeConfig(
                    cardCornerRadius = 20.0,
                    cardOpacity = 1.0,
                    glassStyle = GlassMaterialStyle.CLEAR,
                    titleFontStyle = ThemeTitleFontStyle.SYSTEM_MODERN,
                    listDensity = ThemeListDensity.STANDARD
                ),
                readerPaper = ReaderPaperThemeConfig(
                    texture = ReaderPaperTexture.NONE,
                    textureIntensity = 0.0,
                    linkPaperColors = true,
                    lightBackgroundHex = "#FFFFFF",
                    lightTextHex = "#1A1A1D",
                    darkBackgroundHex = "#0D0F12",
                    darkTextHex = "#DCE2EC"
                ),
                chapterTitle = ChapterTitleThemeConfig(
                    alignment = ChapterTitleAlignment.LEFT,
                    sizeDelta = 5.0,
                    colorHex = null,
                    decoration = ChapterTitleDecoration.NONE,
                    topSpacing = 8.0,
                    bottomSpacing = 20.0,
                    splitChapterNumber = true
                ),
                commentStyle = CommentStyleThemeConfig(
                    bubbleStyle = CommentBubbleStyle.CAPSULE,
                    bubbleCornerRadius = 8.0,
                    godCommentStyle = GodCommentCardStyle.TINTED_CARD
                ),
                headerFooter = ReaderHeaderFooterConfig(
                    headerLeft = ReaderMarginSlot.CHAPTER_TITLE,
                    headerCenter = ReaderMarginSlot.NONE,
                    headerRight = ReaderMarginSlot.PROGRESS_PERCENT,
                    footerLeft = ReaderMarginSlot.PROGRESS_PERCENT,
                    footerCenter = ReaderMarginSlot.NONE,
                    footerRight = ReaderMarginSlot.TIME_AND_BATTERY,
                    fontSize = 11.0,
                    opacity = 0.45,
                    showHeaderDivider = false,
                    chromeStyle = ReaderHeaderFooterStyle.MINIMAL,
                    progressBarStyle = ReaderProgressBarStyle.HAIRLINE
                )
            ),
            ThemePack(
                id = builtInId(AppSkinKind.MIST_CELADON),
                name = AppSkinKind.MIST_CELADON.displayName,
                tagline = AppSkinKind.MIST_CELADON.tagline,
                isBuiltIn = true,
                baseSkin = AppSkinKind.MIST_CELADON,
                chrome = ChromeThemeConfig(
                    cardCornerRadius = 20.0,
                    cardOpacity = 1.0,
                    glassStyle = GlassMaterialStyle.REGULAR,
                    glassTintHex = "#0D9488",
                    darkGlassTintHex = "#2DD4BF",
                    glassTintOpacity = 0.10,
                    titleFontStyle = ThemeTitleFontStyle.SYSTEM_MODERN,
                    listDensity = ThemeListDensity.STANDARD
                ),
                readerPaper = ReaderPaperThemeConfig(
                    texture = ReaderPaperTexture.NONE,
                    textureIntensity = 0.0,
                    linkPaperColors = true,
                    lightBackgroundHex = "#EFF6F2",
                    lightTextHex = "#182822",
                    darkBackgroundHex = "#0A1411",
                    darkTextHex = "#CBE0D8"
                ),
                chapterTitle = ChapterTitleThemeConfig(
                    alignment = ChapterTitleAlignment.LEFT,
                    sizeDelta = 5.0,
                    colorHex = null,
                    decoration = ChapterTitleDecoration.THIN_LINE,
                    topSpacing = 8.0,
                    bottomSpacing = 20.0,
                    splitChapterNumber = true
                ),
                commentStyle = CommentStyleThemeConfig(
                    bubbleStyle = CommentBubbleStyle.CAPSULE,
                    bubbleCornerRadius = 8.0,
                    godCommentStyle = GodCommentCardStyle.TINTED_CARD
                ),
                headerFooter = ReaderHeaderFooterConfig(
                    headerLeft = ReaderMarginSlot.CHAPTER_TITLE,
                    headerCenter = ReaderMarginSlot.NONE,
                    headerRight = ReaderMarginSlot.PROGRESS_PERCENT,
                    footerLeft = ReaderMarginSlot.PROGRESS_PERCENT,
                    footerCenter = ReaderMarginSlot.NONE,
                    footerRight = ReaderMarginSlot.TIME_AND_BATTERY,
                    fontSize = 11.0,
                    opacity = 0.48,
                    showHeaderDivider = false,
                    chromeStyle = ReaderHeaderFooterStyle.GLASS_CAPSULE,
                    progressBarStyle = ReaderProgressBarStyle.HAIRLINE
                )
            ),
            ThemePack(
                id = builtInId(AppSkinKind.MIDNIGHT_PRISM),
                name = AppSkinKind.MIDNIGHT_PRISM.displayName,
                tagline = AppSkinKind.MIDNIGHT_PRISM.tagline,
                isBuiltIn = true,
                baseSkin = AppSkinKind.MIDNIGHT_PRISM,
                chrome = ChromeThemeConfig(
                    cardCornerRadius = 22.0,
                    cardOpacity = 1.0,
                    glassStyle = GlassMaterialStyle.REGULAR,
                    glassTintHex = "#4F46E5",
                    darkGlassTintHex = "#38BDF8",
                    glassTintOpacity = 0.12,
                    titleFontStyle = ThemeTitleFontStyle.SYSTEM_MODERN,
                    listDensity = ThemeListDensity.STANDARD
                ),
                readerPaper = ReaderPaperThemeConfig(
                    texture = ReaderPaperTexture.NONE,
                    textureIntensity = 0.0,
                    linkPaperColors = true,
                    lightBackgroundHex = "#F5F7FB",
                    lightTextHex = "#181E2B",
                    darkBackgroundHex = "#090E16",
                    darkTextHex = "#D4E0EE"
                ),
                chapterTitle = ChapterTitleThemeConfig(
                    alignment = ChapterTitleAlignment.LEFT,
                    sizeDelta = 5.0,
                    colorHex = null,
                    decoration = ChapterTitleDecoration.NONE,
                    topSpacing = 8.0,
                    bottomSpacing = 20.0,
                    splitChapterNumber = true
                ),
                commentStyle = CommentStyleThemeConfig(
                    bubbleStyle = CommentBubbleStyle.MINIMAL,
                    bubbleCornerRadius = 8.0,
                    godCommentStyle = GodCommentCardStyle.ACCENT_BAR
                ),
                headerFooter = ReaderHeaderFooterConfig(
                    headerLeft = ReaderMarginSlot.CHAPTER_TITLE,
                    headerCenter = ReaderMarginSlot.NONE,
                    headerRight = ReaderMarginSlot.PROGRESS_PERCENT,
                    footerLeft = ReaderMarginSlot.PROGRESS_PERCENT,
                    footerCenter = ReaderMarginSlot.NONE,
                    footerRight = ReaderMarginSlot.TIME_AND_BATTERY,
                    fontSize = 11.0,
                    opacity = 0.48,
                    showHeaderDivider = false,
                    chromeStyle = ReaderHeaderFooterStyle.GLASS_CAPSULE,
                    progressBarStyle = ReaderProgressBarStyle.CHAPTER_TICKS
                )
            )
        )
    }
}
