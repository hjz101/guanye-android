package com.novelreader.app.core.reader.media

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Serializable
enum class PdfSmartLayoutMode(val rawValue: String, val displayName: String) {
    @SerialName("original")
    ORIGINAL("original", "原版页面"),

    @SerialName("autoCropMargins")
    AUTO_CROP_MARGINS("autoCropMargins", "智能切白边"),

    @SerialName("twoColumnGuided")
    TWO_COLUMN_GUIDED("twoColumnGuided", "双栏论文切分"),

    @SerialName("reflowText")
    REFLOW_TEXT("reflowText", "流式文本重排")
}

enum class PdfTwoColumnQuadrant(val index: Int, val label: String) {
    TOP_LEFT(0, "左栏 · 上半"),
    BOTTOM_LEFT(1, "左栏 · 下半"),
    TOP_RIGHT(2, "右栏 · 上半"),
    BOTTOM_RIGHT(3, "右栏 · 下半");

    fun next(): PdfTwoColumnQuadrant? = entries.getOrNull(index + 1)
    fun previous(): PdfTwoColumnQuadrant? = entries.getOrNull(index - 1)
}

data class PdfDocumentInfo(
    val title: String,
    val pageCount: Int
)

/**
 * Pure margin auto-cropper, asymmetric two-column gutter detector, quadrant splitter,
 * and hard-wrap text reflower matching iOS `PDFSmartReflowEngine.swift` 1:1.
 */
object PdfSmartReflowEngine {
    const val SAFETY_PADDING_RATIO = 0.03f
    const val WHITE_LUMINANCE_THRESHOLD = 242

    private val sentenceEnders = setOf('。', '！', '？', '.', '!', '?', ';', ':', '：', '”', '’', '」', '』')

    fun computeContentBoundingBox(
        width: Int,
        height: Int,
        luminanceAt: (x: Int, y: Int) -> Int
    ): NormalizedPanelRect {
        if (width <= 4 || height <= 4) return NormalizedPanelRect(0f, 0f, 1f, 1f)
        var minX = width
        var maxX = -1
        var minY = height
        var maxY = -1

        for (y in 0 until height) {
            for (x in 0 until width) {
                if (luminanceAt(x, y) < WHITE_LUMINANCE_THRESHOLD) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX <= minX || maxY <= minY) return NormalizedPanelRect(0f, 0f, 1f, 1f)

        val normMinX = minX.toFloat() / width.toFloat()
        val normMaxX = (maxX + 1).toFloat() / width.toFloat()
        val normMinY = minY.toFloat() / height.toFloat()
        val normMaxY = (maxY + 1).toFloat() / height.toFloat()

        if (normMaxX - normMinX < 0.18f || normMaxY - normMinY < 0.12f) {
            return NormalizedPanelRect(0f, 0f, 1f, 1f)
        }
        val padMinX = max(0f, normMinX - SAFETY_PADDING_RATIO)
        val padMaxX = min(1f, normMaxX + SAFETY_PADDING_RATIO)
        val padMinY = max(0f, normMinY - SAFETY_PADDING_RATIO)
        val padMaxY = min(1f, normMaxY + SAFETY_PADDING_RATIO)
        return NormalizedPanelRect(
            left = padMinX,
            top = padMinY,
            width = max(0.2f, padMaxX - padMinX),
            height = max(0.2f, padMaxY - padMinY)
        )
    }

    fun detectColumnSplitRatio(
        width: Int,
        height: Int,
        luminanceAt: (x: Int, y: Int) -> Int
    ): Float {
        if (width < 20 || height < 20) return 0.5f
        val minX = (width * 0.38f).toInt()
        val maxX = (width * 0.62f).toInt()
        val minY = (height * 0.12f).toInt()
        val maxY = (height * 0.88f).toInt()
        if (minX >= maxX || minY >= maxY) return 0.5f

        var bestX = width / 2
        var bestInk = Int.MAX_VALUE
        for (x in minX..maxX) {
            var ink = 0
            var y = minY
            while (y < maxY) {
                if (luminanceAt(x, y) < 235) ink++
                y += 2
            }
            if (ink < bestInk) {
                bestInk = ink
                bestX = x
            }
        }
        return (bestX.toFloat() / width.toFloat()).coerceIn(0.38f, 0.62f)
    }

    fun quadrantRect(
        contentBounds: NormalizedPanelRect,
        quadrant: PdfTwoColumnQuadrant,
        overlapRatio: Float = 0.04f,
        splitXRatio: Float = 0.5f
    ): NormalizedPanelRect {
        val clampedSplit = splitXRatio.coerceIn(0.38f, 0.62f)
        val splitW = contentBounds.width * clampedSplit
        val halfH = contentBounds.height * 0.5f
        val overlapX = contentBounds.width * overlapRatio
        val overlapY = contentBounds.height * overlapRatio

        return when (quadrant) {
            PdfTwoColumnQuadrant.TOP_LEFT -> NormalizedPanelRect(
                left = contentBounds.left,
                top = contentBounds.top,
                width = min(contentBounds.width, splitW + overlapX),
                height = min(contentBounds.height, halfH + overlapY)
            )
            PdfTwoColumnQuadrant.BOTTOM_LEFT -> {
                val y = max(contentBounds.top, contentBounds.top + halfH - overlapY)
                NormalizedPanelRect(
                    left = contentBounds.left,
                    top = y,
                    width = min(contentBounds.width, splitW + overlapX),
                    height = contentBounds.bottom - y
                )
            }
            PdfTwoColumnQuadrant.TOP_RIGHT -> {
                val x = max(contentBounds.left, contentBounds.left + splitW - overlapX)
                NormalizedPanelRect(
                    left = x,
                    top = contentBounds.top,
                    width = contentBounds.right - x,
                    height = min(contentBounds.height, halfH + overlapY)
                )
            }
            PdfTwoColumnQuadrant.BOTTOM_RIGHT -> {
                val x = max(contentBounds.left, contentBounds.left + splitW - overlapX)
                val y = max(contentBounds.top, contentBounds.top + halfH - overlapY)
                NormalizedPanelRect(
                    left = x,
                    top = y,
                    width = contentBounds.right - x,
                    height = contentBounds.bottom - y
                )
            }
        }
    }

    /**
     * Cleans hard line-wraps from extracted PDF text into flowing paragraphs,
     * de-hyphenating English words and preserving headings/bullets.
     */
    fun reflowExtractedText(raw: String): List<String> {
        val rawLines = raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val paragraphs = ArrayList<String>()
        val buffer = StringBuilder()

        fun flush() {
            val trimmed = buffer.toString().trim()
            if (trimmed.isNotEmpty()) paragraphs.add(trimmed)
            buffer.setLength(0)
        }

        for (line in rawLines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                flush()
                continue
            }

            val isBulletOrHeading = trimmed.startsWith("- ") ||
                trimmed.startsWith("• ") ||
                trimmed.startsWith("· ") ||
                (trimmed.startsWith("第") && trimmed.length <= 22) ||
                (trimmed.first().isDigit() && (trimmed.contains(". ") || trimmed.contains("、")))
            if (isBulletOrHeading && buffer.isNotEmpty()) {
                flush()
            }

            if (buffer.isEmpty()) {
                buffer.append(trimmed)
            } else if (buffer.last() == '-' && trimmed.first().isLetter()) {
                buffer.deleteCharAt(buffer.length - 1)
                buffer.append(trimmed)
            } else {
                val needsSpace = buffer.last().code < 128 && trimmed.first().code < 128
                if (needsSpace) buffer.append(' ')
                buffer.append(trimmed)
            }

            if (isBulletOrHeading && trimmed.length <= 22) {
                flush()
            } else if (trimmed.last() in sentenceEnders && trimmed.length < 26) {
                flush()
            }
        }
        flush()
        return paragraphs
    }
}

/**
 * Android native [PdfRenderer] page metadata & bitmap renderer (zero GMS / zero PDFium bloat).
 */
object LocalPdfEngine {
    fun readMetadata(pdfFile: File): PdfDocumentInfo {
        if (!pdfFile.isFile) return PdfDocumentInfo(pdfFile.nameWithoutExtension, 0)
        return ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                PdfDocumentInfo(
                    title = pdfFile.nameWithoutExtension.ifBlank { "PDF 文档" },
                    pageCount = renderer.pageCount
                )
            }
        }
    }

    fun renderPageBitmap(pdfFile: File, pageIndex: Int, maxWidthPx: Int = 1440): Bitmap? {
        if (!pdfFile.isFile) return null
        return ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (pageIndex !in 0 until renderer.pageCount) return null
                renderer.openPage(pageIndex).use { page ->
                    val scale = (maxWidthPx.toFloat() / max(1, page.width).toFloat()).coerceIn(0.5f, 3.0f)
                    val bmpW = (page.width * scale).roundToInt().coerceAtLeast(1)
                    val bmpH = (page.height * scale).roundToInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    }
}
