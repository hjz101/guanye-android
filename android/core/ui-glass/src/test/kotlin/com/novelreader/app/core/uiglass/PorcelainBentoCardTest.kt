package com.novelreader.app.core.uiglass

import com.novelreader.app.core.theme.AppSkinKind
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.CardNineSliceConfig
import com.novelreader.app.core.theme.CompiledCardSurfaceStyle
import com.novelreader.app.core.theme.SettingsCardThemeConfig
import com.novelreader.app.core.theme.ThemePack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PorcelainBentoCardTest {

    private val cleanLightPalette: AppSkinPalette =
        AppSkinPalette.forPack(
            ThemePack.builtInPacks.first { it.id == ThemePack.builtInId(AppSkinKind.PURE_GLASS) },
            isDark = false
        )

    private val cleanDarkPalette: AppSkinPalette =
        AppSkinPalette.forPack(
            ThemePack.builtInPacks.first { it.id == ThemePack.builtInId(AppSkinKind.PURE_GLASS) },
            isDark = true
        )

    @Test
    fun glazeProducesSubtleWashOnCleanPaletteAndRespectsReduceTransparency() {
        assertFalse(PorcelainBentoStyleLogic.shouldYieldGlaze(cleanLightPalette))
        assertEquals(
            0.11f,
            SettingsBentoGlaze.ROSE_ACCENT.effectiveWashOpacity(
                hasCustomCardSkin = false,
                isDark = false,
                reduceTransparency = false,
                cardOpacity = 1.0f
            ),
            1e-5f
        )
        assertEquals(
            0.15f,
            SettingsBentoGlaze.CELADON_JADE.effectiveWashOpacity(
                hasCustomCardSkin = false,
                isDark = true,
                reduceTransparency = false,
                cardOpacity = 1.0f
            ),
            1e-5f
        )
        assertEquals(
            0.16f,
            SettingsBentoGlaze.TWILIGHT_INDIGO.effectiveWashOpacity(
                hasCustomCardSkin = false,
                isDark = true,
                reduceTransparency = true,
                cardOpacity = 1.0f
            ),
            1e-5f
        )
        // Very low cardOpacity suppresses wash completely
        assertEquals(
            0f,
            SettingsBentoGlaze.PARCHMENT_AMBER.effectiveWashOpacity(
                hasCustomCardSkin = false,
                isDark = false,
                reduceTransparency = false,
                cardOpacity = 0.05f
            ),
            1e-5f
        )
    }

    @Test
    fun glazeYieldsCompletelyWhenCustomWallpaperOrCustomCardSkinIsActive() {
        val wallpaperPalette = cleanLightPalette.copy(backgroundImageFilename = "wall_light.jpg")
        assertTrue(PorcelainBentoStyleLogic.shouldYieldGlaze(wallpaperPalette))
        assertEquals(
            wallpaperPalette.accent,
            SettingsBentoGlaze.CELADON_JADE.tintColor(wallpaperPalette)
        )
        assertEquals(
            0f,
            SettingsBentoGlaze.CELADON_JADE.effectiveWashOpacity(
                hasCustomCardSkin = PorcelainBentoStyleLogic.shouldYieldGlaze(wallpaperPalette),
                isDark = false,
                reduceTransparency = false,
                cardOpacity = 1.0f
            ),
            1e-5f
        )

        val nineSlicePalette = cleanDarkPalette.copy(
            compiledCardStyle = CompiledCardSurfaceStyle.compile(
                settingsCard = SettingsCardThemeConfig(
                    nineSlice = CardNineSliceConfig(isEnabled = true, lightImageFilename = "9s.png")
                ),
                isDarkAppearance = true,
                accent = cleanDarkPalette.accent,
                inkPrimary = cleanDarkPalette.inkPrimary,
                inkSecondary = cleanDarkPalette.inkSecondary,
                cardSurface = cleanDarkPalette.cardSurface,
                cardBorder = cleanDarkPalette.cardBorder,
                cardBorderWidth = cleanDarkPalette.cardBorderWidth,
                cardOpacity = cleanDarkPalette.cardOpacity
            )
        )
        assertTrue(PorcelainBentoStyleLogic.shouldYieldGlaze(nineSlicePalette))

        val customTintPalette = cleanLightPalette.copy(
            compiledCardStyle = CompiledCardSurfaceStyle.compile(
                settingsCard = SettingsCardThemeConfig(cardTintHex = "#F5ECE2"),
                isDarkAppearance = false,
                accent = cleanLightPalette.accent,
                inkPrimary = cleanLightPalette.inkPrimary,
                inkSecondary = cleanLightPalette.inkSecondary,
                cardSurface = cleanLightPalette.cardSurface,
                cardBorder = cleanLightPalette.cardBorder,
                cardBorderWidth = cleanLightPalette.cardBorderWidth,
                cardOpacity = cleanLightPalette.cardOpacity
            )
        )
        assertTrue(PorcelainBentoStyleLogic.shouldYieldGlaze(customTintPalette))
    }
}
