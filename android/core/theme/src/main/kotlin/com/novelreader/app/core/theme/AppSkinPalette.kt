package com.novelreader.app.core.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min

/**
 * Precomputed card-surface visual properties matching iOS `CompiledCardSurfaceStyle`.
 * Eliminates per-frame CSS parsing and hex color conversion during scrolling.
 */
@Immutable
data class CompiledCardSurfaceStyle(
    val sourceConfig: SettingsCardThemeConfig = SettingsCardThemeConfig.DEFAULT,
    val cssBorderRadius: Dp? = null,
    val customTintColor: Color? = null,
    val resolvedBorderColor: Color,
    val resolvedBorderWidth: Dp,
    val effectiveOpacity: Float,
    val hasVisualCustomization: Boolean,
    val decorationSVG: String? = null,
    val decorationPosition: SettingsCardDecorationPosition = SettingsCardDecorationPosition.TOP_TRAILING,
    val ornamentDisplayMode: SettingsCardOrnamentDisplayMode = SettingsCardOrnamentDisplayMode.CORNER_PERCH,
    val ornamentCSSBlock: CSSStyleBlock? = null,
    val iconBadgeCSSBlock: CSSStyleBlock? = null,
    val resolvedAccentColor: Color,
    val resolvedInkColor: Color,
    val resolvedSecondaryInkColor: Color,
    val resolvedPaperColor: Color,
    val backgroundImageFilename: String? = null,
    val backgroundImageOpacity: Float = 0.24f,
    val nineSlice: CardNineSliceConfig? = null,
    val specularHighlightEnabled: Boolean = true,
    val specularRimIntensity: Float = 0.28f
) {
    companion object {
        fun compile(
            settingsCard: SettingsCardThemeConfig,
            isDarkAppearance: Boolean,
            accent: Color,
            inkPrimary: Color,
            inkSecondary: Color,
            cardSurface: Color,
            cardBorder: Color,
            cardBorderWidth: Dp,
            cardOpacity: Float,
            specularHighlightEnabled: Boolean = true,
            specularRimIntensity: Float = 0.28f
        ): CompiledCardSurfaceStyle {
            val cssBlock = ReaderCSSStyleSheet.resolveCardBox(settingsCard.customCSS, isDarkAppearance)
            val ornamentCSSBlock = ReaderCSSStyleSheet.resolveCardOrnament(
                css = settingsCard.ornamentCSS,
                fallbackCardCSS = settingsCard.customCSS,
                isDark = isDarkAppearance
            )
            val iconBadgeCSSBlock = ReaderCSSStyleSheet.resolveIconBadge(
                css = settingsCard.iconBadgeCSS,
                fallbackCardCSS = settingsCard.customCSS,
                isDark = isDarkAppearance
            )
            val cssBorderRadius = cssBlock?.borderRadius?.coerceIn(4f, 32f)?.dp
            val effectiveOpacity = (cardOpacity * settingsCard.cardOpacity.toFloat()).coerceIn(0f, 1f)

            val customTintColor = ThemeColorUtils.parseHexColor(settingsCard.cardTintHex)
                ?: cssBlock?.backgroundColor?.resolveColor(accent, inkPrimary, inkSecondary, cardSurface)

            val resolvedBorderColor = ThemeColorUtils.parseHexColor(settingsCard.borderColorHex)
                ?: cssBlock?.borders?.top?.color?.resolveColor(accent, inkPrimary, inkSecondary, cardSurface)
                ?: cardBorder

            val resolvedBorderWidth = when {
                (cssBlock?.borders?.top?.width ?: 0f) > 0f -> min(cssBlock!!.borders.top.width, 3.0f).dp
                settingsCard.borderColorHex != null || abs(settingsCard.borderWidth - 0.8) > 0.05 -> settingsCard.borderWidth.toFloat().dp
                else -> cardBorderWidth
            }

            val cleanedSVG = settingsCard.decorationSVG?.trim()?.takeIf { it.isNotEmpty() }

            return CompiledCardSurfaceStyle(
                sourceConfig = settingsCard,
                cssBorderRadius = cssBorderRadius,
                customTintColor = customTintColor,
                resolvedBorderColor = resolvedBorderColor,
                resolvedBorderWidth = resolvedBorderWidth,
                effectiveOpacity = effectiveOpacity,
                hasVisualCustomization = settingsCard.hasVisualCustomization,
                decorationSVG = cleanedSVG,
                decorationPosition = settingsCard.decorationPosition,
                ornamentDisplayMode = settingsCard.ornamentDisplayMode,
                ornamentCSSBlock = ornamentCSSBlock,
                iconBadgeCSSBlock = iconBadgeCSSBlock,
                resolvedAccentColor = accent,
                resolvedInkColor = inkPrimary,
                resolvedSecondaryInkColor = inkSecondary,
                resolvedPaperColor = cardSurface,
                backgroundImageFilename = settingsCard.backgroundImageFilename,
                backgroundImageOpacity = settingsCard.backgroundImageOpacity.toFloat(),
                nineSlice = settingsCard.nineSlice,
                specularHighlightEnabled = specularHighlightEnabled,
                specularRimIntensity = specularRimIntensity.coerceIn(0f, 1f)
            )
        }
    }
}

/**
 * Semantic visual tokens for all app chrome (Bookshelf, Discover, Settings, Journal, Reader HUD).
 * 1:1 port of iOS `AppSkinPalette` (`NovelReader/Theme/AppSkin.swift`).
 * All colors in UI components outside `core/theme` MUST read from this palette via [LocalAppSkinPalette].
 */
@Immutable
data class AppSkinPalette(
    val canvasTop: Color,
    val canvasBottom: Color,
    val cardSurface: Color,
    val cardElevated: Color,
    val cardBorder: Color,
    val cardBorderWidth: Dp = 0.5.dp,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val accent: Color,
    val primaryButtonBg: Color,
    val primaryButtonFg: Color,
    val shelfTop: Color,
    val shelfBottom: Color,
    val shelfShadow: Color,
    val cardCornerRadius: Dp = 20.dp,
    val cardOpacity: Float = 1.0f,
    val backgroundImageFilename: String? = null,
    val darkBackgroundImageFilename: String? = null,
    val backgroundBlur: Dp = 0.dp,
    val backgroundOverlayOpacity: Float = 0.65f,
    val glassMaterialStyle: GlassMaterialStyle = GlassMaterialStyle.CLEAR,
    val glassTintColor: Color? = null,
    val glassTintOpacity: Float = 0.0f,
    val titleFontStyle: ThemeTitleFontStyle = ThemeTitleFontStyle.SYSTEM_MODERN,
    val listDensity: ThemeListDensity = ThemeListDensity.STANDARD,
    val isDarkAppearance: Boolean = false,
    val skinKind: AppSkinKind = AppSkinKind.PURE_GLASS,
    val compiledCardStyle: CompiledCardSurfaceStyle? = null
) {
    val settingsCard: SettingsCardThemeConfig
        get() = compiledCardStyle?.sourceConfig ?: SettingsCardThemeConfig.DEFAULT

    val specularHighlightEnabled: Boolean
        get() = compiledCardStyle?.specularHighlightEnabled ?: true

    val specularRimIntensity: Float
        get() = compiledCardStyle?.specularRimIntensity ?: 0.28f

    val settingsTitleColor: Color
        get() = ThemeColorUtils.parseHexColor(settingsCard.titleColorHex) ?: inkPrimary

    val settingsSubtitleColor: Color
        get() = ThemeColorUtils.parseHexColor(settingsCard.subtitleColorHex) ?: inkSecondary

    val resolvedBackgroundImageFilename: String?
        get() = when {
            isDarkAppearance && !darkBackgroundImageFilename.isNullOrEmpty() -> darkBackgroundImageFilename
            !backgroundImageFilename.isNullOrEmpty() -> backgroundImageFilename
            else -> null
        }

    val hasCustomWallpaper: Boolean
        get() = resolvedBackgroundImageFilename != null

    val groupedCanvas: Color
        get() = when {
            isDarkAppearance -> canvasTop
            skinKind == AppSkinKind.PURE_GLASS -> Color(0.949f, 0.949f, 0.969f)
            else -> canvasBottom
        }

    val destructiveInk: Color
        get() = if (isDarkAppearance) {
            Color(1.0f, 0.41f, 0.43f)
        } else {
            Color(0.85f, 0.17f, 0.20f)
        }

    val usesLiquidGlassChrome: Boolean get() = true

    /**
     * Proportionally scales any card's design [base] corner radius according to global [cardCornerRadius]
     * (default 20dp -> 1.0x), clamped to `4.dp..28.dp`, matching iOS `AppSkinPalette.scaledCornerRadius(base:)`.
     */
    fun scaledCornerRadius(base: Dp): Dp {
        val scale = cardCornerRadius.value / 20.0f
        return (base.value * scale).coerceIn(4f, 28f).dp
    }

    /** Video/media player contrast tokens independent of light/dark chrome. */
    @Immutable
    data class MediaColors(
        val canvas: Color = Color.Black,
        val ink: Color = Color.White,
        val scrim: Color = Color.Black,
        val controlSurface: Color = Color.White
    )

    @Immutable
    data class CoverClothPalette(
        val top: Color,
        val bottom: Color,
        val accent: Color
    )

    /** Physical book cover materials matching iOS `AppSkinPalette.CoverColors` 1:1. */
    @Immutable
    class CoverColors {
        val pageNear = Color(0.93f, 0.90f, 0.84f)
        val pageMiddle = Color(0.84f, 0.80f, 0.73f)
        val pageFar = Color(0.92f, 0.89f, 0.83f)
        val thumbnailPageFar = Color(0.83f, 0.79f, 0.72f)
        val shade = Color.Black
        val highlight = Color.White
        val shadow = Color(0.10f, 0.12f, 0.16f)
        val threadTop = Color(0.14f, 0.22f, 0.34f)
        val threadBottom = Color(0.09f, 0.14f, 0.23f)
        val threadPaper = Color(0.965f, 0.94f, 0.88f)
        val threadInk = Color(0.17f, 0.14f, 0.11f)
        val modernPaper = Color(0.965f, 0.97f, 0.98f)
        val modernInk = Color(0.12f, 0.13f, 0.16f)
        val modernMuted = Color(0.42f, 0.44f, 0.48f)
        val sealInk = Color(0.99f, 0.96f, 0.92f)
        val sealFill = Color(0.72f, 0.23f, 0.17f)
        val bandInk = Color(0.18f, 0.20f, 0.24f)
        val bandMuted = Color(0.42f, 0.45f, 0.50f)
        val bandPaper = Color(0.97f, 0.975f, 0.985f)
        val titleInk = Color(0.98f, 0.985f, 0.995f)
        val thumbnailTitleInk = Color(0.97f, 0.975f, 0.99f)
        val updateBadge = Color(0.95f, 0.26f, 0.28f)

        private val clothPalettes = listOf(
            CoverClothPalette(Color(0.18f, 0.27f, 0.39f), Color(0.11f, 0.17f, 0.27f), Color(0.22f, 0.60f, 0.96f)),
            CoverClothPalette(Color(0.15f, 0.31f, 0.29f), Color(0.09f, 0.20f, 0.19f), Color(0.24f, 0.72f, 0.64f)),
            CoverClothPalette(Color(0.44f, 0.27f, 0.22f), Color(0.28f, 0.16f, 0.13f), Color(0.88f, 0.52f, 0.30f)),
            CoverClothPalette(Color(0.28f, 0.25f, 0.42f), Color(0.17f, 0.14f, 0.28f), Color(0.58f, 0.50f, 0.88f)),
            CoverClothPalette(Color(0.32f, 0.33f, 0.36f), Color(0.18f, 0.19f, 0.22f), Color(0.60f, 0.68f, 0.78f)),
            CoverClothPalette(Color(0.20f, 0.30f, 0.26f), Color(0.12f, 0.19f, 0.16f), Color(0.46f, 0.72f, 0.56f))
        )

        private val thumbnailClothPalettes = listOf(
            Color(0.20f, 0.29f, 0.40f) to Color(0.10f, 0.16f, 0.25f),
            Color(0.17f, 0.32f, 0.29f) to Color(0.09f, 0.19f, 0.17f),
            Color(0.46f, 0.24f, 0.20f) to Color(0.26f, 0.12f, 0.10f),
            Color(0.30f, 0.24f, 0.42f) to Color(0.17f, 0.13f, 0.26f),
            Color(0.28f, 0.30f, 0.34f) to Color(0.15f, 0.16f, 0.19f)
        )

        fun cloth(seed: String): CoverClothPalette =
            clothPalettes[indexFor(seed, clothPalettes.size)]

        fun thumbnailCloth(seed: String): Pair<Color, Color> =
            thumbnailClothPalettes[indexFor(seed, thumbnailClothPalettes.size)]

        /** Matches iOS `CoverColors.index(for:count:)` signed 64-bit djb2 hash + magnitude modulo. */
        private fun indexFor(seed: String, count: Int): Int {
            var hash = 5381L
            for (byte in seed.encodeToByteArray()) {
                hash = ((hash shl 5) + hash) + (byte.toInt() and 0xFF)
            }
            val mag: ULong = if (hash == Long.MIN_VALUE) {
                Long.MIN_VALUE.toULong()
            } else {
                kotlin.math.abs(hash).toULong()
            }
            return (mag % count.toULong()).toInt()
        }
    }

    @Immutable
    data class QuotePaperColors(
        val paper: Color,
        val ink: Color,
        val accent: Color
    ) {
        companion object {
            val WarmLinen = QuotePaperColors(Color(0.98f, 0.98f, 0.99f), Color(0.10f, 0.11f, 0.13f), Color(0.0f, 0.478f, 1.0f))
            val Parchment = QuotePaperColors(Color(0.965f, 0.945f, 0.90f), Color(0.18f, 0.14f, 0.10f), Color(0.72f, 0.28f, 0.20f))
            val Celadon = QuotePaperColors(Color(0.92f, 0.96f, 0.94f), Color(0.10f, 0.18f, 0.15f), Color(0.05f, 0.58f, 0.53f))
            val WalnutNight = QuotePaperColors(Color(0.07f, 0.08f, 0.10f), Color(0.93f, 0.94f, 0.96f), Color(0.22f, 0.74f, 0.97f))
        }
    }

    @Immutable
    data class ThemeSwatchColors(
        val canvasTop: Color,
        val cardSurface: Color,
        val accent: Color,
        val inkPrimary: Color,
        val inkSecondary: Color,
        val inkMuted: Color,
        val cardBorder: Color,
        val paperBackground: Color,
        val paperInk: Color
    )

    companion object {
        val media = MediaColors()
        val covers = CoverColors()

        /** Ultra-lightweight O(1) color-only swatch resolver for theme thumbnail grids. */
        fun lightweightSwatchColors(pack: ThemePack, isDark: Boolean): ThemeSwatchColors {
            val base = forSkin(pack.baseSkin, isDark)
            val accentHex = if (isDark) (pack.chrome.darkAccentHex ?: pack.chrome.accentHex) else pack.chrome.accentHex
            val accent = ThemeColorUtils.parseHexColor(accentHex) ?: base.accent

            val canvasHex = if (isDark) pack.chrome.darkCanvasTintHex else pack.chrome.canvasTintHex
            val canvasColor = ThemeColorUtils.parseHexColor(canvasHex)
            val canvasTop = canvasColor ?: base.canvasTop

            val cardHex = if (isDark) pack.chrome.darkCardSurfaceHex else pack.chrome.cardSurfaceHex
            val cardSurface = ThemeColorUtils.parseHexColor(cardHex)
                ?: canvasColor?.let { ThemeColorUtils.blend(it, Color.White, if (isDark) 0.08f else 0.72f) }
                ?: base.cardSurface

            val borderHex = if (isDark) pack.chrome.darkCardBorderHex else pack.chrome.cardBorderHex
            val cardBorder = ThemeColorUtils.parseHexColor(borderHex) ?: base.cardBorder

            val inkHex = if (isDark) pack.chrome.darkInkPrimaryHex else pack.chrome.inkPrimaryHex
            val customInk = ThemeColorUtils.parseHexColor(inkHex)
            val inkPrimary = customInk ?: base.inkPrimary
            val inkSecondary = customInk?.copy(alpha = 0.68f) ?: base.inkSecondary
            val inkMuted = customInk?.copy(alpha = 0.50f) ?: base.inkMuted

            val paperPair = pack.readerPaper.resolvedPaperHexPair(isDark)
            val paperBackground = paperPair?.let { ThemeColorUtils.parseHexColor(it.backgroundHex) } ?: cardSurface
            val paperInk = paperPair?.let { ThemeColorUtils.parseHexColor(it.textHex) } ?: inkPrimary

            return ThemeSwatchColors(
                canvasTop = canvasTop,
                cardSurface = cardSurface,
                accent = accent,
                inkPrimary = inkPrimary,
                inkSecondary = inkSecondary,
                inkMuted = inkMuted,
                cardBorder = cardBorder,
                paperBackground = paperBackground,
                paperInk = paperInk
            )
        }

        /** Resolves a complete [AppSkinPalette] from a [ThemePack] and appearance mode (1:1 with iOS). */
        fun forPack(pack: ThemePack, isDark: Boolean): AppSkinPalette {
            val base = forSkin(pack.baseSkin, isDark)

            val resolvedAccent = if (isDark) {
                ThemeColorUtils.parseHexColor(pack.chrome.darkAccentHex)
                    ?: ThemeColorUtils.parseHexColor(pack.chrome.accentHex)?.let(ThemeColorUtils::harmonizeAccentForDarkMode)
            } else {
                ThemeColorUtils.parseHexColor(pack.chrome.accentHex)
            }

            val resolvedCanvas = if (isDark) {
                ThemeColorUtils.parseHexColor(pack.chrome.darkCanvasTintHex)
                    ?: ThemeColorUtils.parseHexColor(pack.chrome.canvasTintHex)?.let(ThemeColorUtils::harmonizeCanvasForDarkMode)
            } else {
                ThemeColorUtils.parseHexColor(pack.chrome.canvasTintHex)
            }

            val resolvedGlassTint = if (isDark) {
                ThemeColorUtils.parseHexColor(pack.chrome.darkGlassTintHex)
                    ?: ThemeColorUtils.parseHexColor(pack.chrome.glassTintHex)?.let(ThemeColorUtils::harmonizeAccentForDarkMode)
            } else {
                ThemeColorUtils.parseHexColor(pack.chrome.glassTintHex)
            }

            val resolvedCanvasBottom = resolvedCanvas?.let { c ->
                val shade = if (isDark) Color.Black else Color(0.90f, 0.91f, 0.94f)
                ThemeColorUtils.blend(c, shade, if (isDark) 0.16f else 0.25f)
            }

            val resolvedCustomCard = if (isDark) {
                ThemeColorUtils.parseHexColor(pack.chrome.darkCardSurfaceHex)
            } else {
                ThemeColorUtils.parseHexColor(pack.chrome.cardSurfaceHex)
            }

            val resolvedCardSurface = resolvedCustomCard
                ?: resolvedCanvas?.let { ThemeColorUtils.blend(it, Color.White, if (isDark) 0.08f else 0.72f) }
                ?: base.cardSurface

            val resolvedCardElevated = when {
                resolvedCustomCard != null -> {
                    val target = if (isDark) Color.White else Color(0.88f, 0.89f, 0.92f)
                    ThemeColorUtils.blend(resolvedCustomCard, target, if (isDark) 0.12f else 0.18f)
                }
                resolvedCanvas != null -> {
                    val target = if (isDark) Color.White else Color(0.88f, 0.89f, 0.92f)
                    ThemeColorUtils.blend(resolvedCanvas, target, if (isDark) 0.14f else 0.24f)
                }
                else -> base.cardElevated
            }

            val resolvedCardBorder = if (isDark) {
                ThemeColorUtils.parseHexColor(pack.chrome.darkCardBorderHex) ?: base.cardBorder
            } else {
                ThemeColorUtils.parseHexColor(pack.chrome.cardBorderHex) ?: base.cardBorder
            }

            val resolvedButtonFg = resolvedAccent?.let { acc ->
                if (ThemeColorUtils.isPerceivedDark(acc)) Color.White else Color(0.07f, 0.07f, 0.08f)
            } ?: base.primaryButtonFg

            val resolvedCustomInk = if (isDark) {
                ThemeColorUtils.parseHexColor(pack.chrome.darkInkPrimaryHex)
            } else {
                ThemeColorUtils.parseHexColor(pack.chrome.inkPrimaryHex)
            }

            val hasWallpaper = pack.chrome.resolvedBackgroundImageFilename(isDark) != null
            val resolvedInkPrimary = resolvedCustomInk ?: base.inkPrimary
            val resolvedInkSecondary = when {
                resolvedCustomInk != null -> resolvedCustomInk.copy(alpha = if (hasWallpaper && isDark) 0.86f else 0.68f)
                hasWallpaper && isDark -> Color.White.copy(alpha = 0.86f)
                else -> base.inkSecondary
            }
            val resolvedInkMuted = when {
                resolvedCustomInk != null -> resolvedCustomInk.copy(alpha = if (hasWallpaper && isDark) 0.70f else 0.50f)
                hasWallpaper && isDark -> Color.White.copy(alpha = 0.70f)
                else -> base.inkMuted
            }

            val surfaceTokens = pack.resolvedSurfaceTokens
            val finalAccent = resolvedAccent ?: base.accent
            val finalCardOpacity = pack.chrome.cardOpacity.coerceIn(0.0, 1.0).toFloat()

            val compiledCard = CompiledCardSurfaceStyle.compile(
                settingsCard = pack.chrome.settingsCard,
                isDarkAppearance = isDark,
                accent = finalAccent,
                inkPrimary = resolvedInkPrimary,
                inkSecondary = resolvedInkSecondary,
                cardSurface = resolvedCardSurface,
                cardBorder = resolvedCardBorder,
                cardBorderWidth = base.cardBorderWidth,
                cardOpacity = finalCardOpacity,
                specularHighlightEnabled = surfaceTokens.specularHighlightEnabled,
                specularRimIntensity = surfaceTokens.specularRimIntensity.toFloat()
            )

            return AppSkinPalette(
                canvasTop = resolvedCanvas ?: base.canvasTop,
                canvasBottom = resolvedCanvasBottom ?: base.canvasBottom,
                cardSurface = resolvedCardSurface,
                cardElevated = resolvedCardElevated,
                cardBorder = resolvedCardBorder,
                cardBorderWidth = base.cardBorderWidth,
                inkPrimary = resolvedInkPrimary,
                inkSecondary = resolvedInkSecondary,
                inkMuted = resolvedInkMuted,
                accent = finalAccent,
                primaryButtonBg = finalAccent,
                primaryButtonFg = resolvedButtonFg,
                shelfTop = base.shelfTop,
                shelfBottom = base.shelfBottom,
                shelfShadow = base.shelfShadow,
                cardCornerRadius = pack.chrome.cardCornerRadius.coerceIn(8.0, 30.0).toFloat().dp,
                cardOpacity = finalCardOpacity,
                backgroundImageFilename = pack.chrome.backgroundImageFilename,
                darkBackgroundImageFilename = pack.chrome.darkBackgroundImageFilename,
                backgroundBlur = pack.chrome.backgroundBlur.coerceIn(0.0, 32.0).toFloat().dp,
                backgroundOverlayOpacity = pack.chrome.backgroundOverlayOpacity.coerceIn(0.0, 0.95).toFloat(),
                glassMaterialStyle = pack.chrome.glassStyle,
                glassTintColor = resolvedGlassTint,
                glassTintOpacity = pack.chrome.glassTintOpacity.coerceIn(0.0, 0.45).toFloat(),
                titleFontStyle = pack.chrome.titleFontStyle,
                listDensity = pack.chrome.listDensity,
                isDarkAppearance = isDark,
                skinKind = pack.baseSkin,
                compiledCardStyle = compiledCard
            )
        }

        /** Base skin palettes matching iOS `AppSkinPalette.palette(for:colorScheme:)` 1:1. */
        fun forSkin(skin: AppSkinKind = AppSkinKind.PURE_GLASS, isDark: Boolean): AppSkinPalette = when (skin) {
            AppSkinKind.PURE_GLASS -> if (isDark) {
                AppSkinPalette(
                    canvasTop = Color.Black,
                    canvasBottom = Color.Black,
                    cardSurface = Color(0.11f, 0.11f, 0.118f),
                    cardElevated = Color(0.173f, 0.173f, 0.18f),
                    cardBorder = Color.White.copy(alpha = 0.11f),
                    cardBorderWidth = 0.5.dp,
                    inkPrimary = Color(0.96f, 0.96f, 0.97f),
                    inkSecondary = Color(0.68f, 0.68f, 0.70f),
                    inkMuted = Color(0.56f, 0.56f, 0.58f),
                    accent = Color(0.04f, 0.52f, 1.0f),
                    primaryButtonBg = Color(0.04f, 0.52f, 1.0f),
                    primaryButtonFg = Color.White,
                    shelfTop = Color(0.14f, 0.14f, 0.15f),
                    shelfBottom = Color(0.10f, 0.10f, 0.11f),
                    shelfShadow = Color.Black.copy(alpha = 0.42f),
                    glassMaterialStyle = GlassMaterialStyle.CLEAR,
                    titleFontStyle = ThemeTitleFontStyle.SYSTEM_MODERN,
                    isDarkAppearance = true,
                    skinKind = AppSkinKind.PURE_GLASS
                )
            } else {
                AppSkinPalette(
                    canvasTop = Color.White,
                    canvasBottom = Color(0.949f, 0.949f, 0.969f),
                    cardSurface = Color.White,
                    cardElevated = Color(0.949f, 0.949f, 0.969f),
                    cardBorder = Color.Black.copy(alpha = 0.065f),
                    cardBorderWidth = 0.5.dp,
                    inkPrimary = Color(0.07f, 0.07f, 0.08f),
                    inkSecondary = Color(0.36f, 0.36f, 0.39f),
                    inkMuted = Color(0.55f, 0.55f, 0.58f),
                    accent = Color(0.0f, 0.478f, 1.0f),
                    primaryButtonBg = Color(0.0f, 0.478f, 1.0f),
                    primaryButtonFg = Color.White,
                    shelfTop = Color(0.95f, 0.95f, 0.96f),
                    shelfBottom = Color(0.91f, 0.91f, 0.93f),
                    shelfShadow = Color.Black.copy(alpha = 0.09f),
                    glassMaterialStyle = GlassMaterialStyle.CLEAR,
                    titleFontStyle = ThemeTitleFontStyle.SYSTEM_MODERN,
                    isDarkAppearance = false,
                    skinKind = AppSkinKind.PURE_GLASS
                )
            }

            AppSkinKind.MIST_CELADON -> if (isDark) {
                AppSkinPalette(
                    canvasTop = Color(0.035f, 0.065f, 0.058f),
                    canvasBottom = Color(0.025f, 0.050f, 0.045f),
                    cardSurface = Color(0.085f, 0.125f, 0.115f),
                    cardElevated = Color(0.125f, 0.175f, 0.162f),
                    cardBorder = Color(0.55f, 0.92f, 0.85f).copy(alpha = 0.14f),
                    cardBorderWidth = 0.5.dp,
                    inkPrimary = Color(0.93f, 0.97f, 0.96f),
                    inkSecondary = Color(0.67f, 0.78f, 0.75f),
                    inkMuted = Color(0.50f, 0.62f, 0.59f),
                    accent = Color(0.18f, 0.83f, 0.75f),
                    primaryButtonBg = Color(0.18f, 0.83f, 0.75f),
                    primaryButtonFg = Color(0.04f, 0.12f, 0.10f),
                    shelfTop = Color(0.11f, 0.16f, 0.15f),
                    shelfBottom = Color(0.08f, 0.12f, 0.11f),
                    shelfShadow = Color.Black.copy(alpha = 0.45f),
                    glassMaterialStyle = GlassMaterialStyle.REGULAR,
                    titleFontStyle = ThemeTitleFontStyle.SYSTEM_MODERN,
                    isDarkAppearance = true,
                    skinKind = AppSkinKind.MIST_CELADON
                )
            } else {
                AppSkinPalette(
                    canvasTop = Color(0.965f, 0.985f, 0.978f),
                    canvasBottom = Color(0.925f, 0.960f, 0.948f),
                    cardSurface = Color.White,
                    cardElevated = Color(0.915f, 0.955f, 0.942f),
                    cardBorder = Color(0.05f, 0.35f, 0.30f).copy(alpha = 0.08f),
                    cardBorderWidth = 0.5.dp,
                    inkPrimary = Color(0.07f, 0.14f, 0.12f),
                    inkSecondary = Color(0.28f, 0.40f, 0.37f),
                    inkMuted = Color(0.46f, 0.56f, 0.53f),
                    accent = Color(0.05f, 0.58f, 0.53f),
                    primaryButtonBg = Color(0.05f, 0.58f, 0.53f),
                    primaryButtonFg = Color.White,
                    shelfTop = Color(0.90f, 0.94f, 0.92f),
                    shelfBottom = Color(0.84f, 0.90f, 0.87f),
                    shelfShadow = Color(0.05f, 0.25f, 0.20f).copy(alpha = 0.10f),
                    glassMaterialStyle = GlassMaterialStyle.REGULAR,
                    titleFontStyle = ThemeTitleFontStyle.SYSTEM_MODERN,
                    isDarkAppearance = false,
                    skinKind = AppSkinKind.MIST_CELADON
                )
            }

            AppSkinKind.MIDNIGHT_PRISM -> if (isDark) {
                AppSkinPalette(
                    canvasTop = Color(0.032f, 0.045f, 0.075f),
                    canvasBottom = Color(0.022f, 0.032f, 0.056f),
                    cardSurface = Color(0.082f, 0.105f, 0.155f),
                    cardElevated = Color(0.125f, 0.155f, 0.215f),
                    cardBorder = Color(0.55f, 0.76f, 1.0f).copy(alpha = 0.14f),
                    cardBorderWidth = 0.5.dp,
                    inkPrimary = Color(0.94f, 0.96f, 0.99f),
                    inkSecondary = Color(0.68f, 0.74f, 0.84f),
                    inkMuted = Color(0.52f, 0.58f, 0.68f),
                    accent = Color(0.22f, 0.74f, 0.97f),
                    primaryButtonBg = Color(0.22f, 0.74f, 0.97f),
                    primaryButtonFg = Color(0.03f, 0.08f, 0.14f),
                    shelfTop = Color(0.11f, 0.14f, 0.20f),
                    shelfBottom = Color(0.08f, 0.10f, 0.15f),
                    shelfShadow = Color.Black.copy(alpha = 0.48f),
                    glassMaterialStyle = GlassMaterialStyle.REGULAR,
                    titleFontStyle = ThemeTitleFontStyle.SYSTEM_MODERN,
                    isDarkAppearance = true,
                    skinKind = AppSkinKind.MIDNIGHT_PRISM
                )
            } else {
                AppSkinPalette(
                    canvasTop = Color(0.968f, 0.976f, 0.992f),
                    canvasBottom = Color(0.932f, 0.948f, 0.976f),
                    cardSurface = Color.White,
                    cardElevated = Color(0.925f, 0.942f, 0.972f),
                    cardBorder = Color(0.18f, 0.25f, 0.45f).copy(alpha = 0.08f),
                    cardBorderWidth = 0.5.dp,
                    inkPrimary = Color(0.08f, 0.10f, 0.16f),
                    inkSecondary = Color(0.34f, 0.39f, 0.49f),
                    inkMuted = Color(0.50f, 0.55f, 0.65f),
                    accent = Color(0.31f, 0.275f, 0.898f),
                    primaryButtonBg = Color(0.31f, 0.275f, 0.898f),
                    primaryButtonFg = Color.White,
                    shelfTop = Color(0.91f, 0.93f, 0.97f),
                    shelfBottom = Color(0.86f, 0.89f, 0.95f),
                    shelfShadow = Color(0.10f, 0.16f, 0.32f).copy(alpha = 0.10f),
                    glassMaterialStyle = GlassMaterialStyle.REGULAR,
                    titleFontStyle = ThemeTitleFontStyle.SYSTEM_MODERN,
                    isDarkAppearance = false,
                    skinKind = AppSkinKind.MIDNIGHT_PRISM
                )
            }
        }
    }
}

@Immutable
data class CompiledThemeAppearance(
    val isDark: Boolean,
    val palette: AppSkinPalette,
    val readerCSS: ResolvedReaderCSS,
    val cardSurface: CompiledCardSurfaceStyle
)

/**
 * Immutable compiled light+dark snapshot computed once when a [ThemePack] is selected or edited.
 */
@Immutable
class CompiledThemeSnapshot(val pack: ThemePack) {
    val light: CompiledThemeAppearance
    val dark: CompiledThemeAppearance

    init {
        val lightPalette = AppSkinPalette.forPack(pack, isDark = false)
        val darkPalette = AppSkinPalette.forPack(pack, isDark = true)
        light = CompiledThemeAppearance(
            isDark = false,
            palette = lightPalette,
            readerCSS = pack.resolvedReaderCSS(isDark = false),
            cardSurface = lightPalette.compiledCardStyle ?: CompiledCardSurfaceStyle.compile(
                settingsCard = lightPalette.settingsCard,
                isDarkAppearance = false,
                accent = lightPalette.accent,
                inkPrimary = lightPalette.inkPrimary,
                inkSecondary = lightPalette.inkSecondary,
                cardSurface = lightPalette.cardSurface,
                cardBorder = lightPalette.cardBorder,
                cardBorderWidth = lightPalette.cardBorderWidth,
                cardOpacity = lightPalette.cardOpacity
            )
        )
        dark = CompiledThemeAppearance(
            isDark = true,
            palette = darkPalette,
            readerCSS = pack.resolvedReaderCSS(isDark = true),
            cardSurface = darkPalette.compiledCardStyle ?: CompiledCardSurfaceStyle.compile(
                settingsCard = darkPalette.settingsCard,
                isDarkAppearance = true,
                accent = darkPalette.accent,
                inkPrimary = darkPalette.inkPrimary,
                inkSecondary = darkPalette.inkSecondary,
                cardSurface = darkPalette.cardSurface,
                cardBorder = darkPalette.cardBorder,
                cardBorderWidth = darkPalette.cardBorderWidth,
                cardOpacity = darkPalette.cardOpacity
            )
        )
    }

    fun appearance(isDark: Boolean): CompiledThemeAppearance = if (isDark) dark else light
}

/**
 * Stateless resolver combining [AppAppearanceMode], system dark mode, active [ThemePack],
 * and per-tab / landscape dual wallpaper overrides.
 */
object ThemeResolver {

    fun isDarkEffective(mode: AppAppearanceMode, systemIsDark: Boolean): Boolean = when (mode) {
        AppAppearanceMode.SYSTEM -> systemIsDark
        AppAppearanceMode.LIGHT -> false
        AppAppearanceMode.DARK -> true
    }

    fun resolvePalette(
        pack: ThemePack,
        appearanceMode: AppAppearanceMode,
        systemIsDark: Boolean,
        tabKey: String? = null,
        isLandscape: Boolean = false
    ): AppSkinPalette {
        val isDark = isDarkEffective(appearanceMode, systemIsDark)
        val base = AppSkinPalette.forPack(pack, isDark)
        if (tabKey == null && !isLandscape) return base
        val resolvedBg = pack.chrome.resolvedBackgroundImage(tabKey = tabKey, isDark = isDark, isLandscape = isLandscape)
        return base.copy(
            backgroundImageFilename = if (!isDark) resolvedBg.filename else base.backgroundImageFilename,
            darkBackgroundImageFilename = if (isDark) resolvedBg.filename else base.darkBackgroundImageFilename,
            backgroundBlur = resolvedBg.blur.coerceIn(0.0, 32.0).toFloat().dp,
            backgroundOverlayOpacity = resolvedBg.overlayOpacity.coerceIn(0.0, 0.95).toFloat()
        )
    }
}

/**
 * Global Compose [CompositionLocal] delivering the active [AppSkinPalette] across all modules.
 */
val LocalAppSkinPalette: ProvidableCompositionLocal<AppSkinPalette> = staticCompositionLocalOf {
    AppSkinPalette.forSkin(AppSkinKind.PURE_GLASS, isDark = false)
}

@Composable
fun ProvideAppSkinPalette(
    palette: AppSkinPalette,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalAppSkinPalette provides palette, content = content)
}
