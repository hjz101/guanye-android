package com.novelreader.app.feature.bookshelf

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Unified renderer for all 9 creative interactive bookshelf showcase layouts matching iOS
 * `BookshelfCreativeLayoutsPart1.swift` & `BookshelfCreativeLayoutsPart2.swift`:
 * `SPINE_3D`, `KALEIDOSCOPE`, `VINYL_CRATE`, `COVER_FLOW_ARC`, `INDEX_CARD_BOX`,
 * `FOLDING_SCREEN`, `ROTATING_TOWER`, `READING_TIMELINE`, and `ORBITAL_BOOKSHELF`.
 */
@Composable
internal fun BookshelfCreativeShowcaseStage(
    mode: BookshelfLayoutMode,
    books: List<BookEntity>,
    isFullscreen: Boolean,
    palette: AppSkinPalette,
    onToggleFullscreen: () -> Unit,
    onOpenBook: (BookEntity) -> Unit,
    onLongClickBook: (BookEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    if (books.isEmpty()) return

    if (mode == BookshelfLayoutMode.SPINE_3D) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Bookshelf3DSpineStage(
                books = books,
                curvedArc = false,
                palette = palette,
                onOpenBook = onOpenBook,
                onLongClickBook = onLongClickBook
            )
            ShowcaseModeTogglePill(
                isFullscreen = isFullscreen,
                palette = palette,
                onToggleFullscreen = onToggleFullscreen,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
        return
    }

    if (mode == BookshelfLayoutMode.COVER_FLOW_ARC) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Bookshelf3DSpineStage(
                books = books,
                curvedArc = true,
                palette = palette,
                onOpenBook = onOpenBook,
                onLongClickBook = onLongClickBook
            )
            ShowcaseModeTogglePill(
                isFullscreen = isFullscreen,
                palette = palette,
                onToggleFullscreen = onToggleFullscreen,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
        return
    }

    var activeIndex by remember(mode, books.size) { mutableIntStateOf(0) }
    val safeIndex = activeIndex.coerceIn(0, books.lastIndex)
    val activeBook = books[safeIndex]
    val stageHeight = if (isFullscreen) 420.dp else 306.dp
    var dragAccum by remember { mutableFloatStateOf(0f) }

    fun step(delta: Int) {
        if (books.size <= 1) return
        activeIndex = (safeIndex + delta + books.size) % books.size
    }

    val swipeModifier = Modifier.pointerInput(books.size, safeIndex) {
        detectHorizontalDragGestures(
            onDragStart = { dragAccum = 0f },
            onHorizontalDrag = { _, amount -> dragAccum += amount },
            onDragEnd = {
                when {
                    dragAccum < -42f -> step(1)
                    dragAccum > 42f -> step(-1)
                }
                dragAccum = 0f
            }
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (mode) {
            BookshelfLayoutMode.KALEIDOSCOPE -> KaleidoscopeStage(
                books = books,
                activeIndex = safeIndex,
                stageHeight = stageHeight,
                palette = palette,
                onSelectIndex = { activeIndex = it },
                onOpenBook = onOpenBook,
                onLongClickBook = onLongClickBook,
                modifier = swipeModifier
            )

            BookshelfLayoutMode.VINYL_CRATE -> VinylCrateStage(
                books = books,
                activeIndex = safeIndex,
                stageHeight = stageHeight,
                palette = palette,
                onSelectIndex = { activeIndex = it },
                onOpenBook = onOpenBook,
                onLongClickBook = onLongClickBook,
                modifier = swipeModifier
            )

            BookshelfLayoutMode.INDEX_CARD_BOX -> IndexCardBoxStage(
                books = books,
                activeIndex = safeIndex,
                stageHeight = stageHeight,
                palette = palette,
                onSelectIndex = { activeIndex = it },
                onOpenBook = onOpenBook,
                onLongClickBook = onLongClickBook,
                modifier = swipeModifier
            )

            BookshelfLayoutMode.FOLDING_SCREEN -> FoldingScreenStage(
                books = books,
                activeIndex = safeIndex,
                stageHeight = stageHeight,
                palette = palette,
                onSelectIndex = { activeIndex = it },
                onOpenBook = onOpenBook,
                onLongClickBook = onLongClickBook,
                modifier = swipeModifier
            )

            BookshelfLayoutMode.ROTATING_TOWER -> RotatingTowerStage(
                books = books,
                activeIndex = safeIndex,
                stageHeight = stageHeight,
                palette = palette,
                onSelectIndex = { activeIndex = it },
                onOpenBook = onOpenBook,
                onLongClickBook = onLongClickBook,
                modifier = swipeModifier
            )

            BookshelfLayoutMode.READING_TIMELINE -> ReadingTimelineFilmstripStage(
                books = books,
                activeIndex = safeIndex,
                stageHeight = stageHeight,
                palette = palette,
                onSelectIndex = { activeIndex = it },
                onOpenBook = onOpenBook,
                onLongClickBook = onLongClickBook
            )

            BookshelfLayoutMode.ORBITAL_BOOKSHELF -> OrbitalConstellationStage(
                books = books,
                activeIndex = safeIndex,
                stageHeight = stageHeight,
                palette = palette,
                onSelectIndex = { activeIndex = it },
                onOpenBook = onOpenBook,
                onLongClickBook = onLongClickBook,
                modifier = swipeModifier
            )

            else -> Unit
        }

        ShowcaseCaptionAndStepperBar(
            book = activeBook,
            activeIndex = safeIndex,
            totalCount = books.size,
            isFullscreen = isFullscreen,
            palette = palette,
            onStep = ::step,
            onToggleFullscreen = onToggleFullscreen,
            onOpenBook = onOpenBook
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KaleidoscopeStage(
    books: List<BookEntity>,
    activeIndex: Int,
    stageHeight: androidx.compose.ui.unit.Dp,
    palette: AppSkinPalette,
    onSelectIndex: (Int) -> Unit,
    onOpenBook: (BookEntity) -> Unit,
    onLongClickBook: (BookEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val visibleSlots = minOf(books.size, 7)
    val radiusPx = 104f * density

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(stageHeight),
        contentAlignment = Alignment.Center
    ) {
        // Subtle radial prism ring backdrop
        Box(
            modifier = Modifier
                .size(230.dp)
                .clip(CircleShape)
                .border(1.dp, palette.accent.copy(alpha = 0.24f), CircleShape)
                .background(palette.cardSurface.copy(alpha = 0.35f))
        )

        for (slot in 0 until visibleSlots) {
            val idx = (activeIndex + slot) % books.size
            val book = books[idx]
            val angleRad = (slot.toDouble() / visibleSlots.toDouble()) * 2.0 * PI - PI / 2.0
            val isFocus = slot == 0
            val offsetX = if (isFocus) 0 else (cos(angleRad) * radiusPx).roundToInt()
            val offsetY = if (isFocus) 0 else (sin(angleRad) * radiusPx * 0.72).roundToInt()
            val rotZ = if (isFocus) 0f else ((slot * 24) % 360 - 180).coerceIn(-22, 22).toFloat()

            ShowcaseClothCard(
                book = book,
                palette = palette,
                modifier = Modifier
                    .offset { IntOffset(offsetX, offsetY) }
                    .zIndex(if (isFocus) 10f else (7f - slot))
                    .width(if (isFocus) 124.dp else 74.dp)
                    .aspectRatio(0.72f)
                    .graphicsLayer {
                        cameraDistance = 14f * density
                        rotationZ = rotZ
                        alpha = if (isFocus) 1f else 0.84f
                    }
                    .combinedClickable(
                        onClick = { if (isFocus) onOpenBook(book) else onSelectIndex(idx) },
                        onLongClick = { onLongClickBook(book) }
                    )
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VinylCrateStage(
    books: List<BookEntity>,
    activeIndex: Int,
    stageHeight: androidx.compose.ui.unit.Dp,
    palette: AppSkinPalette,
    onSelectIndex: (Int) -> Unit,
    onOpenBook: (BookEntity) -> Unit,
    onLongClickBook: (BookEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val depthCount = minOf(books.size, 5)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(stageHeight),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Crate wooden lip at bottom
        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .height(62.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.verticalGradient(listOf(palette.shelfTop, palette.shelfBottom)))
                .border(1.dp, palette.cardBorder, RoundedCornerShape(16.dp))
        )

        for (depth in (depthCount - 1) downTo 0) {
            val idx = (activeIndex + depth) % books.size
            val book = books[idx]
            val isFront = depth == 0
            val scale = 1f - depth * 0.08f
            val liftDp = (26 + depth * 24).dp

            ShowcaseClothCard(
                book = book,
                palette = palette,
                modifier = Modifier
                    .padding(bottom = liftDp)
                    .zIndex((depthCount - depth).toFloat())
                    .width(156.dp)
                    .aspectRatio(0.76f)
                    .graphicsLayer {
                        cameraDistance = 16f * density
                        scaleX = scale
                        scaleY = scale
                        rotationX = if (isFront) -6f else -14f
                        alpha = (1f - depth * 0.14f).coerceIn(0.45f, 1f)
                    }
                    .combinedClickable(
                        onClick = { if (isFront) onOpenBook(book) else onSelectIndex(idx) },
                        onLongClick = { onLongClickBook(book) }
                    )
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun IndexCardBoxStage(
    books: List<BookEntity>,
    activeIndex: Int,
    stageHeight: androidx.compose.ui.unit.Dp,
    palette: AppSkinPalette,
    onSelectIndex: (Int) -> Unit,
    onOpenBook: (BookEntity) -> Unit,
    onLongClickBook: (BookEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val visibleCount = minOf(books.size, 5)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(stageHeight),
        contentAlignment = Alignment.BottomCenter
    ) {
        for (depth in (visibleCount - 1) downTo 0) {
            val idx = (activeIndex + depth) % books.size
            val book = books[idx]
            val isFront = depth == 0
            val cloth = remember(book.id) { AppSkinPalette.covers.cloth(book.id) }

            Column(
                modifier = Modifier
                    .fillMaxWidth((0.94f - depth * 0.04f).coerceAtLeast(0.74f))
                    .padding(bottom = (10 + depth * 32).dp)
                    .zIndex((visibleCount - depth).toFloat())
                    .combinedClickable(
                        onClick = { if (isFront) onOpenBook(book) else onSelectIndex(idx) },
                        onLongClick = { onLongClickBook(book) }
                    )
            ) {
                // Catalog index tab ear
                Box(
                    modifier = Modifier
                        .padding(start = (14 + depth * 22).dp)
                        .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                        .background(if (isFront) palette.accent else cloth.accent.copy(alpha = 0.72f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "#${idx + 1} · ${book.readingStatus.displayName}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryButtonFg,
                        maxLines = 1
                    )
                }
                GroupedStudyCard(
                    palette = palette,
                    cornerRadius = 18.dp,
                    elevated = isFront,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ShowcaseClothCard(
                            book = book,
                            palette = palette,
                            modifier = Modifier
                                .width(72.dp)
                                .aspectRatio(0.72f)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                text = book.title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = book.author,
                                fontSize = 12.sp,
                                color = palette.inkSecondary,
                                maxLines = 1
                            )
                            Text(
                                text = "已读 ${(book.shelfReadingProgress * 100).roundToInt()}% · 共 ${book.totalChapters} 章",
                                fontSize = 11.sp,
                                color = palette.accent
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FoldingScreenStage(
    books: List<BookEntity>,
    activeIndex: Int,
    stageHeight: androidx.compose.ui.unit.Dp,
    palette: AppSkinPalette,
    onSelectIndex: (Int) -> Unit,
    onOpenBook: (BookEntity) -> Unit,
    onLongClickBook: (BookEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val count = books.size
    val offsets = listOf(-2, -1, 0, 1, 2).filter { abs(it) < count || it == 0 }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(stageHeight),
        horizontalArrangement = Arrangement.spacedBy((-6).dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        offsets.forEach { delta ->
            val idx = (activeIndex + delta + count * 4) % count
            val book = books[idx]
            val isCenter = delta == 0
            val panelWidth = when (abs(delta)) {
                0 -> 136.dp
                1 -> 58.dp
                else -> 42.dp
            }
            val panelHeight = when (abs(delta)) {
                0 -> 212.dp
                1 -> 196.dp
                else -> 182.dp
            }
            val foldAngle = when (delta) {
                -2 -> 34f
                -1 -> -28f
                1 -> 28f
                2 -> -34f
                else -> 0f
            }

            ShowcaseClothCard(
                book = book,
                palette = palette,
                modifier = Modifier
                    .zIndex(if (isCenter) 8f else (5f - abs(delta)))
                    .width(panelWidth)
                    .height(panelHeight)
                    .graphicsLayer {
                        cameraDistance = 14f * density
                        rotationY = foldAngle
                        alpha = if (isCenter) 1f else (0.90f - abs(delta) * 0.14f)
                    }
                    .combinedClickable(
                        onClick = { if (isCenter) onOpenBook(book) else onSelectIndex(idx) },
                        onLongClick = { onLongClickBook(book) }
                    )
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RotatingTowerStage(
    books: List<BookEntity>,
    activeIndex: Int,
    stageHeight: androidx.compose.ui.unit.Dp,
    palette: AppSkinPalette,
    onSelectIndex: (Int) -> Unit,
    onOpenBook: (BookEntity) -> Unit,
    onLongClickBook: (BookEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val ringSize = minOf(books.size, 6)
    val radiusXPx = 108f * density

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(stageHeight),
        contentAlignment = Alignment.Center
    ) {
        val slots = (0 until ringSize).sortedBy { slot ->
            val theta = (slot.toDouble() / ringSize.toDouble()) * 2.0 * PI
            cos(theta) // back-to-front painter order
        }
        slots.forEach { slot ->
            val idx = (activeIndex + slot) % books.size
            val book = books[idx]
            val theta = (slot.toDouble() / ringSize.toDouble()) * 2.0 * PI
            val xPx = (sin(theta) * radiusXPx).roundToInt()
            val depthCos = cos(theta).toFloat() // 1 = front, -1 = back
            val scale = (0.68f + (depthCos + 1f) * 0.18f).coerceIn(0.66f, 1.04f)
            val isFront = slot == 0

            ShowcaseClothCard(
                book = book,
                palette = palette,
                modifier = Modifier
                    .offset { IntOffset(xPx, ((1f - depthCos) * 14f * density).roundToInt()) }
                    .zIndex((depthCos + 2f) * 10f)
                    .width(122.dp)
                    .aspectRatio(0.72f)
                    .graphicsLayer {
                        cameraDistance = 16f * density
                        scaleX = scale
                        scaleY = scale
                        rotationY = (-sin(theta) * 42.0).toFloat()
                        alpha = (0.45f + (depthCos + 1f) * 0.28f).coerceIn(0.42f, 1f)
                    }
                    .combinedClickable(
                        onClick = { if (isFront) onOpenBook(book) else onSelectIndex(idx) },
                        onLongClick = { onLongClickBook(book) }
                    )
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReadingTimelineFilmstripStage(
    books: List<BookEntity>,
    activeIndex: Int,
    stageHeight: androidx.compose.ui.unit.Dp,
    palette: AppSkinPalette,
    onSelectIndex: (Int) -> Unit,
    onOpenBook: (BookEntity) -> Unit,
    onLongClickBook: (BookEntity) -> Unit
) {
    val formatter = remember { SimpleDateFormat("MM/dd", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(stageHeight),
        verticalArrangement = Arrangement.Center
    ) {
        // Filmstrip sprocket border top
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            repeat(12) {
                Box(
                    modifier = Modifier
                        .size(width = 12.dp, height = 6.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.cardBorder)
                )
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            itemsIndexed(books, key = { _, b -> b.id }) { idx, book ->
                val isSelected = idx == activeIndex
                val timestamp = if (book.lastReadAt > 0L) book.lastReadAt else book.addedAt
                val dateLabel = remember(timestamp) {
                    if (timestamp > 0L) formatter.format(Date(timestamp)) else "新入架"
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.width(126.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CapsuleShape)
                            .background(if (isSelected) palette.accent.copy(alpha = 0.16f) else palette.cardSurface)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = dateLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelected) palette.accent else palette.inkMuted
                        )
                    }
                    ShowcaseClothCard(
                        book = book,
                        palette = palette,
                        modifier = Modifier
                            .width(if (isSelected) 118.dp else 102.dp)
                            .aspectRatio(0.72f)
                            .combinedClickable(
                                onClick = {
                                    if (isSelected) onOpenBook(book) else onSelectIndex(idx)
                                },
                                onLongClick = { onLongClickBook(book) }
                            )
                    )
                }
            }
        }

        // Filmstrip sprocket border bottom
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            repeat(12) {
                Box(
                    modifier = Modifier
                        .size(width = 12.dp, height = 6.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.cardBorder)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OrbitalConstellationStage(
    books: List<BookEntity>,
    activeIndex: Int,
    stageHeight: androidx.compose.ui.unit.Dp,
    palette: AppSkinPalette,
    onSelectIndex: (Int) -> Unit,
    onOpenBook: (BookEntity) -> Unit,
    onLongClickBook: (BookEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val orbitCount = minOf(books.size, 7)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(stageHeight),
        contentAlignment = Alignment.Center
    ) {
        // Two tilted orbital ellipses
        Box(
            modifier = Modifier
                .width(276.dp)
                .height(148.dp)
                .graphicsLayer { rotationZ = -12f }
                .border(1.dp, palette.accent.copy(alpha = 0.25f), CircleShape)
        )
        Box(
            modifier = Modifier
                .width(204.dp)
                .height(110.dp)
                .graphicsLayer { rotationZ = 14f }
                .border(1.dp, palette.cardBorder, CircleShape)
        )

        for (slot in 0 until orbitCount) {
            val idx = (activeIndex + slot) % books.size
            val book = books[idx]
            val isFocus = slot == 0
            val angle = ((slot - 1).toDouble() / maxOf(1, orbitCount - 1).toDouble()) * 2.0 * PI
            val xPx = if (isFocus) 0 else (cos(angle) * 124f * density).roundToInt()
            val yPx = if (isFocus) 0 else (sin(angle) * 62f * density).roundToInt()

            ShowcaseClothCard(
                book = book,
                palette = palette,
                modifier = Modifier
                    .offset { IntOffset(xPx, yPx) }
                    .zIndex(if (isFocus) 12f else (6f + sin(angle).toFloat() * 3f))
                    .width(if (isFocus) 122.dp else 66.dp)
                    .aspectRatio(0.72f)
                    .graphicsLayer {
                        alpha = if (isFocus) 1f else 0.86f
                    }
                    .combinedClickable(
                        onClick = { if (isFocus) onOpenBook(book) else onSelectIndex(idx) },
                        onLongClick = { onLongClickBook(book) }
                    )
            )
        }
    }
}

@Composable
private fun ShowcaseClothCard(
    book: BookEntity,
    palette: AppSkinPalette,
    modifier: Modifier = Modifier
) {
    val cloth = remember(book.id) { AppSkinPalette.covers.cloth(book.id) }
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .shadow(8.dp, shape, ambientColor = palette.shelfShadow, spotColor = palette.shelfShadow)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(cloth.top, cloth.bottom)))
            .border(0.75.dp, palette.cardElevated.copy(alpha = 0.35f), shape)
            .padding(9.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = book.title,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = AppSkinPalette.covers.titleInk,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 14.sp
            )
            Text(
                text = book.author,
                fontSize = 9.sp,
                color = AppSkinPalette.covers.titleInk.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ShowcaseCaptionAndStepperBar(
    book: BookEntity,
    activeIndex: Int,
    totalCount: Int,
    isFullscreen: Boolean,
    palette: AppSkinPalette,
    onStep: (Int) -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenBook: (BookEntity) -> Unit
) {
    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = book.title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${book.author} · 已读 ${(book.shelfReadingProgress * 100).roundToInt()}%",
                        fontSize = 12.sp,
                        color = palette.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                LiquidGlassIconOrb(
                    onClick = { onOpenBook(book) },
                    palette = palette,
                    contentDescription = "打开阅读《${book.title}》"
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ShowcaseModeTogglePill(
                    isFullscreen = isFullscreen,
                    palette = palette,
                    onToggleFullscreen = onToggleFullscreen
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LiquidGlassIconOrb(
                        onClick = { onStep(-1) },
                        palette = palette,
                        contentDescription = "上一本"
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(20.dp))
                    }
                    Text(
                        text = "%02d / %02d".format(activeIndex + 1, totalCount),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary
                    )
                    LiquidGlassIconOrb(
                        onClick = { onStep(1) },
                        palette = palette,
                        contentDescription = "下一本"
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowcaseModeTogglePill(
    isFullscreen: Boolean,
    palette: AppSkinPalette,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassCapsuleButton(
        onClick = onToggleFullscreen,
        palette = palette,
        modifier = modifier
    ) {
        Icon(
            imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
            contentDescription = null,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = if (isFullscreen) "展区 + 藏书网格" else "全屏沉浸展区",
            fontSize = 11.sp
        )
    }
}
