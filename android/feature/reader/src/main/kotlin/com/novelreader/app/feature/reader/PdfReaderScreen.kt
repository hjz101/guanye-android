package com.novelreader.app.feature.reader

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.reader.media.LocalPdfEngine
import com.novelreader.app.core.reader.media.PdfSmartReflowEngine
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Phase 3 PDF Reader Screen with native `PdfRenderer` bitmap viewer, Smart Reflow text toggle,
 * and collapsible Liquid Glass page slider HUD.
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
            .pointerInput(Unit) {
                detectTapGestures { hudVisible = !hudVisible }
            }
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
        }

        AnimatedVisibility(
            visible = hudVisible,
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
                horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                    onClick = { smartReflowEnabled = !smartReflowEnabled },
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
