package com.novelreader.app.feature.bookshelf

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton

/**
 * Bookshelf Health Check sheet listing detected issues (missing files, duplicate titles/URLs,
 * empty chapters, unhealthy sources) with one-tap fix/clean callbacks.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookshelfHealthCheckSheet(
    state: BookshelfHealthUiState,
    onRunScan: () -> Unit,
    onFixIssue: (BookshelfHealthIssueUi) -> Unit,
    onFixAll: () -> Unit,
    onDismiss: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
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
                Column {
                    Text("书架健康体检", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary)
                    Text(
                        text = state.statusMessage ?: "异常 ${state.errorCount} · 警告 ${state.warningCount}",
                        fontSize = 12.sp,
                        color = palette.inkSecondary
                    )
                }
                LiquidGlassIconOrb(onClick = onDismiss, palette = palette, contentDescription = "关闭书架体检") {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LiquidGlassCapsuleButton(
                    onClick = onRunScan,
                    enabled = !state.isScanning,
                    palette = palette,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (state.isScanning) "扫描中..." else "重新体检")
                }
                if (state.issues.isNotEmpty()) {
                    LiquidGlassProminentButton(
                        onClick = onFixAll,
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("一键清理修复")
                    }
                }
            }

            if (state.issues.isEmpty()) {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "所有本地文件、目录章节与书源绑定均健康。",
                        fontSize = 13.sp,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.issues, key = { it.id }) { issue ->
                        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = "[${issue.severity.displayName}] ${issue.bookTitle}",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (issue.severity == BookshelfHealthSeverity.ERROR) {
                                            palette.destructiveInk
                                        } else palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${issue.category} · ${issue.description}",
                                        fontSize = 12.sp,
                                        color = palette.inkSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                LiquidGlassCapsuleButton(onClick = { onFixIssue(issue) }, palette = palette) {
                                    Text(issue.fixLabel, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/**
 * Fatten Goal Manager sheet ("养肥提醒"): adjust per-book target chapter counts and display
 * "已肥可宰" ready-to-read badges.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FattenGoalManagerSheet(
    state: FattenGoalUiState,
    onUpdateTarget: (bookId: String, targetChapters: Int) -> Unit,
    onOpenBook: (bookId: String) -> Unit,
    onDismiss: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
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
                Column {
                    Text("养肥提醒管理", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary)
                    Text(
                        text = "养肥中 ${state.books.size} 本 · 已肥可宰 ${state.readyCount} 本",
                        fontSize = 12.sp,
                        color = palette.inkSecondary
                    )
                }
                LiquidGlassIconOrb(onClick = onDismiss, palette = palette, contentDescription = "关闭养肥提醒") {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            if (state.books.isEmpty()) {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "长按书架书籍将状态设为「养肥中」后，即可在此设定目标攒章提醒。",
                        fontSize = 13.sp,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.books, key = { it.bookId }) { item ->
                        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenBook(item.bookId) }
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.bookTitle,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(CapsuleShape)
                                            .background(palette.accent.copy(alpha = if (item.isReady) 0.18f else 0.10f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = if (item.isReady) "已肥可宰" else "${item.unreadChapters}/${item.targetChapters} 章",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.accent
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "目标攒章：${item.targetChapters} 章",
                                        fontSize = 12.sp,
                                        color = palette.inkSecondary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        LiquidGlassCapsuleButton(
                                            onClick = { onUpdateTarget(item.bookId, (item.targetChapters - 10).coerceAtLeast(5)) },
                                            palette = palette
                                        ) { Text("-10", fontSize = 12.sp) }
                                        LiquidGlassCapsuleButton(
                                            onClick = { onUpdateTarget(item.bookId, (item.targetChapters + 10).coerceAtMost(500)) },
                                            palette = palette
                                        ) { Text("+10", fontSize = 12.sp) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/**
 * Custom Book Collections sheet: create, filter active shelf by collection, and delete collections.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookCollectionSheet(
    state: BookCollectionUiState,
    onCreateCollection: (String) -> Unit,
    onSelectCollection: (BookCollectionUi?) -> Unit,
    onDeleteCollection: (String) -> Unit,
    onDismiss: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var newName by remember { mutableStateOf("") }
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
                Text("自定义书单合集", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary)
                LiquidGlassIconOrb(onClick = onDismiss, palette = palette, contentDescription = "关闭书单合集") {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("新建合集名称（如：封神仙侠）") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassProminentButton(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onCreateCollection(newName.trim())
                            newName = ""
                        }
                    },
                    enabled = newName.isNotBlank(),
                    palette = palette
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("新建")
                }
            }

            GroupedStudyCard(
                palette = palette,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onSelectCollection(null)
                        onDismiss()
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 50.dp)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "全部书籍（取消合集筛选）",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (state.activeCollectionId == null) palette.accent else palette.inkPrimary
                    )
                    if (state.activeCollectionId == null) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.collections, key = { it.id }) { col ->
                    val selected = state.activeCollectionId == col.id
                    GroupedStudyCard(
                        palette = palette,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectCollection(col)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = col.name,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) palette.accent else palette.inkPrimary
                                )
                                Text(
                                    text = "${col.bookIds.size} 本书",
                                    fontSize = 12.sp,
                                    color = palette.inkSecondary
                                )
                            }
                            LiquidGlassIconOrb(
                                onClick = { onDeleteCollection(col.id) },
                                palette = palette,
                                contentDescription = "删除合集 ${col.name}"
                            ) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = null,
                                    tint = palette.destructiveInk,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/**
 * Curated shareable Booklist Poster preview sheet using `AppSkinPalette.QuotePaperColors` &
 * `AppSkinPalette.covers.cloth` with export callback.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BooklistPosterSheet(
    books: List<BookEntity>,
    onExportPoster: (title: String, paper: BooklistPosterPaper, selectedBooks: List<BookEntity>) -> Unit,
    onDismiss: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var title by remember { mutableStateOf("我的私人书单") }
    var paper by remember {
        mutableStateOf(
            if (palette.isDarkAppearance) BooklistPosterPaper.WALNUT_NIGHT
            else BooklistPosterPaper.PARCHMENT
        )
    }
    val paperColors = remember(paper) { paper.resolveColors() }
    val featured = remember(books) { books.filter { it.isInBookshelf }.take(6) }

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
                Text("书单海报工作室", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary)
                LiquidGlassIconOrb(onClick = onDismiss, palette = palette, contentDescription = "关闭书单海报") {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("书单标题") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // Poster preview card styled strictly with QuotePaperColors + CoverColors
            val posterShape = RoundedCornerShape(20.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(posterShape)
                    .background(paperColors.paper)
                    .border(0.75.dp, palette.cardBorder, posterShape)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "观页 · 书单精选",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = paperColors.accent
                )
                Text(
                    text = title.ifBlank { "我的私人书单" },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = paperColors.ink
                )
                HorizontalDivider(color = paperColors.ink.copy(alpha = 0.12f))
                if (featured.isEmpty()) {
                    Text(
                        text = "书架暂无书籍",
                        fontSize = 13.sp,
                        color = paperColors.ink.copy(alpha = 0.7f)
                    )
                } else {
                    featured.forEach { book ->
                        val cloth = remember(book.id) { AppSkinPalette.covers.cloth(book.id) }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(24.dp)
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Brush.verticalGradient(listOf(cloth.top, cloth.bottom)))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = book.title,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = paperColors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = book.author,
                                    fontSize = 11.sp,
                                    color = paperColors.ink.copy(alpha = 0.68f),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BooklistPosterPaper.entries.forEach { option ->
                    val selected = option == paper
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(CapsuleShape)
                            .background(if (selected) palette.accent.copy(alpha = 0.16f) else palette.groupedCanvas)
                            .clickable { paper = option }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = option.displayName,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) palette.accent else palette.inkPrimary
                        )
                    }
                }
            }

            LiquidGlassProminentButton(
                onClick = { onExportPoster(title.ifBlank { "我的私人书单" }, paper, featured) },
                enabled = featured.isNotEmpty(),
                palette = palette,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("导出分享书单海报")
            }
        }
    }
}
