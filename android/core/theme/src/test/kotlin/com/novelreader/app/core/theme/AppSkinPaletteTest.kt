package com.novelreader.app.core.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSkinPaletteTest {

    @Test
    fun builtInPacksContainsExactlyThreeLightweightSkins() {
        val packs = ThemePack.builtInPacks
        assertEquals(3, packs.size)
        assertEquals(
            listOf("builtin.pureGlass", "builtin.mistCeladon", "builtin.midnightPrism"),
            packs.map { it.id }
        )
        assertTrue(packs.all { it.isBuiltIn })
        assertTrue(packs.all { it.referencedAssetFilenames.isEmpty() })
    }

    @Test
    fun skinPalettesMatchIosSemanticTokensLightAndDark() {
        val pureLight = AppSkinPalette.forSkin(AppSkinKind.PURE_GLASS, isDark = false)
        assertEquals(Color.White, pureLight.canvasTop)
        assertEquals(GlassMaterialStyle.CLEAR, pureLight.glassMaterialStyle)
        assertFalse(pureLight.isDarkAppearance)
        assertEquals(Color(0.949f, 0.949f, 0.969f), pureLight.groupedCanvas)

        val pureDark = AppSkinPalette.forSkin(AppSkinKind.PURE_GLASS, isDark = true)
        assertEquals(Color.Black, pureDark.canvasTop)
        assertEquals(Color.Black, pureDark.groupedCanvas)
        assertTrue(pureDark.isDarkAppearance)

        val celadonLight = AppSkinPalette.forSkin(AppSkinKind.MIST_CELADON, isDark = false)
        assertEquals(GlassMaterialStyle.REGULAR, celadonLight.glassMaterialStyle)
        assertEquals(celadonLight.canvasBottom, celadonLight.groupedCanvas)

        val prismDark = AppSkinPalette.forSkin(AppSkinKind.MIDNIGHT_PRISM, isDark = true)
        assertEquals(AppSkinKind.MIDNIGHT_PRISM, prismDark.skinKind)
        assertNotEquals(pureLight.destructiveInk, prismDark.destructiveInk)
    }

    @Test
    fun scaledCornerRadiusClampsBetween4And28Dp() {
        val standard = AppSkinPalette.forSkin(AppSkinKind.PURE_GLASS, isDark = false)
        assertEquals(16.dp, standard.scaledCornerRadius(16.dp))

        val tight = standard.copy(cardCornerRadius = 8.dp)
        assertEquals(4.dp, tight.scaledCornerRadius(6.dp))

        val rounded = standard.copy(cardCornerRadius = 30.dp)
        assertEquals(28.dp, rounded.scaledCornerRadius(24.dp))
    }

    @Test
    fun coverClothHashIsDeterministicAndNonEmpty() {
        val c1 = AppSkinPalette.covers.cloth("诡秘之主")
        val c2 = AppSkinPalette.covers.cloth("诡秘之主")
        assertEquals(c1, c2)

        val t1 = AppSkinPalette.covers.thumbnailCloth("凡人修仙传")
        val t2 = AppSkinPalette.covers.thumbnailCloth("凡人修仙传")
        assertEquals(t1, t2)
    }

    @Test
    fun forPackHarmonizesDarkModeAndResolvesDualWallpapers() {
        val pack = ThemePack(
            name = "双模壁纸测试",
            baseSkin = AppSkinKind.PURE_GLASS,
            chrome = ChromeThemeConfig(
                accentHex = "#1A4D8F",
                canvasTintHex = "#F8F4EC",
                backgroundImageFilename = "day_bg.jpg",
                darkBackgroundImageFilename = "night_bg.jpg",
                landscapeBackgroundImageFilename = "day_land.jpg",
                darkLandscapeBackgroundImageFilename = "night_land.jpg",
                tabWallpaperOverrides = mapOf(
                    "bookshelf" to TabWallpaperOverride(
                        lightImageFilename = "shelf_day.jpg",
                        darkImageFilename = "shelf_night.jpg",
                        blur = 6.0,
                        overlayOpacity = 0.4
                    )
                )
            ),
            surfaceTokens = ThemeSurfaceTokens(
                specularHighlightEnabled = true,
                specularRimIntensity = 0.42
            )
        )

        val lightPalette = ThemeResolver.resolvePalette(pack, AppAppearanceMode.LIGHT, systemIsDark = true)
        assertFalse(lightPalette.isDarkAppearance)
        assertEquals("day_bg.jpg", lightPalette.resolvedBackgroundImageFilename)
        assertTrue(lightPalette.hasCustomWallpaper)
        assertEquals(0.42f, lightPalette.specularRimIntensity, 0.001f)

        val darkPalette = ThemeResolver.resolvePalette(pack, AppAppearanceMode.DARK, systemIsDark = false)
        assertTrue(darkPalette.isDarkAppearance)
        assertEquals("night_bg.jpg", darkPalette.resolvedBackgroundImageFilename)
        // Light canvas #F8F4EC should be harmonized into a dark canvas in dark mode
        assertTrue(ThemeColorUtils.isPerceivedDark(darkPalette.canvasTop))

        val shelfDark = ThemeResolver.resolvePalette(
            pack = pack,
            appearanceMode = AppAppearanceMode.DARK,
            systemIsDark = false,
            tabKey = "bookshelf"
        )
        assertEquals("shelf_night.jpg", shelfDark.resolvedBackgroundImageFilename)
        assertEquals(6.dp, shelfDark.backgroundBlur)
        assertEquals(0.4f, shelfDark.backgroundOverlayOpacity, 0.001f)

        val landscapeLight = ThemeResolver.resolvePalette(
            pack = pack,
            appearanceMode = AppAppearanceMode.LIGHT,
            systemIsDark = false,
            isLandscape = true
        )
        assertEquals("day_land.jpg", landscapeLight.resolvedBackgroundImageFilename)
    }

    @Test
    fun contrastAuditorDetectsAndAutoFixesLowContrastTheme() {
        val badPack = ThemePack(
            name = "低对比度测试",
            chrome = ChromeThemeConfig(
                canvasTintHex = "#FFFFFF",
                cardSurfaceHex = "#FFFFFF",
                inkPrimaryHex = "#E5E5E5",
                accentHex = "#F0F0F0",
                darkCanvasTintHex = "#0D0F12",
                darkCardSurfaceHex = "#111318",
                darkInkPrimaryHex = "#1A1C22",
                darkAccentHex = "#1E222B"
            ),
            readerPaper = ReaderPaperThemeConfig(
                linkPaperColors = true,
                lightBackgroundHex = "#FFFFFF",
                lightTextHex = "#DDDDDD",
                darkBackgroundHex = "#101216",
                darkTextHex = "#1D2026"
            )
        )

        val before = ThemeContrastAuditor.audit(badPack)
        assertTrue(before.any { !it.isHealthy })

        val (repaired, fixedCount) = ThemeContrastAuditor.autoFixLowContrast(badPack)
        assertTrue(fixedCount >= 4)

        val after = ThemeContrastAuditor.audit(repaired)
        assertTrue("Light paper should pass AA after autofix", after.first { it.id == "light_paper" }.isHealthy)
        assertTrue("Light card should pass AA after autofix", after.first { it.id == "light_card" }.isHealthy)
        assertTrue("Dark paper should pass AA after autofix", after.first { it.id == "dark_paper" }.isHealthy)
        assertTrue("Dark card should pass AA after autofix", after.first { it.id == "dark_card" }.isHealthy)
    }

    @Test
    fun builtInPacksPassWcagContrastAudit() {
        for (pack in ThemePack.builtInPacks) {
            val items = ThemeContrastAuditor.audit(pack)
            assertEquals(6, items.size)
            for (item in items) {
                if (item.id.endsWith("paper") || item.id.endsWith("card")) {
                    assertTrue("${pack.id} ${item.id} ratio=${item.ratio}", item.isHealthy)
                }
            }
        }
    }

    @Test
    fun lightweightSwatchColorsResolvesWithoutCssCompilation() {
        val pack = ThemePack.builtInPacks[1]
        val swatch = AppSkinPalette.lightweightSwatchColors(pack, isDark = false)
        assertNotNull(swatch.paperBackground)
        assertEquals(ThemeColorUtils.parseHexColor("#EFF6F2"), swatch.paperBackground)
        assertEquals(ThemeColorUtils.parseHexColor("#182822"), swatch.paperInk)
    }

    @Test
    fun compiledThemeSnapshotCachesLightAndDarkAppearances() {
        val snapshot = CompiledThemeSnapshot(ThemePack.builtInPacks[2])
        assertFalse(snapshot.appearance(isDark = false).isDark)
        assertTrue(snapshot.appearance(isDark = true).isDark)
        assertNull(snapshot.appearance(isDark = false).palette.resolvedBackgroundImageFilename)
    }
}
