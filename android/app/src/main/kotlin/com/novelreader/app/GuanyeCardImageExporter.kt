package com.novelreader.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.theme.AppSkinPalette
import java.io.ByteArrayOutputStream

/**
 * Renders shareable quote cards, completion cards, and booklist posters into PNG bytes
 * driven strictly by [AppSkinPalette] (zero hardcoded colors, zero external dependencies).
 */
object GuanyeCardImageExporter {

    fun renderQuoteCardPng(
        bookTitle: String,
        author: String,
        quoteText: String,
        paperLabel: String,
        palette: AppSkinPalette
    ): ByteArray {
        val width = 1080
        val height = 1440
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawCardBackdrop(canvas, width, height, palette)

        val accentPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accent.toArgb()
            textSize = 42f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText("「 观页书摘 · $paperLabel 」", 96f, 180f, accentPaint)

        val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkPrimary.toArgb()
            textSize = 52f
            typeface = Typeface.SERIF
        }
        val layout = StaticLayout.Builder
            .obtain(quoteText.trim().ifEmpty { "读书之乐，在于片刻静气。" }, 0, quoteText.trim().ifEmpty { "读书之乐，在于片刻静气。" }.length, quotePaint, width - 192)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(22f, 1.15f)
            .setMaxLines(14)
            .build()
        canvas.save()
        canvas.translate(96f, 280f)
        layout.draw(canvas)
        canvas.restore()

        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkSecondary.toArgb()
            textSize = 36f
            typeface = Typeface.SERIF
        }
        canvas.drawText("—— 《$bookTitle》 · ${author.ifBlank { "未知作者" }}", 96f, height - 150f, footerPaint)
        return encodePng(bitmap)
    }

    fun renderCompletionCardPng(
        bookTitle: String,
        author: String,
        summaryText: String,
        stars: Int,
        palette: AppSkinPalette
    ): ByteArray {
        val width = 1080
        val height = 1440
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawCardBackdrop(canvas, width, height, palette)

        val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accent.toArgb()
            textSize = 42f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText("观页 · 完结纪念", 96f, 175f, badgePaint)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkPrimary.toArgb()
            textSize = 64f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText("《$bookTitle》", 96f, 280f, titlePaint)

        val starsText = "★".repeat(stars.coerceIn(1, 5)) + "☆".repeat((5 - stars.coerceIn(1, 5)).coerceAtLeast(0))
        canvas.drawText(starsText, 96f, 360f, badgePaint)

        val bodyText = summaryText.trim().ifEmpty { "全书读毕，留此纪念。" }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkPrimary.toArgb()
            textSize = 44f
            typeface = Typeface.SERIF
        }
        val layout = StaticLayout.Builder
            .obtain(bodyText, 0, bodyText.length, bodyPaint, width - 192)
            .setLineSpacing(18f, 1.15f)
            .setMaxLines(14)
            .build()
        canvas.save()
        canvas.translate(96f, 440f)
        layout.draw(canvas)
        canvas.restore()

        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkSecondary.toArgb()
            textSize = 34f
        }
        canvas.drawText("作者：${author.ifBlank { "未知作者" }} · 观页阅读", 96f, height - 140f, footerPaint)
        return encodePng(bitmap)
    }

    fun renderBooklistPosterPng(
        title: String,
        books: List<BookEntity>,
        palette: AppSkinPalette
    ): ByteArray {
        val width = 1080
        val height = (520 + books.take(12).size * 92).coerceIn(960, 1920)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawCardBackdrop(canvas, width, height, palette)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkPrimary.toArgb()
            textSize = 62f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText(title.ifBlank { "我的观页书单" }, 96f, 190f, titlePaint)

        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accent.toArgb()
            textSize = 36f
        }
        canvas.drawText("共收录 ${books.size} 本好书", 96f, 255f, subPaint)

        val rowPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkPrimary.toArgb()
            textSize = 40f
        }
        val authorPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkSecondary.toArgb()
            textSize = 30f
        }
        var y = 350f
        books.take(12).forEachIndexed { idx, book ->
            canvas.drawText("${idx + 1}. 《${book.title}》", 96f, y, rowPaint)
            canvas.drawText(book.author.ifBlank { "未知作者" }, 132f, y + 36f, authorPaint)
            y += 90f
        }
        return encodePng(bitmap)
    }

    private fun drawCardBackdrop(canvas: Canvas, width: Int, height: Int, palette: AppSkinPalette) {
        canvas.drawColor(palette.canvasTop.toArgb())
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.cardSurface.toArgb()
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.cardBorder.toArgb()
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val rect = RectF(48f, 64f, width - 48f, height - 64f)
        canvas.drawRoundRect(rect, 44f, 44f, cardPaint)
        canvas.drawRoundRect(rect, 44f, 44f, borderPaint)
    }

    private fun encodePng(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }
}
