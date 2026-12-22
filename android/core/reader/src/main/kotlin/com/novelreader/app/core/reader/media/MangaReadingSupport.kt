package com.novelreader.app.core.reader.media

import android.graphics.Bitmap
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Serializable
enum class MangaReadingMode(val rawValue: String, val displayName: String) {
    @SerialName("webtoon")
    WEBTOON("webtoon", "条漫纵滑"),

    @SerialName("rtl")
    RTL("rtl", "日漫右翻"),

    @SerialName("ltr")
    LTR("ltr", "左到右"),

    @SerialName("doublePage")
    DOUBLE_PAGE("doublePage", "双页跨页");

    companion object {
        fun fromRaw(raw: String?): MangaReadingMode =
            entries.firstOrNull { it.rawValue.equals(raw, ignoreCase = true) } ?: WEBTOON
    }
}

@Serializable
data class MangaImageEnhanceConfig(
    val enabled: Boolean = false,
    val contrast: Float = 1.0f,
    val sharpness: Float = 0.0f,
    val saturation: Float = 1.0f,
    val autoLevel: Boolean = false
)

data class NormalizedPanelRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

data class MangaBubbleOverlay(
    val id: String,
    val leftRatio: Float,
    val topRatio: Float,
    val widthRatio: Float,
    val heightRatio: Float,
    val originalText: String,
    val translatedText: String
)

/**
 * Pure gutter-based manga panel detector for Guided View (智能分镜阅读),
 * 1:1 port of iOS `MangaGuidedViewDetector.swift`.
 */
object MangaPanelDetector {

    fun detectPanels(
        width: Int,
        height: Int,
        luminanceAt: (x: Int, y: Int) -> Int,
        rightToLeft: Boolean
    ): List<NormalizedPanelRect> {
        if (width < 20 || height < 20) return fallbackQuadrants(rightToLeft)

        val bgLuma = estimateBorderLuminance(width, height, luminanceAt)
        val tolerance = 26

        // 1. Horizontal projection -> row gutters
        val rowIsGutter = BooleanArray(height)
        for (y in 0 until height) {
            var bgCount = 0
            for (x in 0 until width) {
                if (abs(luminanceAt(x, y) - bgLuma) <= tolerance) bgCount++
            }
            if (bgCount.toDouble() / width.toDouble() >= 0.93) {
                rowIsGutter[y] = true
            }
        }

        val rowBands = extractContentSpans(rowIsGutter, minSpan = max(12, height / 14))
        if (rowBands.isEmpty()) return fallbackQuadrants(rightToLeft)

        // 2. Vertical projection inside each row band -> columns
        val panels = ArrayList<NormalizedPanelRect>()
        val minColSpan = max(16, width / 7)
        for (band in rowBands) {
            val colIsGutter = BooleanArray(width)
            val bandHeight = max(1, band.last - band.first + 1)
            for (x in 0 until width) {
                var bgCount = 0
                for (y in band) {
                    if (abs(luminanceAt(x, y) - bgLuma) <= tolerance) bgCount++
                }
                if (bgCount.toDouble() / bandHeight.toDouble() >= 0.92) {
                    colIsGutter[x] = true
                }
            }
            var colBands = extractContentSpans(colIsGutter, minSpan = minColSpan)
            if (colBands.isEmpty()) colBands = listOf(0 until width)
            if (rightToLeft) colBands = colBands.reversed()

            for (col in colBands) {
                val rect = NormalizedPanelRect(
                    left = col.first.toFloat() / width.toFloat(),
                    top = band.first.toFloat() / height.toFloat(),
                    width = (col.last - col.first + 1).toFloat() / width.toFloat(),
                    height = bandHeight.toFloat() / height.toFloat()
                )
                if (rect.width >= 0.14f && rect.height >= 0.08f) {
                    panels.add(rect)
                }
            }
        }
        return if (panels.size < 2) fallbackQuadrants(rightToLeft) else panels.take(12)
    }

    fun detectPanels(bitmap: Bitmap, rightToLeft: Boolean): List<NormalizedPanelRect> {
        val targetWidth = 180
        val aspect = (bitmap.height.toFloat() / max(1, bitmap.width).toFloat()).coerceIn(0.3f, 4.0f)
        val targetHeight = (targetWidth * aspect).roundToInt().coerceIn(80, 480)
        val scaled = Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, false)
        val pixels = IntArray(targetWidth * targetHeight)
        scaled.getPixels(pixels, 0, targetWidth, 0, 0, targetWidth, targetHeight)
        if (scaled !== bitmap) scaled.recycle()

        return detectPanels(
            width = targetWidth,
            height = targetHeight,
            luminanceAt = { x, y ->
                val c = pixels[y * targetWidth + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                ((299 * r + 587 * g + 114 * b) / 1000).coerceIn(0, 255)
            },
            rightToLeft = rightToLeft
        )
    }

    fun fallbackQuadrants(rightToLeft: Boolean): List<NormalizedPanelRect> {
        val topLeft = NormalizedPanelRect(0.0f, 0.0f, 0.54f, 0.52f)
        val topRight = NormalizedPanelRect(0.46f, 0.0f, 0.54f, 0.52f)
        val bottomLeft = NormalizedPanelRect(0.0f, 0.48f, 0.54f, 0.52f)
        val bottomRight = NormalizedPanelRect(0.46f, 0.48f, 0.54f, 0.52f)
        return if (rightToLeft) {
            listOf(topRight, topLeft, bottomRight, bottomLeft)
        } else {
            listOf(topLeft, topRight, bottomLeft, bottomRight)
        }
    }

    private fun estimateBorderLuminance(width: Int, height: Int, luminanceAt: (Int, Int) -> Int): Int {
        var sum = 0
        var count = 0
        for (x in 0 until width) {
            sum += luminanceAt(x, 0)
            sum += luminanceAt(x, height - 1)
            count += 2
        }
        for (y in 0 until height) {
            sum += luminanceAt(0, y)
            sum += luminanceAt(width - 1, y)
            count += 2
        }
        return if (count > 0) sum / count else 250
    }

    private fun extractContentSpans(isGutter: BooleanArray, minSpan: Int): List<IntRange> {
        val spans = ArrayList<IntRange>()
        var start: Int? = null
        for (i in isGutter.indices) {
            if (!isGutter[i]) {
                if (start == null) start = i
            } else if (start != null) {
                if (i - start >= minSpan) spans.add(start until i)
                start = null
            }
        }
        val s = start
        if (s != null && isGutter.size - s >= minSpan) {
            spans.add(s until isGutter.size)
        }
        return spans
    }
}
