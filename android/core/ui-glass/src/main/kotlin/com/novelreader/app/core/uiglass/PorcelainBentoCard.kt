package com.novelreader.app.core.uiglass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.CompiledCardSurfaceStyle
import com.novelreader.app.core.theme.GlassMaterialStyle
import com.novelreader.app.core.theme.LocalAppSkinPalette
import kotlin.math.min

/**
 * Song-Dynasty Porcelain Glaze tints matching iOS `SettingsBentoGlaze` (`SettingsBentoDashboardView.swift`).
 * Every pigment is derived strictly from [AppSkinPalette] tokens (zero hardcoded UI colors) and yields
 * completely whenever the user's active theme provides a custom wallpaper or custom card skin.
 */
enum class SettingsBentoGlaze(val rawValue: String) {
    ROSE_ACCENT("roseAccent"),
    PARCHMENT_AMBER("parchmentAmber"),
    CELADON_JADE("celadonJade"),
    TWILIGHT_INDIGO("twilightIndigo"),
    PLUM_LAVENDER("plumLavender"),
    SKY_SLATE("skySlate");

    /**
     * Resolves a subtle glaze tint strictly from [AppSkinPalette].
     * Always falls back to `palette.accent` when a custom wallpaper is active.
     */
    fun tintColor(palette: AppSkinPalette): Color {
        if (palette.hasCustomWallpaper) return palette.accent
        return when (this) {
            ROSE_ACCENT -> palette.accent
            PARCHMENT_AMBER -> AppSkinPalette.QuotePaperColors.Parchment.accent
            CELADON_JADE -> AppSkinPalette.QuotePaperColors.Celadon.accent
            TWILIGHT_INDIGO -> AppSkinPalette.QuotePaperColors.WarmLinen.accent
            PLUM_LAVENDER -> palette.accent.copy(alpha = 0.85f)
            SKY_SLATE -> AppSkinPalette.QuotePaperColors.WalnutNight.accent
        }
    }

    fun washOpacity(isDark: Boolean, reduceTransparency: Boolean): Float {
        if (reduceTransparency) return if (isDark) 0.16f else 0.10f
        return if (isDark) 0.15f else 0.11f
    }

    /**
     * Respects custom theme card skins (wallpaper, 9-slice, texture, custom tint, CSS customization)
     * and scales with `cardOpacity` so crystal-clear wallpaper themes never get an unwanted wash.
     */
    fun effectiveWashOpacity(
        hasCustomCardSkin: Boolean,
        isDark: Boolean,
        reduceTransparency: Boolean,
        cardOpacity: Float
    ): Float {
        if (hasCustomCardSkin) return 0f
        val clamped = cardOpacity.coerceIn(0f, 1f)
        if (clamped <= 0.05f) return 0f
        return washOpacity(isDark = isDark, reduceTransparency = reduceTransparency) * clamped
    }
}

/**
 * Pure helper evaluating whether the porcelain glaze must yield completely to a custom theme skin,
 * mirroring `SettingsBentoDashboardView.swift` L70-79 1:1.
 */
object PorcelainBentoStyleLogic {
    fun shouldYieldGlaze(palette: AppSkinPalette): Boolean {
        if (palette.hasCustomWallpaper) return true
        val compiled = palette.compiledCardStyle ?: return false
        val hasNineSlice = compiled.nineSlice?.let { it.isEnabled && it.hasAnyImage } == true
        val hasTexture = !compiled.backgroundImageFilename.isNullOrEmpty()
        return hasNineSlice ||
            hasTexture ||
            compiled.customTintColor != null ||
            compiled.hasVisualCustomization
    }

    fun resolvedEffectiveOpacity(palette: AppSkinPalette): Float {
        val compiled = palette.compiledCardStyle
        return (compiled?.effectiveOpacity ?: palette.cardOpacity).coerceIn(0f, 1f)
    }

    fun resolvedCornerRadius(palette: AppSkinPalette, baseCornerRadius: Dp): Dp {
        val cssRadius = palette.compiledCardStyle?.cssBorderRadius
        return palette.scaledCornerRadius(cssRadius ?: baseCornerRadius)
    }
}

/**
 * Song-Dynasty Porcelain Luminous Glass Bento Card modifier built on top of Guanye's `studyCard`
 * engine (`SettingsBentoDashboardView.swift` 1:1 port).
 *
 * - Renders subtle top-leading translucent porcelain glaze + hairline specular rim on clean themes.
 * - Yields completely when custom wallpaper or custom card skin (`nineSlice`, texture, CSS/tint)
 *   is active so custom themes stay spotless and pure.
 */
fun Modifier.porcelainBentoCard(
    palette: AppSkinPalette,
    glaze: SettingsBentoGlaze,
    cornerRadius: Dp = 24.dp
): Modifier = composed {
    val reduceTransparency = LocalReduceTransparency.current ?: false
    val hasCustomCardSkin = PorcelainBentoStyleLogic.shouldYieldGlaze(palette)
    val effectiveOpacity = PorcelainBentoStyleLogic.resolvedEffectiveOpacity(palette)
    val resolvedRadius = PorcelainBentoStyleLogic.resolvedCornerRadius(palette, cornerRadius)
    val shape = RoundedCornerShape(resolvedRadius)
    val tint = glaze.tintColor(palette)
    val wash = glaze.effectiveWashOpacity(
        hasCustomCardSkin = hasCustomCardSkin,
        isDark = palette.isDarkAppearance,
        reduceTransparency = reduceTransparency,
        cardOpacity = effectiveOpacity
    )
    val compiled: CompiledCardSurfaceStyle? = palette.compiledCardStyle
    val specularEnabled = compiled?.specularHighlightEnabled ?: palette.specularHighlightEnabled

    val baseSurfaceModifier = if (palette.hasCustomWallpaper && palette.glassMaterialStyle != GlassMaterialStyle.SOLID) {
        val clampedOpacity = effectiveOpacity
        val useCrystalClearNoBlur =
            palette.glassMaterialStyle == GlassMaterialStyle.CLEAR && clampedOpacity < 0.45f
        if (useCrystalClearNoBlur) {
            val crystalBackingAlpha =
                if (clampedOpacity <= 0.06f) 0f else (clampedOpacity - 0.06f) * 0.50f
            Modifier
                .clip(shape)
                .then(
                    if (crystalBackingAlpha > 0.004f) {
                        Modifier.background(palette.cardSurface.copy(alpha = crystalBackingAlpha), shape)
                    } else {
                        Modifier
                    }
                )
        } else {
            Modifier.liquidGlassSurface(
                palette = palette,
                shape = shape,
                interactive = false
            )
        }
    } else {
        Modifier
            .clip(shape)
            .background(palette.cardSurface.copy(alpha = effectiveOpacity), shape)
    }

    val glazeWashModifier = if (wash > 0.002f) {
        Modifier.background(
            brush = Brush.linearGradient(
                colors = listOf(
                    tint.copy(alpha = min(wash * 1.25f, 0.32f)),
                    tint.copy(alpha = wash * 0.42f),
                    palette.cardElevated.copy(
                        alpha = (if (palette.isDarkAppearance) 0.10f else 0.18f) * effectiveOpacity
                    )
                )
            ),
            shape = shape
        )
    } else {
        Modifier
    }

    val rimModifier = if (!hasCustomCardSkin && specularEnabled && effectiveOpacity > 0.15f) {
        Modifier.border(
            width = 0.85.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    palette.cardElevated.copy(
                        alpha = (if (palette.isDarkAppearance) 0.32f else 0.82f) * effectiveOpacity
                    ),
                    palette.cardBorder.copy(
                        alpha = (if (palette.isDarkAppearance) 0.35f else 0.45f) * effectiveOpacity
                    )
                )
            ),
            shape = shape
        )
    } else if (palette.cardBorderWidth > 0.dp && !palette.hasCustomWallpaper) {
        Modifier.border(palette.cardBorderWidth, palette.cardBorder, shape)
    } else {
        Modifier
    }

    this
        .then(baseSurfaceModifier)
        .then(glazeWashModifier)
        .then(rimModifier)
}

/**
 * Convenience container wrapping [Modifier.porcelainBentoCard] with [LocalContentColor] set to
 * `palette.inkPrimary`.
 */
@Composable
fun PorcelainBentoCard(
    glaze: SettingsBentoGlaze,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current,
    cornerRadius: Dp = 24.dp,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.porcelainBentoCard(
            palette = palette,
            glaze = glaze,
            cornerRadius = cornerRadius
        )
    ) {
        CompositionLocalProvider(LocalContentColor provides palette.inkPrimary) {
            content()
        }
    }
}
