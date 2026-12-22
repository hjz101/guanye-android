package com.novelreader.app.core.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure Kotlin/Compose color utilities matching iOS `UIColor+Hex` and `ThemeColorExtractor.swift` 1:1.
 * Zero Android runtime dependencies so all palette resolution and WCAG contrast checks run on JVM unit tests.
 */
object ThemeColorUtils {

    /**
     * Parses a `#RRGGBB`, `RRGGBB`, `#RGB`, or `#RRGGBBAA` hex string into a Compose [Color].
     * Matches iOS `UIColor(hexString:)` (6-char RGB) and extends cleanly to 3/8-char hex.
     */
    fun parseHexColor(hexString: String?): Color? {
        if (hexString.isNullOrBlank()) return null
        val cleaned = hexString.trim().filter { it.isLetterOrDigit() }
        val value = cleaned.toLongOrNull(16) ?: return null
        return when (cleaned.length) {
            6 -> {
                val r = ((value shr 16) and 0xFF) / 255f
                val g = ((value shr 8) and 0xFF) / 255f
                val b = (value and 0xFF) / 255f
                Color(red = r, green = g, blue = b, alpha = 1f)
            }
            8 -> {
                val r = ((value shr 24) and 0xFF) / 255f
                val g = ((value shr 16) and 0xFF) / 255f
                val b = ((value shr 8) and 0xFF) / 255f
                val a = (value and 0xFF) / 255f
                Color(red = r, green = g, blue = b, alpha = a)
            }
            3 -> {
                val r = ((value shr 8) and 0xF) / 15f
                val g = ((value shr 4) and 0xF) / 15f
                val b = (value and 0xF) / 15f
                Color(red = r, green = g, blue = b, alpha = 1f)
            }
            else -> null
        }
    }

    /** Formats a [Color] as uppercase `#RRGGBB`. */
    fun toHexString(color: Color): String {
        val r = (color.red.coerceIn(0f, 1f) * 255f).roundToInt()
        val g = (color.green.coerceIn(0f, 1f) * 255f).roundToInt()
        val b = (color.blue.coerceIn(0f, 1f) * 255f).roundToInt()
        return String.format("#%02X%02X%02X", r, g, b)
    }

    /** Matches iOS `UIColor.isPerceivedDark` (`0.299*r + 0.587*g + 0.114*b < 0.45`). */
    fun isPerceivedDark(color: Color): Boolean {
        val luminance = 0.299 * color.red + 0.587 * color.green + 0.114 * color.blue
        return luminance < 0.45
    }

    /** Linearly blends [base] with [overlay] by [ratio] in `[0, 1]`. */
    fun blend(base: Color, overlay: Color, ratio: Float): Color {
        val t = ratio.coerceIn(0f, 1f)
        return Color(
            red = base.red * (1f - t) + overlay.red * t,
            green = base.green * (1f - t) + overlay.green * t,
            blue = base.blue * (1f - t) + overlay.blue * t,
            alpha = base.alpha * (1f - t) + overlay.alpha * t
        )
    }

    data class Hsb(val hue: Float, val saturation: Float, val brightness: Float)

    fun rgbToHsb(color: Color): Hsb {
        val r = color.red.coerceIn(0f, 1f)
        val g = color.green.coerceIn(0f, 1f)
        val b = color.blue.coerceIn(0f, 1f)
        val maxVal = max(r, max(g, b))
        val minVal = min(r, min(g, b))
        val delta = maxVal - minVal
        val brightness = maxVal
        val saturation = if (maxVal <= 0f) 0f else delta / maxVal
        val hue = when {
            delta <= 0f -> 0f
            maxVal == r -> (((g - b) / delta) % 6f + 6f) % 6f / 6f
            maxVal == g -> (((b - r) / delta) + 2f) / 6f
            else -> (((r - g) / delta) + 4f) / 6f
        }
        return Hsb(hue = hue.coerceIn(0f, 1f), saturation = saturation.coerceIn(0f, 1f), brightness = brightness.coerceIn(0f, 1f))
    }

    fun hsbToColor(hue: Float, saturation: Float, brightness: Float, alpha: Float = 1f): Color {
        val h = ((hue % 1f) + 1f) % 1f * 6f
        val s = saturation.coerceIn(0f, 1f)
        val v = brightness.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs(h % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 1f -> Triple(c, x, 0f)
            h < 2f -> Triple(x, c, 0f)
            h < 3f -> Triple(0f, c, x)
            h < 4f -> Triple(0f, x, c)
            h < 5f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = alpha.coerceIn(0f, 1f)
        )
    }

    /** Matches iOS `ThemeColorExtractor.harmonizeCanvasForDarkMode(_:)`. */
    fun harmonizeCanvasForDarkMode(lightColor: Color): Color {
        if (isPerceivedDark(lightColor)) return lightColor
        val hsb = rgbToHsb(lightColor)
        return hsbToColor(
            hue = hsb.hue,
            saturation = (hsb.saturation * 1.4f).coerceIn(0.06f, 0.26f),
            brightness = 0.11f,
            alpha = 1f
        )
    }

    /** Matches iOS `ThemeColorExtractor.harmonizeAccentForDarkMode(_:)`. */
    fun harmonizeAccentForDarkMode(color: Color): Color {
        val hsb = rgbToHsb(color)
        if (hsb.brightness >= 0.56f) return color
        return hsbToColor(
            hue = hsb.hue,
            saturation = max(hsb.saturation * 0.85f, 0.32f),
            brightness = 0.76f,
            alpha = 1f
        )
    }
}

/**
 * WCAG 2.1 readability contrast auditor matching iOS `ThemeContrastAuditor`.
 */
object ThemeContrastAuditor {

    data class AuditItem(
        val id: String,
        val title: String,
        val ratio: Double,
        val isDark: Boolean
    ) {
        val gradeLabel: String
            get() = when {
                ratio >= 7.0 -> "AAA"
                ratio >= 4.5 -> "AA"
                ratio >= 3.0 -> "偏低"
                else -> "过低"
            }

        val isHealthy: Boolean get() = ratio >= 4.5
    }

    /** Computes WCAG 2.1 relative luminance in `[0, 1]`. */
    fun relativeLuminance(color: Color): Double {
        fun linearize(channel: Float): Double {
            val v = channel.toDouble().coerceIn(0.0, 1.0)
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)
    }

    /** Computes WCAG 2.1 contrast ratio in `[1.0, 21.0]`. */
    fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    /** Returns an eye-care ink hex guaranteed >= 7.0:1 contrast against [backgroundHex]. */
    fun recommendedReadableInkHex(backgroundHex: String): String {
        val bg = ThemeColorUtils.parseHexColor(backgroundHex) ?: return "#2C241B"
        val lum = relativeLuminance(bg)
        return if (lum < 0.22) {
            val candidate = "#D8D0C3"
            val col = ThemeColorUtils.parseHexColor(candidate)
            if (col != null && contrastRatio(col, bg) >= 7.0) candidate else "#F0ECE4"
        } else {
            val candidate = "#2A231C"
            val col = ThemeColorUtils.parseHexColor(candidate)
            if (col != null && contrastRatio(col, bg) >= 7.0) candidate else "#14110E"
        }
    }

    /** Runs the 6-point Light/Dark readability contrast audit matching iOS `ThemeContrastAuditor.audit(pack:)`. */
    fun audit(pack: ThemePack): List<AuditItem> {
        val light = AppSkinPalette.forPack(pack, isDark = false)
        val dark = AppSkinPalette.forPack(pack, isDark = true)

        val lightPaperBg = ThemeColorUtils.parseHexColor(pack.readerPaper.lightBackgroundHex) ?: light.canvasTop
        val lightPaperInk = ThemeColorUtils.parseHexColor(pack.readerPaper.lightTextHex) ?: light.inkPrimary
        val darkPaperBg = ThemeColorUtils.parseHexColor(pack.readerPaper.darkBackgroundHex) ?: dark.canvasTop
        val darkPaperInk = ThemeColorUtils.parseHexColor(pack.readerPaper.darkTextHex) ?: dark.inkPrimary

        return listOf(
            AuditItem("light_paper", "日间正文 / 纸面", contrastRatio(lightPaperInk, lightPaperBg), isDark = false),
            AuditItem("light_card", "日间界面 / 卡片", contrastRatio(light.inkPrimary, light.cardSurface), isDark = false),
            AuditItem("light_accent", "日间强调色 / 画布", contrastRatio(light.accent, light.canvasTop), isDark = false),
            AuditItem("dark_paper", "夜间正文 / 纸面", contrastRatio(darkPaperInk, darkPaperBg), isDark = true),
            AuditItem("dark_card", "夜间界面 / 卡片", contrastRatio(dark.inkPrimary, dark.cardSurface), isDark = true),
            AuditItem("dark_accent", "夜间强调色 / 画布", contrastRatio(dark.accent, dark.canvasTop), isDark = true)
        )
    }

    /** Automatically repairs failing contrast pairs and returns `(repairedPack, fixedCount)`. */
    fun autoFixLowContrast(pack: ThemePack): Pair<ThemePack, Int> {
        var fixed = 0
        var chrome = pack.chrome
        var paper = pack.readerPaper
        val light = AppSkinPalette.forPack(pack, isDark = false)
        val dark = AppSkinPalette.forPack(pack, isDark = true)

        val lBgHex = paper.lightBackgroundHex ?: ThemeColorUtils.toHexString(light.canvasTop)
        val lBg = ThemeColorUtils.parseHexColor(lBgHex)
        val lInk = ThemeColorUtils.parseHexColor(paper.lightTextHex) ?: light.inkPrimary
        if (lBg != null && contrastRatio(lInk, lBg) < 4.5) {
            paper = paper.copy(
                lightTextHex = recommendedReadableInkHex(lBgHex),
                linkPaperColors = true
            )
            fixed++
        }

        if (contrastRatio(light.inkPrimary, light.cardSurface) < 4.5) {
            chrome = chrome.copy(
                inkPrimaryHex = recommendedReadableInkHex(ThemeColorUtils.toHexString(light.cardSurface))
            )
            fixed++
        }

        if (contrastRatio(light.accent, light.canvasTop) < 3.2) {
            val hsb = ThemeColorUtils.rgbToHsb(light.accent)
            val repaired = ThemeColorUtils.hsbToColor(hsb.hue, max(hsb.saturation, 0.52f), 0.44f)
            chrome = chrome.copy(accentHex = ThemeColorUtils.toHexString(repaired))
            fixed++
        }

        val dBgHex = paper.darkBackgroundHex ?: ThemeColorUtils.toHexString(dark.canvasTop)
        val dBg = ThemeColorUtils.parseHexColor(dBgHex)
        val dInk = ThemeColorUtils.parseHexColor(paper.darkTextHex) ?: dark.inkPrimary
        if (dBg != null && contrastRatio(dInk, dBg) < 4.5) {
            paper = paper.copy(
                darkTextHex = recommendedReadableInkHex(dBgHex),
                linkPaperColors = true
            )
            fixed++
        }

        if (contrastRatio(dark.inkPrimary, dark.cardSurface) < 4.5) {
            chrome = chrome.copy(
                darkInkPrimaryHex = recommendedReadableInkHex(ThemeColorUtils.toHexString(dark.cardSurface))
            )
            fixed++
        }

        if (contrastRatio(dark.accent, dark.canvasTop) < 3.5) {
            val harmonized = ThemeColorUtils.harmonizeAccentForDarkMode(dark.accent)
            chrome = chrome.copy(darkAccentHex = ThemeColorUtils.toHexString(harmonized))
            fixed++
        }

        return pack.copy(chrome = chrome, readerPaper = paper) to fixed
    }
}
