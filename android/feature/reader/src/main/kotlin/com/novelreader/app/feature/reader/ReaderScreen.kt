package com.novelreader.app.feature.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.ChapterCommentsBundle
import com.novelreader.app.core.model.ChapterMeta
import com.novelreader.app.core.model.CharacterEntity
import com.novelreader.app.core.model.ForeshadowingEntity
import com.novelreader.app.core.model.HighlightRuleEntity
import com.novelreader.app.core.model.ReaderNoteEntity
import com.novelreader.app.core.model.ReplaceRuleEntity
import com.novelreader.app.core.model.VocabularyEntity
import com.novelreader.app.core.model.WorldbuildingEntryEntity
import kotlinx.coroutines.flow.Flow
import com.novelreader.app.core.reader.PageTurnMode
import com.novelreader.app.core.reader.ReaderTypographyConfig
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlinx.coroutines.delay

/**
 * Primary Reader Screen composable wired to a [ReaderController].
 * Supports both local and async online chapters, clean loading/error/retry states on paper canvas,
 * subtle non-intrusive failover/cache banners, and collapsible Liquid Glass HUD.
 */
@Composable
fun ReaderScreen(
    controller: ReaderController,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenAudiobook: (chapterIndex: Int, charOffset: Int) -> Unit = { _, _ -> },
    initialEyeCareEnabled: Boolean = false,
    initialEyeCareWarmth: Float = 0.35f,
    initialEyeCareDimAlpha: Float = 0f,
    chapterIllustrations: List<String> = emptyList(),
    onRefreshChapter: ((chapterIndex: Int) -> Unit)? = null,
    onExportQuoteCard: (quoteText: String, paperName: String) -> Unit = { _, _ -> },
    @DrawableRes mascotDrawableResId: Int? = null,
    initialVocabulary: List<VocabularyEntity> = emptyList(),
    onExportCompletionCard: (summaryText: String, stars: Int) -> Unit = { _, _ -> },
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    HideMainDockEffect(active = true)

    val state by controller.state.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(initialEyeCareEnabled, initialEyeCareWarmth, initialEyeCareDimAlpha) {
        if (initialEyeCareEnabled || initialEyeCareDimAlpha > 0f) {
            controller.setEyeCare(
                enabled = initialEyeCareEnabled,
                warmth = initialEyeCareWarmth,
                dimAlpha = initialEyeCareDimAlpha
            )
        }
    }

    LaunchedEffect(chapterIllustrations) {
        controller.setChapterIllustrations(chapterIllustrations)
    }

    LaunchedEffect(initialVocabulary) {
        if (initialVocabulary.isNotEmpty()) {
            controller.setVocabularyEntries(initialVocabulary)
        }
    }

    BackHandler(enabled = true) {
        when {
            state.isPanicScreenVisible -> controller.setPanicScreenVisible(false)
            state.selectedWordText != null -> controller.dismissTextSelectionDock()
            state.selectedParagraphExcerpt != null -> controller.dismissParagraphDock()
            state.activeSheet != ReaderSheetMode.NONE -> controller.closeSheet()
            state.isSplitCompanionOpen -> controller.setSplitCompanionOpen(false)
            state.isHudVisible -> controller.setHudVisible(false)
            else -> onBack()
        }
    }

    LaunchedEffect(state.statusBannerMessage) {
        if (state.statusBannerMessage != null) {
            delay(2600L)
            controller.dismissStatusBanner()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (state.swipeUpToExitEnabled &&
                    state.pageTurnMode != PageTurnMode.SCROLL &&
                    !state.isHudVisible &&
                    state.activeSheet == ReaderSheetMode.NONE
                ) {
                    Modifier.pointerInput(state.swipeUpToExitEnabled, state.pageTurnMode) {
                        var cumulativeDy = 0f
                        detectVerticalDragGestures(
                            onDragStart = { cumulativeDy = 0f },
                            onDragEnd = {
                                if (cumulativeDy <= -180f) {
                                    onBack()
                                }
                                cumulativeDy = 0f
                            },
                            onDragCancel = { cumulativeDy = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                cumulativeDy += dragAmount
                            }
                        )
                    }
                } else {
                    Modifier
                }
            )
    ) {
        val widthDp = maxWidth.value
        val heightDp = maxHeight.value

        LaunchedEffect(widthDp, heightDp) {
            controller.updateViewport(widthDp, heightDp)
        }

        when (val loadStatus = state.chapterLoadStatus) {
            is ChapterLoadStatus.Loading -> {
                ReaderStatusPaperOverlay(
                    typography = state.typography,
                    palette = palette,
                    onTapCenter = { controller.toggleHud() }
                ) {
                    CircularProgressIndicator(
                        color = state.typography.resolvedAccentColor(palette),
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "正在加载「${state.currentChapterTitle.ifEmpty { "章节" }}」…",
                        color = state.typography.resolvedSecondaryColor(palette),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            is ChapterLoadStatus.Error -> {
                ReaderStatusPaperOverlay(
                    typography = state.typography,
                    palette = palette,
                    onTapCenter = { controller.toggleHud() }
                ) {
                    Text(
                        text = loadStatus.message,
                        color = state.typography.resolvedTextColor(palette),
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LiquidGlassCapsuleButton(
                            onClick = { controller.retryCurrentChapterLoad() },
                            palette = palette
                        ) {
                            Text(text = "重试加载", color = palette.inkPrimary, fontSize = 14.sp)
                        }
                        if (state.alternateSources.isNotEmpty()) {
                            LiquidGlassCapsuleButton(
                                onClick = { controller.openSheet(ReaderSheetMode.CHANGE_SOURCE) },
                                palette = palette
                            ) {
                                Text(text = "切换书源", color = palette.accent, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }

            ChapterLoadStatus.Idle -> {
                val onParagraphLongPress: () -> Unit = {
                    controller.selectParagraph(controller.extractFocusedParagraphExcerpt())
                }
                val onWordDoubleTap: () -> Unit = {
                    controller.selectWordForDock(controller.extractSelectedWordSample())
                }
                when (state.pageTurnMode) {
                    PageTurnMode.SIMULATION, PageTurnMode.CUSTOM_CURL, PageTurnMode.COVER -> {
                        SimulationCurlPageContainer(
                            state = state,
                            onNextPage = { controller.nextPage(it) },
                            onPreviousPage = { controller.previousPage(it) },
                            onTap = { x, y, w, h -> controller.handleTap(x, y, w, h) },
                            onLongPress = onParagraphLongPress,
                            onDoubleTap = onWordDoubleTap,
                            palette = palette
                        )
                    }
                    PageTurnMode.SLIDE, PageTurnMode.DEPTH, PageTurnMode.WIPE, PageTurnMode.FLIP_3D,
                    PageTurnMode.VERTICAL_COVER, PageTurnMode.VERTICAL_SLIDE -> {
                        SlidePageContainer(
                            state = state,
                            onNextPage = { controller.nextPage(it) },
                            onPreviousPage = { controller.previousPage(it) },
                            onTap = { x, y, w, h -> controller.handleTap(x, y, w, h) },
                            onLongPress = onParagraphLongPress,
                            onDoubleTap = onWordDoubleTap,
                            palette = palette
                        )
                    }
                    PageTurnMode.SCROLL -> {
                        ScrollStreamContainer(
                            state = state,
                            onChapterVisible = { controller.onScrollChapterVisible(it) },
                            onChapterReachedBottom = { controller.onScrollChapterReachedBottom(it) },
                            onToggleHud = { controller.toggleHud() },
                            onLongPress = onParagraphLongPress,
                            onDoubleTap = onWordDoubleTap,
                            palette = palette
                        )
                    }
                    PageTurnMode.INK_SPREAD -> {
                        InkSpreadPageContainer(
                            state = state,
                            onTap = { x, y, w, h -> controller.handleTap(x, y, w, h) },
                            onLongPress = onParagraphLongPress,
                            onDoubleTap = onWordDoubleTap,
                            palette = palette
                        )
                    }
                    PageTurnMode.NONE, PageTurnMode.FADE, PageTurnMode.E_INK_FLASH -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(state.tapZoneConfig, state.typography.verticalWritingEnabled) {
                                    detectTapGestures(
                                        onTap = { offset ->
                                            controller.handleTap(offset.x, offset.y, size.width.toFloat(), size.height.toFloat())
                                        },
                                        onLongPress = { onParagraphLongPress() },
                                        onDoubleTap = { onWordDoubleTap() }
                                    )
                                }
                        ) {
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
            }
        }

        // Wave 1 Eye-Care Warmth / Dim Overlay (strictly non-intercepting over reading canvas)
        EyeCareScreenFilterOverlay(
            enabled = state.eyeCareEnabled,
            warmthIntensity = state.eyeCareWarmth,
            dimAlpha = state.eyeCareDimAlpha,
            palette = palette
        )

        // Wave 2 Draggable Reading Ruler Overlay
        if (!state.isPanicScreenVisible) {
            ReadingRulerOverlay(
                enabled = state.isReadingRulerEnabled,
                palette = palette
            )
        }

        // Wave 1 Split Companion Pane (`双栏伴读`: 320dp trailing pane on >= 700dp, clean slide-over on phones)
        if (state.isSplitCompanionOpen) {
            val paneWidth = if (widthDp >= 700f) 320.dp else (widthDp * 0.84f).coerceAtMost(340f).dp
            ReaderSplitCompanionPane(
                state = state,
                onSendAiPrompt = { controller.sendAiCompanionPrompt(it) },
                onAddNote = { content -> controller.addNote(content = content) },
                onOpenFullAiCompanion = {
                    controller.setSplitCompanionOpen(false)
                    controller.openSheet(ReaderSheetMode.AI_COMPANION)
                },
                onClose = { controller.setSplitCompanionOpen(false) },
                palette = palette,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(paneWidth)
                    .fillMaxHeight()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(top = 12.dp, bottom = 12.dp, end = 12.dp)
            )
        }

        // Subtle non-intrusive status toast (silent failover, source switch, offline cache)
        AnimatedVisibility(
            visible = state.statusBannerMessage != null && !state.isHudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 12.dp, start = 24.dp, end = 24.dp)
        ) {
            Box(
                modifier = Modifier
                    .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = state.statusBannerMessage.orEmpty(),
                    color = palette.inkPrimary,
                    fontSize = 12.sp
                )
            }
        }

        // v0.3.21 Matched character/codex chips strip (zero-latency, when HUD hidden and no modal open)
        if (!state.isHudVisible && state.activeSheet == ReaderSheetMode.NONE && state.selectedParagraphExcerpt == null) {
            ReaderParagraphEntityChipsStrip(
                pageText = state.currentPageText,
                characters = state.characters,
                worldbuildingEntries = state.worldbuildingEntries,
                onSelectCharacter = { controller.openSheet(ReaderSheetMode.CHARACTER_GRAPH) },
                onSelectWorldbuilding = { controller.openSheet(ReaderSheetMode.WORLDBUILDING) },
                palette = palette,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 78.dp, bottom = 36.dp)
            )
        }

        // v0.3.21 Floating Liquid Glass Jump-Back Capsule
        if (state.activeSheet == ReaderSheetMode.NONE && state.selectedParagraphExcerpt == null) {
            ReaderJumpBackCapsule(
                origin = state.jumpHistoryOrigin,
                stackDepth = state.jumpHistoryDepth,
                onJumpBack = { controller.jumpBackToPreviousOrigin() },
                onDismiss = { controller.clearJumpHistory() },
                palette = palette,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, bottom = if (state.isHudVisible) 156.dp else 88.dp)
            )
        }

        // v0.3.21 Floating AI Companion Mascot Orb (supports official Mascot PNG drawable!)
        if (state.aiMascotOrbEnabled && !state.isHudVisible && state.activeSheet == ReaderSheetMode.NONE && state.selectedParagraphExcerpt == null && !state.isPanicScreenVisible) {
            ReaderAiMascotOrb(
                bookTitle = state.bookTitle,
                chapterTitle = state.currentChapterTitle,
                onOpenAiCompanion = { controller.openSheet(ReaderSheetMode.AI_COMPANION) },
                onOpenDualHostPodcast = { controller.openSheet(ReaderSheetMode.AI_PODCAST) },
                mascotDrawableResId = mascotDrawableResId,
                palette = palette,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 36.dp)
            )
        }

        ReaderHudOverlay(
            state = state,
            onBack = onBack,
            onToggleBookmark = { controller.toggleBookmark() },
            onSelectChapter = { controller.jumpToChapter(it) },
            onPreviousChapter = {
                if (state.currentChapterIndex > 0) controller.jumpToChapter(state.currentChapterIndex - 1)
            },
            onNextChapter = {
                if (state.currentChapterIndex + 1 < state.chapters.size) {
                    controller.jumpToChapter(state.currentChapterIndex + 1)
                }
            },
            onOpenSheet = { controller.openSheet(it) },
            onCloseSheet = { controller.closeSheet() },
            onToggleDayNight = { controller.toggleDayNightTheme() },
            onAdjustFontSize = { controller.adjustFontSize(it) },
            onAdjustLineSpacing = { controller.adjustLineSpacing(it) },
            onSelectPageTurnMode = { controller.setPageTurnMode(it) },
            onSelectReaderTheme = { controller.setReaderTheme(it) },
            onToggleDualColumn = { controller.setDualColumnInLandscape(it) },
            onJumpBookmark = { controller.jumpToBookmark(it) },
            onDeleteBookmark = { controller.deleteBookmark(it) },
            onSelectPage = { controller.jumpToPage(it) },
            onDismissParagraphDock = { controller.dismissParagraphDock() },
            onHighlightParagraph = { controller.toggleParagraphHighlight(it) },
            onCopyParagraph = { excerpt ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("guanye_paragraph", excerpt))
                controller.showStatusBanner("已复制该段正文")
            },
            onSelectAlternateSource = { controller.switchSource(it) },
            onToggleReplaceRule = { controller.toggleReplaceRule(it) },
            onToggleHighlightRule = { controller.toggleHighlightRule(it) },
            onStartOfflineDownload = { controller.startOfflineDownloadFromCurrent() },
            onOpenAudiobook = { onOpenAudiobook(state.currentChapterIndex, state.currentCharOffset) },
            onRemoveGodComment = { controller.removeGodComment(it) },
            onAddNote = { content, colorHex -> controller.addNote(content = content, highlightColorHex = colorHex) },
            onDeleteNote = { controller.deleteNote(it) },
            onSearchInBook = { controller.searchInBook(it) },
            onJumpSearchHit = { controller.jumpToSearchHit(it) },
            onApplyInlineCorrection = { wrong, right -> controller.applyInlineCorrection(wrong, right) },
            onRetryBilingualTranslation = { controller.requestBilingualTranslation() },
            onSaveVocabulary = { word, phonetic, def -> controller.addVocabularyEntry(word, def, phonetic) },
            onSendAiPrompt = { controller.sendAiCompanionPrompt(it) },
            onCancelAiStream = { controller.cancelAiCompanionStream() },
            onClearAiChat = { controller.clearAiCompanionMessages() },
            onAddCharacter = { name, role, aliases, rel -> controller.addCharacter(name, role, aliases, rel) },
            onDeleteCharacter = { controller.deleteCharacter(it) },
            onAddForeshadowing = { title, excerpt -> controller.addForeshadowing(title, excerpt) },
            onResolveForeshadowing = { id, note -> controller.resolveForeshadowing(id, note) },
            onDeleteForeshadowing = { controller.deleteForeshadowing(it) },
            onAddWorldbuilding = { cat, name, summary -> controller.addWorldbuildingEntry(cat, name, summary) },
            onDeleteWorldbuilding = { controller.deleteWorldbuildingEntry(it) },
            onToggleSwipeUpToExit = { controller.setSwipeUpToExitEnabled(it) },
            onRefreshChapter = {
                if (onRefreshChapter != null) {
                    onRefreshChapter(state.currentChapterIndex)
                }
                controller.refreshCurrentChapter()
            },
            onToggleSplitCompanion = { controller.toggleSplitCompanion() },
            onUpdateTypography = { transform -> controller.updateTypography(transform) },
            onUpdateEyeCare = { enabled, warmth -> controller.setEyeCare(enabled = enabled, warmth = warmth) },
            onToggleVolumeKeyTurn = { controller.setVolumeKeyTurnEnabled(it) },
            onUpdateHeaderFooter = { transform -> controller.updateHeaderFooter(transform) },
            onExportQuoteCard = { quote, paper ->
                onExportQuoteCard(quote, paper)
                controller.showStatusBanner("已准备导出「$paper」金句卡片")
            },
            onExportCompletionCard = { summary, stars ->
                onExportCompletionCard(summary, stars)
                controller.showStatusBanner("已生成 ${stars}★ 完本纪念卡")
            },
            onToggleReadingRuler = { controller.setReadingRulerEnabled(it) },
            onActivatePanicScreen = { controller.setPanicScreenVisible(true) },
            onToggleContextualTypesetting = { controller.setContextualTypesettingEnabled(it) },
            onDismissTextSelectionDock = { controller.dismissTextSelectionDock() },
            onAddQuickHighlight = { term -> controller.addQuickHighlightRule(term) },
            palette = palette
        )

        // Wave 2 Boss-Key Panic Screen Overlay (covers all reader content cleanly)
        if (state.isPanicScreenVisible) {
            PanicScreenOverlay(
                onDismiss = { controller.setPanicScreenVisible(false) },
                palette = palette
            )
        }
    }
}

@Composable
private fun ReaderStatusPaperOverlay(
    typography: ReaderTypographyConfig,
    palette: AppSkinPalette,
    onTapCenter: () -> Unit,
    content: @Composable () -> Unit
) {
    val bgColor = typography.resolvedBackgroundColor(palette)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .pointerInput(Unit) {
                detectTapGestures { onTapCenter() }
            }
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            content()
        }
    }
}

/**
 * Convenience overload for navigation hosts that pass book/chapter data and optional online hooks directly.
 * Preserves full backwards compatibility with Phase 1 callers.
 */
@Composable
fun ReaderScreen(
    bookId: String,
    bookTitle: String,
    chapters: List<ReaderChapterItem>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialChapterIndex: Int = 0,
    initialCharOffset: Int = 0,
    initialTypography: ReaderTypographyConfig = ReaderTypographyConfig(),
    initialPageTurnMode: PageTurnMode = PageTurnMode.SIMULATION,
    initialSourceName: String = "",
    initialAlternateSources: List<AlternateSourceOption> = emptyList(),
    initialReplaceRuleEntities: List<ReplaceRuleEntity> = emptyList(),
    initialHighlightRuleEntities: List<HighlightRuleEntity> = emptyList(),
    initialCommentsByChapter: Map<Int, ChapterCommentsBundle> = emptyMap(),
    initialNotes: List<ReaderNoteEntity> = emptyList(),
    initialCharacters: List<CharacterEntity> = emptyList(),
    initialForeshadowings: List<ForeshadowingEntity> = emptyList(),
    initialWorldbuildingEntries: List<WorldbuildingEntryEntity> = emptyList(),
    chapterPreloadCount: Int = ReaderController.DEFAULT_PRELOAD_COUNT,
    chapterContentLoader: (suspend (ChapterMeta) -> Result<String>)? = null,
    onChapterLoadFailedFallback: (suspend (ChapterMeta) -> Result<Pair<String, String>>)? = null,
    onChapterContentCached: (chapterIndex: Int, content: String) -> Unit = { _, _ -> },
    onSwitchSource: (suspend (AlternateSourceOption) -> Result<List<ReaderChapterItem>>)? = null,
    onStartOfflineDownload: (fromChapterIndex: Int) -> Unit = {},
    onOpenAudiobook: (chapterIndex: Int, charOffset: Int) -> Unit = { _, _ -> },
    onSaveNote: (ReaderNoteEntity) -> Unit = {},
    onDeleteNote: (String) -> Unit = {},
    onSaveCorrectionRule: (ReplaceRuleEntity) -> Unit = {},
    onSaveVocabulary: (VocabularyEntity) -> Unit = {},
    onRemoveGodComment: (chapterIndex: Int, anchorId: String) -> Unit = { _, _ -> },
    onTranslateChapter: (suspend (chapterIndex: Int, chapterText: String) -> Result<List<BilingualPair>>)? = null,
    onStreamAiCompanion: ((prompt: String, history: List<AiCompanionUiMessage>, currentChapterIndex: Int, currentCharOffset: Int) -> Flow<AiCompanionStreamDelta>)? = null,
    onSaveCharacter: (CharacterEntity) -> Unit = {},
    onDeleteCharacter: (String) -> Unit = {},
    onSaveForeshadowing: (ForeshadowingEntity) -> Unit = {},
    onDeleteForeshadowing: (String) -> Unit = {},
    onSaveWorldbuilding: (WorldbuildingEntryEntity) -> Unit = {},
    onDeleteWorldbuilding: (String) -> Unit = {},
    onPositionChanged: (chapterIndex: Int, charOffset: Int) -> Unit = { _, _ -> },
    onChapterFinished: (chapterIndex: Int) -> Unit = {},
    onControllerReady: (ReaderController) -> Unit = {},
    initialEyeCareEnabled: Boolean = false,
    initialEyeCareWarmth: Float = 0.35f,
    initialEyeCareDimAlpha: Float = 0f,
    chapterIllustrations: List<String> = emptyList(),
    onRefreshChapter: ((chapterIndex: Int) -> Unit)? = null,
    onExportQuoteCard: (quoteText: String, paperName: String) -> Unit = { _, _ -> },
    @DrawableRes mascotDrawableResId: Int? = null,
    initialVocabulary: List<VocabularyEntity> = emptyList(),
    onExportCompletionCard: (summaryText: String, stars: Int) -> Unit = { _, _ -> }
) {
    val controller = remember(bookId, chapters) {
        ReaderController(
            bookId = bookId,
            bookTitle = bookTitle,
            chapters = chapters,
            initialChapterIndex = initialChapterIndex,
            initialCharOffset = initialCharOffset,
            initialTypography = initialTypography,
            initialPageTurnMode = initialPageTurnMode,
            initialSourceName = initialSourceName,
            initialAlternateSources = initialAlternateSources,
            initialReplaceRuleEntities = initialReplaceRuleEntities,
            initialHighlightRuleEntities = initialHighlightRuleEntities,
            initialCommentsByChapter = initialCommentsByChapter,
            initialNotes = initialNotes,
            initialCharacters = initialCharacters,
            initialForeshadowings = initialForeshadowings,
            initialWorldbuildingEntries = initialWorldbuildingEntries,
            chapterPreloadCount = chapterPreloadCount,
            chapterContentLoader = chapterContentLoader,
            onChapterLoadFailedFallback = onChapterLoadFailedFallback,
            onChapterContentCached = onChapterContentCached,
            onSwitchSource = onSwitchSource,
            onStartOfflineDownload = onStartOfflineDownload,
            onSaveNote = onSaveNote,
            onDeleteNote = onDeleteNote,
            onSaveCorrectionRule = onSaveCorrectionRule,
            onSaveVocabulary = onSaveVocabulary,
            onRemoveGodComment = onRemoveGodComment,
            onTranslateChapter = onTranslateChapter,
            onStreamAiCompanion = onStreamAiCompanion,
            onSaveCharacter = onSaveCharacter,
            onDeleteCharacter = onDeleteCharacter,
            onSaveForeshadowing = onSaveForeshadowing,
            onDeleteForeshadowing = onDeleteForeshadowing,
            onSaveWorldbuilding = onSaveWorldbuilding,
            onDeleteWorldbuilding = onDeleteWorldbuilding,
            onPositionChanged = onPositionChanged,
            onChapterFinished = onChapterFinished
        )
    }
    LaunchedEffect(controller) {
        onControllerReady(controller)
    }
    DisposableEffect(controller) {
        onDispose { controller.close() }
    }
    ReaderScreen(
        controller = controller,
        onBack = onBack,
        onOpenAudiobook = onOpenAudiobook,
        initialEyeCareEnabled = initialEyeCareEnabled,
        initialEyeCareWarmth = initialEyeCareWarmth,
        initialEyeCareDimAlpha = initialEyeCareDimAlpha,
        chapterIllustrations = chapterIllustrations,
        onRefreshChapter = onRefreshChapter,
        onExportQuoteCard = onExportQuoteCard,
        mascotDrawableResId = mascotDrawableResId,
        initialVocabulary = initialVocabulary,
        onExportCompletionCard = onExportCompletionCard,
        modifier = modifier
    )
}
