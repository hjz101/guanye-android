package com.novelreader.app.core.theme

import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.abs

// MARK: - Nine-Slice Card Background Config

@Serializable
data class CardNineSliceInsets(
    val top: Double = 16.0,
    val left: Double = 16.0,
    val bottom: Double = 16.0,
    val right: Double = 16.0
) {
    fun normalized(): CardNineSliceInsets = CardNineSliceInsets(
        top = top.finiteOr(16.0).coerceIn(0.0, 512.0),
        left = left.finiteOr(16.0).coerceIn(0.0, 512.0),
        bottom = bottom.finiteOr(16.0).coerceIn(0.0, 512.0),
        right = right.finiteOr(16.0).coerceIn(0.0, 512.0)
    )

    companion object {
        val DEFAULT = CardNineSliceInsets()
    }
}

@Serializable
data class CardNineSliceConfig(
    val isEnabled: Boolean = false,
    val lightImageFilename: String? = null,
    val darkImageFilename: String? = null,
    val mode: CardNineSliceMode = CardNineSliceMode.NINE_SLICE,
    val sliceInsets: CardNineSliceInsets = CardNineSliceInsets.DEFAULT,
    val opacity: Double = 0.85
) {
    val hasAnyImage: Boolean
        get() = !lightImageFilename.isNullOrEmpty() || !darkImageFilename.isNullOrEmpty()

    fun resolvedImageFilename(isDark: Boolean): String? {
        if (isDark && !darkImageFilename.isNullOrEmpty()) return darkImageFilename
        if (!lightImageFilename.isNullOrEmpty()) return lightImageFilename
        if (!darkImageFilename.isNullOrEmpty()) return darkImageFilename
        return null
    }

    fun normalized(): CardNineSliceConfig = copy(
        sliceInsets = sliceInsets.normalized(),
        opacity = opacity.finiteOr(0.85).coerceIn(0.05, 1.0)
    )
}

// MARK: - Settings Card & Chrome Theme Configs

@Serializable
data class SettingsCardThemeConfig(
    val iconBadgeStyle: SettingsIconBadgeStyle = SettingsIconBadgeStyle.TINTED_ROUNDED,
    val titleColorHex: String? = null,
    val subtitleColorHex: String? = null,
    val cardTintHex: String? = null,
    val cardOpacity: Double = 1.0,
    val borderColorHex: String? = null,
    val borderWidth: Double = 0.8,
    val backgroundImageFilename: String? = null,
    val backgroundImageOpacity: Double = 0.24,
    val nineSlice: CardNineSliceConfig? = null,
    val decorationSVG: String? = null,
    val decorationPosition: SettingsCardDecorationPosition = SettingsCardDecorationPosition.TOP_TRAILING,
    val ornamentDisplayMode: SettingsCardOrnamentDisplayMode = SettingsCardOrnamentDisplayMode.CORNER_PERCH,
    val ornamentCSS: String? = null,
    val iconBadgeCSS: String? = null,
    val customCSS: String? = null
) {
    enum class VisualBackgroundMode(val rawValue: String, val displayName: String) {
        GLASS("glass", "纯色玻璃"),
        TEXTURE("texture", "底纹图片"),
        NINE_SLICE("nineSlice", "九宫格 .9")
    }

    val hasVisualCustomization: Boolean
        get() = cardTintHex != null ||
            cardOpacity < 0.99 ||
            borderColorHex != null ||
            abs(borderWidth - 0.8) > 0.05 ||
            !backgroundImageFilename.isNullOrEmpty() ||
            (nineSlice?.isEnabled == true && nineSlice.hasAnyImage) ||
            !decorationSVG.isNullOrBlank() ||
            !ornamentCSS.isNullOrBlank() ||
            !iconBadgeCSS.isNullOrBlank() ||
            !customCSS.isNullOrBlank()

    val visualBackgroundMode: VisualBackgroundMode
        get() = when {
            nineSlice?.isEnabled == true -> VisualBackgroundMode.NINE_SLICE
            !backgroundImageFilename.isNullOrEmpty() -> VisualBackgroundMode.TEXTURE
            else -> VisualBackgroundMode.GLASS
        }

    fun withVisualBackgroundMode(mode: VisualBackgroundMode): SettingsCardThemeConfig = when (mode) {
        VisualBackgroundMode.GLASS -> copy(
            backgroundImageFilename = null,
            nineSlice = nineSlice?.copy(isEnabled = false)
        )
        VisualBackgroundMode.TEXTURE -> copy(
            nineSlice = nineSlice?.copy(isEnabled = false)
        )
        VisualBackgroundMode.NINE_SLICE -> copy(
            backgroundImageFilename = null,
            nineSlice = (nineSlice ?: CardNineSliceConfig(isEnabled = true)).copy(isEnabled = true)
        )
    }

    fun normalized(): SettingsCardThemeConfig = copy(
        cardOpacity = cardOpacity.finiteOr(1.0).coerceIn(0.15, 1.0),
        borderWidth = borderWidth.finiteOr(0.8).coerceIn(0.0, 3.0),
        backgroundImageOpacity = backgroundImageOpacity.finiteOr(0.24).coerceIn(0.05, 0.75),
        nineSlice = nineSlice?.normalized()
    )

    companion object {
        val DEFAULT = SettingsCardThemeConfig()
    }
}

@Serializable
data class TabWallpaperOverride(
    val lightImageFilename: String? = null,
    val darkImageFilename: String? = null,
    val blur: Double? = null,
    val overlayOpacity: Double? = null
) {
    val hasAnyImage: Boolean
        get() = !lightImageFilename.isNullOrEmpty() || !darkImageFilename.isNullOrEmpty()

    fun resolvedImageFilename(isDark: Boolean): String? {
        if (isDark && !darkImageFilename.isNullOrEmpty()) return darkImageFilename
        if (!lightImageFilename.isNullOrEmpty()) return lightImageFilename
        return null
    }

    fun normalized(): TabWallpaperOverride = copy(
        blur = blur?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0),
        overlayOpacity = overlayOpacity?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)
    )
}

data class ResolvedTabWallpaper(
    val filename: String?,
    val blur: Double,
    val overlayOpacity: Double
)

@Serializable
data class ChromeThemeConfig(
    val accentHex: String? = null,
    val canvasTintHex: String? = null,
    val darkAccentHex: String? = null,
    val darkCanvasTintHex: String? = null,
    val cardSurfaceHex: String? = null,
    val darkCardSurfaceHex: String? = null,
    val inkPrimaryHex: String? = null,
    val darkInkPrimaryHex: String? = null,
    val cardBorderHex: String? = null,
    val darkCardBorderHex: String? = null,
    val backgroundImageFilename: String? = null,
    val darkBackgroundImageFilename: String? = null,
    val landscapeBackgroundImageFilename: String? = null,
    val darkLandscapeBackgroundImageFilename: String? = null,
    val themeBadgeImageFilename: String? = null,
    val backgroundBlur: Double = 0.0,
    val backgroundOverlayOpacity: Double = 0.65,
    val cardCornerRadius: Double = 20.0,
    val cardOpacity: Double = 1.0,
    val glassStyle: GlassMaterialStyle = GlassMaterialStyle.CLEAR,
    val glassTintHex: String? = null,
    val darkGlassTintHex: String? = null,
    val glassTintOpacity: Double = 0.0,
    val titleFontStyle: ThemeTitleFontStyle = ThemeTitleFontStyle.SYSTEM_MODERN,
    val listDensity: ThemeListDensity = ThemeListDensity.STANDARD,
    val settingsCard: SettingsCardThemeConfig = SettingsCardThemeConfig.DEFAULT,
    val defaultCoverLightFilenames: List<String> = emptyList(),
    val defaultCoverDarkFilenames: List<String> = emptyList(),
    val forceDefaultCover: Boolean = false,
    val tabWallpaperOverrides: Map<String, TabWallpaperOverride> = emptyMap(),
    val canvasGlowIntensity: Double = 0.0
) {
    fun resolvedBackgroundImageFilename(isDark: Boolean, isLandscape: Boolean = false): String? {
        if (isLandscape) {
            if (isDark && !darkLandscapeBackgroundImageFilename.isNullOrEmpty()) return darkLandscapeBackgroundImageFilename
            if (!landscapeBackgroundImageFilename.isNullOrEmpty()) return landscapeBackgroundImageFilename
        }
        if (isDark && !darkBackgroundImageFilename.isNullOrEmpty()) return darkBackgroundImageFilename
        if (!backgroundImageFilename.isNullOrEmpty()) return backgroundImageFilename
        return null
    }

    fun resolvedBackgroundImage(
        tabKey: String?,
        isDark: Boolean,
        isLandscape: Boolean = false
    ): ResolvedTabWallpaper {
        val override = tabKey?.let { tabWallpaperOverrides[it] }
        if (override != null) {
            val overrideFile = override.resolvedImageFilename(isDark)
            if (overrideFile != null || override.blur != null || override.overlayOpacity != null) {
                return ResolvedTabWallpaper(
                    filename = overrideFile ?: resolvedBackgroundImageFilename(isDark, isLandscape),
                    blur = override.blur ?: backgroundBlur,
                    overlayOpacity = override.overlayOpacity ?: backgroundOverlayOpacity
                )
            }
        }
        return ResolvedTabWallpaper(
            filename = resolvedBackgroundImageFilename(isDark, isLandscape),
            blur = backgroundBlur,
            overlayOpacity = backgroundOverlayOpacity
        )
    }

    /**
     * Deterministically selects a default cover from the light/dark cover pool using FNV-1a 64-bit hash,
     * matching iOS `ChromeThemeConfig.resolvedDefaultCoverFilename(forBookKey:isDark:)` byte-for-byte.
     */
    fun resolvedDefaultCoverFilename(bookKey: String, isDark: Boolean): String? {
        val darkPool = defaultCoverDarkFilenames.filter { it.isNotEmpty() }
        val lightPool = defaultCoverLightFilenames.filter { it.isNotEmpty() }
        val pool = when {
            isDark && darkPool.isNotEmpty() -> darkPool
            lightPool.isNotEmpty() -> lightPool
            darkPool.isNotEmpty() -> darkPool
            else -> return null
        }
        if (pool.size == 1) return pool[0]
        var hash: ULong = 14695981039346656037uL
        for (byte in bookKey.encodeToByteArray()) {
            hash = hash xor byte.toUByte().toULong()
            hash *= 1099511628211uL
        }
        val index = (hash % pool.size.toULong()).toInt()
        return pool[index]
    }

    fun normalized(): ChromeThemeConfig = copy(
        backgroundBlur = backgroundBlur.finiteOr(0.0).coerceIn(0.0, 100.0),
        backgroundOverlayOpacity = backgroundOverlayOpacity.finiteOr(0.65).coerceIn(0.0, 1.0),
        cardCornerRadius = cardCornerRadius.finiteOr(20.0).coerceIn(0.0, 100.0),
        cardOpacity = cardOpacity.finiteOr(1.0).coerceIn(0.0, 1.0),
        glassTintOpacity = glassTintOpacity.finiteOr(0.0).coerceIn(0.0, 1.0),
        settingsCard = settingsCard.normalized(),
        tabWallpaperOverrides = tabWallpaperOverrides.mapValues { (_, v) -> v.normalized() },
        canvasGlowIntensity = canvasGlowIntensity.finiteOr(0.0).coerceIn(0.0, 1.0)
    )

    companion object {
        val DEFAULT = ChromeThemeConfig()
    }
}

// MARK: - Reader Paper, Chapter Title, Comment & Header/Footer Configs

@Serializable
data class ImmersiveReadingEffectsConfig(
    val thoughtBubblesEnabled: Boolean = false,
    val systemAndLetterCardsEnabled: Boolean = false,
    val poetryCardsEnabled: Boolean = false,
    val sceneTransitionDividersEnabled: Boolean = false,
    val hotParagraphGlowBarEnabled: Boolean = false,
    val emotionVolumeEnabled: Boolean = false
) {
    val anyEnabled: Boolean
        get() = thoughtBubblesEnabled || systemAndLetterCardsEnabled || poetryCardsEnabled ||
            sceneTransitionDividersEnabled || hotParagraphGlowBarEnabled || emotionVolumeEnabled

    val allEnabled: Boolean
        get() = thoughtBubblesEnabled && systemAndLetterCardsEnabled && poetryCardsEnabled &&
            sceneTransitionDividersEnabled && hotParagraphGlowBarEnabled && emotionVolumeEnabled

    companion object {
        val DEFAULT = ImmersiveReadingEffectsConfig()
        val ALL_ON = ImmersiveReadingEffectsConfig(
            thoughtBubblesEnabled = true,
            systemAndLetterCardsEnabled = true,
            poetryCardsEnabled = true,
            sceneTransitionDividersEnabled = true,
            hotParagraphGlowBarEnabled = true,
            emotionVolumeEnabled = true
        )
    }
}

data class PaperHexPair(val backgroundHex: String, val textHex: String)

@Serializable
data class ReaderPaperThemeConfig(
    val backgroundImageFilename: String? = null,
    val darkBackgroundImageFilename: String? = null,
    val backgroundBlur: Double = 0.0,
    val backgroundTileMode: Boolean = false,
    val backgroundOverlayOpacity: Double = 0.65,
    val texture: ReaderPaperTexture = ReaderPaperTexture.NONE,
    val textureIntensity: Double = 0.45,
    val linkPaperColors: Boolean = false,
    val lightBackgroundHex: String? = null,
    val lightTextHex: String? = null,
    val darkBackgroundHex: String? = null,
    val darkTextHex: String? = null,
    val dialogueColorHex: String? = null,
    val dialogueHighlightStyle: DialogueHighlightStyle = DialogueHighlightStyle.TEXT_COLOR,
    val dialogueBubbleStripQuotes: Boolean = true,
    val immersiveEffects: ImmersiveReadingEffectsConfig = ImmersiveReadingEffectsConfig.DEFAULT,
    val ttsHighlightStyle: TTSHighlightStyle = TTSHighlightStyle.TINT_PILL,
    val ttsHighlightHex: String? = null
) {
    fun resolvedBackgroundImageFilename(isDark: Boolean): String? {
        if (isDark && !darkBackgroundImageFilename.isNullOrEmpty()) return darkBackgroundImageFilename
        if (!backgroundImageFilename.isNullOrEmpty()) return backgroundImageFilename
        return null
    }

    fun resolvedPaperHexPair(isDark: Boolean): PaperHexPair? {
        if (!linkPaperColors) return null
        return if (isDark) {
            val bg = darkBackgroundHex?.takeIf { it.isNotEmpty() } ?: return null
            val txt = darkTextHex?.takeIf { it.isNotEmpty() } ?: return null
            PaperHexPair(bg, txt)
        } else {
            val bg = lightBackgroundHex?.takeIf { it.isNotEmpty() } ?: return null
            val txt = lightTextHex?.takeIf { it.isNotEmpty() } ?: return null
            PaperHexPair(bg, txt)
        }
    }

    fun normalized(): ReaderPaperThemeConfig = copy(
        backgroundBlur = backgroundBlur.finiteOr(0.0).coerceIn(0.0, 100.0),
        backgroundOverlayOpacity = backgroundOverlayOpacity.finiteOr(0.65).coerceIn(0.0, 1.0),
        textureIntensity = textureIntensity.finiteOr(0.45).coerceIn(0.0, 1.0)
    )

    companion object {
        val DEFAULT = ReaderPaperThemeConfig()
    }
}

@Serializable
data class ChapterTitleThemeConfig(
    val alignment: ChapterTitleAlignment = ChapterTitleAlignment.LEFT,
    val sizeDelta: Double = 4.0,
    val colorHex: String? = null,
    val decoration: ChapterTitleDecoration = ChapterTitleDecoration.NONE,
    val topSpacing: Double = 4.0,
    val bottomSpacing: Double = 18.0,
    val splitChapterNumber: Boolean = false,
    val fontFamily: ReaderFontFamily? = null,
    val isBold: Boolean = true,
    val dropCapEnabled: Boolean = false
) {
    fun normalized(): ChapterTitleThemeConfig = copy(
        sizeDelta = sizeDelta.finiteOr(4.0).coerceIn(-20.0, 40.0),
        topSpacing = topSpacing.finiteOr(4.0).coerceIn(0.0, 120.0),
        bottomSpacing = bottomSpacing.finiteOr(18.0).coerceIn(0.0, 100.0)
    )

    companion object {
        val DEFAULT = ChapterTitleThemeConfig()

        private val headingSplitRegex = Regex(
            """^(第\s*[0-9一二三四五六七八九十百千万零两〇]+\s*[章节回卷集部话篇]|Chapter\s*\d+|卷[0-9一二三四五六七八九十]+)\s*[:：\-—·\s]+\s*(.+)$""",
            RegexOption.IGNORE_CASE
        )

        /** Splits `"第十二章 灰雾之上"` into `("第十二章" to "灰雾之上")`. */
        fun splitHeading(rawTitle: String): Pair<String?, String> {
            val trimmed = rawTitle.trim()
            if (trimmed.isEmpty()) return null to ""
            val match = headingSplitRegex.find(trimmed)
            if (match != null) {
                val kicker = match.groupValues[1].trim()
                val main = match.groupValues[2].trim()
                if (kicker.isNotEmpty() && main.isNotEmpty()) {
                    return kicker to main
                }
            }
            return null to trimmed
        }
    }
}

@Serializable
data class ChapterCommentBarThemeConfig(
    val isEnabled: Boolean = true,
    val style: ChapterCommentBarStyle = ChapterCommentBarStyle.LIQUID_GLASS,
    val previewCount: Int = 3,
    val cornerRadius: Double = 18.0,
    val fillOpacity: Double = 0.62,
    val fillColorHex: String? = null,
    val borderColorHex: String? = null,
    val borderWidth: Double = 0.8,
    val accentColorHex: String? = null,
    val textColorHex: String? = null,
    val showAuthorAndLikes: Boolean = true,
    val headerTitle: String? = null,
    val decorationSVG: String? = null,
    val customCSS: String? = null
) {
    val resolvedHeaderTitle: String
        get() = headerTitle?.trim()?.takeIf { it.isNotEmpty() } ?: "本章说"

    fun normalized(): ChapterCommentBarThemeConfig = copy(
        previewCount = previewCount.coerceIn(0, 5),
        cornerRadius = cornerRadius.finiteOr(18.0).coerceIn(6.0, 28.0),
        fillOpacity = fillOpacity.finiteOr(0.62).coerceIn(0.08, 1.0),
        borderWidth = borderWidth.finiteOr(0.8).coerceIn(0.0, 2.5),
        headerTitle = headerTitle?.trim()?.takeIf { it.isNotEmpty() }?.take(16)
    )

    companion object {
        val DEFAULT = ChapterCommentBarThemeConfig()
    }
}

@Serializable
data class CommentStyleThemeConfig(
    val bubbleStyle: CommentBubbleStyle = CommentBubbleStyle.BRACKETS,
    val bubbleFillHex: String? = null,
    val bubbleTextHex: String? = null,
    val bubbleBorderHex: String? = null,
    val bubbleCornerRadius: Double = 7.0,
    val bubbleFontScale: Double = 0.72,
    val bubbleOpacity: Double = 1.0,
    val bubbleShowIcon: Boolean = false,
    val minHotCommentCount: Int = 1,
    val godCommentStyle: GodCommentCardStyle = GodCommentCardStyle.ACCENT_BAR,
    val godCommentMaxLines: Int = 0,
    val godCommentMaxCount: Int = 1,
    val chapterBar: ChapterCommentBarThemeConfig = ChapterCommentBarThemeConfig.DEFAULT,
    val bubbleScale: Double = 1.0,
    val bubbleWidth: Double = 0.0,
    val bubbleHeight: Double = 0.0,
    val bubbleTextSize: Double = 0.0,
    val bubbleTextOffsetX: Double = 0.0,
    val bubbleTextOffsetY: Double = 0.0,
    val bubbleBaselineOffset: Double = 0.0
) {
    val hasCustomBubbleGeometry: Boolean
        get() = abs(bubbleScale - 1.0) > 0.005 ||
            bubbleWidth > 0.5 ||
            bubbleHeight > 0.5 ||
            bubbleTextSize > 0.5 ||
            abs(bubbleTextOffsetX) > 0.05 ||
            abs(bubbleTextOffsetY) > 0.05 ||
            abs(bubbleBaselineOffset) > 0.05

    fun normalized(): CommentStyleThemeConfig = copy(
        bubbleCornerRadius = bubbleCornerRadius.finiteOr(7.0).coerceIn(0.0, 100.0),
        bubbleFontScale = bubbleFontScale.finiteOr(0.72).coerceIn(0.2, 3.0),
        bubbleOpacity = bubbleOpacity.finiteOr(1.0).coerceIn(0.0, 1.0),
        godCommentMaxLines = godCommentMaxLines.coerceIn(0, 6),
        godCommentMaxCount = godCommentMaxCount.coerceIn(1, 5),
        chapterBar = chapterBar.normalized(),
        bubbleScale = bubbleScale.finiteOr(1.0).coerceIn(0.5, 2.5),
        bubbleWidth = bubbleWidth.finiteOr(0.0).coerceIn(0.0, 120.0),
        bubbleHeight = bubbleHeight.finiteOr(0.0).coerceIn(0.0, 96.0),
        bubbleTextSize = bubbleTextSize.finiteOr(0.0).coerceIn(0.0, 36.0),
        bubbleTextOffsetX = bubbleTextOffsetX.finiteOr(0.0).coerceIn(-36.0, 36.0),
        bubbleTextOffsetY = bubbleTextOffsetY.finiteOr(0.0).coerceIn(-36.0, 36.0),
        bubbleBaselineOffset = bubbleBaselineOffset.finiteOr(0.0).coerceIn(-16.0, 16.0)
    )

    companion object {
        val DEFAULT = CommentStyleThemeConfig()
    }
}

@Serializable
data class ReaderFreeMarginWidget(
    val id: String = UUID.randomUUID().toString(),
    val kind: ReaderFreeWidgetKind = ReaderFreeWidgetKind.CHAPTER_TITLE,
    val xRatio: Double = 0.0,
    val yRatio: Double = 0.0,
    val anchor: ReaderMarginHorizontalAnchor = ReaderMarginHorizontalAnchor.LEADING,
    val fontSize: Double? = null,
    val opacity: Double? = null,
    val rotationDegrees: Double = 0.0,
    val widthRatio: Double? = null,
    val customText: String? = null,
    val customDateFormat: String? = null
) {
    fun normalized(): ReaderFreeMarginWidget = copy(
        id = id.ifBlank { UUID.randomUUID().toString() },
        xRatio = xRatio.finiteOr(0.0).coerceIn(0.0, 1.0),
        yRatio = yRatio.finiteOr(0.0).coerceIn(0.0, 1.0),
        fontSize = fontSize?.takeIf { it.isFinite() }?.coerceIn(8.0, 22.0),
        opacity = opacity?.takeIf { it.isFinite() }?.coerceIn(0.15, 1.0),
        rotationDegrees = rotationDegrees.finiteOr(0.0).coerceIn(-180.0, 180.0),
        widthRatio = widthRatio?.takeIf { it.isFinite() }?.coerceIn(0.15, 1.0)
    )
}

@Serializable
data class ReaderHeaderFooterConfig(
    val headerLeft: ReaderMarginSlot = ReaderMarginSlot.CHAPTER_TITLE,
    val headerCenter: ReaderMarginSlot = ReaderMarginSlot.NONE,
    val headerRight: ReaderMarginSlot = ReaderMarginSlot.NONE,
    val footerLeft: ReaderMarginSlot = ReaderMarginSlot.PROGRESS_PERCENT,
    val footerCenter: ReaderMarginSlot = ReaderMarginSlot.TIME_AND_BATTERY,
    val footerRight: ReaderMarginSlot = ReaderMarginSlot.PAGE_NUMBER,
    val fontSize: Double = 11.5,
    val opacity: Double = 0.55,
    val showHeaderDivider: Boolean = false,
    val chromeStyle: ReaderHeaderFooterStyle = ReaderHeaderFooterStyle.MINIMAL,
    val progressBarStyle: ReaderProgressBarStyle = ReaderProgressBarStyle.HAIRLINE,
    val layoutMode: ReaderMarginLayoutMode = ReaderMarginLayoutMode.CLASSIC_GRID,
    val freeWidgets: List<ReaderFreeMarginWidget> = emptyList(),
    val firstPageWidgets: List<ReaderFreeMarginWidget> = emptyList(),
    val useSeparateFirstPageLayout: Boolean = false,
    val headerHeight: Double = 28.0,
    val footerHeight: Double = 26.0,
    val progressBarHeight: Double = 2.0,
    val progressBarCornerRadius: Double = 1.0,
    val progressBarWidthRatio: Double = 1.0,
    val progressBarFillColorHex: String? = null,
    val progressBarTrackColorHex: String? = null
) {
    val resolvedProgressBarHeight: Float
        get() {
            val clamped = progressBarHeight.coerceIn(1.0, 8.0).toFloat()
            if (abs(progressBarHeight - 2.0) > 0.05) return clamped
            return when (progressBarStyle) {
                ReaderProgressBarStyle.HAIRLINE -> 2.0f
                ReaderProgressBarStyle.CHAPTER_TICKS -> 3.0f
                ReaderProgressBarStyle.GLOW_CAPSULE -> 4.0f
                ReaderProgressBarStyle.HIDDEN -> 0f
            }
        }

    val resolvedProgressBarCornerRadius: Float
        get() {
            val h = resolvedProgressBarHeight
            if (progressBarStyle == ReaderProgressBarStyle.GLOW_CAPSULE) return h * 0.5f
            return minOf(progressBarCornerRadius.coerceIn(0.0, 4.0).toFloat(), h * 0.5f)
        }

    fun activeFreeWidgets(isChapterFirstPage: Boolean): List<ReaderFreeMarginWidget> {
        if (isChapterFirstPage && useSeparateFirstPageLayout) {
            return firstPageWidgets.ifEmpty { seededFirstPageWidgetsFromClassic() }
        }
        return freeWidgets.ifEmpty { seededFreeWidgetsFromClassic() }
    }

    fun seededFreeWidgetsFromClassic(): List<ReaderFreeMarginWidget> {
        val mappings = listOf(
            Triple(headerLeft, 0.0 to 0.0, ReaderMarginHorizontalAnchor.LEADING),
            Triple(headerCenter, 0.5 to 0.0, ReaderMarginHorizontalAnchor.CENTER),
            Triple(headerRight, 1.0 to 0.0, ReaderMarginHorizontalAnchor.TRAILING),
            Triple(footerLeft, 0.0 to 0.985, ReaderMarginHorizontalAnchor.LEADING),
            Triple(footerCenter, 0.5 to 0.985, ReaderMarginHorizontalAnchor.CENTER),
            Triple(footerRight, 1.0 to 0.985, ReaderMarginHorizontalAnchor.TRAILING)
        )
        val result = mutableListOf<ReaderFreeMarginWidget>()
        for ((slot, xy, anchor) in mappings) {
            val kind = ReaderFreeWidgetKind.fromSlot(slot)
            if (kind != null) {
                result.add(ReaderFreeMarginWidget(kind = kind, xRatio = xy.first, yRatio = xy.second, anchor = anchor))
            }
        }
        if (progressBarStyle != ReaderProgressBarStyle.HIDDEN) {
            result.add(
                ReaderFreeMarginWidget(
                    kind = ReaderFreeWidgetKind.PROGRESS_BAR,
                    xRatio = 0.5,
                    yRatio = 1.0,
                    anchor = ReaderMarginHorizontalAnchor.CENTER,
                    widthRatio = 1.0
                )
            )
        }
        return result
    }

    fun seededFirstPageWidgetsFromClassic(): List<ReaderFreeMarginWidget> =
        seededFreeWidgetsFromClassic().filterNot {
            it.yRatio < 0.1 && (it.kind == ReaderFreeWidgetKind.CHAPTER_TITLE || it.kind == ReaderFreeWidgetKind.CHAPTER_TITLE_SHORT)
        }

    fun normalized(): ReaderHeaderFooterConfig {
        val hydratedFree = if (layoutMode == ReaderMarginLayoutMode.FREE_CANVAS && freeWidgets.isEmpty()) {
            seededFreeWidgetsFromClassic()
        } else {
            freeWidgets
        }
        val hydratedFirstPage = if (layoutMode == ReaderMarginLayoutMode.FREE_CANVAS &&
            useSeparateFirstPageLayout &&
            firstPageWidgets.isEmpty()
        ) {
            seededFirstPageWidgetsFromClassic()
        } else {
            firstPageWidgets
        }
        return copy(
            fontSize = fontSize.finiteOr(11.5).coerceIn(6.0, 24.0),
            opacity = opacity.finiteOr(0.55).coerceIn(0.0, 1.0),
            freeWidgets = hydratedFree.map { it.normalized() },
            firstPageWidgets = hydratedFirstPage.map { it.normalized() },
            headerHeight = headerHeight.finiteOr(28.0).coerceIn(14.0, 72.0),
            footerHeight = footerHeight.finiteOr(26.0).coerceIn(14.0, 72.0),
            progressBarHeight = progressBarHeight.finiteOr(2.0).coerceIn(1.0, 8.0),
            progressBarCornerRadius = progressBarCornerRadius.finiteOr(1.0).coerceIn(0.0, 4.0),
            progressBarWidthRatio = progressBarWidthRatio.finiteOr(1.0).coerceIn(0.2, 1.0)
        )
    }

    companion object {
        val DEFAULT = ReaderHeaderFooterConfig()
    }
}

// MARK: - Typography Preset, Icon Override, Surface Tokens, Book Detail

@Serializable
data class ThemeTypographyPreset(
    /** Null means "preserve the user's current reading font & custom font" (matching iOS commit `d303667`). */
    val fontFamily: ReaderFontFamily? = null,
    val customFontPostScriptName: String? = null,
    val fontSize: Double = 19.0,
    val lineSpacing: Double = 10.0,
    val paragraphSpacing: Double = 14.0,
    val horizontalMargin: Double = 22.0,
    val leftMargin: Double? = null,
    val rightMargin: Double? = null,
    val firstLineIndentEnabled: Boolean = true,
    val letterSpacing: Double = 0.4,
    val verticalMarginTop: Double = 14.0,
    val verticalMarginBottom: Double = 14.0,
    val textAlignment: ReaderTextAlignmentMode = ReaderTextAlignmentMode.JUSTIFIED
) {
    val resolvedLeftMargin: Double get() = leftMargin ?: horizontalMargin
    val resolvedRightMargin: Double get() = rightMargin ?: horizontalMargin

    /**
     * Resolves the effective reading font when applying this theme preset:
     * when [fontFamily] is null and [customFontPostScriptName] is blank, preserves the user's
     * currently active [currentFamily] and [currentCustomFont] (commit `d303667`).
     */
    fun resolveFontChoice(
        currentFamily: ReaderFontFamily,
        currentCustomFont: String?
    ): Pair<ReaderFontFamily, String?> {
        val explicitCustom = customFontPostScriptName?.trim()?.takeIf { it.isNotEmpty() }
        if (explicitCustom != null) {
            return (fontFamily ?: currentFamily) to explicitCustom
        }
        val explicitFamily = fontFamily ?: return currentFamily to currentCustomFont
        return explicitFamily to null
    }

    fun normalized(): ThemeTypographyPreset = copy(
        customFontPostScriptName = customFontPostScriptName?.trim()?.takeIf { it.isNotEmpty() },
        fontSize = fontSize.finiteOr(19.0).coerceIn(12.0, 40.0),
        lineSpacing = lineSpacing.finiteOr(10.0).coerceIn(0.0, 40.0),
        paragraphSpacing = paragraphSpacing.finiteOr(14.0).coerceIn(0.0, 60.0),
        horizontalMargin = horizontalMargin.finiteOr(22.0).coerceIn(8.0, 100.0),
        leftMargin = leftMargin?.takeIf { it.isFinite() }?.coerceIn(8.0, 100.0),
        rightMargin = rightMargin?.takeIf { it.isFinite() }?.coerceIn(8.0, 100.0),
        letterSpacing = letterSpacing.finiteOr(0.4).coerceIn(-1.0, 8.0),
        verticalMarginTop = verticalMarginTop.finiteOr(14.0).coerceIn(0.0, 64.0),
        verticalMarginBottom = verticalMarginBottom.finiteOr(14.0).coerceIn(0.0, 64.0)
    )
}

@Serializable
data class ThemeRemoteSourceMetadata(
    val catalogBaseUrl: String,
    val remoteId: String,
    val installedRevision: Int = 1,
    val installedSha256: String = "",
    val author: String = "",
    val changelog: String = "",
    val hasLocalEdits: Boolean = false
)

@Serializable
data class ThemeIconOverride(
    val symbolName: String? = null,
    val imageFilename: String? = null,
    val selectedImageFilename: String? = null,
    val darkImageFilename: String? = null,
    val darkSelectedImageFilename: String? = null,
    val useOriginalColors: Boolean = false
) {
    fun resolvedImageFilename(isDark: Boolean, isSelected: Boolean): String? {
        fun nonEmpty(s: String?): String? = s?.takeIf { it.isNotEmpty() }
        return when {
            isDark && isSelected -> nonEmpty(darkSelectedImageFilename)
                ?: nonEmpty(darkImageFilename)
                ?: nonEmpty(selectedImageFilename)
                ?: nonEmpty(imageFilename)
            isDark -> nonEmpty(darkImageFilename) ?: nonEmpty(imageFilename)
            isSelected -> nonEmpty(selectedImageFilename) ?: nonEmpty(imageFilename)
            else -> nonEmpty(imageFilename)
        }
    }

    val allImageFilenames: List<String>
        get() = listOfNotNull(
            imageFilename,
            selectedImageFilename,
            darkImageFilename,
            darkSelectedImageFilename
        ).filter { it.isNotEmpty() }

    val hasAnyImage: Boolean get() = allImageFilenames.isNotEmpty()
}

@Serializable
data class ThemeDayNightValue<T>(
    val light: T,
    val dark: T
) {
    fun resolved(isDark: Boolean): T = if (isDark) dark else light

    companion object {
        fun <T> uniform(value: T): ThemeDayNightValue<T> = ThemeDayNightValue(value, value)
    }
}

@Serializable
data class ThemeSurfaceTokens(
    val canvasTint: ThemeDayNightValue<String?>? = null,
    val glassTint: ThemeDayNightValue<String?>? = null,
    val cardSurface: ThemeDayNightValue<String?>? = null,
    val cardBorder: ThemeDayNightValue<String?>? = null,
    val specularHighlightEnabled: Boolean = true,
    val specularRimIntensity: Double = 0.28
) {
    fun normalized(): ThemeSurfaceTokens = copy(
        specularRimIntensity = specularRimIntensity.finiteOr(0.28).coerceIn(0.0, 1.0)
    )

    companion object {
        val DEFAULT = ThemeSurfaceTokens()

        fun resolved(pack: ThemePack): ThemeSurfaceTokens {
            val explicit = pack.surfaceTokens
            val chrome = pack.chrome
            return ThemeSurfaceTokens(
                canvasTint = explicit?.canvasTint ?: ThemeDayNightValue(chrome.canvasTintHex, chrome.darkCanvasTintHex),
                glassTint = explicit?.glassTint ?: ThemeDayNightValue(chrome.glassTintHex, chrome.darkGlassTintHex),
                cardSurface = explicit?.cardSurface ?: ThemeDayNightValue(chrome.cardSurfaceHex, chrome.darkCardSurfaceHex),
                cardBorder = explicit?.cardBorder ?: ThemeDayNightValue(chrome.cardBorderHex, chrome.darkCardBorderHex),
                specularHighlightEnabled = explicit?.specularHighlightEnabled ?: true,
                specularRimIntensity = (explicit?.specularRimIntensity ?: 0.28).finiteOr(0.28).coerceIn(0.0, 1.0)
            )
        }
    }
}

@Serializable
data class BookDetailThemeConfig(
    val layoutStyle: BookDetailLayoutStyle = BookDetailLayoutStyle.BENTO,
    val autoPreloadTOC: Boolean = true,
    val enableAICharacters: Boolean = true,
    val showWordCount: Boolean = true,
    val showChapterCount: Boolean = true,
    val showSourceCount: Boolean = true,
    val showStatus: Boolean = true,
    val showTags: Boolean = true,
    val showTOC: Boolean = true,
    val showComments: Boolean = true,
    val showIntro: Boolean = true,
    val showSources: Boolean = true,
    val introLineLimit: Int = DEFAULT_INTRO_LINE_LIMIT,
    val tocPreviewCount: Int = DEFAULT_TOC_PREVIEW_COUNT,
    val customCSS: String? = null,
    val htmlTemplate: String? = null,
    val htmlHeight: Double = DEFAULT_HTML_HEIGHT
) {
    val hasHTMLTemplate: Boolean get() = !htmlTemplate.isNullOrBlank()
    val hasCustomCSS: Boolean get() = !customCSS.isNullOrBlank()

    fun normalized(): BookDetailThemeConfig = copy(
        introLineLimit = introLineLimit.coerceIn(2, 12),
        tocPreviewCount = tocPreviewCount.coerceIn(0, 8),
        htmlHeight = htmlHeight.finiteOr(DEFAULT_HTML_HEIGHT).coerceIn(96.0, 520.0)
    )

    companion object {
        const val DEFAULT_INTRO_LINE_LIMIT = 4
        const val DEFAULT_TOC_PREVIEW_COUNT = 3
        const val DEFAULT_HTML_HEIGHT = 220.0
        val DEFAULT = BookDetailThemeConfig()
    }
}

internal fun Double.finiteOr(fallback: Double): Double = if (this.isFinite()) this else fallback
