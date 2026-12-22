package com.novelreader.app.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.Headphones
import com.novelreader.app.core.model.HighlightRuleEntity
import com.novelreader.app.core.model.ReplaceRuleEntity
import com.novelreader.app.core.model.WorldbuildingCategory
import com.novelreader.app.core.reader.InBookSearchHit
import com.novelreader.app.core.reader.PageTurnMode
import com.novelreader.app.core.reader.ReaderTheme
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.theme.ThemeColorUtils
import com.novelreader.app.core.uiglass.AdaptiveLayoutMetrics
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlin.math.roundToInt

/**
 * Collapsible floating Liquid Glass Reader HUD + bottom sheets (TOC, Typography, Bookmarks, Change Source, Rules).
 * All interactive hit targets are guaranteed >= 44x44dp; zero hardcoded UI colors.
 */
@Composable
fun ReaderHudOverlay(
    state: ReaderUiState,
    onBack: () -> Unit,
    onToggleBookmark: () -> Unit,
    onSelectChapter: (Int) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onOpenSheet: (ReaderSheetMode) -> Unit,
    onCloseSheet: () -> Unit,
    onToggleDayNight: () -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onAdjustLineSpacing: (Float) -> Unit,
    onSelectPageTurnMode: (PageTurnMode) -> Unit,
    onSelectReaderTheme: (ReaderTheme) -> Unit,
    onToggleDualColumn: (Boolean) -> Unit,
    onJumpBookmark: (ReaderBookmarkItem) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSelectAlternateSource: (AlternateSourceOption) -> Unit = {},
    onToggleReplaceRule: (String) -> Unit = {},
    onToggleHighlightRule: (String) -> Unit = {},
    onStartOfflineDownload: () -> Unit = {},
    onOpenAudiobook: () -> Unit = {},
    onRemoveGodComment: (String) -> Unit = {},
    onAddNote: (content: String, colorHex: String) -> Unit = { _, _ -> },
    onDeleteNote: (String) -> Unit = {},
    onSearchInBook: (String) -> Unit = {},
    onJumpSearchHit: (InBookSearchHit) -> Unit = {},
    onApplyInlineCorrection: (selectedText: String, correctedText: String) -> Unit = { _, _ -> },
    onRetryBilingualTranslation: () -> Unit = {},
    onSaveVocabulary: (word: String, phonetic: String, definition: String) -> Unit = { _, _, _ -> },
    onSendAiPrompt: (String) -> Unit = {},
    onCancelAiStream: () -> Unit = {},
    onClearAiChat: () -> Unit = {},
    onAddCharacter: (name: String, role: String, aliases: String, relations: String) -> Unit = { _, _, _, _ -> },
    onDeleteCharacter: (String) -> Unit = {},
    onAddForeshadowing: (title: String, excerpt: String) -> Unit = { _, _ -> },
    onResolveForeshadowing: (clueId: String, note: String) -> Unit = { _, _ -> },
    onDeleteForeshadowing: (String) -> Unit = {},
    onAddWorldbuilding: (category: WorldbuildingCategory, name: String, summary: String) -> Unit = { _, _, _ -> },
    onDeleteWorldbuilding: (String) -> Unit = {},
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val hudMaxWidth = AdaptiveLayoutMetrics.hudConstrainedWidthDp(maxWidth.value).dp

        // Top floating Liquid Glass bar
        AnimatedVisibility(
            visible = state.isHudVisible,
            enter = fadeIn() + slideInVertically(initialOffsetY = { -it / 2 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { -it / 2 }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = hudMaxWidth)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidGlassIconOrb(
                    onClick = onBack,
                    palette = palette,
                    contentDescription = "返回书架"
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        tint = palette.inkPrimary
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp)
                        .liquidGlassSurface(
                            palette = palette,
                            shape = RoundedCornerShape(22.dp)
                        )
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = state.currentChapterTitle.ifEmpty { state.bookTitle },
                        color = palette.inkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = buildString {
                        append(state.bookTitle)
                        if (state.activeSourceName.isNotBlank()) {
                            append(" · ").append(state.activeSourceName)
                        }
                        append(" · ").append(state.currentPageIndex + 1).append('/').append(state.totalPagesInChapter)
                    }
                    Text(
                        text = subtitle,
                        color = palette.inkSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                LiquidGlassIconOrb(
                    onClick = onOpenAudiobook,
                    palette = palette,
                    contentDescription = "进入听书"
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = palette.inkPrimary
                    )
                }

                LiquidGlassIconOrb(
                    onClick = onStartOfflineDownload,
                    palette = palette,
                    contentDescription = "缓存后续章节"
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = palette.inkPrimary
                    )
                }

                LiquidGlassIconOrb(
                    onClick = {
                        if (state.activeSheet == ReaderSheetMode.BOOKMARKS) onCloseSheet()
                        else onOpenSheet(ReaderSheetMode.BOOKMARKS)
                    },
                    palette = palette,
                    tint = if (state.isCurrentPositionBookmarked) palette.accent.copy(alpha = 0.22f) else null,
                    contentDescription = "书签管理"
                ) {
                    Icon(
                        imageVector = if (state.isCurrentPositionBookmarked) {
                            Icons.Rounded.Bookmark
                        } else {
                            Icons.Rounded.BookmarkBorder
                        },
                        contentDescription = null,
                        tint = if (state.isCurrentPositionBookmarked) palette.accent else palette.inkPrimary
                    )
                }
            }
        }

        // Bottom floating Liquid Glass HUD & expandable sheets
        AnimatedVisibility(
            visible = state.isHudVisible,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = hudMaxWidth)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (state.activeSheet) {
                    ReaderSheetMode.TOC -> ReaderTocSheet(
                        chapters = state.chapters,
                        currentChapterIndex = state.currentChapterIndex,
                        onSelectChapter = onSelectChapter,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.TYPOGRAPHY -> ReaderTypographySheet(
                        state = state,
                        onAdjustFontSize = onAdjustFontSize,
                        onAdjustLineSpacing = onAdjustLineSpacing,
                        onSelectPageTurnMode = onSelectPageTurnMode,
                        onSelectReaderTheme = onSelectReaderTheme,
                        onToggleDualColumn = onToggleDualColumn,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.BOOKMARKS -> ReaderBookmarksSheet(
                        bookmarks = state.bookmarks,
                        onAddBookmark = onToggleBookmark,
                        onJumpBookmark = onJumpBookmark,
                        onDeleteBookmark = onDeleteBookmark,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.CHANGE_SOURCE -> ReaderChangeSourceSheet(
                        activeSourceName = state.activeSourceName,
                        sources = state.alternateSources,
                        isSwitching = state.isSwitchingSource,
                        onSelectSource = onSelectAlternateSource,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.RULES -> ReaderRulesSheet(
                        replaceRules = state.replaceRules,
                        highlightRules = state.highlightRules,
                        onToggleReplaceRule = onToggleReplaceRule,
                        onToggleHighlightRule = onToggleHighlightRule,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.COMMENTS -> ReaderCommentsSheet(
                        bundle = state.chapterComments,
                        onRemoveGodComment = onRemoveGodComment,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.NOTES -> ReaderNotesSheet(
                        notes = state.notes,
                        onAddNote = onAddNote,
                        onDeleteNote = onDeleteNote,
                        onJumpChapter = onSelectChapter,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.IN_BOOK_SEARCH -> ReaderInBookSearchSheet(
                        query = state.inBookSearchQuery,
                        hits = state.inBookSearchHits,
                        onSearch = onSearchInBook,
                        onJumpHit = onJumpSearchHit,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.INLINE_CORRECTION -> ReaderInlineCorrectionSheet(
                        onApplyCorrection = onApplyInlineCorrection,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.BILINGUAL_TRANSLATION -> ReaderBilingualTranslationSheet(
                        pairs = state.bilingualPairs,
                        isTranslating = state.isTranslatingChapter,
                        errorMessage = state.translationError,
                        onRetry = onRetryBilingualTranslation,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.VOCABULARY -> ReaderVocabularySheet(
                        onSaveVocabulary = onSaveVocabulary,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.AI_COMPANION -> AiReadingCompanionSheet(
                        messages = state.aiMessages,
                        isStreaming = state.isAiStreaming,
                        errorMessage = state.aiErrorMessage,
                        onSendPrompt = onSendAiPrompt,
                        onCancelStream = onCancelAiStream,
                        onClearChat = onClearAiChat,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.CHARACTER_GRAPH -> CharacterRelationGraphSheet(
                        characters = state.characters,
                        onAddCharacter = onAddCharacter,
                        onDeleteCharacter = onDeleteCharacter,
                        onJumpChapter = onSelectChapter,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.FORESHADOWING -> ForeshadowingTrackerSheet(
                        clues = state.foreshadowings,
                        onAddClue = onAddForeshadowing,
                        onResolveClue = onResolveForeshadowing,
                        onDeleteClue = onDeleteForeshadowing,
                        onJumpChapter = onSelectChapter,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.WORLDBUILDING -> WorldbuildingCodexSheet(
                        entries = state.worldbuildingEntries,
                        onAddEntry = onAddWorldbuilding,
                        onDeleteEntry = onDeleteWorldbuilding,
                        onJumpChapter = onSelectChapter,
                        onClose = onCloseSheet,
                        palette = palette
                    )
                    ReaderSheetMode.NONE -> Unit
                }

                // Floating Liquid Glass control pill
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlassSurface(
                            palette = palette,
                            shape = RoundedCornerShape(26.dp)
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Chapter progress slider row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        HudCompactIconButton(
                            icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "上一章",
                            enabled = state.currentChapterIndex > 0,
                            onClick = onPreviousChapter,
                            palette = palette
                        )
                        val maxIdx = (state.chapters.size - 1).coerceAtLeast(1)
                        Slider(
                            value = state.currentChapterIndex.toFloat().coerceIn(0f, maxIdx.toFloat()),
                            onValueChange = { onSelectChapter(it.roundToInt()) },
                            valueRange = 0f..maxIdx.toFloat(),
                            enabled = state.chapters.size > 1,
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = palette.cardBorder
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        HudCompactIconButton(
                            icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "下一章",
                            enabled = state.currentChapterIndex < state.chapters.lastIndex,
                            onClick = onNextChapter,
                            palette = palette
                        )
                    }

                    // Phase 3 deep-reading quick chips (scrollable, each >= 44dp height)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val studyChips = listOf(
                            ReaderSheetMode.AI_COMPANION to "AI伴读",
                            ReaderSheetMode.CHARACTER_GRAPH to "人物图谱",
                            ReaderSheetMode.FORESHADOWING to "伏笔",
                            ReaderSheetMode.WORLDBUILDING to "设定集",
                            ReaderSheetMode.COMMENTS to "评论",
                            ReaderSheetMode.NOTES to "批注",
                            ReaderSheetMode.IN_BOOK_SEARCH to "书内搜",
                            ReaderSheetMode.INLINE_CORRECTION to "纠错",
                            ReaderSheetMode.BILINGUAL_TRANSLATION to "双语",
                            ReaderSheetMode.VOCABULARY to "生词"
                        )
                        studyChips.forEach { (mode, label) ->
                            val selected = state.activeSheet == mode
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 56.dp, minHeight = 44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) palette.accent.copy(alpha = 0.18f) else palette.cardSurface)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) palette.accent else palette.cardBorder,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        if (selected) onCloseSheet() else onOpenSheet(mode)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) palette.accent else palette.inkPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    // 5 clean HUD action buttons (each >= 44x44dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HudActionTab(
                            icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
                            label = "目录",
                            selected = state.activeSheet == ReaderSheetMode.TOC,
                            onClick = {
                                if (state.activeSheet == ReaderSheetMode.TOC) onCloseSheet()
                                else onOpenSheet(ReaderSheetMode.TOC)
                            },
                            palette = palette
                        )
                        HudActionTab(
                            icon = Icons.Rounded.SwapHoriz,
                            label = "换源",
                            selected = state.activeSheet == ReaderSheetMode.CHANGE_SOURCE,
                            onClick = {
                                if (state.activeSheet == ReaderSheetMode.CHANGE_SOURCE) onCloseSheet()
                                else onOpenSheet(ReaderSheetMode.CHANGE_SOURCE)
                            },
                            palette = palette
                        )
                        HudActionTab(
                            icon = Icons.Rounded.Tune,
                            label = "规则",
                            selected = state.activeSheet == ReaderSheetMode.RULES,
                            onClick = {
                                if (state.activeSheet == ReaderSheetMode.RULES) onCloseSheet()
                                else onOpenSheet(ReaderSheetMode.RULES)
                            },
                            palette = palette
                        )
                        HudActionTab(
                            icon = Icons.Rounded.TextFields,
                            label = "排版",
                            selected = state.activeSheet == ReaderSheetMode.TYPOGRAPHY,
                            onClick = {
                                if (state.activeSheet == ReaderSheetMode.TYPOGRAPHY) onCloseSheet()
                                else onOpenSheet(ReaderSheetMode.TYPOGRAPHY)
                            },
                            palette = palette
                        )
                        val isDark = state.typography.theme.isDark
                        HudActionTab(
                            icon = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            label = if (isDark) "日间" else "夜间",
                            selected = false,
                            onClick = onToggleDayNight,
                            palette = palette
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HudCompactIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    palette: AppSkinPalette
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
            }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) palette.inkPrimary else palette.inkMuted
        )
    }
}

@Composable
private fun HudActionTab(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    palette: AppSkinPalette
) {
    val tint = if (selected) palette.accent else palette.inkPrimary
    Column(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .semantics {
                role = Role.Button
                this.contentDescription = label
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
private fun ReaderSheetFrame(
    title: String,
    onClose: () -> Unit,
    palette: AppSkinPalette,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassSurface(
                palette = palette,
                shape = RoundedCornerShape(24.dp)
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                color = palette.inkPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            HudCompactIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭面板",
                enabled = true,
                onClick = onClose,
                palette = palette
            )
        }
        HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.6f))
        Spacer(modifier = Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun ReaderTocSheet(
    chapters: List<ReaderChapterItem>,
    currentChapterIndex: Int,
    onSelectChapter: (Int) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    ReaderSheetFrame(title = "目录 (${chapters.size} 章)", onClose = onClose, palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 280.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(chapters, key = { it.index }) { chapter ->
                val isCurrent = chapter.index == currentChapterIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectChapter(chapter.index) }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = chapter.title,
                        color = if (isCurrent) palette.accent else palette.inkPrimary,
                        fontSize = 14.sp,
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (chapter.isCached) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "已缓存",
                            color = palette.inkMuted,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderChangeSourceSheet(
    activeSourceName: String,
    sources: List<AlternateSourceOption>,
    isSwitching: Boolean,
    onSelectSource: (AlternateSourceOption) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    val header = if (activeSourceName.isNotBlank()) "换源 · 当前：$activeSourceName" else "切换书源"
    ReaderSheetFrame(title = header, onClose = onClose, palette = palette) {
        if (sources.isEmpty()) {
            Text(
                text = "当前书籍暂无可用备选书源。",
                color = palette.inkSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(sources, key = { it.sourceId }) { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isSwitching && !option.isCurrent) {
                                onSelectSource(option)
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.sourceName,
                                color = if (option.isCurrent) palette.accent else palette.inkPrimary,
                                fontSize = 14.sp,
                                fontWeight = if (option.isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!option.latestChapter.isNullOrBlank()) {
                                Text(
                                    text = option.latestChapter,
                                    color = palette.inkSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (option.isCurrent) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "当前书源",
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderRulesSheet(
    replaceRules: List<ReplaceRuleEntity>,
    highlightRules: List<HighlightRuleEntity>,
    onToggleReplaceRule: (String) -> Unit,
    onToggleHighlightRule: (String) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    val activeCount = replaceRules.count { it.isEnabled } + highlightRules.count { it.isEnabled }
    ReaderSheetFrame(title = "净化与高亮规则 ($activeCount 启用)", onClose = onClose, palette = palette) {
        if (replaceRules.isEmpty() && highlightRules.isEmpty()) {
            Text(
                text = "暂无替换净化或自动高亮规则，可在设置中新增规则。",
                color = palette.inkSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (replaceRules.isNotEmpty()) {
                    item {
                        Text(
                            text = "替换净化 (${replaceRules.count { it.isEnabled }}/${replaceRules.size})",
                            color = palette.inkSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    items(replaceRules, key = { "rep_${it.id}" }) { rule ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rule.name,
                                    color = palette.inkPrimary,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${rule.pattern} → ${rule.replacement.ifEmpty { "(清除)" }}",
                                    color = palette.inkMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = rule.isEnabled,
                                onCheckedChange = { onToggleReplaceRule(rule.id) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.primaryButtonFg,
                                    checkedTrackColor = palette.accent,
                                    uncheckedThumbColor = palette.inkSecondary,
                                    uncheckedTrackColor = palette.cardSurface
                                )
                            )
                        }
                    }
                }

                if (highlightRules.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "自动高亮 (${highlightRules.count { it.isEnabled }}/${highlightRules.size})",
                            color = palette.inkSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    items(highlightRules, key = { "hl_${it.id}" }) { rule ->
                        val dotColor = ThemeColorUtils.parseHexColor(rule.colorHex) ?: palette.accent
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rule.name,
                                        color = palette.inkPrimary,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${rule.style.displayName} · ${rule.pattern}",
                                        color = palette.inkMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Switch(
                                checked = rule.isEnabled,
                                onCheckedChange = { onToggleHighlightRule(rule.id) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.primaryButtonFg,
                                    checkedTrackColor = palette.accent,
                                    uncheckedThumbColor = palette.inkSecondary,
                                    uncheckedTrackColor = palette.cardSurface
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderTypographySheet(
    state: ReaderUiState,
    onAdjustFontSize: (Float) -> Unit,
    onAdjustLineSpacing: (Float) -> Unit,
    onSelectPageTurnMode: (PageTurnMode) -> Unit,
    onSelectReaderTheme: (ReaderTheme) -> Unit,
    onToggleDualColumn: (Boolean) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    val primaryTurnModes = listOf(
        PageTurnMode.SIMULATION,
        PageTurnMode.SLIDE,
        PageTurnMode.SCROLL,
        PageTurnMode.INK_SPREAD
    )
    ReaderSheetFrame(title = "排版与翻页", onClose = onClose, palette = palette) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "字号 ${state.typography.fontSize.roundToInt()}pt", color = palette.inkPrimary, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidGlassCapsuleButton(
                        onClick = { onAdjustFontSize(-1f) },
                        palette = palette,
                        contentDescription = "减小字号"
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = null, tint = palette.inkPrimary)
                    }
                    LiquidGlassCapsuleButton(
                        onClick = { onAdjustFontSize(+1f) },
                        palette = palette,
                        contentDescription = "增大字号"
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.inkPrimary)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "行距 ${state.typography.lineSpacing.roundToInt()}dp", color = palette.inkPrimary, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidGlassCapsuleButton(
                        onClick = { onAdjustLineSpacing(-2f) },
                        palette = palette,
                        contentDescription = "减小行距"
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = null, tint = palette.inkPrimary)
                    }
                    LiquidGlassCapsuleButton(
                        onClick = { onAdjustLineSpacing(+2f) },
                        palette = palette,
                        contentDescription = "增大行距"
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.inkPrimary)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (mode in primaryTurnModes) {
                    val selected = state.pageTurnMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) palette.accent.copy(alpha = 0.18f) else palette.cardSurface)
                            .border(
                                width = 1.dp,
                                color = if (selected) palette.accent else palette.cardBorder,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectPageTurnMode(mode) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.displayName,
                            color = if (selected) palette.accent else palette.inkPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
            }

            // Paper theme swatches resolved via ThemeColorUtils.parseHexColor against palette fallback
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (theme in ReaderTheme.presetCases) {
                    val swatchBg = ThemeColorUtils.parseHexColor(theme.backgroundHex) ?: palette.cardSurface
                    val swatchFg = ThemeColorUtils.parseHexColor(theme.textHex) ?: palette.inkPrimary
                    val selected = state.typography.theme == theme
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(swatchBg)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) palette.accent else palette.cardBorder,
                                shape = CircleShape
                            )
                            .clickable { onSelectReaderTheme(theme) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = theme.displayName.take(1), color = swatchFg, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "横屏双栏排版", color = palette.inkPrimary, fontSize = 14.sp)
                Switch(
                    checked = state.typography.dualColumnInLandscape,
                    onCheckedChange = onToggleDualColumn,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.primaryButtonFg,
                        checkedTrackColor = palette.accent,
                        uncheckedThumbColor = palette.inkSecondary,
                        uncheckedTrackColor = palette.cardSurface
                    )
                )
            }
        }
    }
}

@Composable
private fun ReaderBookmarksSheet(
    bookmarks: List<ReaderBookmarkItem>,
    onAddBookmark: () -> Unit,
    onJumpBookmark: (ReaderBookmarkItem) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    ReaderSheetFrame(title = "书签 (${bookmarks.size})", onClose = onClose, palette = palette) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LiquidGlassCapsuleButton(
                onClick = onAddBookmark,
                palette = palette,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = palette.accent)
                Text(text = "添加/取消当前页书签", color = palette.inkPrimary, fontSize = 14.sp)
            }
            if (bookmarks.isEmpty()) {
                Text(
                    text = "暂无书签，点击上方按钮或右上角图标即可收藏当前页。",
                    color = palette.inkSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                ) {
                    items(bookmarks, key = { it.id }) { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onJumpBookmark(bm) }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = bm.chapterTitle,
                                    color = palette.inkPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = bm.excerpt,
                                    color = palette.inkSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            HudCompactIconButton(
                                icon = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除书签",
                                enabled = true,
                                onClick = { onDeleteBookmark(bm.id) },
                                palette = palette
                            )
                        }
                    }
                }
            }
        }
    }
}
