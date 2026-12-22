package com.novelreader.app.feature.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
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
import com.novelreader.app.core.theme.LocalAppSkinPalette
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
 * Vocabulary Book screen (`HideMainDockEffect(active = true)`):
 * - Search + mastery level filter (`全部` / `新词` / `学习中` / `已掌握`)
 * - Interactive Flashcard flip mode
 * - Toggle mastered, delete, and CSV / Markdown / JSON export triggers
 */
@Composable
fun VocabularyBookScreen(
    items: List<VocabularyItemUi> = emptyList(),
    onBack: () -> Unit,
    onToggleMastered: (VocabularyItemUi) -> Unit = {},
    onDeleteItem: (VocabularyItemUi) -> Unit = {},
    onExportCsv: (List<VocabularyItemUi>) -> Unit = {},
    onExportMarkdown: (List<VocabularyItemUi>) -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    val holder = remember { VocabularyStateHolder(initialItems = items) }
    LaunchedEffect(items) { holder.setItems(items) }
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
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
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
                        Column {
                            Text(
                                text = "生词本",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "已掌握 ${state.masteredCount} / 共 ${state.items.size} 词",
                                fontSize = 12.sp,
                                color = palette.inkMuted
                            )
                        }
                    }

                    LiquidGlassCapsuleButton(
                        onClick = { holder.setFlashcardMode(!state.isFlashcardMode) },
                        palette = palette
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(if (state.isFlashcardMode) "列表模式" else "闪卡复习", fontSize = 12.sp)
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
                                Text("搜索词条、释义或例句...", fontSize = 13.sp, color = palette.inkMuted)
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
                                    if (state.selectedMastery == null) palette.accent.copy(alpha = 0.14f)
                                    else palette.cardSurface
                                )
                                .clickable { holder.selectMasteryFilter(null) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "全部",
                                fontSize = 12.sp,
                                fontWeight = if (state.selectedMastery == null) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (state.selectedMastery == null) palette.accent else palette.inkPrimary
                            )
                        }
                        VocabularyMasteryLevel.entries.forEach { mastery ->
                            val selected = state.selectedMastery == mastery
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 40.dp)
                                    .clip(CapsuleShape)
                                    .background(
                                        if (selected) palette.accent.copy(alpha = 0.14f) else palette.cardSurface
                                    )
                                    .clickable { holder.selectMasteryFilter(mastery) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mastery.displayName,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) palette.accent else palette.inkPrimary
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LiquidGlassCapsuleButton(
                            onClick = {
                                onExportCsv(state.filteredItems)
                                holder.setStatusMessage("已导出 CSV 生词表（${state.filteredItems.size} 词）")
                            },
                            enabled = state.filteredItems.isNotEmpty(),
                            palette = palette,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("导出 CSV", fontSize = 12.sp)
                        }
                        LiquidGlassCapsuleButton(
                            onClick = {
                                onExportMarkdown(state.filteredItems)
                                holder.setStatusMessage("已导出 Markdown 复习表（${state.filteredItems.size} 词）")
                            },
                            enabled = state.filteredItems.isNotEmpty(),
                            palette = palette,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("导出 Markdown", fontSize = 12.sp)
                        }
                    }

                    state.statusMessage?.let { msg ->
                        Text(text = msg, fontSize = 12.sp, color = palette.accent)
                    }
                }
            }

            if (state.filteredItems.isEmpty()) {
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
                                text = "生词本空空如也",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "在阅读器中收藏生词与原句上下文后，可在此开启闪卡翻转复习。",
                                fontSize = 12.sp,
                                color = palette.inkSecondary
                            )
                        }
                    }
                }
            } else if (state.isFlashcardMode) {
                item(key = "flashcard") {
                    val card = state.currentFlashcard ?: return@item
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        GroupedStudyCard(
                            palette = palette,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 240.dp)
                                .clickable(onClick = holder::flipCard)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "${state.currentCardIndex + 1} / ${state.filteredItems.size} · ${card.mastery.displayName}",
                                    fontSize = 12.sp,
                                    color = palette.accent
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = card.word,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.inkPrimary
                                )
                                if (card.phonetic.isNotBlank()) {
                                    Text(
                                        text = card.phonetic,
                                        fontSize = 14.sp,
                                        color = palette.inkSecondary
                                    )
                                }
                                if (state.isCardFlipped) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = card.definition.ifBlank { "暂无释义" },
                                        fontSize = 15.sp,
                                        color = palette.inkPrimary
                                    )
                                    if (card.contextSentence.isNotBlank()) {
                                        Text(
                                            text = "「${card.contextSentence}」",
                                            fontSize = 13.sp,
                                            color = palette.inkSecondary
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "轻触卡片翻转查看释义与原句",
                                        fontSize = 12.sp,
                                        color = palette.inkMuted
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LiquidGlassCapsuleButton(
                                onClick = holder::prevCard,
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("上一个")
                            }
                            LiquidGlassProminentButton(
                                onClick = {
                                    holder.toggleMastered(card.id)
                                    onToggleMastered(card)
                                },
                                palette = palette,
                                modifier = Modifier.weight(1.2f)
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(if (card.isMastered) "取消掌握" else "已掌握")
                            }
                            LiquidGlassCapsuleButton(
                                onClick = holder::nextCard,
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("下一个")
                            }
                        }
                    }
                }
            } else {
                items(state.filteredItems, key = { it.id }) { item ->
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = item.word,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.inkPrimary
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(CapsuleShape)
                                            .background(palette.accent.copy(alpha = 0.14f))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = item.mastery.displayName,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.accent
                                        )
                                    }
                                }
                                if (item.definition.isNotBlank()) {
                                    Text(
                                        text = item.definition,
                                        fontSize = 13.sp,
                                        color = palette.inkSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (item.contextSentence.isNotBlank()) {
                                    Text(
                                        text = "「${item.contextSentence}」",
                                        fontSize = 11.sp,
                                        color = palette.inkMuted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            LiquidGlassIconOrb(
                                onClick = {
                                    holder.toggleMastered(item.id)
                                    onToggleMastered(item)
                                },
                                palette = palette,
                                contentDescription = if (item.isMastered) "取消已掌握" else "标记已掌握"
                            ) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = if (item.isMastered) palette.accent else palette.inkMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            LiquidGlassIconOrb(
                                onClick = {
                                    holder.deleteItem(item.id)
                                    onDeleteItem(item)
                                },
                                palette = palette,
                                contentDescription = "删除生词 ${item.word}"
                            ) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = null,
                                    tint = palette.destructiveInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
