package com.novelreader.app.feature.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.reader.CjkTypographyKernEngine
import com.novelreader.app.core.reader.PageTurnMode
import com.novelreader.app.core.reader.PageTurnTuning
import com.novelreader.app.core.reader.ReaderTextAlignment
import com.novelreader.app.core.reader.ReaderTypographyConfig
import com.novelreader.app.core.reader.TextPaginator
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.theme.ReaderFontFamily
import com.novelreader.app.core.uiglass.InkSpreadContentTransition
import com.novelreader.app.core.uiglass.InkSpreadGeometry
import com.novelreader.app.core.uiglass.NormalizedPoint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Clean, restrained single/dual-column reading paper canvas.
 * Zero decorative glass noise on body prose; minimal header and footer; 100% palette-driven colors.
 */
@Composable
fun ReaderPageSurface(
    chapterTitle: String,
    pageText: String,
    pageNumber: Int,
    totalPages: Int,
    bookProgressFraction: Float,
    typography: ReaderTypographyConfig,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    val bgColor = typography.resolvedBackgroundColor(palette)
    val textColor = typography.resolvedTextColor(palette)
    val secondaryColor = typography.resolvedSecondaryColor(palette)
    val fontFamily = resolveComposeFontFamily(typography.fontFamily)
    val textAlign = when (typography.textAlignment) {
        ReaderTextAlignment.JUSTIFIED -> TextAlign.Justify
        ReaderTextAlignment.LEFT -> TextAlign.Start
        ReaderTextAlignment.CENTER -> TextAlign.Center
    }
    val lineHeightSp = (typography.fontSize * 1.25f + typography.lineSpacing).sp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val widthDp = maxWidth.value
        val heightDp = maxHeight.value
        val dualColumn = TextPaginator.isDualColumnActive(widthDp, heightDp, typography)
        val (padLeft, padRight) = if (!dualColumn && !typography.verticalWritingEnabled) {
            TextPaginator.singleColumnHorizontalPadding(
                containerWidth = widthDp,
                baseLeft = typography.leftMargin,
                baseRight = typography.rightMargin,
                mode = typography.singleColumnWidthMode
            )
        } else {
            typography.leftMargin to typography.rightMargin
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = padLeft.dp, end = padRight.dp, top = 8.dp, bottom = 8.dp)
        ) {
            // Minimal header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = chapterTitle,
                    color = secondaryColor,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Clean reading prose area (single or dual-column spread)
            if (dualColumn && pageText.length > 40) {
                val splitIdx = findBalancedColumnSplitIndex(pageText)
                val leftText = pageText.substring(0, splitIdx).trimEnd()
                val rightText = pageText.substring(splitIdx).trimStart()
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(36.dp)
                ) {
                    ProseColumnText(
                        text = leftText,
                        textColor = textColor,
                        fontSizeSp = typography.fontSize,
                        lineHeightSp = lineHeightSp.value,
                        letterSpacingSp = typography.letterSpacing,
                        cjkEditorialKerningEnabled = typography.cjkEditorialKerningEnabled,
                        fontFamily = fontFamily,
                        textAlign = textAlign,
                        indentFirstLine = typography.firstLineIndentEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    ProseColumnText(
                        text = rightText,
                        textColor = textColor,
                        fontSizeSp = typography.fontSize,
                        lineHeightSp = lineHeightSp.value,
                        letterSpacingSp = typography.letterSpacing,
                        cjkEditorialKerningEnabled = typography.cjkEditorialKerningEnabled,
                        fontFamily = fontFamily,
                        textAlign = textAlign,
                        indentFirstLine = typography.firstLineIndentEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            } else {
                ProseColumnText(
                    text = pageText,
                    textColor = textColor,
                    fontSizeSp = typography.fontSize,
                    lineHeightSp = lineHeightSp.value,
                    letterSpacingSp = typography.letterSpacing,
                    cjkEditorialKerningEnabled = typography.cjkEditorialKerningEnabled,
                    fontFamily = fontFamily,
                    textAlign = textAlign,
                    indentFirstLine = typography.firstLineIndentEnabled,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Minimal footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val percentText = "${(bookProgressFraction * 100f).roundToInt()}%"
                Text(
                    text = percentText,
                    color = secondaryColor,
                    fontSize = 11.5.sp
                )
                Text(
                    text = "$pageNumber / $totalPages",
                    color = secondaryColor,
                    fontSize = 11.5.sp
                )
            }
        }
    }
}

@Composable
private fun ProseColumnText(
    text: String,
    textColor: Color,
    fontSizeSp: Float,
    lineHeightSp: Float,
    letterSpacingSp: Float,
    fontFamily: FontFamily,
    textAlign: TextAlign,
    indentFirstLine: Boolean,
    modifier: Modifier = Modifier,
    cjkEditorialKerningEnabled: Boolean = true
) {
    val formatted = remember(text, indentFirstLine) {
        if (!indentFirstLine) {
            text
        } else {
            text.split('\n').joinToString("\n") { line ->
                val trimmed = line.trimStart(' ', '\u3000')
                if (trimmed.isEmpty()) "" else "\u3000\u3000$trimmed"
            }
        }
    }
    val annotated = remember(formatted, fontSizeSp, letterSpacingSp, cjkEditorialKerningEnabled) {
        buildAnnotatedString {
            append(formatted)
            if (cjkEditorialKerningEnabled) {
                val spans = CjkTypographyKernEngine.computeEditorialKerns(
                    text = formatted,
                    baseLetterSpacingSp = letterSpacingSp,
                    fontSizeSp = fontSizeSp
                )
                for (span in spans) {
                    addStyle(
                        style = SpanStyle(letterSpacing = span.effectiveLetterSpacingSp.sp),
                        start = span.utf16Start,
                        end = span.utf16EndExclusive
                    )
                }
            }
        }
    }
    Text(
        text = annotated,
        color = textColor,
        style = TextStyle(
            fontFamily = fontFamily,
            fontSize = fontSizeSp.sp,
            lineHeight = lineHeightSp.sp,
            letterSpacing = letterSpacingSp.sp,
            textAlign = textAlign
        ),
        modifier = modifier
    )
}

/**
 * Interactive Simulation curl page-turn container with drag-follow curl crease & spine shadow.
 */
@Composable
fun SimulationCurlPageContainer(
    state: ReaderUiState,
    onNextPage: (NormalizedPoint?) -> Unit,
    onPreviousPage: (NormalizedPoint?) -> Unit,
    onTap: (x: Float, y: Float, w: Float, h: Float) -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: () -> Unit = {},
    onDoubleTap: () -> Unit = {},
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    val scope = rememberCoroutineScope()
    val dragOffset = remember { Animatable(0f) }
    var containerWidthPx by remember { mutableFloatStateOf(1f) }
    val paperBg = state.typography.resolvedBackgroundColor(palette)
    val shadowColor = palette.shelfShadow

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(state.tapZoneConfig, state.typography.verticalWritingEnabled) {
                detectTapGestures(
                    onTap = { offset ->
                        onTap(offset.x, offset.y, size.width.toFloat(), size.height.toFloat())
                    },
                    onLongPress = { onLongPress() },
                    onDoubleTap = { onDoubleTap() }
                )
            }
            .pointerInput(state.currentChapterIndex, state.currentPageIndex) {
                containerWidthPx = size.width.toFloat().coerceAtLeast(1f)
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val width = containerWidthPx
                        val current = dragOffset.value
                        val threshold = width * 0.16f
                        scope.launch {
                            when {
                                current < -threshold -> {
                                    dragOffset.animateTo(-width, tween(180))
                                    onNextPage(NormalizedPoint(0.85f, 0.55f))
                                    dragOffset.snapTo(0f)
                                }
                                current > threshold -> {
                                    dragOffset.animateTo(width, tween(180))
                                    onPreviousPage(NormalizedPoint(0.15f, 0.55f))
                                    dragOffset.snapTo(0f)
                                }
                                else -> {
                                    dragOffset.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow)
                                    )
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch { dragOffset.animateTo(0f, tween(160)) }
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        scope.launch {
                            val clamped = (dragOffset.value + dragAmount).coerceIn(-containerWidthPx, containerWidthPx)
                            dragOffset.snapTo(clamped)
                        }
                    }
                )
            }
    ) {
        val currentOffset = dragOffset.value
        val progress = (abs(currentOffset) / containerWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)

        // Underlying page peek during drag
        if (progress > 0.005f) {
            val previewIdx = if (currentOffset < 0f) state.currentPageIndex + 1 else state.currentPageIndex - 1
            val previewSlice = state.pages.getOrNull(previewIdx)
            val previewText = if (previewSlice != null) {
                state.currentChapterText.substring(previewSlice.startOffset, previewSlice.endOffset)
            } else {
                ""
            }
            ReaderPageSurface(
                chapterTitle = state.currentChapterTitle,
                pageText = previewText,
                pageNumber = (previewIdx + 1).coerceIn(1, state.totalPagesInChapter),
                totalPages = state.totalPagesInChapter,
                bookProgressFraction = state.bookProgressFraction,
                typography = state.typography,
                palette = palette
            )
        }

        // Active page with gentle curl lift & translation
        ReaderPageSurface(
            chapterTitle = state.currentChapterTitle,
            pageText = state.currentPageText,
            pageNumber = state.currentPageIndex + 1,
            totalPages = state.totalPagesInChapter,
            bookProgressFraction = state.bookProgressFraction,
            typography = state.typography,
            palette = palette,
            modifier = Modifier.graphicsLayer {
                translationX = currentOffset
                rotationY = if (currentOffset < 0f) -progress * 8f else progress * 8f
                cameraDistance = 16f * density
            }
        )

        // Curl edge back-page sheen + drop shadow
        if (progress > 0.005f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val edgeX = if (currentOffset < 0f) size.width + currentOffset else currentOffset
                val foldWidth = (size.width * 0.075f * (0.4f + progress)).coerceIn(12f, 64f)
                // Back-side paper sheen strip
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            paperBg.copy(alpha = 0.92f),
                            shadowColor.copy(alpha = 0.22f)
                        ),
                        startX = (edgeX - foldWidth).coerceAtLeast(0f),
                        endX = edgeX
                    ),
                    topLeft = Offset((edgeX - foldWidth).coerceAtLeast(0f), 0f),
                    size = Size(foldWidth, size.height)
                )
                // Cast shadow onto next page
                val shadowWidth = foldWidth * 0.85f
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            shadowColor.copy(alpha = 0.34f * (1f - progress * 0.4f)),
                            shadowColor.copy(alpha = 0f)
                        ),
                        startX = edgeX,
                        endX = (edgeX + shadowWidth).coerceAtMost(size.width)
                    ),
                    topLeft = Offset(edgeX.coerceAtLeast(0f), 0f),
                    size = Size(shadowWidth, size.height)
                )
            }
        }
    }
}

/**
 * Horizontal slide page-turn container with continuous drag and spring settle.
 */
@Composable
fun SlidePageContainer(
    state: ReaderUiState,
    onNextPage: (NormalizedPoint?) -> Unit,
    onPreviousPage: (NormalizedPoint?) -> Unit,
    onTap: (x: Float, y: Float, w: Float, h: Float) -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: () -> Unit = {},
    onDoubleTap: () -> Unit = {},
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    var widthPx by remember { mutableFloatStateOf(1f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(state.tapZoneConfig, state.typography.verticalWritingEnabled) {
                detectTapGestures(
                    onTap = { offset ->
                        onTap(offset.x, offset.y, size.width.toFloat(), size.height.toFloat())
                    },
                    onLongPress = { onLongPress() },
                    onDoubleTap = { onDoubleTap() }
                )
            }
            .pointerInput(state.currentChapterIndex, state.currentPageIndex) {
                widthPx = size.width.toFloat().coerceAtLeast(1f)
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val cur = offsetX.value
                        val threshold = widthPx * 0.18f
                        scope.launch {
                            when {
                                cur < -threshold -> {
                                    offsetX.animateTo(-widthPx, tween(170))
                                    onNextPage(null)
                                    offsetX.snapTo(0f)
                                }
                                cur > threshold -> {
                                    offsetX.animateTo(widthPx, tween(170))
                                    onPreviousPage(null)
                                    offsetX.snapTo(0f)
                                }
                                else -> {
                                    offsetX.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMedium)
                                    )
                                }
                            }
                        }
                    },
                    onDragCancel = { scope.launch { offsetX.animateTo(0f, tween(150)) } },
                    onHorizontalDrag = { _, delta ->
                        scope.launch {
                            offsetX.snapTo((offsetX.value + delta).coerceIn(-widthPx, widthPx))
                        }
                    }
                )
            }
    ) {
        val dx = offsetX.value
        if (abs(dx) > 1f) {
            val neighborIdx = if (dx < 0f) state.currentPageIndex + 1 else state.currentPageIndex - 1
            val neighborSlice = state.pages.getOrNull(neighborIdx)
            val neighborText = if (neighborSlice != null) {
                state.currentChapterText.substring(neighborSlice.startOffset, neighborSlice.endOffset)
            } else ""
            val neighborOffsetX = if (dx < 0f) widthPx + dx else -widthPx + dx
            ReaderPageSurface(
                chapterTitle = state.currentChapterTitle,
                pageText = neighborText,
                pageNumber = (neighborIdx + 1).coerceIn(1, state.totalPagesInChapter),
                totalPages = state.totalPagesInChapter,
                bookProgressFraction = state.bookProgressFraction,
                typography = state.typography,
                palette = palette,
                modifier = Modifier.graphicsLayer { translationX = neighborOffsetX }
            )
        }

        ReaderPageSurface(
            chapterTitle = state.currentChapterTitle,
            pageText = state.currentPageText,
            pageNumber = state.currentPageIndex + 1,
            totalPages = state.totalPagesInChapter,
            bookProgressFraction = state.bookProgressFraction,
            typography = state.typography,
            palette = palette,
            modifier = Modifier.graphicsLayer { translationX = dx }
        )
    }
}

/**
 * AGSL Ink-Spread page-turn container invoking `:core:ui-glass`'s [InkSpreadContentTransition].
 */
@Composable
fun InkSpreadPageContainer(
    state: ReaderUiState,
    onTap: (x: Float, y: Float, w: Float, h: Float) -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: () -> Unit = {},
    onDoubleTap: () -> Unit = {},
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    val animProgress = remember { Animatable(1f) }
    val durationMs = remember {
        (PageTurnTuning.DEFAULT.effectiveDurationSeconds(PageTurnMode.INK_SPREAD) * 1000.0).roundToInt()
    }
    val inkTint = remember(state.typography.theme, palette) {
        InkSpreadGeometry.resolvedInkTint(
            paperColor = state.typography.resolvedBackgroundColor(palette),
            accentHex = state.typography.themeAccentHex
        )
    }

    LaunchedEffect(state.pageTransitionVersion) {
        if (state.pageTransitionVersion > 0L) {
            animProgress.snapTo(0f)
            animProgress.animateTo(1f, animationSpec = tween(durationMillis = durationMs))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(state.tapZoneConfig, state.typography.verticalWritingEnabled) {
                detectTapGestures(
                    onTap = { offset ->
                        onTap(offset.x, offset.y, size.width.toFloat(), size.height.toFloat())
                    },
                    onLongPress = { onLongPress() },
                    onDoubleTap = { onDoubleTap() }
                )
            }
    ) {
        if (animProgress.value < 0.999f && state.previousPageText.isNotEmpty()) {
            InkSpreadContentTransition(
                progress = animProgress.value,
                origin = state.transitionOrigin,
                palette = palette,
                inkTint = inkTint,
                oldContent = {
                    ReaderPageSurface(
                        chapterTitle = state.previousChapterTitle.ifEmpty { state.currentChapterTitle },
                        pageText = state.previousPageText,
                        pageNumber = state.previousPageNumber,
                        totalPages = state.previousPageCount,
                        bookProgressFraction = state.bookProgressFraction,
                        typography = state.typography,
                        palette = palette
                    )
                },
                newContent = {
                    ReaderPageSurface(
                        chapterTitle = state.currentChapterTitle,
                        pageText = state.currentPageText,
                        pageNumber = state.currentPageIndex + 1,
                        totalPages = state.totalPagesInChapter,
                        bookProgressFraction = state.bookProgressFraction,
                        typography = state.typography,
                        palette = palette
                    )
                }
            )
        } else {
            ReaderPageSurface(
                chapterTitle = state.currentChapterTitle,
                pageText = state.currentPageText,
                pageNumber = state.currentPageIndex + 1,
                totalPages = state.totalPagesInChapter,
                bookProgressFraction = state.bookProgressFraction,
                typography = state.typography,
                palette = palette
            )
        }
    }
}

/**
 * Seamless vertical chapter stream (`PageTurnMode.SCROLL`) marking chapters read as their bottom passes viewport.
 */
@Composable
fun ScrollStreamContainer(
    state: ReaderUiState,
    onChapterVisible: (Int) -> Unit,
    onChapterReachedBottom: (Int) -> Unit,
    onToggleHud: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: () -> Unit = {},
    onDoubleTap: () -> Unit = {},
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.currentChapterIndex)
    val bgColor = state.typography.resolvedBackgroundColor(palette)
    val textColor = state.typography.resolvedTextColor(palette)
    val secondaryColor = state.typography.resolvedSecondaryColor(palette)
    val fontFamily = resolveComposeFontFamily(state.typography.fontFamily)
    val lineHeightSp = (state.typography.fontSize * 1.25f + state.typography.lineSpacing).sp

    LaunchedEffect(state.currentChapterIndex) {
        if (listState.firstVisibleItemIndex != state.currentChapterIndex &&
            state.currentChapterIndex in state.chapters.indices
        ) {
            listState.scrollToItem(state.currentChapterIndex)
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val firstIdx = listState.firstVisibleItemIndex
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()
            val atBottomOfLast = lastVisible != null &&
                (lastVisible.offset + lastVisible.size) <= layoutInfo.viewportEndOffset + 48
            Triple(firstIdx, lastVisible?.index ?: -1, atBottomOfLast)
        }
            .distinctUntilChanged()
            .collect { (firstIdx, lastIdx, atBottom) ->
                if (firstIdx in state.chapters.indices) {
                    onChapterVisible(firstIdx)
                }
                if (atBottom && lastIdx in state.chapters.indices) {
                    onChapterReachedBottom(lastIdx)
                }
            }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .navigationBarsPadding()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onToggleHud() },
                    onLongPress = { onLongPress() },
                    onDoubleTap = { onDoubleTap() }
                )
            },
        contentPadding = PaddingValues(
            start = state.typography.leftMargin.dp,
            end = state.typography.rightMargin.dp,
            top = 24.dp,
            bottom = 48.dp
        ),
        verticalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        itemsIndexed(state.chapters, key = { _, ch -> ch.index }) { _, chapter ->
            val cleaned = remember(chapter.index, chapter.title, chapter.content) {
                TextPaginator.stripDuplicateLeadingTitle(chapter.title, chapter.content)
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = chapter.title,
                    color = textColor,
                    fontSize = (state.typography.fontSize + 4f).sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = fontFamily
                )
                Spacer(modifier = Modifier.height(16.dp))
                ProseColumnText(
                    text = cleaned,
                    textColor = textColor,
                    fontSizeSp = state.typography.fontSize,
                    lineHeightSp = lineHeightSp.value,
                    letterSpacingSp = state.typography.letterSpacing,
                    fontFamily = fontFamily,
                    textAlign = TextAlign.Justify,
                    indentFirstLine = state.typography.firstLineIndentEnabled,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = "— 本章完 —",
                    color = secondaryColor,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }
    }
}

private fun resolveComposeFontFamily(family: ReaderFontFamily): FontFamily = when (family) {
    ReaderFontFamily.SONGTI, ReaderFontFamily.KAITI -> FontFamily.Serif
    ReaderFontFamily.SYSTEM, ReaderFontFamily.PINGFANG -> FontFamily.SansSerif
}

private fun findBalancedColumnSplitIndex(text: String): Int {
    val mid = text.length / 2
    val nextBreak = text.indexOf('\n', startIndex = mid)
    val prevBreak = text.lastIndexOf('\n', startIndex = mid)
    return when {
        nextBreak in (mid - 40)..(mid + 60) -> nextBreak + 1
        prevBreak in (mid - 60)..(mid + 40) -> prevBreak + 1
        else -> mid
    }
}
