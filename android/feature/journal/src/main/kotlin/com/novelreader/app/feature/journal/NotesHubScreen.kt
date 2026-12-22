package com.novelreader.app.feature.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.model.ReaderNoteEntity
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.theme.ThemeColorUtils
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import com.novelreader.app.core.uiglass.liquidGlassSurface

/**
 * Reading Notes & Highlights Hub (`HideMainDockEffect(active = true)`):
 * - Grouped by book
 * - Filter by keyword or curated `HighlightInkColor` (`朱砂`/`琥珀`/`青瓷`/`松烟`)
 * - One-tap Markdown & Obsidian Markdown export triggers
 */
@Composable
fun NotesHubScreen(
    notes: List<ReaderNoteEntity> = emptyList(),
    onBack: () -> Unit,
    onDeleteNote: (ReaderNoteEntity) -> Unit = {},
    onExportMarkdown: (List<ReaderNoteEntity>) -> Unit = {},
    onExportObsidianMarkdown: (List<ReaderNoteEntity>) -> Unit = {},
    onOpenNote: (ReaderNoteEntity) -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    val holder = remember { NotesHubStateHolder(initialNotes = notes) }
    LaunchedEffect(notes) { holder.setNotes(notes) }
    val state by holder.uiState.collectAsState()
    val palette = LocalAppSkinPalette.current

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "topbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassIconOrb(
                        onClick = onBack,
                        palette = palette,
                        contentDescription = "返回手账"
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "笔记与划线中心",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "共 ${state.filteredNotes.size} 条摘录 · ${state.groupedByBook.size} 本书",
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            item(key = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 46.dp)
                            .liquidGlassSurface(palette = palette, shape = CapsuleShape, interactive = true)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (state.searchQuery.isEmpty()) {
                                Text("搜索划线摘录、想法或书名...", fontSize = 13.sp, color = palette.inkMuted)
                            }
                            BasicTextField(
                                value = state.searchQuery,
                                onValueChange = holder::updateSearchQuery,
                                singleLine = true,
                                textStyle = TextStyle(color = palette.inkPrimary, fontSize = 14.sp),
                                cursorBrush = SolidColor(palette.accent),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // Highlight ink color filter row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .clip(CapsuleShape)
                                .background(
                                    if (state.selectedHighlightColor == null) palette.accent.copy(alpha = 0.14f)
                                    else palette.cardSurface
                                )
                                .clickable { holder.selectHighlightColor(null) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "全部颜色",
                                fontSize = 12.sp,
                                fontWeight = if (state.selectedHighlightColor == null) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (state.selectedHighlightColor == null) palette.accent else palette.inkPrimary
                            )
                        }

                        HighlightInkColor.entries.forEach { ink ->
                            val selected = state.selectedHighlightColor == ink
                            val swatchColor = remember(ink.hex) {
                                ThemeColorUtils.parseHexColor(ink.hex) ?: palette.accent
                            }
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 40.dp)
                                    .clip(CapsuleShape)
                                    .background(
                                        if (selected) swatchColor.copy(alpha = 0.16f) else palette.cardSurface
                                    )
                                    .clickable { holder.selectHighlightColor(ink) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(swatchColor)
                                )
                                Text(
                                    text = ink.displayName,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) swatchColor else palette.inkPrimary
                                )
                            }
                        }
                    }

                    // One-tap export Markdown & Obsidian Markdown triggers
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LiquidGlassCapsuleButton(
                            onClick = {
                                onExportMarkdown(state.filteredNotes)
                                holder.setStatusMessage("已触发 Markdown 导出（${state.filteredNotes.size} 条）")
                            },
                            enabled = state.filteredNotes.isNotEmpty(),
                            palette = palette,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("导出 Markdown", fontSize = 12.sp)
                        }

                        LiquidGlassProminentButton(
                            onClick = {
                                onExportObsidianMarkdown(state.filteredNotes)
                                holder.setStatusMessage("已触发 Obsidian 笔记导出（${state.filteredNotes.size} 条）")
                            },
                            enabled = state.filteredNotes.isNotEmpty(),
                            palette = palette,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("导出 Obsidian", fontSize = 12.sp)
                        }
                    }

                    state.statusMessage?.let { msg ->
                        Text(text = msg, fontSize = 12.sp, color = palette.accent)
                    }
                }
            }

            if (state.groupedByBook.isEmpty()) {
                item(key = "empty") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "暂无阅读笔记或划线",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "在阅读器内长按或添加批注后，所有摘录将按书籍自动归档于此。",
                                fontSize = 12.sp,
                                color = palette.inkSecondary
                            )
                        }
                    }
                }
            } else {
                items(state.groupedByBook, key = { it.bookId }) { group ->
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = group.bookTitle,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${group.notes.size} 条",
                                    fontSize = 12.sp,
                                    color = palette.accent
                                )
                            }

                            group.notes.forEachIndexed { idx, note ->
                                if (idx > 0) HorizontalDivider(color = palette.cardBorder)
                                val accentColor = remember(note.highlightColorHex) {
                                    ThemeColorUtils.parseHexColor(note.highlightColorHex) ?: palette.accent
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenNote(note) }
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 4.dp)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(accentColor)
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (note.chapterTitle.isNotBlank()) {
                                            Text(
                                                text = note.chapterTitle,
                                                fontSize = 11.sp,
                                                color = palette.inkMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (note.paragraphExcerpt.isNotBlank()) {
                                            Text(
                                                text = "「${note.paragraphExcerpt}」",
                                                fontSize = 12.sp,
                                                color = palette.inkSecondary,
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = note.content,
                                            fontSize = 14.sp,
                                            color = palette.inkPrimary,
                                            lineHeight = 20.sp
                                        )
                                    }
                                    LiquidGlassIconOrb(
                                        onClick = {
                                            holder.deleteNote(note.id)
                                            onDeleteNote(note)
                                        },
                                        palette = palette,
                                        contentDescription = "删除笔记"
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
                }
            }
        }
    }
}
