package com.novelreader.app.feature.bookshelf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookReadingStatus
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlin.random.Random

/**
 * Pure engine for 「书荒盲盒 · 今日抽书」 matching iOS `BookshelfBlindBoxSheet`:
 * prefers unread / want-to-read shelf books, falls back to any visible shelf book,
 * and avoids repeating [previousBookId] whenever alternatives exist.
 */
object BookshelfBlindBoxEngine {
    fun eligibleCandidates(books: List<BookEntity>): List<BookEntity> {
        val unreadPreferred = books.filter {
            it.readingStatus == BookReadingStatus.WANT_TO_READ ||
                (it.currentChapterIndex == 0 && it.currentCharOffset == 0)
        }
        return if (unreadPreferred.isNotEmpty()) unreadPreferred else books
    }

    fun pickNext(
        books: List<BookEntity>,
        previousBookId: String? = null,
        random: Random = Random.Default
    ): BookEntity? {
        val pool = eligibleCandidates(books)
        if (pool.isEmpty()) return null
        if (pool.size == 1) return pool.first()
        val nonRepeat = if (previousBookId != null) pool.filterNot { it.id == previousBookId } else pool
        val target = if (nonRepeat.isNotEmpty()) nonRepeat else pool
        return target[random.nextInt(target.size)]
    }
}

/**
 * Floating Liquid Glass bottom batch action bar rendered during `批量整理书籍` mode.
 */
@Composable
internal fun BookshelfBatchActionBar(
    selectedCount: Int,
    totalDisplayedCount: Int,
    palette: AppSkinPalette,
    onSelectAllToggle: () -> Unit,
    onPinSelected: () -> Unit,
    onMoveToPrivateVault: () -> Unit,
    onChangeStatus: (BookReadingStatus) -> Unit,
    onDeleteSelected: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showStatusMenu by remember { mutableStateOf(false) }
    val hasSelection = selectedCount > 0

    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassSurface(
                palette = palette,
                shape = RoundedCornerShape(24.dp),
                interactive = true
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "已选 $selectedCount / $totalDisplayedCount 册",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkPrimary
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(CapsuleShape)
                        .background(palette.accent.copy(alpha = 0.14f))
                        .clickable(onClick = onSelectAllToggle)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (selectedCount >= totalDisplayedCount && totalDisplayedCount > 0) "取消全选" else "全选",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accent
                    )
                }
            }
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(CapsuleShape)
                    .background(palette.cardElevated)
                    .clickable(onClick = onFinish)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("完成", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BatchActionPill(
                label = "置顶",
                enabled = hasSelection,
                palette = palette,
                onClick = onPinSelected,
                modifier = Modifier.weight(1f)
            )
            BatchActionPill(
                label = "移入暗格",
                enabled = hasSelection,
                palette = palette,
                onClick = onMoveToPrivateVault,
                modifier = Modifier.weight(1f)
            )
            Box(modifier = Modifier.weight(1f)) {
                BatchActionPill(
                    label = "改状态",
                    enabled = hasSelection,
                    palette = palette,
                    onClick = { showStatusMenu = true },
                    modifier = Modifier.fillMaxWidth()
                )
                DropdownMenu(
                    expanded = showStatusMenu,
                    onDismissRequest = { showStatusMenu = false },
                    containerColor = palette.cardElevated
                ) {
                    BookReadingStatus.entries.forEach { status ->
                        DropdownMenuItem(
                            text = { Text(status.displayName, color = palette.inkPrimary) },
                            onClick = {
                                showStatusMenu = false
                                onChangeStatus(status)
                            }
                        )
                    }
                }
            }
            BatchActionPill(
                label = if (hasSelection) "删除($selectedCount)" else "删除",
                enabled = hasSelection,
                destructive = true,
                palette = palette,
                onClick = onDeleteSelected,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun BatchActionPill(
    label: String,
    enabled: Boolean,
    palette: AppSkinPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false
) {
    val fg = when {
        !enabled -> palette.inkMuted
        destructive -> palette.destructiveInk
        else -> palette.inkPrimary
    }
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(CapsuleShape)
            .background(
                if (destructive && enabled) palette.destructiveInk.copy(alpha = 0.12f)
                else palette.cardSurface
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Selection checkmark badge overlaid on book covers during `批量整理书籍` mode.
 */
@Composable
internal fun BatchSelectionBadge(
    selected: Boolean,
    palette: AppSkinPalette,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(if (selected) palette.accent else palette.cardElevated.copy(alpha = 0.9f)),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已选中",
                tint = palette.primaryButtonFg,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/**
 * 「藏书暗格（私密书架）」sheet showing hidden books (`isPrivate == true`) with 1-tap open or unhide.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrivateBookshelfSheet(
    privateBooks: List<BookEntity>,
    palette: AppSkinPalette,
    onOpenBook: (BookEntity) -> Unit,
    onUnhideBook: (BookEntity) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.cardElevated,
        contentColor = palette.inkPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                    Column {
                        Text(
                            text = "藏书暗格（${privateBooks.size} 册）",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "私密藏书已从主书架隐藏，仅验证后可见",
                            fontSize = 11.sp,
                            color = palette.inkMuted
                        )
                    }
                }
                LiquidGlassIconOrb(onClick = onDismiss, palette = palette, contentDescription = "关闭藏书暗格") {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            if (privateBooks.isEmpty()) {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("藏书暗格暂无书籍", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                        Text(
                            "可在主书架右上角「··· → 批量整理书籍」或长按书籍菜单中将书籍移入暗格。",
                            fontSize = 12.sp,
                            color = palette.inkSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(privateBooks, key = { it.id }) { book ->
                        GroupedStudyCard(
                            palette = palette,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onDismiss()
                                    onOpenBook(book)
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = book.title,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${book.author} · ${book.readingStatus.displayName}",
                                        fontSize = 12.sp,
                                        color = palette.inkMuted,
                                        maxLines = 1
                                    )
                                }
                                LiquidGlassCapsuleButton(
                                    onClick = { onUnhideBook(book) },
                                    palette = palette
                                ) {
                                    Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Text("移出暗格", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

/**
 * 「书荒盲盒 · 今日抽书」interactive draw sheet (`BookshelfView+HeaderAndHero.swift` L385-389).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookshelfBlindBoxSheet(
    shelfBooks: List<BookEntity>,
    palette: AppSkinPalette,
    onOpenBook: (BookEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var drawCount by remember { mutableIntStateOf(0) }
    var currentBook by remember(shelfBooks) {
        mutableStateOf(BookshelfBlindBoxEngine.pickNext(shelfBooks))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.cardElevated,
        contentColor = palette.inkPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Casino, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
                    Text(
                        text = "书荒盲盒 · 今日抽书",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary
                    )
                }
                LiquidGlassIconOrb(onClick = onDismiss, palette = palette, contentDescription = "关闭盲盒") {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            val drawn = currentBook
            if (drawn == null) {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "书架暂无可抽取的书籍，先导入本地书籍或在发现页加入几册心仪作品吧。",
                        fontSize = 13.sp,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                val cloth = remember(drawn.id) { AppSkinPalette.covers.cloth(drawn.id) }
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(84.dp)
                                .aspectRatio(0.72f)
                                .shadow(6.dp, RoundedCornerShape(12.dp), ambientColor = palette.shelfShadow, spotColor = palette.shelfShadow)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Brush.verticalGradient(listOf(cloth.top, cloth.bottom)))
                                .padding(10.dp),
                            contentAlignment = Alignment.TopStart
                        ) {
                            Text(
                                text = drawn.title,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = AppSkinPalette.covers.titleInk,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                text = drawn.title,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${drawn.author} · ${drawn.readingStatus.displayName}",
                                fontSize = 12.sp,
                                color = palette.inkSecondary
                            )
                            Text(
                                text = if (drawCount == 0) "优先从书架未读 / 想读藏书中为你挑中" else "第 ${drawCount + 1} 次手气抽取",
                                fontSize = 11.sp,
                                color = palette.accent
                            )
                        }
                    }
                }

                HorizontalDivider(color = palette.cardBorder)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LiquidGlassCapsuleButton(
                        onClick = {
                            drawCount += 1
                            currentBook = BookshelfBlindBoxEngine.pickNext(
                                books = shelfBooks,
                                previousBookId = drawn.id
                            )
                        },
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("再抽一本")
                    }
                    LiquidGlassProminentButton(
                        onClick = {
                            onDismiss()
                            onOpenBook(drawn)
                        },
                        palette = palette,
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("立即开读")
                    }
                }
            }
        }
    }
}
