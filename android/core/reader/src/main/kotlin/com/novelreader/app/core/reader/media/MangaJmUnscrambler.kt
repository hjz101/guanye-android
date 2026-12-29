package com.novelreader.app.core.reader.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import java.net.URI
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

data class StripCopyInstruction(
    val stripIndex: Int,
    val srcTopY: Int,
    val dstTopY: Int,
    val height: Int
)

/**
 * Native JMComic3 vertical-strip unscrambler (`/media/photos/<aid>/<page>.(webp|jpg|jpeg|png)` with `aid >= 220980`),
 * 1:1 port of iOS `JMMangaImageUnscrambler` in `MangaMediaSupport.swift`.
 */
object MangaJmUnscrambler {

    private const val SCRAMBLE_START_ALBUM_ID = 220_980
    private val PHOTO_PATH_REGEX = Regex("""/media/photos/(\d+)/(\d+)\.(?:webp|jpe?g|png)$""", RegexOption.IGNORE_CASE)
    private val STRIP_COUNTS = intArrayOf(2, 4, 6, 8, 10, 12, 14, 16, 18, 20)

    fun computeSliceCount(urlString: String): Int? {
        if (urlString.isBlank()) return null
        val path = runCatching { URI(urlString).path }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: urlString.substringBefore('?').substringBefore('#')
        if (path.endsWith(".gif", ignoreCase = true)) return null
        val match = PHOTO_PATH_REGEX.find(path) ?: return null
        val aidStr = match.groupValues.getOrNull(1).orEmpty()
        val pageStr = match.groupValues.getOrNull(2).orEmpty()
        val aid = aidStr.toIntOrNull() ?: return null
        if (aid < SCRAMBLE_START_ALBUM_ID) return null
        return computeSliceCount(aid = aid, aidStr = aidStr, pageStr = pageStr)
    }

    fun computeSliceCount(aid: Int, aidStr: String = aid.toString(), pageStr: String): Int? {
        if (aid < SCRAMBLE_START_ALBUM_ID) return null
        val digest = MessageDigest.getInstance("MD5").digest((aidStr + pageStr).toByteArray(Charsets.UTF_8))
        if (digest.isEmpty()) return 10
        val lastByte = digest.last().toInt() and 0xFF
        val lastNibble = lastByte and 0x0F
        val lastHexAscii = if (lastNibble < 10) (48 + lastNibble) else (87 + lastNibble)
        val bucket = when {
            aid in 268_850..421_925 -> lastHexAscii % 10
            aid >= 421_926 -> lastHexAscii % 8
            else -> return 10
        }
        return if (bucket in STRIP_COUNTS.indices) STRIP_COUNTS[bucket] else 10
    }

    /**
     * Pure-Kotlin reverse-strip coordinate plan (top-left Android/Canvas coordinates) so strip math
     * is 100% unit-testable on JVM without Android graphics dependencies.
     */
    fun computeStripLayout(imageHeight: Int, stripCount: Int): List<StripCopyInstruction> {
        if (stripCount <= 1 || imageHeight < stripCount) return emptyList()
        val copyH = imageHeight / stripCount
        val rem = imageHeight % stripCount
        val instructions = ArrayList<StripCopyInstruction>(stripCount)
        var dstTopY = 0
        for (i in 0 until stripCount) {
            val sh = if (i == 0) copyH + rem else copyH
            val srcTopY = imageHeight - dstTopY - sh
            instructions.add(
                StripCopyInstruction(
                    stripIndex = i,
                    srcTopY = srcTopY,
                    dstTopY = dstTopY,
                    height = sh
                )
            )
            dstTopY += sh
        }
        return instructions
    }

    fun unscrambleBitmap(source: Bitmap, stripCount: Int, maxPixelSize: Int = 2400): Bitmap {
        val w = source.width
        val h = source.height
        val instructions = computeStripLayout(h, stripCount)
        if (instructions.isEmpty() || w <= 0) return source

        val safeConfig = when (val c = source.config) {
            null, Bitmap.Config.HARDWARE -> Bitmap.Config.ARGB_8888
            else -> c
        }
        val softwareSource = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }
        val restored = Bitmap.createBitmap(w, h, safeConfig)
        val canvas = Canvas(restored)
        for (step in instructions) {
            val srcRect = Rect(0, step.srcTopY, w, step.srcTopY + step.height)
            val dstRect = Rect(0, step.dstTopY, w, step.dstTopY + step.height)
            canvas.drawBitmap(softwareSource, srcRect, dstRect, null)
        }
        if (softwareSource !== source) softwareSource.recycle()

        val longest = max(w, h)
        if (maxPixelSize <= 0 || longest <= maxPixelSize) return restored
        val scale = maxPixelSize.toDouble() / longest.toDouble()
        val targetW = max(1, (w * scale).roundToInt())
        val targetH = max(1, (h * scale).roundToInt())
        val scaled = Bitmap.createScaledBitmap(restored, targetW, targetH, true)
        if (scaled !== restored) restored.recycle()
        return scaled
    }
}
