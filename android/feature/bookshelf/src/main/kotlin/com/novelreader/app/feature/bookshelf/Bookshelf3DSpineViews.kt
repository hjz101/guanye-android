package com.novelreader.app.feature.bookshelf

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Interactive 3D Book Spine Carousel (`SPINE_3D`) and Curved Arc 3D Spine Shelf (`CURVED_SPINE_3D`)
 * matching iOS `Bookshelf3DSpineCarouselView` & `BookshelfCurved3DSpineView`.
 * Uses Compose `graphicsLayer` (`cameraDistance`, `rotationY`, depth scale, and curved arc offset)
 * with strictly `AppSkinPalette.covers.cloth` & `AppSkinPalette` tokens.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Bookshelf3DSpineStage(
    books: List<BookEntity>,
    curvedArc: Boolean,
    palette: AppSkinPalette,
    onOpenBook: (BookEntity) -> Unit,
    onLongClickBook: (BookEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    if (books.isEmpty()) return
    val listState = rememberLazyListState()
    var focusedIndex by remember(books.size) { mutableIntStateOf(0) }
    val density = LocalDensity.current.density

    val centerIndex by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            layoutInfo.visibleItemsInfo.minByOrNull { item ->
                abs((item.offset + item.size / 2) - viewportCenter)
            }?.index ?: focusedIndex
        }
    }
    val activeBook = books[centerIndex.coerceIn(0, books.lastIndex)]

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(if (curvedArc) 10.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(if (curvedArc) 290.dp else 264.dp)
        ) {
            itemsIndexed(books, key = { _, b -> b.id }) { index, book ->
                val cloth = remember(book.id) { AppSkinPalette.covers.cloth(book.id) }
                val deltaFromFocus = (index - centerIndex).coerceIn(-4, 4)
                val normalized = deltaFromFocus / 4f
                val isFocused = index == centerIndex

                val rotY = if (curvedArc) normalized * -38f else normalized * -24f
                val rotZ = if (curvedArc) normalized * 4.5f else 0f
                val arcDropPx = if (curvedArc) (abs(normalized) * abs(normalized)) * 46f * density else 0f
                val depthScale = (1f - abs(normalized) * 0.14f).coerceIn(0.82f, 1.04f)
                val spineShape = RoundedCornerShape(
                    topStart = 8.dp,
                    bottomStart = 8.dp,
                    topEnd = 12.dp,
                    bottomEnd = 12.dp
                )

                Box(
                    modifier = Modifier
                        .width(if (isFocused) 78.dp else 62.dp)
                        .height(if (isFocused) 232.dp else 212.dp)
                        .graphicsLayer {
                            cameraDistance = 14f * density
                            rotationY = rotY
                            rotationZ = rotZ
                            translationY = arcDropPx
                            scaleX = depthScale
                            scaleY = depthScale
                        }
                        .shadow(
                            elevation = if (isFocused) 12.dp else 6.dp,
                            shape = spineShape,
                            ambientColor = palette.shelfShadow,
                            spotColor = palette.shelfShadow
                        )
                        .clip(spineShape)
                        .background(Brush.verticalGradient(listOf(cloth.top, cloth.bottom)))
                        .combinedClickable(
                            onClick = {
                                if (focusedIndex == index) onOpenBook(book)
                                else focusedIndex = index
                            },
                            onLongClick = { onLongClickBook(book) }
                        )
                ) {
                    // Gold/accent spine band near top & bottom
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .align(Alignment.TopCenter)
                            .padding(top = 0.dp)
                            .background(cloth.accent.copy(alpha = 0.85f))
                    )
                    // Subtle spine hinge highlight
                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .fillMaxHeight()
                            .align(Alignment.CenterStart)
                            .background(AppSkinPalette.covers.highlight.copy(alpha = 0.16f))
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (book.unreadChapterCount > 0) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(AppSkinPalette.covers.updateBadge)
                            )
                        } else {
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        // Vertical stacked spine title
                        Text(
                            text = book.title.take(10).toCharArray().joinToString("\n"),
                            fontSize = if (isFocused) 13.sp else 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = AppSkinPalette.covers.titleInk,
                            lineHeight = if (isFocused) 16.sp else 14.sp,
                            maxLines = 10,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = "${(book.shelfReadingProgress * 100.0).roundToInt()}%",
                            fontSize = 9.sp,
                            color = AppSkinPalette.covers.titleInk.copy(alpha = 0.78f),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Focused book detail summary card below the 3D spine stage
        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = activeBook.title,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        bookMediaBadgeLabel(activeBook)?.let { badge ->
                            Box(
                                modifier = Modifier
                                    .clip(CapsuleShape)
                                    .background(palette.accent.copy(alpha = 0.14f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = badge,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.accent
                                )
                            }
                        }
                    }
                    Text(
                        text = "${activeBook.author} · ${activeBook.readingStatus.displayName}",
                        fontSize = 12.sp,
                        color = palette.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                LiquidGlassProminentButton(
                    onClick = { onOpenBook(activeBook) },
                    palette = palette
                ) {
                    Text("继续阅读")
                }
            }
        }
    }
}
