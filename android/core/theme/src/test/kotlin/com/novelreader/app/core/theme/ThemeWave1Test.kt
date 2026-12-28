package com.novelreader.app.core.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ThemeWave1Test {

    @Test
    fun solarTimeCalculatorComputesReasonableWindowsAndFallback() {
        // Summer solstice in Shanghai (~31.23°N, UTC+8): early sunrise (~05:00), late sunset (~19:00)
        val summer = SolarTimeCalculator.computeSolarWindow(
            dayOfYear = 172,
            latitudeDegrees = 31.23,
            longitudeDegrees = 121.47,
            tzOffsetHours = 8.0
        )
        assertTrue("Expected summer sunrise before 06:00, got ${summer.formattedRange}", summer.sunriseMinutes in 270..360)
        assertTrue("Expected summer sunset after 18:30, got ${summer.formattedRange}", summer.sunsetMinutes in 1110..1200)
        assertFalse(SolarTimeCalculator.isNight(12 * 60, summer))
        assertTrue(SolarTimeCalculator.isNight(22 * 60, summer))
        assertTrue(SolarTimeCalculator.isNight(4 * 60, summer))

        // Winter solstice has later sunrise and earlier sunset than summer solstice
        val winter = SolarTimeCalculator.computeSolarWindow(
            dayOfYear = 355,
            latitudeDegrees = 31.23,
            longitudeDegrees = 121.47,
            tzOffsetHours = 8.0
        )
        assertTrue(winter.sunriseMinutes > summer.sunriseMinutes)
        assertTrue(winter.sunsetMinutes < summer.sunsetMinutes)

        // Invalid latitude falls back cleanly to 06:30 / 18:30
        val fallback = SolarTimeCalculator.computeSolarWindow(dayOfYear = 100, latitudeDegrees = Double.NaN)
        assertEquals(SolarTimeCalculator.DEFAULT_SUNRISE_MINUTES, fallback.sunriseMinutes)
        assertEquals(SolarTimeCalculator.DEFAULT_SUNSET_MINUTES, fallback.sunsetMinutes)

        // LocalDate overload works cleanly
        val dateWin = SolarTimeCalculator.solarWindow(LocalDate.of(2026, 6, 21), zoneId = ZoneOffset.ofHours(8))
        assertTrue(dateWin.sunriseMinutes < dateWin.sunsetMinutes)
    }

    @Test
    fun eyeCareAndSceneAutomationConfigsClampAndResolveTargetPacks() {
        val eyeCare = EyeCareSettingsConfig(
            isEnabled = true,
            warmthIntensity = 1.5f,
            blueLightFilterEnabled = true,
            dimOverlayAlpha = 0.9f,
            focusBreakReminderMinutes = 300
        ).normalized()
        assertEquals(1.0f, eyeCare.warmthIntensity, 0.001f)
        assertEquals(0.55f, eyeCare.dimOverlayAlpha, 0.001f)
        assertEquals(180, eyeCare.focusBreakReminderMinutes)
        assertEquals(0.42f, eyeCare.effectiveWarmthOverlayAlpha, 0.001f)
        assertEquals(0f, eyeCare.copy(isEnabled = false).effectiveWarmthOverlayAlpha, 0.001f)

        val disabledScene = SceneAutomationConfig(isEnabled = false)
        assertNull(disabledScene.resolveTargetPackId(nowMinute = 22 * 60, isNightSolar = true))

        val solarScene = SceneAutomationConfig(
            isEnabled = true,
            mode = SceneScheduleMode.SOLAR,
            dayPackId = "day-pack",
            nightPackId = "night-pack"
        )
        assertEquals("day-pack", solarScene.resolveTargetPackId(nowMinute = 10 * 60, isNightSolar = false))
        assertEquals("night-pack", solarScene.resolveTargetPackId(nowMinute = 20 * 60, isNightSolar = true))

        val fixedScene = SceneAutomationConfig(
            isEnabled = true,
            mode = SceneScheduleMode.FIXED_SCHEDULE,
            dayStartMinute = 7 * 60,
            nightStartMinute = 21 * 60,
            dayPackId = "day-pack",
            nightPackId = "night-pack"
        )
        assertEquals("day-pack", fixedScene.resolveTargetPackId(nowMinute = 12 * 60, isNightSolar = true))
        assertEquals("night-pack", fixedScene.resolveTargetPackId(nowMinute = 22 * 60, isNightSolar = false))
        assertEquals("night-pack", fixedScene.resolveTargetPackId(nowMinute = 6 * 60, isNightSolar = false))
    }

    @Test
    fun themePackEditorHelpersMutateImmutablyAndAuditActiveContrast() {
        val base = ThemePack.builtInPacks.first()

        val withBg = ThemePackEditorHelpers.withBackgroundConfig(
            pack = base,
            lightImageFilename = "wall_day.png",
            backgroundBlur = 12.0,
            backgroundOverlayOpacity = 0.45,
            glassStyle = GlassMaterialStyle.FROSTED,
            glassTintOpacity = 0.25
        )
        assertEquals("wall_day.png", withBg.chrome.backgroundImageFilename)
        assertEquals(GlassMaterialStyle.FROSTED, withBg.chrome.glassStyle)
        assertNull(base.chrome.backgroundImageFilename) // original pack unchanged

        val withCard = ThemePackEditorHelpers.withCardAppearance(
            pack = withBg,
            cardCornerRadius = 24.0,
            cardOpacity = 0.88,
            borderWidth = 1.5,
            specularHighlightEnabled = false,
            specularRimIntensity = 0.1
        )
        assertEquals(24.0, withCard.chrome.cardCornerRadius, 0.001)
        assertEquals(0.88, withCard.chrome.cardOpacity, 0.001)
        assertEquals(false, withCard.surfaceTokens?.specularHighlightEnabled)

        val withReader = ThemePackEditorHelpers.withReaderPaperAndStyle(
            pack = withCard,
            lightBackgroundHex = "#F5EFE0",
            lightTextHex = "#2A231C",
            texture = ReaderPaperTexture.XUAN_PAPER,
            chapterTitleAlignment = ChapterTitleAlignment.CENTER,
            godCommentMaxCount = 9 // clamped to 5
        )
        assertEquals(ReaderPaperTexture.XUAN_PAPER, withReader.readerPaper.texture)
        assertEquals(ChapterTitleAlignment.CENTER, withReader.chapterTitle.alignment)
        assertEquals(5, withReader.commentStyle.godCommentMaxCount)

        val withIcon = ThemePackEditorHelpers.withIconOverride(
            pack = withReader,
            slot = ThemeIconSlot.TAB_AI_COMPANION,
            override = ThemeIconOverride(imageFilename = "ai_icon.png")
        )
        assertEquals("ai_icon.png", withIcon.iconOverrides["tabAICompanion"]?.imageFilename)
        val withoutIcon = ThemePackEditorHelpers.removingIconOverride(withIcon, ThemeIconSlot.TAB_AI_COMPANION)
        assertFalse("tabAICompanion" in withoutIcon.iconOverrides)

        val withShelf = ThemePackEditorHelpers.withBookshelfAndCoverStyle(
            pack = withoutIcon,
            defaultCoverLightFilenames = listOf("cloth_1.png"),
            forceDefaultCover = true,
            accentHex = "#B43E32"
        )
        assertTrue(withShelf.chrome.forceDefaultCover)
        assertEquals(listOf("cloth_1.png"), withShelf.chrome.defaultCoverLightFilenames)

        val lightAudit = ThemePackEditorHelpers.auditActiveContrast(withShelf, isDark = false)
        assertEquals(3, lightAudit.size)
        assertTrue(lightAudit.all { !it.isDark })
        assertTrue(lightAudit.first { it.id == "light_paper" }.isHealthy)
    }
}
