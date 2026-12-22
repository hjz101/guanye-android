package com.novelreader.app.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.novelreader.app.core.reader.media.MangaBubbleOverlay
import com.novelreader.app.core.reader.media.MangaPanelDetector
import com.novelreader.app.core.reader.media.MangaReadingMode
import com.novelreader.app.core.reader.media.NormalizedPanelRect
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Phase 3 Manga Reader supporting Webtoon vertical scroll, RTL/LTR/Double-Page horizontal paging,
 * pinch-to-zoom, Guided View panel stepper, and GMS-free bubble translation overlay.
 */
@Composable
fun MangaReaderScreen(
    bookTitle: String,
    chapterTitle: String,
    pageModels: List<Any>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialMode: MangaReadingMode = MangaReadingMode.WEBTOON,
    bubbleOverlaysByPage: Map<Int, List<MangaBubbleOverlay>> = emptyMap(),
    panelsByPage: Map<Int, List<NormalizedPanelRect>> = emptyMap(),
    onRequestBubbleTranslate: (pageIndex: Int) -> Unit = {},
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    HideMainDockEffect(active = true)

    var readingMode by remember { mutableStateOf(initialMode) }
    var hudVisible by remember { mutableStateOf(false) }
    var guidedViewEnabled by remember { mutableStateOf(false) }
    var guidedPanelIndex by remember { mutableIntStateOf(0) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var currentPageIdx by remember { mutableIntStateOf(0) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvasTop)
            .pointerInput(readingMode) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (zoomScale * zoom).coerceIn(1f, 3.5f)
                    zoomScale = nextScale
                    panOffset = if (nextScale <= 1.01f) Offset.Zero else panOffset + pan
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { hudVisible = !hudVisible }
            }
    ) {
        if (pageModels.isEmpty()) {
            Text(
                text = "暂无可显示的漫画页面",
                color = palette.inkSecondary,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center)
            )
        } else if (readingMode == MangaReadingMode.WEBTOON) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    }
            ) {
                itemsIndexed(pageModels) { index, model ->
                    MangaPageImageWithOverlays(
                        model = model,
                        overlays = bubbleOverlaysByPage[index].orEmpty(),
                        activePanel = null,
                        palette = palette,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
            val isDouble = readingMode == MangaReadingMode.DOUBLE_PAGE
            val pageCount = if (isDouble) (pageModels.size + 1) / 2 else pageModels.size
            val pagerState = rememberPagerState(pageCount = { pageCount.coerceAtLeast(1) })
            val scope = rememberCoroutineScope()
            currentPageIdx = pagerState.currentPage

            HorizontalPager(
                state = pagerState,
                reverseLayout = readingMode == MangaReadingMode.RTL,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                if (isDouble) {
                    val leftIdx = page * 2
                    val rightIdx = leftIdx + 1
                    Row(modifier = Modifier.fillMaxSize()) {
                        MangaPageImageWithOverlays(
                            model = pageModels.getOrNull(leftIdx),
                            overlays = bubbleOverlaysByPage[leftIdx].orEmpty(),
                            activePanel = null,
                            palette = palette,
                            modifier = Modifier.weight(1f).fillMaxSize()
                        )
                        if (rightIdx < pageModels.size) {
                            MangaPageImageWithOverlays(
                                model = pageModels[rightIdx],
                                overlays = bubbleOverlaysByPage[rightIdx].orEmpty(),
                                activePanel = null,
                                palette = palette,
                                modifier = Modifier.weight(1f).fillMaxSize()
                            )
                        }
                    }
                } else {
                    val panels = panelsByPage[page]
                        ?: remember(readingMode) { MangaPanelDetector.fallbackQuadrants(readingMode == MangaReadingMode.RTL) }
                    val activePanel = if (guidedViewEnabled) panels.getOrNull(guidedPanelIndex % panels.size) else null
                    MangaPageImageWithOverlays(
                        model = pageModels[page],
                        overlays = bubbleOverlaysByPage[page].orEmpty(),
                        activePanel = activePanel,
                        palette = palette,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (activePanel != null) {
                                    val targetZoom = (1f / maxOf(activePanel.width, activePanel.height)).coerceIn(1.2f, 2.6f)
                                    scaleX = targetZoom
                                    scaleY = targetZoom
                                    translationX = (0.5f - (activePanel.left + activePanel.width * 0.5f)) * size.width * targetZoom
                                    translationY = (0.5f - (activePanel.top + activePanel.height * 0.5f)) * size.height * targetZoom
                                } else {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                }
                            }
                    )
                }
            }

            // Guided View stepper pill when active
            if (guidedViewEnabled) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 92.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiquidGlassCapsuleButton(
                        onClick = { guidedPanelIndex = (guidedPanelIndex - 1).coerceAtLeast(0) },
                        palette = palette
                    ) { Text("上一分镜", color = palette.inkPrimary, fontSize = 12.sp) }
                    LiquidGlassCapsuleButton(
                        onClick = {
                            val panels = panelsByPage[pagerState.currentPage]
                                ?: MangaPanelDetector.fallbackQuadrants(readingMode == MangaReadingMode.RTL)
                            if (guidedPanelIndex + 1 < panels.size) {
                                guidedPanelIndex++
                            } else if (pagerState.currentPage + 1 < pageCount) {
                                guidedPanelIndex = 0
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                            }
                        },
                        palette = palette
                    ) { Text("下一分镜", color = palette.accent, fontSize = 12.sp) }
                }
            }
        }

        // Collapsible Liquid Glass HUD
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
                    Text(chapterTitle.ifEmpty { bookTitle }, color = palette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("$bookTitle · 共 ${pageModels.size} 页", color = palette.inkSecondary, fontSize = 11.sp, maxLines = 1)
                }
                LiquidGlassIconOrb(
                    onClick = { onRequestBubbleTranslate(currentPageIdx) },
                    palette = palette,
                    contentDescription = "漫画气泡翻译"
                ) {
                    Icon(Icons.Rounded.Translate, contentDescription = null, tint = palette.inkPrimary)
                }
                LiquidGlassIconOrb(
                    onClick = {
                        guidedViewEnabled = !guidedViewEnabled
                        guidedPanelIndex = 0
                    },
                    palette = palette,
                    tint = if (guidedViewEnabled) palette.accent.copy(alpha = 0.22f) else null,
                    contentDescription = "智能分镜"
                ) {
                    Icon(Icons.Rounded.CropFree, contentDescription = null, tint = if (guidedViewEnabled) palette.accent else palette.inkPrimary)
                }
            }
        }

        AnimatedVisibility(
            visible = hudVisible,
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
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MangaReadingMode.entries.forEach { mode ->
                    val selected = readingMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) palette.accent.copy(alpha = 0.18f) else palette.cardSurface)
                            .border(1.dp, if (selected) palette.accent else palette.cardBorder, RoundedCornerShape(14.dp))
                            .clickable {
                                readingMode = mode
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.displayName,
                            color = if (selected) palette.accent else palette.inkPrimary,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaPageImageWithOverlays(
    model: Any?,
    overlays: List<MangaBubbleOverlay>,
    activePanel: NormalizedPanelRect?,
    palette: AppSkinPalette,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = "漫画页面",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        overlays.forEach { bubble ->
            val x = (bubble.leftRatio * widthPx).roundToInt()
            val y = (bubble.topRatio * heightPx).roundToInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(x, y) }
                    .widthIn(max = 220.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.cardElevated.copy(alpha = 0.92f))
                    .border(1.dp, palette.cardBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = bubble.translatedText.ifBlank { bubble.originalText },
                    color = palette.inkPrimary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }

        @Suppress("UNUSED_VARIABLE")
        val panelMarker = activePanel
    }
}
