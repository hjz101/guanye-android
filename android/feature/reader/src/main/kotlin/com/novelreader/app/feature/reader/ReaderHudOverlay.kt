package com.novelreader.app.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.model.HighlightRuleEntity
import com.novelreader.app.core.model.ReplaceRuleEntity
import com.novelreader.app.core.model.WorldbuildingCategory
import com.novelreader.app.core.reader.InBookSearchHit
import com.novelreader.app.core.reader.PageTurnMode
import com.novelreader.app.core.reader.ReaderTheme
import com.novelreader.app.core.reader.tts.TtsPronunciationStore
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.theme.ThemeColorUtils
import com.novelreader.app.core.uiglass.AdaptiveLayoutMetrics
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlin.math.roundToInt

/**
 * Collapsible floating Liquid Glass Reader HUD + independent modal sheets + floating paragraph action dock.
 * Matches iOS Guanye reader UX 1:1:
 * - Top bar: 1 unified Liquid Glass Back Pill + 1 More (`···`) dropdown menu orb.
 * - Bottom bar: intra-chapter page slider + `< 上一章` / `下一章 >` + 5 fixed equal-width primary buttons.
 * - Modal sheets render independently when HUD auto-hides, with dim scrim tap-to-dismiss.
 * - Long-press paragraph dock offers 4 Bookcraft highlight inks + quick reading actions.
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
    onSelectPage: (Int) -> Unit = {},
    onDismissParagraphDock: () -> Unit = {},
    onHighlightParagraph: (HighlightInkColor) -> Unit = {},
    onCopyParagraph: (String) -> Unit = {},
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
    onToggleSwipeUpToExit: (Boolean) -> Unit = {},
    ttsPronunciationStore: TtsPronunciationStore = remember { TtsPronunciationStore() },
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var moreMenuExpanded by remember { mutableStateOf(false) }
    var lastRenderedSheet by remember { mutableStateOf(ReaderSheetMode.TOC) }
    if (state.activeSheet != ReaderSheetMode.NONE) {
        lastRenderedSheet = state.activeSheet
    }
    if (!state.isHudVisible && moreMenuExpanded) {
        moreMenuExpanded = false
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val hudMaxWidth = AdaptiveLayoutMetrics.hudConstrainedWidthDp(maxWidth.value).dp

        // 1. Top floating Liquid Glass bar: 1 unified Back Pill + 1 More (···) orb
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
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Unified Liquid Glass Back Pill (entire pill taps back)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 46.dp)
                        .clip(RoundedCornerShape(50))
                        .liquidGlassSurface(
                            palette = palette,
                            shape = RoundedCornerShape(50)
                        )
                        .semantics {
                            role = Role.Button
                            contentDescription = "返回书架"
                        }
                        .clickable(onClick = onBack)
                        .padding(start = 10.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = null,
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = state.bookTitle.ifEmpty { state.currentChapterTitle },
                            color = palette.inkPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val chapterLine = buildString {
                            append(state.currentChapterTitle.ifEmpty { "正文" })
                            if (state.activeSourceName.isNotBlank()) {
                                append(" · ").append(state.activeSourceName)
                            }
                        }
                        Text(
                            text = chapterLine,
                            color = palette.inkSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Single More (···) dropdown menu orb consolidating all secondary reader tools
                Box {
                    LiquidGlassIconOrb(
                        onClick = { moreMenuExpanded = true },
                        palette = palette,
                        contentDescription = "更多阅读工具"
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = null,
                            tint = palette.inkPrimary
                        )
                    }

                    DropdownMenu(
                        expanded = moreMenuExpanded,
                        onDismissRequest = { moreMenuExpanded = false },
                        containerColor = palette.cardElevated
                    ) {
                        ReaderOverflowMenuItem(
                            icon = if (state.isCurrentPositionBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            label = if (state.isCurrentPositionBookmarked) "取消本页书签" else "添加本页书签",
                            palette = palette,
                            highlightAccent = state.isCurrentPositionBookmarked,
                            onClick = {
                                moreMenuExpanded = false
                                onToggleBookmark()
                            }
                        )
                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.BookmarkBorder,
                            label = if (state.bookmarks.isNotEmpty()) "书签列表 (${state.bookmarks.size})" else "书签列表",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.BOOKMARKS)
                            }
                        )
                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.Search,
                            label = "全书搜索",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.IN_BOOK_SEARCH)
                            }
                        )
                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.SwapHoriz,
                            label = if (state.activeSourceName.isNotBlank()) "换源 · ${state.activeSourceName}" else "换源",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.CHANGE_SOURCE)
                            }
                        )
                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.Tune,
                            label = if (state.enabledRuleCount > 0) "替换与高亮规则 (${state.enabledRuleCount})" else "替换与高亮规则",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.RULES)
                            }
                        )
                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.Download,
                            label = "缓存后续章节",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onStartOfflineDownload()
                            }
                        )

                        HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.5f))

                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.AutoAwesome,
                            label = "AI 伴读",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.AI_COMPANION)
                            }
                        )
                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.Podcasts,
                            label = "AI 双人播客",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.AI_PODCAST)
                            }
                        )
                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.RecordVoiceOver,
                            label = "TTS 发音词典",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.TTS_PRONUNCIATION)
                            }
                        )
                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.Hub,
                            label = "人物关系图谱",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.CHARACTER_GRAPH)
                            }
                        )
                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.Visibility,
                            label = "伏笔追踪",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.FORESHADOWING)
                            }
                        )
                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.Public,
                            label = "世界观词典",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.WORLDBUILDING)
                            }
                        )

                        HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.5f))

                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.Translate,
                            label = "双语对照翻译",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.BILINGUAL_TRANSLATION)
                            }
                        )
                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.AutoFixHigh,
                            label = "行内纠错",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.INLINE_CORRECTION)
                            }
                        )
                        ReaderOverflowMenuItem(
                            icon = Icons.AutoMirrored.Rounded.MenuBook,
                            label = "生词本",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.VOCABULARY)
                            }
                        )
                        ReaderOverflowMenuItem(
                            icon = Icons.Rounded.EditNote,
                            label = if (state.notes.isNotEmpty()) "阅读批注 (${state.notes.size})" else "阅读批注",
                            palette = palette,
                            onClick = {
                                moreMenuExpanded = false
                                onOpenSheet(ReaderSheetMode.NOTES)
                            }
                        )
                    }
                }
            }
        }

        // 2. Bottom floating Liquid Glass HUD: intra-chapter page slider + 5 fixed primary buttons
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
                    .fillMaxWidth()
                    .liquidGlassSurface(
                        palette = palette,
                        shape = RoundedCornerShape(26.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Upper row: chapter title + intra-chapter page indicator
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = state.currentChapterTitle.ifEmpty { state.bookTitle },
                        color = palette.inkSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "第 ${state.currentPageIndex + 1}/${state.totalPagesInChapter} 页",
                        color = palette.inkPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Intra-chapter page progress slider flanked by `< 上一章` and `下一章 >`
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HudChapterNavButton(
                        label = "上一章",
                        isPrevious = true,
                        enabled = state.currentChapterIndex > 0,
                        onClick = onPreviousChapter,
                        palette = palette
                    )
                    val maxPageIdx = (state.totalPagesInChapter - 1).coerceAtLeast(1)
                    Slider(
                        value = state.currentPageIndex.toFloat().coerceIn(0f, maxPageIdx.toFloat()),
                        onValueChange = { onSelectPage(it.roundToInt()) },
                        valueRange = 0f..maxPageIdx.toFloat(),
                        enabled = state.totalPagesInChapter > 1,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.accent,
                            inactiveTrackColor = palette.cardBorder
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    HudChapterNavButton(
                        label = "下一章",
                        isPrevious = false,
                        enabled = state.currentChapterIndex < state.chapters.lastIndex,
                        onClick = onNextChapter,
                        palette = palette
                    )
                }

                HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.45f))

                // Lower row: strictly 5 fixed equal-width primary actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HudActionTab(
                        icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
                        label = "目录",
                        selected = state.activeSheet == ReaderSheetMode.TOC,
                        onClick = { onOpenSheet(ReaderSheetMode.TOC) },
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    )
                    HudActionTab(
                        icon = Icons.Rounded.ChatBubbleOutline,
                        label = "评论",
                        selected = state.activeSheet == ReaderSheetMode.COMMENTS,
                        badgeText = if (state.totalChapterCommentCount > 0) {
                            if (state.totalChapterCommentCount > 99) "99+" else state.totalChapterCommentCount.toString()
                        } else {
                            null
                        },
                        onClick = { onOpenSheet(ReaderSheetMode.COMMENTS) },
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    )
                    HudActionTab(
                        icon = Icons.Rounded.Headphones,
                        label = "听书",
                        selected = false,
                        onClick = onOpenAudiobook,
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    )
                    val isDark = state.typography.theme.isDark
                    HudActionTab(
                        icon = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        label = if (isDark) "日间" else "夜间",
                        selected = false,
                        onClick = onToggleDayNight,
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    )
                    HudActionTab(
                        icon = Icons.Rounded.TextFields,
                        label = "设置",
                        selected = state.activeSheet == ReaderSheetMode.TYPOGRAPHY,
                        onClick = { onOpenSheet(ReaderSheetMode.TYPOGRAPHY) },
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. Independent Modal Sheet Overlay (renders cleanly even after HUD auto-hides, with dim scrim)
        AnimatedVisibility(
            visible = state.activeSheet != ReaderSheetMode.NONE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.shelfShadow.copy(alpha = 0.28f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onCloseSheet
                        )
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .widthIn(max = hudMaxWidth)
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    val sheetToRender = if (state.activeSheet != ReaderSheetMode.NONE) {
                        state.activeSheet
                    } else {
                        lastRenderedSheet
                    }
                    when (sheetToRender) {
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
                            onToggleSwipeUpToExit = onToggleSwipeUpToExit,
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
                        ReaderSheetMode.TTS_PRONUNCIATION -> TtsPronunciationSheet(
                            store = ttsPronunciationStore,
                            bookId = state.bookId.ifBlank { null },
                            onClose = onCloseSheet,
                            palette = palette
                        )
                        ReaderSheetMode.AI_PODCAST -> AiDualHostPodcastSheet(
                            bookId = state.bookId,
                            bookTitle = state.bookTitle,
                            chapterRangeLabel = "第 1–${state.currentChapterIndex + 1} 章",
                            contextHighlights = remember(state.currentPageText, state.notes) {
                                buildList {
                                    state.notes.take(3).forEach { add(it.paragraphExcerpt.ifBlank { it.content }) }
                                    if (isEmpty() && state.currentPageText.isNotBlank()) {
                                        addAll(state.currentPageText.lineSequence().map { it.trim() }.filter { it.length >= 12 }.take(3).toList())
                                    }
                                }
                            },
                            onClose = onCloseSheet,
                            palette = palette
                        )
                        ReaderSheetMode.NONE -> Unit
                    }
                }
            }
        }

        // 4. Long-Press Paragraph Floating Action Bar (4 highlight inks + 8 scrollable action pills)
        AnimatedVisibility(
            visible = state.selectedParagraphExcerpt != null,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
            modifier = Modifier.fillMaxSize()
        ) {
            val excerpt = state.selectedParagraphExcerpt.orEmpty()
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismissParagraphDock
                        )
                )

                ParagraphActionDock(
                    excerpt = excerpt,
                    activeHighlightHex = state.selectedParagraphHighlightHex,
                    onHighlight = onHighlightParagraph,
                    onClose = onDismissParagraphDock,
                    onAudiobook = {
                        onDismissParagraphDock()
                        onOpenAudiobook()
                    },
                    onOpenComments = { onOpenSheet(ReaderSheetMode.COMMENTS) },
                    onOpenNotes = { onOpenSheet(ReaderSheetMode.NOTES) },
                    onOpenForeshadowing = { onOpenSheet(ReaderSheetMode.FORESHADOWING) },
                    onOpenAiCompanion = { onOpenSheet(ReaderSheetMode.AI_COMPANION) },
                    onOpenTranslation = { onOpenSheet(ReaderSheetMode.BILINGUAL_TRANSLATION) },
                    onCopy = {
                        onCopyParagraph(excerpt)
                        onDismissParagraphDock()
                    },
                    onOpenCorrection = { onOpenSheet(ReaderSheetMode.INLINE_CORRECTION) },
                    palette = palette,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .widthIn(max = hudMaxWidth)
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                )
            }
        }
    }
}

@Composable
private fun ReaderOverflowMenuItem(
    icon: ImageVector,
    label: String,
    palette: AppSkinPalette,
    onClick: () -> Unit,
    highlightAccent: Boolean = false
) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                color = if (highlightAccent) palette.accent else palette.inkPrimary,
                fontSize = 14.sp,
                fontWeight = if (highlightAccent) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlightAccent) palette.accent else palette.inkSecondary,
                modifier = Modifier.size(18.dp)
            )
        },
        onClick = onClick
    )
}

@Composable
private fun HudChapterNavButton(
    label: String,
    isPrevious: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    palette: AppSkinPalette
) {
    val tint = if (enabled) palette.inkPrimary else palette.inkMuted
    Row(
        modifier = Modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (isPrevious) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = label,
            color = tint,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
        if (!isPrevious) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun ParagraphActionDock(
    excerpt: String,
    activeHighlightHex: String?,
    onHighlight: (HighlightInkColor) -> Unit,
    onClose: () -> Unit,
    onAudiobook: () -> Unit,
    onOpenComments: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenForeshadowing: () -> Unit,
    onOpenAiCompanion: () -> Unit,
    onOpenTranslation: () -> Unit,
    onCopy: () -> Unit,
    onOpenCorrection: () -> Unit,
    palette: AppSkinPalette,
    modifier: Modifier = Modifier
) {
    val highlightAccent = ThemeColorUtils.parseHexColor(activeHighlightHex) ?: palette.accent
    Column(
        modifier = modifier
            .liquidGlassSurface(
                palette = palette,
                shape = RoundedCornerShape(24.dp)
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (excerpt.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.cardSurface.copy(alpha = 0.7f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(26.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(highlightAccent)
                )
                Text(
                    text = excerpt,
                    color = palette.inkSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Row 1: 4 Bookcraft highlight ink circles + close button (all >= 44x44dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HighlightInkColor.entries.forEach { ink ->
                    val inkColor = ThemeColorUtils.parseHexColor(ink.hex) ?: palette.accent
                    val isSelected = activeHighlightHex.equals(ink.hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .semantics {
                                role = Role.Button
                                contentDescription = "${ink.displayName}高亮"
                            }
                            .clickable { onHighlight(ink) },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(inkColor)
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) palette.inkPrimary else palette.cardBorder,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = palette.primaryButtonFg,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            HudCompactIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭段落菜单",
                enabled = true,
                onClick = onClose,
                palette = palette
            )
        }

        HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.45f))

        // Row 2: scrollable paragraph action pills (>= 44dp height)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ParagraphDockActionPill(Icons.Rounded.Headphones, "听书", onAudiobook, palette)
            ParagraphDockActionPill(Icons.Rounded.ChatBubbleOutline, "写段评", onOpenComments, palette)
            ParagraphDockActionPill(Icons.Rounded.EditNote, "记笔记", onOpenNotes, palette)
            ParagraphDockActionPill(Icons.Rounded.Visibility, "记伏笔", onOpenForeshadowing, palette)
            ParagraphDockActionPill(Icons.Rounded.AutoAwesome, "AI 伴读", onOpenAiCompanion, palette)
            ParagraphDockActionPill(Icons.Rounded.Translate, "译文", onOpenTranslation, palette)
            ParagraphDockActionPill(Icons.Rounded.ContentCopy, "复制", onCopy, palette)
            ParagraphDockActionPill(Icons.Rounded.AutoFixHigh, "净化纠错", onOpenCorrection, palette)
        }
    }
}

@Composable
private fun ParagraphDockActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    palette: AppSkinPalette
) {
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.cardSurface)
            .border(1.dp, palette.cardBorder, RoundedCornerShape(14.dp))
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.inkPrimary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            color = palette.inkPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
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
    palette: AppSkinPalette,
    modifier: Modifier = Modifier,
    badgeText: String? = null
) {
    val tint = if (selected) palette.accent else palette.inkPrimary
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .semantics {
                role = Role.Button
                this.contentDescription = label
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .padding(horizontal = 6.dp)
                    .size(20.dp)
            )
            if (!badgeText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.accent)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = badgeText,
                        color = palette.primaryButtonFg,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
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
    onToggleSwipeUpToExit: (Boolean) -> Unit,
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "上滑退出阅读", color = palette.inkPrimary, fontSize = 14.sp)
                Switch(
                    checked = state.swipeUpToExitEnabled,
                    onCheckedChange = onToggleSwipeUpToExit,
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
