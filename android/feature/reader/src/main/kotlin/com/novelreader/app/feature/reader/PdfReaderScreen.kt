package com.novelreader.app.feature.reader

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.reader.media.LocalPdfEngine
import com.novelreader.app.core.reader.media.PdfSmartReflowEngine
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.theme.ThemeColorUtils
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

data class PdfInkStroke(
    val colorHex: String,
    val strokeWidthPx: Float,
    val points: List<Offset>
)

data class PdfHighlightExcerpt(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val excerpt: String,
    val colorHex: String
)

/**
 * PDF Reader Screen with native `PdfRenderer` bitmap viewer, Smart Reflow text toggle,
 * per-page Compose `Canvas` ink annotation stroke layer, highlight excerpt list,
 * and collapsible Liquid Glass page slider HUD (mirroring iOS `PDFInkAndHighlightSupport.swift`).
 */
@Composable
fun PdfReaderScreen(
    bookTitle: String,
    pdfFile: File?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    extractedPageTextProvider: ((pageIndex: Int) -> String)? = null,
    initialPageIndex: Int = 0,
    onPageChanged: (Int) -> Unit = {},
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    HideMainDockEffect(active = true)

    var pageCount by remember { mutableIntStateOf(0) }
    var currentPage by remember { mutableIntStateOf(initialPageIndex.coerceAtLeast(0)) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var smartReflowEnabled by remember { mutableStateOf(false) }
    var hudVisible by remember { mutableStateOf(true) }
    var inkModeEnabled by remember { mutableStateOf(false) }
    var activeInkColor by remember { mutableStateOf(HighlightInkColor.CINNABAR) }
    var showHighlightsSheet by remember { mutableStateOf(false) }
    var highlightInput by remember { mutableStateOf("") }

    val strokesByPage = remember { mutableStateMapOf<Int, List<PdfInkStroke>>() }
    var activeStrokePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var pdfHighlights by remember { mutableStateOf<List<PdfHighlightExcerpt>>(emptyList()) }

    LaunchedEffect(pdfFile) {
        if (pdfFile != null && pdfFile.isFile) {
            val meta = withContext(Dispatchers.IO) { runCatching { LocalPdfEngine.readMetadata(pdfFile) }.getOrNull() }
            pageCount = meta?.pageCount ?: 0
            if (pageCount > 0 && currentPage >= pageCount) {
                currentPage = pageCount - 1
            }
        }
    }

    LaunchedEffect(pdfFile, currentPage, smartReflowEnabled) {
        onPageChanged(currentPage)
        if (!smartReflowEnabled && pdfFile != null && pdfFile.isFile && pageCount > 0) {
            pageBitmap = withContext(Dispatchers.IO) {
                runCatching { LocalPdfEngine.renderPageBitmap(pdfFile, currentPage) }.getOrNull()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvasTop)
            .then(
                if (!inkModeEnabled) {
                    Modifier.pointerInput(Unit) {
                        detectTapGestures { hudVisible = !hudVisible }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        if (smartReflowEnabled) {
            val rawText = remember(currentPage, extractedPageTextProvider) {
                extractedPageTextProvider?.invoke(currentPage).orEmpty()
            }
            val paragraphs = remember(rawText) { PdfSmartReflowEngine.reflowExtractedText(rawText) }
            if (paragraphs.isEmpty()) {
                Text(
                    text = "当前页为扫描图像或无可重排文本，点击右上角切回原版页面。",
                    color = palette.inkSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 32.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 68.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(paragraphs) { paragraph ->
                        Text(
                            text = "\u3000\u3000$paragraph",
                            color = palette.inkPrimary,
                            fontSize = 18.sp,
                            lineHeight = 29.sp
                        )
                    }
                }
            }
        } else {
            val bmp = pageBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "PDF 第 ${currentPage + 1} 页",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                )
            } else {
                Text(
                    text = if (pdfFile == null || !pdfFile.isFile) "未找到 PDF 文件" else "正在渲染第 ${currentPage + 1} 页…",
                    color = palette.inkSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Per-page Compose Canvas ink annotation layer
            val pageStrokes = strokesByPage[currentPage].orEmpty()
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (inkModeEnabled) {
                            Modifier.pointerInput(currentPage, activeInkColor) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        activeStrokePoints = listOf(start)
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        activeStrokePoints = activeStrokePoints + change.position
                                    },
                                    onDragEnd = {
                                        if (activeStrokePoints.size >= 2) {
                                            val updated = strokesByPage[currentPage].orEmpty() +
                                                PdfInkStroke(
                                                    colorHex = activeInkColor.hex,
                                                    strokeWidthPx = 6f,
                                                    points = activeStrokePoints
                                                )
                                            strokesByPage[currentPage] = updated
                                        }
                                        activeStrokePoints = emptyList()
                                    },
                                    onDragCancel = {
                                        activeStrokePoints = emptyList()
                                    }
                                )
                            }
                        } else {
                            Modifier
                        }
                    )
            ) {
                fun drawStroke(stroke: PdfInkStroke) {
                    if (stroke.points.size < 2) return
                    val path = Path().apply {
                        moveTo(stroke.points.first().x, stroke.points.first().y)
                        for (i in 1 until stroke.points.size) {
                            lineTo(stroke.points[i].x, stroke.points[i].y)
                        }
                    }
                    val color = ThemeColorUtils.parseHexColor(stroke.colorHex) ?: palette.accent
                    drawPath(
                        path = path,
                        color = color.copy(alpha = 0.78f),
                        style = Stroke(width = stroke.strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                pageStrokes.forEach { drawStroke(it) }
                if (activeStrokePoints.size >= 2) {
                    drawStroke(PdfInkStroke(activeInkColor.hex, 6f, activeStrokePoints))
                }
            }
        }

        // Top Liquid Glass HUD
        AnimatedVisibility(
            visible = hudVisible || inkModeEnabled,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidGlassIconOrb(onClick = onBack, palette = palette, contentDescription = "返回") {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = palette.inkPrimary)
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp)
                        .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(22.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(bookTitle, color = palette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = if (pageCount > 0) "第 ${currentPage + 1} / $pageCount 页" else "PDF 阅读器",
                        color = palette.inkSecondary,
                        fontSize = 11.sp
                    )
                }
                LiquidGlassIconOrb(
                    onClick = {
                        inkModeEnabled = !inkModeEnabled
                        if (inkModeEnabled) smartReflowEnabled = false
                    },
                    palette = palette,
                    tint = if (inkModeEnabled) palette.accent.copy(alpha = 0.22f) else null,
                    contentDescription = if (inkModeEnabled) "退出手绘批注" else "手绘墨迹批注"
                ) {
                    Icon(Icons.Rounded.Draw, contentDescription = null, tint = if (inkModeEnabled) palette.accent else palette.inkPrimary)
                }
                LiquidGlassIconOrb(
                    onClick = { showHighlightsSheet = !showHighlightsSheet },
                    palette = palette,
                    tint = if (showHighlightsSheet) palette.accent.copy(alpha = 0.22f) else null,
                    contentDescription = "PDF 摘录列表"
                ) {
                    Icon(Icons.Rounded.BookmarkBorder, contentDescription = null, tint = if (showHighlightsSheet) palette.accent else palette.inkPrimary)
                }
                LiquidGlassIconOrb(
                    onClick = {
                        smartReflowEnabled = !smartReflowEnabled
                        if (smartReflowEnabled) inkModeEnabled = false
                    },
                    palette = palette,
                    tint = if (smartReflowEnabled) palette.accent.copy(alpha = 0.22f) else null,
                    contentDescription = if (smartReflowEnabled) "切换原版页面" else "开启智能重排"
                ) {
                    Icon(
                        imageVector = if (smartReflowEnabled) Icons.Rounded.PictureAsPdf else Icons.AutoMirrored.Rounded.Article,
                        contentDescription = null,
                        tint = if (smartReflowEnabled) palette.accent else palette.inkPrimary
                    )
                }
            }
        }

        // Ink toolbar when inkModeEnabled
        if (inkModeEnabled) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(24.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HighlightInkColor.entries.forEach { ink ->
                    val swatch = ThemeColorUtils.parseHexColor(ink.hex) ?: palette.accent
                    val selected = activeInkColor == ink
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { activeInkColor = ink },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(if (selected) 2.5.dp else 1.dp, if (selected) palette.inkPrimary else palette.cardBorder, CircleShape)
                        )
                    }
                }
                LiquidGlassIconOrb(
                    onClick = {
                        val list = strokesByPage[currentPage].orEmpty()
                        if (list.isNotEmpty()) strokesByPage[currentPage] = list.dropLast(1)
                    },
                    palette = palette,
                    contentDescription = "撤销一笔"
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, tint = palette.inkPrimary)
                }
                LiquidGlassIconOrb(
                    onClick = { strokesByPage.remove(currentPage) },
                    palette = palette,
                    contentDescription = "清空本页墨迹"
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = palette.destructiveInk)
                }
            }
        } else if (showHighlightsSheet) {
            // PDF highlight excerpts drawer
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .fillMaxWidth()
                    .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(24.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("PDF 高亮摘录 (${pdfHighlights.size})", color = palette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { showHighlightsSheet = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = palette.inkPrimary)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = highlightInput,
                        onValueChange = { highlightInput = it },
                        label = { Text("记录本页摘录", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    LiquidGlassCapsuleButton(
                        onClick = {
                            val excerpt = highlightInput.trim().ifEmpty {
                                extractedPageTextProvider?.invoke(currentPage)?.trim()?.take(80).orEmpty()
                            }
                            if (excerpt.isNotEmpty()) {
                                pdfHighlights = listOf(
                                    PdfHighlightExcerpt(
                                        pageIndex = currentPage,
                                        excerpt = excerpt,
                                        colorHex = activeInkColor.hex
                                    )
                                ) + pdfHighlights
                                highlightInput = ""
                            }
                        },
                        palette = palette
                    ) {
                        Text("摘录", color = palette.accent, fontSize = 12.sp)
                    }
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(pdfHighlights, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.cardSurface)
                                .clickable {
                                    currentPage = item.pageIndex
                                    showHighlightsSheet = false
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("第 ${item.pageIndex + 1} 页", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                Text(item.excerpt, color = palette.inkPrimary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable { pdfHighlights = pdfHighlights.filterNot { it.id == item.id } },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除摘录", tint = palette.inkMuted)
                            }
                        }
                    }
                }
            }
        } else {
            AnimatedVisibility(
                visible = hudVisible && pageCount > 1,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(24.dp))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("${currentPage + 1}", color = palette.inkPrimary, fontSize = 12.sp)
                    Slider(
                        value = currentPage.toFloat().coerceIn(0f, (pageCount - 1).toFloat()),
                        onValueChange = { currentPage = it.roundToInt() },
                        valueRange = 0f..(pageCount - 1).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.accent,
                            inactiveTrackColor = palette.cardBorder
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Text("$pageCount", color = palette.inkSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}
