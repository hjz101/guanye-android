package com.novelreader.app.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import android.graphics.Bitmap
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import com.novelreader.app.core.reader.media.MangaBubbleOverlay
import com.novelreader.app.core.reader.media.MangaJmUnscrambler
import com.novelreader.app.core.reader.media.MangaMotionDramaEngine
import com.novelreader.app.core.reader.media.MangaPanelDetector
import com.novelreader.app.core.reader.media.MangaReadingMode
import com.novelreader.app.core.reader.media.NormalizedPanelRect
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Manga Reader supporting Webtoon vertical scroll, RTL/LTR/Double-Page (`+1` spread offset),
 * pinch-to-zoom, Guided View panel stepper, Motion Drama auto-pan mode, JM strip unscrambler toggle,
 * single-line non-wrapping bottom HUD, and GMS-free bubble translation overlay.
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
    var spreadOffsetEnabled by remember { mutableStateOf(false) }
    var jmUnscrambleEnabled by remember { mutableStateOf(true) }
    var motionDramaActive by remember { mutableStateOf(false) }
    var motionDramaPaused by remember { mutableStateOf(false) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var currentPageIdx by remember { mutableIntStateOf(0) }

    val spreadPairs = remember(pageModels.size, spreadOffsetEnabled) {
        MangaMotionDramaEngine.computeSpreadPairs(pageModels.size, spreadOffsetEnabled)
    }

    val currentPageUrl = pageModels.getOrNull(currentPageIdx) as? String
    val detectedJmStrips = remember(currentPageUrl, jmUnscrambleEnabled) {
        if (jmUnscrambleEnabled && currentPageUrl != null) MangaJmUnscrambler.computeSliceCount(currentPageUrl) else null
    }

    val currentMotionSteps = remember(currentPageIdx, panelsByPage, bubbleOverlaysByPage, readingMode) {
        MangaMotionDramaEngine.buildMotionSequence(
            pageIndex = currentPageIdx,
            panels = panelsByPage[currentPageIdx].orEmpty(),
            bubbles = bubbleOverlaysByPage[currentPageIdx].orEmpty(),
            rightToLeft = readingMode == MangaReadingMode.RTL
        )
    }
    val activeMotionStep = if (motionDramaActive && currentMotionSteps.isNotEmpty()) {
        currentMotionSteps[guidedPanelIndex.coerceIn(0, currentMotionSteps.lastIndex)]
    } else null

    LaunchedEffect(motionDramaActive, motionDramaPaused, currentPageIdx, guidedPanelIndex, currentMotionSteps) {
        if (motionDramaActive && !motionDramaPaused && currentMotionSteps.isNotEmpty()) {
            val step = currentMotionSteps[guidedPanelIndex.coerceIn(0, currentMotionSteps.lastIndex)]
            delay(step.holdDurationMillis)
            if (guidedPanelIndex + 1 < currentMotionSteps.size) {
                guidedPanelIndex++
            } else {
                guidedPanelIndex = 0
            }
        }
    }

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
                        jmUnscrambleEnabled = jmUnscrambleEnabled,
                        palette = palette,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
            val isDouble = readingMode == MangaReadingMode.DOUBLE_PAGE
            val pageCount = if (isDouble) spreadPairs.size else pageModels.size
            val pagerState = rememberPagerState(pageCount = { pageCount.coerceAtLeast(1) })
            val scope = rememberCoroutineScope()
            currentPageIdx = if (isDouble) {
                spreadPairs.getOrNull(pagerState.currentPage)?.first ?: 0
            } else {
                pagerState.currentPage
            }

            HorizontalPager(
                state = pagerState,
                reverseLayout = readingMode == MangaReadingMode.RTL,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                if (isDouble) {
                    val pair = spreadPairs.getOrNull(page)
                    val firstIdx = pair?.first ?: (page * 2)
                    val secondIdx = pair?.second
                    Row(modifier = Modifier.fillMaxSize()) {
                        MangaPageImageWithOverlays(
                            model = pageModels.getOrNull(firstIdx),
                            overlays = bubbleOverlaysByPage[firstIdx].orEmpty(),
                            activePanel = null,
                            jmUnscrambleEnabled = jmUnscrambleEnabled,
                            palette = palette,
                            modifier = Modifier.weight(1f).fillMaxSize()
                        )
                        if (secondIdx != null && secondIdx < pageModels.size) {
                            MangaPageImageWithOverlays(
                                model = pageModels[secondIdx],
                                overlays = bubbleOverlaysByPage[secondIdx].orEmpty(),
                                activePanel = null,
                                jmUnscrambleEnabled = jmUnscrambleEnabled,
                                palette = palette,
                                modifier = Modifier.weight(1f).fillMaxSize()
                            )
                        }
                    }
                } else {
                    val panels = panelsByPage[page]
                        ?: remember(readingMode) { MangaPanelDetector.fallbackQuadrants(readingMode == MangaReadingMode.RTL) }
                    val activePanel = when {
                        motionDramaActive -> activeMotionStep?.panelRect
                        guidedViewEnabled -> panels.getOrNull(guidedPanelIndex % panels.size)
                        else -> null
                    }
                    MangaPageImageWithOverlays(
                        model = pageModels[page],
                        overlays = bubbleOverlaysByPage[page].orEmpty(),
                        activePanel = activePanel,
                        jmUnscrambleEnabled = jmUnscrambleEnabled,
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

            // Motion Drama caption & transport pill when active
            if (motionDramaActive) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = if (hudVisible) 92.dp else 22.dp)
                        .fillMaxWidth()
                        .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(22.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = activeMotionStep?.captions?.firstOrNull() ?: "（有声漫剧 · 自动运镜分镜 ${guidedPanelIndex + 1}）",
                        color = palette.inkPrimary,
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidGlassCapsuleButton(
                            onClick = { motionDramaPaused = !motionDramaPaused },
                            palette = palette
                        ) {
                            Icon(
                                imageVector = if (motionDramaPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = null,
                                tint = palette.accent
                            )
                            Text(if (motionDramaPaused) "继续" else "暂停", color = palette.inkPrimary, fontSize = 12.sp)
                        }
                        LiquidGlassCapsuleButton(
                            onClick = {
                                if (guidedPanelIndex + 1 < currentMotionSteps.size) {
                                    guidedPanelIndex++
                                } else if (pagerState.currentPage + 1 < pageCount) {
                                    guidedPanelIndex = 0
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                }
                            },
                            palette = palette
                        ) {
                            Text("下一分镜", color = palette.inkPrimary, fontSize = 12.sp)
                        }
                        LiquidGlassCapsuleButton(
                            onClick = {
                                motionDramaActive = false
                                motionDramaPaused = false
                            },
                            palette = palette
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, tint = palette.destructiveInk)
                            Text("退出", color = palette.destructiveInk, fontSize = 12.sp)
                        }
                    }
                }
            } else if (guidedViewEnabled) {
                // Guided View stepper pill when active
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

        // Top Collapsible Liquid Glass HUD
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
                    Text(
                        text = chapterTitle.ifEmpty { bookTitle },
                        color = palette.inkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val jmTag = if (detectedJmStrips != null) " · JM还原(${detectedJmStrips}段)" else ""
                    Text(
                        text = "$bookTitle · 共 ${pageModels.size} 页$jmTag",
                        color = palette.inkSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
                        motionDramaActive = !motionDramaActive
                        motionDramaPaused = false
                        if (motionDramaActive && readingMode == MangaReadingMode.WEBTOON) {
                            readingMode = MangaReadingMode.RTL
                        }
                        guidedPanelIndex = 0
                    },
                    palette = palette,
                    tint = if (motionDramaActive) palette.accent.copy(alpha = 0.22f) else null,
                    contentDescription = "有声漫剧模式"
                ) {
                    Icon(
                        Icons.Rounded.MovieFilter,
                        contentDescription = null,
                        tint = if (motionDramaActive) palette.accent else palette.inkPrimary
                    )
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

        // Bottom HUD: strictly single-line horizontal controls (never wraps on narrow screens, commit 4f0326b)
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
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MangaReadingMode.entries.forEach { mode ->
                    val selected = readingMode == mode
                    MangaHudSingleLineChip(
                        label = mode.displayName,
                        selected = selected,
                        palette = palette,
                        onClick = {
                            readingMode = mode
                            zoomScale = 1f
                            panOffset = Offset.Zero
                        }
                    )
                }
                if (readingMode == MangaReadingMode.DOUBLE_PAGE) {
                    MangaHudSingleLineChip(
                        label = if (spreadOffsetEnabled) "+1 错位开" else "+1 错位",
                        selected = spreadOffsetEnabled,
                        palette = palette,
                        onClick = { spreadOffsetEnabled = !spreadOffsetEnabled }
                    )
                }
                MangaHudSingleLineChip(
                    label = if (jmUnscrambleEnabled) "JM还原开" else "JM还原关",
                    selected = jmUnscrambleEnabled,
                    palette = palette,
                    onClick = { jmUnscrambleEnabled = !jmUnscrambleEnabled }
                )
            }
        }
    }
}

@Composable
private fun MangaHudSingleLineChip(
    label: String,
    selected: Boolean,
    palette: AppSkinPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) palette.accent.copy(alpha = 0.18f) else palette.cardSurface)
            .border(1.dp, if (selected) palette.accent else palette.cardBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) palette.accent else palette.inkPrimary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false
        )
    }
}

private class JmStripUnscrambleTransformation(
    private val stripCount: Int
) : Transformation() {
    override val cacheKey: String = "jm_unscramble_$stripCount"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap =
        MangaJmUnscrambler.unscrambleBitmap(input, stripCount)
}

@Composable
private fun MangaPageImageWithOverlays(
    model: Any?,
    overlays: List<MangaBubbleOverlay>,
    activePanel: NormalizedPanelRect?,
    jmUnscrambleEnabled: Boolean,
    palette: AppSkinPalette,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resolvedModel = remember(model, jmUnscrambleEnabled, context) {
        val url = model as? String
        val slices = if (jmUnscrambleEnabled && url != null) {
            MangaJmUnscrambler.computeSliceCount(url)
        } else {
            null
        }
        if (slices != null && slices > 1) {
            ImageRequest.Builder(context)
                .data(url)
                .allowHardware(false)
                .transformations(JmStripUnscrambleTransformation(slices))
                .build()
        } else {
            model
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        if (resolvedModel != null) {
            AsyncImage(
                model = resolvedModel,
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
