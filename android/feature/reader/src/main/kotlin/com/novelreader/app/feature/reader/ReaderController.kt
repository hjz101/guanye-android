package com.novelreader.app.feature.reader

import com.novelreader.app.core.model.ChapterCommentsBundle
import com.novelreader.app.core.model.ChapterMeta
import com.novelreader.app.core.model.CharacterEntity
import com.novelreader.app.core.model.ForeshadowingEntity
import com.novelreader.app.core.model.ForeshadowingStatus
import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.model.HighlightRule
import com.novelreader.app.core.model.HighlightRuleEntity
import com.novelreader.app.core.model.HighlightRuleStyle
import com.novelreader.app.core.model.ReaderNoteEntity
import com.novelreader.app.core.model.ReplaceRuleEntity
import com.novelreader.app.core.model.ReplaceRuleSnapshot
import com.novelreader.app.core.model.VocabularyEntity
import com.novelreader.app.core.model.WorldbuildingCategory
import com.novelreader.app.core.model.WorldbuildingEntryEntity
import kotlinx.coroutines.flow.Flow
import com.novelreader.app.core.reader.DeterministicCjkTextMeasurer
import com.novelreader.app.core.reader.HighlightSpan
import com.novelreader.app.core.reader.InBookSearchEngine
import com.novelreader.app.core.reader.InBookSearchHit
import com.novelreader.app.core.reader.InlineTextCorrectionHelper
import com.novelreader.app.core.reader.PageSlice
import com.novelreader.app.core.reader.PageTurnMode
import com.novelreader.app.core.reader.ParagraphFingerprintMatcher
import com.novelreader.app.core.reader.ReaderJumpHistoryStack
import com.novelreader.app.core.reader.ReaderJumpOrigin
import com.novelreader.app.core.reader.ReaderTextMeasurer
import com.novelreader.app.core.reader.ReaderTheme
import com.novelreader.app.core.reader.ReaderTypographyConfig
import com.novelreader.app.core.reader.SearchableChapter
import com.novelreader.app.core.reader.TapZoneActions
import com.novelreader.app.core.reader.TapZoneConfiguration
import com.novelreader.app.core.reader.TapZonePreset
import com.novelreader.app.core.reader.TextPaginator
import com.novelreader.app.core.theme.ChapterTitleThemeConfig
import com.novelreader.app.core.theme.ReaderHeaderFooterConfig
import com.novelreader.app.core.uiglass.InkSpreadGeometry
import com.novelreader.app.core.uiglass.NormalizedPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class ReaderChapterItem(
    val index: Int,
    val title: String,
    val content: String = "",
    val isCached: Boolean = content.isNotEmpty(),
    val url: String = "",
    val byteOffset: Long = 0L,
    val byteLength: Int = 0
) {
    fun toChapterMeta(): ChapterMeta = ChapterMeta(
        index = index,
        title = title,
        url = url,
        byteOffset = byteOffset,
        byteLength = byteLength
    )
}

data class ReaderBookmarkItem(
    val id: String = UUID.randomUUID().toString(),
    val chapterIndex: Int,
    val chapterTitle: String,
    val charOffset: Int,
    val excerpt: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class AlternateSourceOption(
    val sourceId: String,
    val sourceName: String,
    val latestChapter: String? = null,
    val isCurrent: Boolean = false
)

data class BilingualPair(
    val original: String,
    val translated: String
)

sealed class ChapterLoadStatus {
    data object Idle : ChapterLoadStatus()
    data object Loading : ChapterLoadStatus()
    data class Error(val message: String) : ChapterLoadStatus()
}

enum class ReaderSheetMode {
    NONE,
    TOC,
    TYPOGRAPHY,
    BOOKMARKS,
    CHANGE_SOURCE,
    RULES,
    COMMENTS,
    NOTES,
    IN_BOOK_SEARCH,
    INLINE_CORRECTION,
    BILINGUAL_TRANSLATION,
    VOCABULARY,
    AI_COMPANION,
    CHARACTER_GRAPH,
    FORESHADOWING,
    WORLDBUILDING,
    TTS_PRONUNCIATION,
    AI_PODCAST,
    QUOTE_CARD,
    EPUB_ILLUSTRATIONS,
    RSVP_SPEED_READER,
    FOCUS_RITUAL,
    STORY_PACING,
    CHAPTER_DIFF,
    SPACED_REPETITION,
    BOOK_COMPLETION_CARD,
    CONTEXTUAL_TYPESETTING,
    PHYSICAL_BOOK_BRIDGE
}

data class ReaderUiState(
    val bookId: String = "",
    val bookTitle: String = "",
    val chapters: List<ReaderChapterItem> = emptyList(),
    val currentChapterIndex: Int = 0,
    val currentChapterText: String = "",
    val currentChapterTitle: String = "",
    val pages: List<PageSlice> = emptyList(),
    val currentPageIndex: Int = 0,
    val currentCharOffset: Int = 0,
    val typography: ReaderTypographyConfig = ReaderTypographyConfig(),
    val pageTurnMode: PageTurnMode = PageTurnMode.SIMULATION,
    val tapZoneConfig: TapZoneConfiguration = TapZonePreset.CLASSIC.configuration,
    val isHudVisible: Boolean = false,
    val activeSheet: ReaderSheetMode = ReaderSheetMode.NONE,
    val bookmarks: List<ReaderBookmarkItem> = emptyList(),
    val viewportWidthDp: Float = 390f,
    val viewportHeightDp: Float = 780f,
    val brightnessOffset: Double = 0.0,
    val lastFinishedChapterIndex: Int? = null,
    val pageTransitionVersion: Long = 0L,
    val transitionOrigin: NormalizedPoint = NormalizedPoint(0.82f, 0.62f),
    val transitionForward: Boolean = true,
    val previousPageText: String = "",
    val previousChapterTitle: String = "",
    val previousPageNumber: Int = 1,
    val previousPageCount: Int = 1,
    // Phase 2 online reader & rules state
    val chapterLoadStatus: ChapterLoadStatus = ChapterLoadStatus.Idle,
    val activeSourceName: String = "",
    val alternateSources: List<AlternateSourceOption> = emptyList(),
    val replaceRules: List<ReplaceRuleEntity> = emptyList(),
    val highlightRules: List<HighlightRuleEntity> = emptyList(),
    val activeHighlightSpans: List<HighlightSpan> = emptyList(),
    val chapterPreloadCount: Int = ReaderController.DEFAULT_PRELOAD_COUNT,
    val statusBannerMessage: String? = null,
    val isSwitchingSource: Boolean = false,
    // Phase 3 deep-reading state
    val chapterComments: ChapterCommentsBundle = ChapterCommentsBundle.EMPTY,
    val notes: List<ReaderNoteEntity> = emptyList(),
    val inBookSearchQuery: String = "",
    val inBookSearchHits: List<InBookSearchHit> = emptyList(),
    val bilingualPairs: List<BilingualPair> = emptyList(),
    val isTranslatingChapter: Boolean = false,
    val translationError: String? = null,
    // Phase 4 AI Companion, Character Graph, Foreshadowing & Worldbuilding state
    val aiMessages: List<AiCompanionUiMessage> = emptyList(),
    val isAiStreaming: Boolean = false,
    val aiErrorMessage: String? = null,
    val characters: List<CharacterEntity> = emptyList(),
    val foreshadowings: List<ForeshadowingEntity> = emptyList(),
    val worldbuildingEntries: List<WorldbuildingEntryEntity> = emptyList(),
    // Long-press paragraph action dock & highlight state
    val selectedParagraphExcerpt: String? = null,
    val selectedParagraphHighlightHex: String? = null,
    val paragraphHighlights: Map<String, String> = emptyMap(),
    // v0.3.21 Jump-back history stack, swipe-up-to-exit, and AI Mascot Orb state
    val jumpHistoryOrigin: ReaderJumpOrigin? = null,
    val jumpHistoryDepth: Int = 0,
    val swipeUpToExitEnabled: Boolean = false,
    val aiMascotOrbEnabled: Boolean = true,
    // Wave 1 Split Companion, Word Selection Dock, EyeCare, Volume Key & Illustrations
    val isSplitCompanionOpen: Boolean = false,
    val selectedWordText: String? = null,
    val eyeCareEnabled: Boolean = false,
    val eyeCareWarmth: Float = 0.35f,
    val eyeCareDimAlpha: Float = 0f,
    val volumeKeyTurnEnabled: Boolean = true,
    val chapterIllustrations: List<String> = emptyList(),
    // Wave 2 Workshop overlays & vocabulary state
    val isReadingRulerEnabled: Boolean = false,
    val isPanicScreenVisible: Boolean = false,
    val contextualTypesettingEnabled: Boolean = true,
    val vocabularyEntries: List<VocabularyEntity> = emptyList()
) {
    val currentPageSlice: PageSlice?
        get() = pages.getOrNull(currentPageIndex)

    val currentPageText: String
        get() {
            val slice = currentPageSlice ?: return currentChapterText
            if (slice.startOffset < 0 || slice.endOffset > currentChapterText.length) return ""
            return currentChapterText.substring(slice.startOffset, slice.endOffset)
        }

    val totalPagesInChapter: Int
        get() = pages.size.coerceAtLeast(1)

    val isCurrentPositionBookmarked: Boolean
        get() {
            val slice = currentPageSlice
            return bookmarks.any { bm ->
                bm.chapterIndex == currentChapterIndex &&
                    (slice == null || bm.charOffset in slice.startOffset..slice.endOffset)
            }
        }

    val bookProgressFraction: Float
        get() {
            if (chapters.isEmpty()) return 0f
            val chapterFrac = (currentPageIndex + 1).toFloat() / totalPagesInChapter.toFloat()
            return ((currentChapterIndex + chapterFrac) / chapters.size.toFloat()).coerceIn(0f, 1f)
        }

    val enabledRuleCount: Int
        get() = replaceRules.count { it.isEnabled } + highlightRules.count { it.isEnabled }

    val totalChapterCommentCount: Int
        get() = chapterComments.anchors.sumOf { it.count.coerceAtLeast(1) }

    val estimatedMinutesRemainingInChapter: Int
        get() {
            val remainingChars = (currentChapterText.length - currentCharOffset).coerceAtLeast(0)
            return ((remainingChars + 419) / 420).coerceAtLeast(1)
        }
}

/**
 * Stateful, pure-Kotlin Reader controller owning chapter pagination, async online chapter loading,
 * background preloading (1..5 chapters), stale-load guarding, silent failover, live replace/highlight
 * rule toggling, source switching, Phase 3 comments/notes/search/correction/translation/vocab,
 * exact `charOffset` recovery, tap-zone dispatch, and volume keys.
 */
class ReaderController(
    bookId: String,
    bookTitle: String,
    chapters: List<ReaderChapterItem>,
    initialChapterIndex: Int = 0,
    initialCharOffset: Int = 0,
    initialTypography: ReaderTypographyConfig = ReaderTypographyConfig(),
    initialPageTurnMode: PageTurnMode = PageTurnMode.SIMULATION,
    initialTapZoneConfig: TapZoneConfiguration = TapZonePreset.CLASSIC.configuration,
    initialBookmarks: List<ReaderBookmarkItem> = emptyList(),
    replaceRules: List<ReplaceRuleSnapshot> = emptyList(),
    highlightRules: List<HighlightRule> = emptyList(),
    initialReplaceRuleEntities: List<ReplaceRuleEntity> = replaceRules.map {
        ReplaceRuleEntity(
            name = it.name,
            pattern = it.pattern,
            replacement = it.replacement,
            isRegex = it.isRegex,
            isEnabled = it.isEnabled,
            scope = it.scope
        )
    },
    initialHighlightRuleEntities: List<HighlightRuleEntity> = highlightRules.map {
        HighlightRuleEntity(
            id = it.id,
            name = it.name,
            pattern = it.pattern,
            isRegex = it.isRegex,
            colorHex = it.colorHex,
            styleRaw = it.style.rawValue,
            isEnabled = it.isEnabled,
            scope = it.scope
        )
    },
    initialSourceName: String = "",
    initialAlternateSources: List<AlternateSourceOption> = emptyList(),
    chapterPreloadCount: Int = DEFAULT_PRELOAD_COUNT,
    initialCommentsByChapter: Map<Int, ChapterCommentsBundle> = emptyMap(),
    initialNotes: List<ReaderNoteEntity> = emptyList(),
    initialCharacters: List<CharacterEntity> = emptyList(),
    initialForeshadowings: List<ForeshadowingEntity> = emptyList(),
    initialWorldbuildingEntries: List<WorldbuildingEntryEntity> = emptyList(),
    private val chapterContentLoader: (suspend (ChapterMeta) -> Result<String>)? = null,
    private val onChapterLoadFailedFallback: (suspend (ChapterMeta) -> Result<Pair<String, String>>)? = null,
    private val onChapterContentCached: (chapterIndex: Int, content: String) -> Unit = { _, _ -> },
    private val onSwitchSource: (suspend (AlternateSourceOption) -> Result<List<ReaderChapterItem>>)? = null,
    private val onStartOfflineDownload: (fromChapterIndex: Int) -> Unit = {},
    private val onSaveNote: (ReaderNoteEntity) -> Unit = {},
    private val onDeleteNote: (String) -> Unit = {},
    private val onSaveCorrectionRule: (ReplaceRuleEntity) -> Unit = {},
    private val onSaveVocabulary: (VocabularyEntity) -> Unit = {},
    private val onRemoveGodComment: (chapterIndex: Int, anchorId: String) -> Unit = { _, _ -> },
    private val onTranslateChapter: (suspend (chapterIndex: Int, chapterText: String) -> Result<List<BilingualPair>>)? = null,
    private val onStreamAiCompanion: ((prompt: String, history: List<AiCompanionUiMessage>, currentChapterIndex: Int, currentCharOffset: Int) -> Flow<AiCompanionStreamDelta>)? = null,
    private val onSaveCharacter: (CharacterEntity) -> Unit = {},
    private val onDeleteCharacter: (String) -> Unit = {},
    private val onSaveForeshadowing: (ForeshadowingEntity) -> Unit = {},
    private val onDeleteForeshadowing: (String) -> Unit = {},
    private val onSaveWorldbuilding: (WorldbuildingEntryEntity) -> Unit = {},
    private val onDeleteWorldbuilding: (String) -> Unit = {},
    private val measurer: ReaderTextMeasurer = DeterministicCjkTextMeasurer,
    private val onPositionChanged: (chapterIndex: Int, charOffset: Int) -> Unit = { _, _ -> },
    private val onChapterFinished: (chapterIndex: Int) -> Unit = {},
    private val onAiCompanionRequested: () -> Unit = {},
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    externalScope: CoroutineScope? = null
) {
    private val ownsScope = externalScope == null
    private val scope: CoroutineScope = externalScope ?: CoroutineScope(SupervisorJob() + dispatcher)

    private val loadGeneration = AtomicLong(0L)
    private var activeLoadJob: Job? = null
    private var activePreloadJob: Job? = null
    private var activeSwitchJob: Job? = null
    private var activeTranslationJob: Job? = null
    private var activeAiJob: Job? = null

    private val rawContentCache = ConcurrentHashMap<Int, String>()
    private val commentsByChapter = ConcurrentHashMap<Int, ChapterCommentsBundle>().apply {
        putAll(initialCommentsByChapter)
    }

    private var pendingTargetCharOffset: Int = 0
    private var pendingGoToLastPage: Boolean = false
    private val jumpHistoryStack = ReaderJumpHistoryStack(maxDepth = 16)

    private val _state = MutableStateFlow(
        ReaderUiState(
            bookId = bookId,
            bookTitle = bookTitle,
            chapters = chapters,
            typography = initialTypography,
            pageTurnMode = initialPageTurnMode,
            tapZoneConfig = initialTapZoneConfig.withMenuGuaranteed,
            bookmarks = initialBookmarks,
            activeSourceName = initialSourceName,
            alternateSources = initialAlternateSources,
            replaceRules = initialReplaceRuleEntities,
            highlightRules = initialHighlightRuleEntities,
            chapterPreloadCount = clampedChapterPreloadCount(chapterPreloadCount),
            notes = initialNotes,
            characters = initialCharacters,
            foreshadowings = initialForeshadowings,
            worldbuildingEntries = initialWorldbuildingEntries
        )
    )
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    init {
        chapters.forEachIndexed { idx, chapter ->
            if (chapter.content.isNotEmpty()) {
                rawContentCache[idx] = chapter.content
            }
        }
        if (chapters.isNotEmpty()) {
            loadChapterInternal(
                chapterIndex = initialChapterIndex.coerceIn(0, chapters.lastIndex),
                targetCharOffset = initialCharOffset.coerceAtLeast(0),
                goToLastPage = false,
                recordTransition = false,
                origin = NormalizedPoint(0.82f, 0.62f),
                isForward = true
            )
        }
    }

    fun close() {
        activeLoadJob?.cancel()
        activePreloadJob?.cancel()
        activeSwitchJob?.cancel()
        activeTranslationJob?.cancel()
        activeAiJob?.cancel()
        if (ownsScope) {
            scope.cancel()
        }
    }

    fun updateViewport(widthDp: Float, heightDp: Float) {
        if (!widthDp.isFinite() || !heightDp.isFinite() || widthDp < 60f || heightDp < 100f) return
        val cur = _state.value
        if (kotlin.math.abs(cur.viewportWidthDp - widthDp) < 1f &&
            kotlin.math.abs(cur.viewportHeightDp - heightDp) < 1f
        ) {
            return
        }
        val anchorOffset = cur.currentCharOffset
        val newPages = paginateCurrentText(cur.currentChapterText, widthDp, heightDp, cur.typography)
        val recoveredIndex = TextPaginator.pageIndex(anchorOffset, newPages)
        val recoveredOffset = newPages.getOrNull(recoveredIndex)?.startOffset ?: anchorOffset
        _state.update {
            it.copy(
                viewportWidthDp = widthDp,
                viewportHeightDp = heightDp,
                pages = newPages,
                currentPageIndex = recoveredIndex,
                currentCharOffset = maxOf(anchorOffset, recoveredOffset).coerceAtMost(
                    (it.currentChapterText.length - 1).coerceAtLeast(0)
                )
            )
        }
    }

    fun updateTypography(transform: (ReaderTypographyConfig) -> ReaderTypographyConfig) {
        val cur = _state.value
        val updated = transform(cur.typography)
        if (updated == cur.typography) return
        val anchorOffset = cur.currentCharOffset
        val newPages = paginateCurrentText(cur.currentChapterText, cur.viewportWidthDp, cur.viewportHeightDp, updated)
        val recoveredPageIndex = TextPaginator.pageIndex(anchorOffset, newPages)
        _state.update {
            it.copy(
                typography = updated,
                pages = newPages,
                currentPageIndex = recoveredPageIndex,
                currentCharOffset = anchorOffset
            )
        }
        onPositionChanged(cur.currentChapterIndex, anchorOffset)
    }

    fun adjustFontSize(deltaSp: Float) {
        updateTypography { cfg ->
            cfg.copy(fontSize = (cfg.fontSize + deltaSp).coerceIn(12f, 34f))
        }
    }

    fun adjustLineSpacing(deltaDp: Float) {
        updateTypography { cfg ->
            cfg.copy(lineSpacing = (cfg.lineSpacing + deltaDp).coerceIn(2f, 24f))
        }
    }

    fun setReaderTheme(theme: ReaderTheme) {
        updateTypography { cfg -> cfg.copy(theme = theme) }
    }

    fun toggleDayNightTheme() {
        val cur = _state.value.typography.theme
        val next = if (cur.isDark) ReaderTheme.PAPER else ReaderTheme.DARK
        setReaderTheme(next)
    }

    fun setDualColumnInLandscape(enabled: Boolean) {
        updateTypography { cfg -> cfg.copy(dualColumnInLandscape = enabled) }
    }

    fun setPageTurnMode(mode: PageTurnMode) {
        _state.update { it.copy(pageTurnMode = mode) }
    }

    fun setTapZoneConfig(config: TapZoneConfiguration) {
        _state.update { it.copy(tapZoneConfig = config.withMenuGuaranteed) }
    }

    fun setChapterPreloadCount(count: Int) {
        val clamped = clampedChapterPreloadCount(count)
        _state.update { it.copy(chapterPreloadCount = clamped) }
        schedulePreloadAround(_state.value.currentChapterIndex)
    }

    fun dismissStatusBanner() {
        _state.update { it.copy(statusBannerMessage = null) }
    }

    fun showStatusBanner(message: String) {
        if (message.isBlank()) return
        _state.update { it.copy(statusBannerMessage = message) }
    }

    fun toggleHud() {
        _state.update {
            when {
                it.selectedParagraphExcerpt != null -> it.copy(
                    selectedParagraphExcerpt = null,
                    selectedParagraphHighlightHex = null,
                    isHudVisible = false
                )
                it.activeSheet != ReaderSheetMode.NONE -> it.copy(
                    activeSheet = ReaderSheetMode.NONE,
                    isHudVisible = false
                )
                else -> it.copy(isHudVisible = !it.isHudVisible)
            }
        }
    }

    fun setHudVisible(visible: Boolean) {
        _state.update {
            it.copy(
                isHudVisible = visible,
                activeSheet = if (visible) it.activeSheet else ReaderSheetMode.NONE,
                selectedParagraphExcerpt = if (visible) null else it.selectedParagraphExcerpt,
                selectedParagraphHighlightHex = if (visible) null else it.selectedParagraphHighlightHex
            )
        }
    }

    fun openSheet(sheet: ReaderSheetMode) {
        _state.update {
            val openingModal = sheet != ReaderSheetMode.NONE
            it.copy(
                isHudVisible = if (openingModal) false else it.isHudVisible,
                activeSheet = sheet,
                selectedParagraphExcerpt = if (openingModal) null else it.selectedParagraphExcerpt,
                selectedParagraphHighlightHex = if (openingModal) null else it.selectedParagraphHighlightHex,
                selectedWordText = if (openingModal) null else it.selectedWordText
            )
        }
        if (sheet == ReaderSheetMode.BILINGUAL_TRANSLATION && _state.value.bilingualPairs.isEmpty()) {
            requestBilingualTranslation()
        }
    }

    fun toggleSplitCompanion() {
        _state.update {
            val next = !it.isSplitCompanionOpen
            it.copy(
                isSplitCompanionOpen = next,
                isHudVisible = if (next) false else it.isHudVisible,
                activeSheet = if (next) ReaderSheetMode.NONE else it.activeSheet
            )
        }
    }

    fun setSplitCompanionOpen(open: Boolean) {
        _state.update { it.copy(isSplitCompanionOpen = open) }
    }

    fun extractSelectedWordSample(): String {
        val excerpt = extractFocusedParagraphExcerpt()
        val candidate = excerpt
            .split('，', '。', '！', '？', '：', '；', '、', ' ', '\n')
            .map { it.trim('“', '”', '「', '」', '"', '\'', '（', '）') }
            .firstOrNull { it.length in 2..14 }
            ?: excerpt.take(12)
        return candidate.trim()
    }

    fun selectWordForDock(word: String) {
        val cleaned = word.trim().take(36)
        if (cleaned.isEmpty()) return
        _state.update {
            it.copy(
                selectedWordText = cleaned,
                selectedParagraphExcerpt = null,
                selectedParagraphHighlightHex = null,
                isHudVisible = false,
                activeSheet = ReaderSheetMode.NONE
            )
        }
    }

    fun dismissTextSelectionDock() {
        _state.update { it.copy(selectedWordText = null) }
    }

    fun addQuickHighlightRule(term: String): HighlightRuleEntity? {
        val clean = term.trim()
        if (clean.isEmpty()) return null
        val cur = _state.value
        val rule = HighlightRuleEntity(
            name = "高亮 · ${clean.take(10)}",
            pattern = clean,
            isRegex = false,
            colorHex = HighlightInkColor.INDIGO.hex,
            styleRaw = HighlightRuleStyle.LIQUID_GLASS_PILL.rawValue,
            isEnabled = true,
            scope = cur.bookTitle
        )
        _state.update {
            it.copy(
                highlightRules = listOf(rule) + it.highlightRules,
                selectedWordText = null,
                statusBannerMessage = "已将「$clean」加入本书高亮"
            )
        }
        reapplyRulesPreservingCharOffset()
        return rule
    }

    fun setEyeCare(
        enabled: Boolean? = null,
        warmth: Float? = null,
        dimAlpha: Float? = null
    ) {
        _state.update { cur ->
            cur.copy(
                eyeCareEnabled = enabled ?: cur.eyeCareEnabled,
                eyeCareWarmth = (warmth ?: cur.eyeCareWarmth).coerceIn(0f, 1f),
                eyeCareDimAlpha = (dimAlpha ?: cur.eyeCareDimAlpha).coerceIn(0f, 0.55f)
            )
        }
    }

    fun setVolumeKeyTurnEnabled(enabled: Boolean) {
        _state.update { it.copy(volumeKeyTurnEnabled = enabled) }
    }

    fun setChapterIllustrations(urls: List<String>) {
        _state.update { it.copy(chapterIllustrations = urls) }
    }

    fun setReadingRulerEnabled(enabled: Boolean) {
        _state.update { it.copy(isReadingRulerEnabled = enabled) }
    }

    fun toggleReadingRuler() {
        _state.update { it.copy(isReadingRulerEnabled = !it.isReadingRulerEnabled) }
    }

    fun setPanicScreenVisible(visible: Boolean) {
        _state.update {
            it.copy(
                isPanicScreenVisible = visible,
                isHudVisible = if (visible) false else it.isHudVisible,
                activeSheet = if (visible) ReaderSheetMode.NONE else it.activeSheet
            )
        }
    }

    fun togglePanicScreen() {
        setPanicScreenVisible(!_state.value.isPanicScreenVisible)
    }

    fun setContextualTypesettingEnabled(enabled: Boolean) {
        _state.update { it.copy(contextualTypesettingEnabled = enabled) }
    }

    fun setVocabularyEntries(entries: List<VocabularyEntity>) {
        _state.update { it.copy(vocabularyEntries = entries) }
    }

    fun updateHeaderFooter(transform: (ReaderHeaderFooterConfig) -> ReaderHeaderFooterConfig) {
        updateTypography { cfg ->
            cfg.copy(headerFooterStyle = transform(cfg.headerFooterStyle).normalized())
        }
    }

    fun refreshCurrentChapter() {
        val cur = _state.value
        if (cur.currentChapterIndex !in cur.chapters.indices) return
        val preserveOffset = cur.currentCharOffset
        if (chapterContentLoader != null) {
            rawContentCache.remove(cur.currentChapterIndex)
            _state.update {
                it.copy(
                    chapters = it.chapters.mapIndexed { idx, ch ->
                        if (idx == cur.currentChapterIndex) ch.copy(content = "", isCached = false) else ch
                    },
                    isHudVisible = false,
                    statusBannerMessage = "正在重新加载本章…"
                )
            }
            loadChapterInternal(
                chapterIndex = cur.currentChapterIndex,
                targetCharOffset = preserveOffset,
                goToLastPage = false,
                recordTransition = false,
                origin = NormalizedPoint(0.5f, 0.5f),
                isForward = true
            )
        } else {
            reapplyRulesPreservingCharOffset()
            _state.update {
                it.copy(
                    isHudVisible = false,
                    statusBannerMessage = "已刷新本章排版"
                )
            }
        }
    }

    fun closeSheet() {
        _state.update { it.copy(activeSheet = ReaderSheetMode.NONE) }
    }

    fun extractFocusedParagraphExcerpt(): String {
        val cur = _state.value
        val lines = cur.currentPageText
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        val bodyParagraph = lines.firstOrNull { it != cur.currentChapterTitle.trim() && it.length >= 4 }
            ?: lines.firstOrNull()
            ?: cur.currentChapterTitle
        return bodyParagraph.take(160)
    }

    fun selectParagraph(excerpt: String) {
        val cleaned = excerpt.trim()
        if (cleaned.isEmpty()) return
        val curChapter = _state.value.currentChapterIndex
        val key = paragraphHighlightKey(curChapter, cleaned)
        _state.update {
            it.copy(
                selectedParagraphExcerpt = cleaned,
                selectedParagraphHighlightHex = it.paragraphHighlights[key],
                isHudVisible = false,
                activeSheet = ReaderSheetMode.NONE
            )
        }
    }

    fun dismissParagraphDock() {
        _state.update {
            it.copy(
                selectedParagraphExcerpt = null,
                selectedParagraphHighlightHex = null
            )
        }
    }

    fun toggleParagraphHighlight(color: HighlightInkColor) {
        val cur = _state.value
        val excerpt = cur.selectedParagraphExcerpt ?: return
        val key = paragraphHighlightKey(cur.currentChapterIndex, excerpt)
        val removing = cur.paragraphHighlights[key].equals(color.hex, ignoreCase = true)
        val updatedHighlights = if (removing) {
            cur.paragraphHighlights - key
        } else {
            cur.paragraphHighlights + (key to color.hex)
        }
        _state.update {
            it.copy(
                paragraphHighlights = updatedHighlights,
                selectedParagraphHighlightHex = if (removing) null else color.hex,
                statusBannerMessage = if (removing) "已取消段落高亮" else "已用「${color.displayName}」高亮该段"
            )
        }
        if (!removing) {
            val note = ReaderNoteEntity(
                bookId = cur.bookId,
                chapterIndex = cur.currentChapterIndex,
                paragraphIndex = 0,
                paragraphExcerpt = excerpt.take(120),
                content = "【${color.displayName}高亮】",
                highlightColorHex = color.hex,
                bookTitle = cur.bookTitle,
                chapterTitle = cur.currentChapterTitle
            )
            _state.update { it.copy(notes = listOf(note) + it.notes) }
            onSaveNote(note)
        }
    }

    private fun paragraphHighlightKey(chapterIndex: Int, excerpt: String): String =
        "$chapterIndex:${excerpt.trim().hashCode()}"

    // MARK: - Phase 3: Comments, Notes, In-Book Search, Inline Correction, Bilingual, Vocabulary

    fun setChapterComments(chapterIndex: Int, bundle: ChapterCommentsBundle) {
        commentsByChapter[chapterIndex] = bundle
        if (_state.value.currentChapterIndex == chapterIndex) {
            _state.update { it.copy(chapterComments = bundle) }
        }
    }

    fun removeGodComment(anchorId: String) {
        val curIdx = _state.value.currentChapterIndex
        val updated = ChapterCommentsBundle(
            anchors = _state.value.chapterComments.anchors.filterNot { it.id == anchorId }
        )
        commentsByChapter[curIdx] = updated
        _state.update { it.copy(chapterComments = updated) }
        onRemoveGodComment(curIdx, anchorId)
    }

    fun addNote(
        content: String,
        paragraphExcerpt: String = "",
        highlightColorHex: String = HighlightInkColor.CINNABAR.hex,
        paragraphIndex: Int = 0
    ): ReaderNoteEntity? {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return null
        val cur = _state.value
        val excerpt = paragraphExcerpt.trim().ifEmpty {
            cur.currentPageSlice?.plainTextPreview?.take(80).orEmpty()
        }
        val note = ReaderNoteEntity(
            bookId = cur.bookId,
            chapterIndex = cur.currentChapterIndex,
            paragraphIndex = paragraphIndex,
            paragraphExcerpt = excerpt,
            content = trimmed,
            highlightColorHex = highlightColorHex,
            bookTitle = cur.bookTitle,
            chapterTitle = cur.currentChapterTitle
        )
        _state.update {
            it.copy(
                notes = listOf(note) + it.notes,
                statusBannerMessage = "已保存批注笔记"
            )
        }
        onSaveNote(note)
        return note
    }

    fun deleteNote(noteId: String) {
        _state.update { it.copy(notes = it.notes.filterNot { note -> note.id == noteId }) }
        onDeleteNote(noteId)
    }

    fun searchInBook(query: String, isRegex: Boolean = false) {
        val cur = _state.value
        val searchable = cur.chapters.mapIndexed { idx, ch ->
            val body = rawContentCache[idx] ?: ch.content
            SearchableChapter(index = idx, title = ch.title, content = body)
        }
        val hits = InBookSearchEngine.search(searchable, query = query, isRegex = isRegex)
        _state.update {
            it.copy(
                inBookSearchQuery = query,
                inBookSearchHits = hits
            )
        }
    }

    fun jumpToSearchHit(hit: InBookSearchHit) {
        jumpToChapter(hit.chapterIndex, hit.charOffset)
    }

    fun applyInlineCorrection(selectedText: String, correctedText: String): ReplaceRuleEntity? {
        val cur = _state.value
        val rule = InlineTextCorrectionHelper.createScopedRule(
            bookTitle = cur.bookTitle,
            selectedText = selectedText,
            correctedText = correctedText
        ) ?: return null
        val updatedRules = listOf(rule) + cur.replaceRules
        _state.update {
            it.copy(
                replaceRules = updatedRules,
                activeSheet = ReaderSheetMode.NONE,
                isHudVisible = false,
                statusBannerMessage = "已添加纠错规则：${rule.pattern} → ${rule.replacement}"
            )
        }
        onSaveCorrectionRule(rule)
        reapplyRulesPreservingCharOffset()
        return rule
    }

    fun requestBilingualTranslation() {
        val cur = _state.value
        val chapterText = cur.currentChapterText
        if (chapterText.isBlank()) return
        val translator = onTranslateChapter
        if (translator == null) {
            val localPreview = chapterText.split('\n')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(8)
                .map { BilingualPair(original = it, translated = "未配置在线翻译接口，可在「设置 → 翻译与 OCR」配置") }
            _state.update { it.copy(bilingualPairs = localPreview, isTranslatingChapter = false, translationError = null) }
            return
        }
        activeTranslationJob?.cancel()
        val chapterIndex = cur.currentChapterIndex
        _state.update { it.copy(isTranslatingChapter = true, translationError = null) }
        activeTranslationJob = scope.launch {
            val result = runCatching { translator(chapterIndex, chapterText) }.getOrElse { Result.failure(it) }
            if (_state.value.currentChapterIndex != chapterIndex) return@launch
            result.fold(
                onSuccess = { pairs ->
                    _state.update { it.copy(bilingualPairs = pairs, isTranslatingChapter = false, translationError = null) }
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            isTranslatingChapter = false,
                            translationError = err.message ?: "双语翻译失败"
                        )
                    }
                }
            )
        }
    }

    fun addVocabularyEntry(
        word: String,
        definition: String,
        phonetic: String = "",
        contextSentence: String = ""
    ): VocabularyEntity? {
        val trimmedWord = word.trim()
        if (trimmedWord.isEmpty()) return null
        val cur = _state.value
        val context = contextSentence.trim().ifEmpty {
            cur.currentPageSlice?.plainTextPreview?.take(100).orEmpty()
        }
        val entry = VocabularyEntity(
            word = trimmedWord,
            phonetic = phonetic.trim(),
            definition = definition.trim(),
            contextSentence = context,
            bookId = cur.bookId,
            bookTitle = cur.bookTitle,
            chapterIndex = cur.currentChapterIndex,
            chapterTitle = cur.currentChapterTitle
        )
        onSaveVocabulary(entry)
        _state.update {
            it.copy(
                activeSheet = ReaderSheetMode.NONE,
                isHudVisible = false,
                statusBannerMessage = "已加入生词本：$trimmedWord"
            )
        }
        return entry
    }

    // MARK: - Phase 4: AI Companion, Character Graph, Foreshadowing & Worldbuilding

    fun sendAiCompanionPrompt(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return
        activeAiJob?.cancel()
        val userMsg = AiCompanionUiMessage(isUser = true, content = trimmed)
        val assistantMsg = AiCompanionUiMessage(isUser = false, content = "", isStreaming = true)
        val historyBefore = _state.value.aiMessages + userMsg
        val curChap = _state.value.currentChapterIndex
        val curOffset = _state.value.currentCharOffset

        val streamer = onStreamAiCompanion
        if (streamer == null) {
            val offlineReply = AiCompanionUiMessage(
                isUser = false,
                content = "（无剧透守护 · 已读至第 ${curChap + 1} 章）尚未配置 AI 模型接口，请在「设置 → AI 伴读设置」填写兼容端点后启用实时流式伴读。",
                isStreaming = false
            )
            _state.update {
                it.copy(
                    aiMessages = historyBefore + offlineReply,
                    isAiStreaming = false,
                    aiErrorMessage = null
                )
            }
            return
        }

        _state.update {
            it.copy(
                aiMessages = historyBefore + assistantMsg,
                isAiStreaming = true,
                aiErrorMessage = null
            )
        }
        val assistantId = assistantMsg.id
        activeAiJob = scope.launch {
            try {
                streamer(trimmed, historyBefore, curChap, curOffset).collect { event ->
                    when (event) {
                        is AiCompanionStreamDelta.Text -> {
                            _state.update { cur ->
                                cur.copy(
                                    aiMessages = cur.aiMessages.map { msg ->
                                        if (msg.id == assistantId) msg.copy(content = msg.content + event.delta) else msg
                                    }
                                )
                            }
                        }
                        is AiCompanionStreamDelta.Reasoning -> {
                            _state.update { cur ->
                                cur.copy(
                                    aiMessages = cur.aiMessages.map { msg ->
                                        if (msg.id == assistantId) msg.copy(reasoning = msg.reasoning + event.delta) else msg
                                    }
                                )
                            }
                        }
                        AiCompanionStreamDelta.Completed -> {
                            _state.update { cur ->
                                cur.copy(
                                    isAiStreaming = false,
                                    aiMessages = cur.aiMessages.map { msg ->
                                        if (msg.id == assistantId) msg.copy(isStreaming = false) else msg
                                    }
                                )
                            }
                        }
                        is AiCompanionStreamDelta.Error -> {
                            _state.update { cur ->
                                cur.copy(
                                    isAiStreaming = false,
                                    aiErrorMessage = event.message,
                                    aiMessages = cur.aiMessages.map { msg ->
                                        if (msg.id == assistantId) msg.copy(isStreaming = false) else msg
                                    }
                                )
                            }
                        }
                    }
                }
                _state.update { cur ->
                    cur.copy(
                        isAiStreaming = false,
                        aiMessages = cur.aiMessages.map { msg ->
                            if (msg.id == assistantId) msg.copy(isStreaming = false) else msg
                        }
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                _state.update { cur ->
                    cur.copy(
                        isAiStreaming = false,
                        aiMessages = cur.aiMessages.map { msg ->
                            if (msg.id == assistantId) msg.copy(isStreaming = false) else msg
                        }
                    )
                }
                throw cancelled
            } catch (t: Throwable) {
                _state.update { cur ->
                    cur.copy(
                        isAiStreaming = false,
                        aiErrorMessage = t.message ?: "AI 伴读流式请求失败",
                        aiMessages = cur.aiMessages.map { msg ->
                            if (msg.id == assistantId) msg.copy(isStreaming = false) else msg
                        }
                    )
                }
            }
        }
    }

    fun cancelAiCompanionStream() {
        activeAiJob?.cancel()
        _state.update { cur ->
            cur.copy(
                isAiStreaming = false,
                aiMessages = cur.aiMessages.map { it.copy(isStreaming = false) }
            )
        }
    }

    fun clearAiCompanionMessages() {
        cancelAiCompanionStream()
        _state.update { it.copy(aiMessages = emptyList(), aiErrorMessage = null) }
    }

    fun addCharacter(name: String, role: String = "", aliases: String = "", relationshipNotes: String = ""): CharacterEntity? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val cur = _state.value
        val entity = CharacterEntity(
            bookId = cur.bookId,
            name = trimmed,
            aliases = aliases.trim(),
            role = role.trim(),
            relationshipNotes = relationshipNotes.trim(),
            firstChapterIndex = cur.currentChapterIndex,
            lastMentionChapterIndex = cur.currentChapterIndex,
            appearanceChaptersJson = "[${cur.currentChapterIndex}]"
        )
        _state.update { it.copy(characters = it.characters + entity) }
        onSaveCharacter(entity)
        return entity
    }

    fun deleteCharacter(characterId: String) {
        _state.update { it.copy(characters = it.characters.filterNot { c -> c.id == characterId }) }
        onDeleteCharacter(characterId)
    }

    fun addForeshadowing(title: String, clueExcerpt: String = ""): ForeshadowingEntity? {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return null
        val cur = _state.value
        val excerpt = clueExcerpt.trim().ifEmpty { cur.currentPageSlice?.plainTextPreview?.take(80).orEmpty() }
        val entity = ForeshadowingEntity(
            bookId = cur.bookId,
            title = trimmed,
            plantedChapterIndex = cur.currentChapterIndex,
            clueExcerpt = excerpt,
            statusRaw = ForeshadowingStatus.OPEN.rawValue
        )
        _state.update { it.copy(foreshadowings = listOf(entity) + it.foreshadowings) }
        onSaveForeshadowing(entity)
        return entity
    }

    fun resolveForeshadowing(clueId: String, resolutionNote: String = "") {
        val curChapter = _state.value.currentChapterIndex
        var updatedItem: ForeshadowingEntity? = null
        _state.update { cur ->
            cur.copy(
                foreshadowings = cur.foreshadowings.map { clue ->
                    if (clue.id == clueId) {
                        clue.copy(
                            statusRaw = ForeshadowingStatus.RESOLVED.rawValue,
                            resolvedChapterIndex = curChapter,
                            resolutionNote = resolutionNote.trim()
                        ).also { updatedItem = it }
                    } else clue
                }
            )
        }
        updatedItem?.let { onSaveForeshadowing(it) }
    }

    fun deleteForeshadowing(clueId: String) {
        _state.update { it.copy(foreshadowings = it.foreshadowings.filterNot { f -> f.id == clueId }) }
        onDeleteForeshadowing(clueId)
    }

    fun addWorldbuildingEntry(category: WorldbuildingCategory, name: String, summary: String = ""): WorldbuildingEntryEntity? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val cur = _state.value
        val entity = WorldbuildingEntryEntity(
            bookId = cur.bookId,
            categoryRaw = category.rawValue,
            name = trimmed,
            summary = summary.trim(),
            firstChapterIndex = cur.currentChapterIndex
        )
        _state.update { it.copy(worldbuildingEntries = listOf(entity) + it.worldbuildingEntries) }
        onSaveWorldbuilding(entity)
        return entity
    }

    fun deleteWorldbuildingEntry(entryId: String) {
        _state.update { it.copy(worldbuildingEntries = it.worldbuildingEntries.filterNot { w -> w.id == entryId }) }
        onDeleteWorldbuilding(entryId)
    }

    // MARK: - Phase 2: Rules, Offline Cache, Retry & Source Switching

    fun toggleReplaceRule(ruleId: String) {
        val updated = _state.value.replaceRules.map { rule ->
            if (rule.id == ruleId) rule.copy(isEnabled = !rule.isEnabled) else rule
        }
        updateReplaceRules(updated)
    }

    fun updateReplaceRules(rules: List<ReplaceRuleEntity>) {
        _state.update { it.copy(replaceRules = rules) }
        reapplyRulesPreservingCharOffset()
    }

    fun toggleHighlightRule(ruleId: String) {
        val updated = _state.value.highlightRules.map { rule ->
            if (rule.id == ruleId) rule.copy(isEnabled = !rule.isEnabled) else rule
        }
        updateHighlightRules(updated)
    }

    fun updateHighlightRules(rules: List<HighlightRuleEntity>) {
        _state.update { it.copy(highlightRules = rules) }
        reapplyRulesPreservingCharOffset()
    }

    private fun reapplyRulesPreservingCharOffset() {
        val cur = _state.value
        val raw = rawContentCache[cur.currentChapterIndex]
            ?: cur.chapters.getOrNull(cur.currentChapterIndex)?.content
            ?: return
        if (raw.isEmpty()) return

        val anchorOffset = cur.currentCharOffset
        val prepared = prepareChapter(cur.currentChapterTitle, raw, cur)
        val cleanText = prepared.text.ifEmpty { raw }
        val clampedOffset = anchorOffset.coerceIn(0, (cleanText.length - 1).coerceAtLeast(0))
        val newPages = paginateCurrentText(cleanText, cur.viewportWidthDp, cur.viewportHeightDp, cur.typography)
        val recoveredPage = TextPaginator.pageIndex(clampedOffset, newPages)

        _state.update {
            it.copy(
                currentChapterText = cleanText,
                pages = newPages,
                currentPageIndex = recoveredPage,
                currentCharOffset = clampedOffset,
                activeHighlightSpans = prepared.highlightSpans
            )
        }
        onPositionChanged(cur.currentChapterIndex, clampedOffset)
    }

    fun startOfflineDownloadFromCurrent() {
        val fromIdx = _state.value.currentChapterIndex
        onStartOfflineDownload(fromIdx)
        val remaining = (_state.value.chapters.size - fromIdx).coerceAtLeast(0)
        _state.update {
            it.copy(
                statusBannerMessage = if (remaining > 0) "已加入离线缓存（剩余 $remaining 章）" else "当前已是最后一章"
            )
        }
    }

    fun retryCurrentChapterLoad() {
        val cur = _state.value
        if (cur.currentChapterIndex !in cur.chapters.indices) return
        loadChapterInternal(
            chapterIndex = cur.currentChapterIndex,
            targetCharOffset = pendingTargetCharOffset.coerceAtLeast(cur.currentCharOffset),
            goToLastPage = pendingGoToLastPage,
            recordTransition = false,
            origin = NormalizedPoint(0.5f, 0.5f),
            isForward = true
        )
    }

    fun updateAlternateSources(sources: List<AlternateSourceOption>, activeSourceName: String? = null) {
        _state.update {
            it.copy(
                alternateSources = sources,
                activeSourceName = activeSourceName ?: it.activeSourceName
            )
        }
    }

    fun switchSource(option: AlternateSourceOption) {
        val switcher = onSwitchSource ?: return
        activeSwitchJob?.cancel()
        _state.update { it.copy(isSwitchingSource = true, activeSheet = ReaderSheetMode.NONE) }
        activeSwitchJob = scope.launch {
            val result = runCatching { switcher(option) }.getOrElse { Result.failure(it) }
            result.fold(
                onSuccess = { newChapters ->
                    applySwitchedSourceChapters(
                        sourceId = option.sourceId,
                        sourceName = option.sourceName,
                        newChapters = newChapters
                    )
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            isSwitchingSource = false,
                            statusBannerMessage = "换源失败：${err.message ?: "无法获取目录"}"
                        )
                    }
                }
            )
        }
    }

    fun applySwitchedSourceChapters(
        sourceId: String,
        sourceName: String,
        newChapters: List<ReaderChapterItem>
    ) {
        if (newChapters.isEmpty()) {
            _state.update {
                it.copy(
                    isSwitchingSource = false,
                    statusBannerMessage = "换源失败：目标书源目录为空"
                )
            }
            return
        }
        val cur = _state.value
        val previousTitle = cur.currentChapterTitle
        val previousIndex = cur.currentChapterIndex
        val previousOffset = cur.currentCharOffset

        val matchedIndex = findMatchingChapterIndex(
            targetTitle = previousTitle,
            fallbackIndex = previousIndex,
            chapters = newChapters
        )
        val preserveOffset = matchedIndex >= 0 &&
            normalizeTitleForSwitch(newChapters[matchedIndex].title) == normalizeTitleForSwitch(previousTitle)

        activeLoadJob?.cancel()
        activePreloadJob?.cancel()
        rawContentCache.clear()
        newChapters.forEachIndexed { idx, ch ->
            if (ch.content.isNotEmpty()) rawContentCache[idx] = ch.content
        }

        val updatedSources = cur.alternateSources.map { src ->
            src.copy(isCurrent = src.sourceId == sourceId)
        }
        _state.update {
            it.copy(
                chapters = newChapters,
                activeSourceName = sourceName,
                alternateSources = updatedSources,
                isSwitchingSource = false,
                isHudVisible = false,
                activeSheet = ReaderSheetMode.NONE,
                statusBannerMessage = "已切换至「$sourceName」"
            )
        }

        loadChapterInternal(
            chapterIndex = matchedIndex,
            targetCharOffset = if (preserveOffset) previousOffset else 0,
            goToLastPage = false,
            recordTransition = false,
            origin = NormalizedPoint(0.5f, 0.5f),
            isForward = true
        )
    }

    fun isChapterCachedInMemory(chapterIndex: Int): Boolean =
        rawContentCache.containsKey(chapterIndex)

    // MARK: - Page & Chapter Navigation

    fun nextPage(origin: NormalizedPoint? = null): Boolean {
        val cur = _state.value
        val resolvedOrigin = origin ?: NormalizedPoint(0.82f, 0.62f)
        if (cur.isHudVisible || cur.selectedParagraphExcerpt != null || cur.activeSheet != ReaderSheetMode.NONE) {
            _state.update {
                it.copy(
                    isHudVisible = false,
                    activeSheet = ReaderSheetMode.NONE,
                    selectedParagraphExcerpt = null,
                    selectedParagraphHighlightHex = null
                )
            }
        }
        if (cur.currentPageIndex + 1 < cur.pages.size) {
            val nextIdx = cur.currentPageIndex + 1
            val nextOffset = cur.pages[nextIdx].startOffset
            _state.update {
                it.copy(
                    previousPageText = it.currentPageText,
                    previousChapterTitle = it.currentChapterTitle,
                    previousPageNumber = it.currentPageIndex + 1,
                    previousPageCount = it.totalPagesInChapter,
                    currentPageIndex = nextIdx,
                    currentCharOffset = nextOffset,
                    pageTransitionVersion = it.pageTransitionVersion + 1L,
                    transitionOrigin = resolvedOrigin,
                    transitionForward = true
                )
            }
            onPositionChanged(cur.currentChapterIndex, nextOffset)
            return true
        }
        if (cur.currentChapterIndex + 1 < cur.chapters.size) {
            markChapterFinished(cur.currentChapterIndex)
            loadChapterInternal(
                chapterIndex = cur.currentChapterIndex + 1,
                targetCharOffset = 0,
                goToLastPage = false,
                recordTransition = true,
                origin = resolvedOrigin,
                isForward = true
            )
            return true
        }
        markChapterFinished(cur.currentChapterIndex)
        return false
    }

    fun previousPage(origin: NormalizedPoint? = null): Boolean {
        val cur = _state.value
        val resolvedOrigin = origin ?: NormalizedPoint(0.18f, 0.62f)
        if (cur.isHudVisible || cur.selectedParagraphExcerpt != null || cur.activeSheet != ReaderSheetMode.NONE) {
            _state.update {
                it.copy(
                    isHudVisible = false,
                    activeSheet = ReaderSheetMode.NONE,
                    selectedParagraphExcerpt = null,
                    selectedParagraphHighlightHex = null
                )
            }
        }
        if (cur.currentPageIndex > 0) {
            val prevIdx = cur.currentPageIndex - 1
            val prevOffset = cur.pages[prevIdx].startOffset
            _state.update {
                it.copy(
                    previousPageText = it.currentPageText,
                    previousChapterTitle = it.currentChapterTitle,
                    previousPageNumber = it.currentPageIndex + 1,
                    previousPageCount = it.totalPagesInChapter,
                    currentPageIndex = prevIdx,
                    currentCharOffset = prevOffset,
                    pageTransitionVersion = it.pageTransitionVersion + 1L,
                    transitionOrigin = resolvedOrigin,
                    transitionForward = false
                )
            }
            onPositionChanged(cur.currentChapterIndex, prevOffset)
            return true
        }
        if (cur.currentChapterIndex > 0) {
            loadChapterInternal(
                chapterIndex = cur.currentChapterIndex - 1,
                targetCharOffset = 0,
                goToLastPage = true,
                recordTransition = true,
                origin = resolvedOrigin,
                isForward = false
            )
            return true
        }
        return false
    }

    fun jumpToChapter(chapterIndex: Int, charOffset: Int = 0, recordJumpHistory: Boolean = true) {
        val cur = _state.value
        val chapters = cur.chapters
        if (chapterIndex !in chapters.indices) return
        if (recordJumpHistory && kotlin.math.abs(chapterIndex - cur.currentChapterIndex) > 1) {
            jumpHistoryStack.push(
                ReaderJumpOrigin(
                    chapterIndex = cur.currentChapterIndex,
                    charOffset = cur.currentCharOffset,
                    chapterTitle = cur.currentChapterTitle,
                    reason = "非顺序跳转"
                )
            )
        }
        loadChapterInternal(
            chapterIndex = chapterIndex,
            targetCharOffset = charOffset.coerceAtLeast(0),
            goToLastPage = false,
            recordTransition = false,
            origin = NormalizedPoint(0.5f, 0.5f),
            isForward = chapterIndex >= cur.currentChapterIndex
        )
        _state.update {
            it.copy(
                activeSheet = ReaderSheetMode.NONE,
                isHudVisible = false,
                selectedParagraphExcerpt = null,
                selectedParagraphHighlightHex = null,
                jumpHistoryOrigin = jumpHistoryStack.latest,
                jumpHistoryDepth = jumpHistoryStack.depth
            )
        }
    }

    fun jumpBackToPreviousOrigin(): Boolean {
        val origin = jumpHistoryStack.pop() ?: return false
        jumpToChapter(origin.chapterIndex, origin.charOffset, recordJumpHistory = false)
        _state.update {
            it.copy(
                jumpHistoryOrigin = jumpHistoryStack.latest,
                jumpHistoryDepth = jumpHistoryStack.depth,
                statusBannerMessage = "已返回原位：${origin.chapterTitle.ifBlank { "第 ${origin.chapterIndex + 1} 章" }}"
            )
        }
        return true
    }

    fun clearJumpHistory() {
        jumpHistoryStack.clear()
        _state.update { it.copy(jumpHistoryOrigin = null, jumpHistoryDepth = 0) }
    }

    fun setSwipeUpToExitEnabled(enabled: Boolean) {
        _state.update { it.copy(swipeUpToExitEnabled = enabled) }
    }

    fun setAiMascotOrbEnabled(enabled: Boolean) {
        _state.update { it.copy(aiMascotOrbEnabled = enabled) }
    }

    fun alignOffsetInNewSourceText(newChapterText: String): Int {
        val cur = _state.value
        val anchor = ParagraphFingerprintMatcher.extractAnchorSnippet(cur.currentChapterText, cur.currentCharOffset)
        return ParagraphFingerprintMatcher.bestCharOffset(anchor, newChapterText) ?: cur.currentCharOffset
    }

    fun jumpToPage(pageIndex: Int) {
        val cur = _state.value
        if (pageIndex !in cur.pages.indices) return
        val offset = cur.pages[pageIndex].startOffset
        _state.update {
            it.copy(
                currentPageIndex = pageIndex,
                currentCharOffset = offset
            )
        }
        onPositionChanged(cur.currentChapterIndex, offset)
    }

    fun jumpToBookmark(bookmark: ReaderBookmarkItem) {
        jumpToChapter(bookmark.chapterIndex, bookmark.charOffset)
    }

    fun toggleBookmark() {
        val cur = _state.value
        val slice = cur.currentPageSlice
        val existing = cur.bookmarks.firstOrNull { bm ->
            bm.chapterIndex == cur.currentChapterIndex &&
                (slice == null || bm.charOffset in slice.startOffset..slice.endOffset)
        }
        if (existing != null) {
            _state.update { it.copy(bookmarks = it.bookmarks.filterNot { bm -> bm.id == existing.id }) }
        } else {
            val excerpt = slice?.plainTextPreview?.ifBlank { cur.currentChapterTitle }
                ?: cur.currentChapterTitle
            val added = ReaderBookmarkItem(
                chapterIndex = cur.currentChapterIndex,
                chapterTitle = cur.currentChapterTitle,
                charOffset = cur.currentCharOffset,
                excerpt = excerpt
            )
            _state.update { it.copy(bookmarks = listOf(added) + it.bookmarks) }
        }
    }

    fun deleteBookmark(bookmarkId: String) {
        _state.update { it.copy(bookmarks = it.bookmarks.filterNot { bm -> bm.id == bookmarkId }) }
    }

    fun handleTap(xPx: Float, yPx: Float, widthPx: Float, heightPx: Float): Boolean {
        val cur = _state.value
        val effectiveConfig = if (cur.typography.verticalWritingEnabled) {
            cur.tapZoneConfig.mirroredHorizontally
        } else {
            cur.tapZoneConfig
        }
        val action = effectiveConfig.actionAt(xPx, yPx, widthPx, heightPx)
        val forwardOrigin = InkSpreadGeometry.normalizedOrigin(xPx, yPx, widthPx, heightPx, isForward = true)
        val backwardOrigin = InkSpreadGeometry.normalizedOrigin(xPx, yPx, widthPx, heightPx, isForward = false)

        val actions = TapZoneActions(
            nextPage = { nextPage(forwardOrigin) },
            previousPage = { previousPage(backwardOrigin) },
            toggleHUD = { toggleHud() },
            toggleBookmark = { toggleBookmark() },
            toggleTheme = { toggleDayNightTheme() },
            showAICompanion = onAiCompanionRequested,
            changeBrightness = { delta ->
                _state.update { it.copy(brightnessOffset = (it.brightnessOffset + delta).coerceIn(-0.5, 0.5)) }
            }
        )
        return actions.perform(action)
    }

    fun onVolumeKey(isVolumeUp: Boolean): Boolean {
        if (!_state.value.volumeKeyTurnEnabled) return false
        if (isVolumeUp) previousPage() else nextPage()
        return true
    }

    fun onScrollChapterReachedBottom(chapterIndex: Int) {
        if (chapterIndex !in _state.value.chapters.indices) return
        markChapterFinished(chapterIndex)
    }

    fun onScrollChapterVisible(chapterIndex: Int) {
        val cur = _state.value
        if (chapterIndex !in cur.chapters.indices || chapterIndex == cur.currentChapterIndex) return
        val chapter = cur.chapters[chapterIndex]
        _state.update {
            it.copy(
                currentChapterIndex = chapterIndex,
                currentChapterTitle = chapter.title,
                currentCharOffset = 0,
                chapterComments = commentsByChapter[chapterIndex] ?: ChapterCommentsBundle.EMPTY
            )
        }
        onPositionChanged(chapterIndex, 0)
        schedulePreloadAround(chapterIndex)
    }

    private fun markChapterFinished(chapterIndex: Int) {
        val prev = _state.value.lastFinishedChapterIndex
        if (prev == null || chapterIndex > prev) {
            _state.update { it.copy(lastFinishedChapterIndex = chapterIndex) }
        }
        onChapterFinished(chapterIndex)
    }

    private fun loadChapterInternal(
        chapterIndex: Int,
        targetCharOffset: Int,
        goToLastPage: Boolean,
        recordTransition: Boolean,
        origin: NormalizedPoint,
        isForward: Boolean
    ) {
        val cur = _state.value
        val chapter = cur.chapters.getOrNull(chapterIndex) ?: return
        val generation = loadGeneration.incrementAndGet()
        activeLoadJob?.cancel()
        pendingTargetCharOffset = targetCharOffset
        pendingGoToLastPage = goToLastPage

        val cachedRaw = rawContentCache[chapterIndex] ?: chapter.content.takeIf { it.isNotEmpty() }
        if (cachedRaw != null) {
            applyLoadedChapterContent(
                chapterIndex = chapterIndex,
                chapterTitle = chapter.title,
                rawContent = cachedRaw,
                targetCharOffset = targetCharOffset,
                goToLastPage = goToLastPage,
                recordTransition = recordTransition,
                origin = origin,
                isForward = isForward,
                bannerOverride = null,
                newSourceName = null
            )
            schedulePreloadAround(chapterIndex)
            return
        }

        val loader = chapterContentLoader
        if (loader == null) {
            applyLoadedChapterContent(
                chapterIndex = chapterIndex,
                chapterTitle = chapter.title,
                rawContent = "",
                targetCharOffset = 0,
                goToLastPage = false,
                recordTransition = recordTransition,
                origin = origin,
                isForward = isForward,
                bannerOverride = null,
                newSourceName = null
            )
            return
        }

        _state.update {
            it.copy(
                previousPageText = if (recordTransition) it.currentPageText else it.previousPageText,
                previousChapterTitle = if (recordTransition) it.currentChapterTitle else it.previousChapterTitle,
                previousPageNumber = if (recordTransition) it.currentPageIndex + 1 else it.previousPageNumber,
                previousPageCount = if (recordTransition) it.totalPagesInChapter else it.previousPageCount,
                currentChapterIndex = chapterIndex,
                currentChapterTitle = chapter.title,
                currentChapterText = "",
                pages = emptyList(),
                currentPageIndex = 0,
                currentCharOffset = targetCharOffset.coerceAtLeast(0),
                chapterLoadStatus = ChapterLoadStatus.Loading,
                chapterComments = commentsByChapter[chapterIndex] ?: ChapterCommentsBundle.EMPTY,
                bilingualPairs = emptyList(),
                transitionOrigin = origin,
                transitionForward = isForward
            )
        }

        val meta = chapter.toChapterMeta()
        activeLoadJob = scope.launch {
            val primary = runCatching { loader(meta) }.getOrElse { Result.failure(it) }
            if (primary.isSuccess) {
                val loadedText = primary.getOrNull().orEmpty()
                if (loadedText.isNotEmpty()) {
                    cacheLoadedChapter(chapterIndex, loadedText)
                }
                if (loadGeneration.get() != generation || _state.value.currentChapterIndex != chapterIndex) {
                    return@launch
                }
                applyLoadedChapterContent(
                    chapterIndex = chapterIndex,
                    chapterTitle = chapter.title,
                    rawContent = loadedText,
                    targetCharOffset = targetCharOffset,
                    goToLastPage = goToLastPage,
                    recordTransition = recordTransition,
                    origin = origin,
                    isForward = isForward,
                    bannerOverride = null,
                    newSourceName = null
                )
                schedulePreloadAround(chapterIndex)
                return@launch
            }

            val fallback = onChapterLoadFailedFallback
            if (fallback != null) {
                val fallbackResult = runCatching { fallback(meta) }.getOrElse { Result.failure(it) }
                if (fallbackResult.isSuccess) {
                    val (newSourceName, fallbackText) = fallbackResult.getOrThrow()
                    if (fallbackText.isNotEmpty()) {
                        cacheLoadedChapter(chapterIndex, fallbackText)
                    }
                    if (loadGeneration.get() != generation || _state.value.currentChapterIndex != chapterIndex) {
                        return@launch
                    }
                    applyLoadedChapterContent(
                        chapterIndex = chapterIndex,
                        chapterTitle = chapter.title,
                        rawContent = fallbackText,
                        targetCharOffset = targetCharOffset,
                        goToLastPage = goToLastPage,
                        recordTransition = recordTransition,
                        origin = origin,
                        isForward = isForward,
                        bannerOverride = "已静默换源至「$newSourceName」",
                        newSourceName = newSourceName
                    )
                    schedulePreloadAround(chapterIndex)
                    return@launch
                }
            }

            if (loadGeneration.get() != generation || _state.value.currentChapterIndex != chapterIndex) {
                return@launch
            }
            val errMsg = primary.exceptionOrNull()?.message?.takeIf { it.isNotBlank() } ?: "章节加载失败，请重试或换源"
            _state.update {
                it.copy(chapterLoadStatus = ChapterLoadStatus.Error(errMsg))
            }
        }
    }

    private fun applyLoadedChapterContent(
        chapterIndex: Int,
        chapterTitle: String,
        rawContent: String,
        targetCharOffset: Int,
        goToLastPage: Boolean,
        recordTransition: Boolean,
        origin: NormalizedPoint,
        isForward: Boolean,
        bannerOverride: String?,
        newSourceName: String?
    ) {
        val cur = _state.value
        val prepared = prepareChapter(chapterTitle, rawContent, cur)
        val cleanText = prepared.text.ifEmpty { rawContent }
        val pages = paginateCurrentText(cleanText, cur.viewportWidthDp, cur.viewportHeightDp, cur.typography)
        val pageIdx = when {
            pages.isEmpty() -> 0
            goToLastPage -> pages.lastIndex
            else -> TextPaginator.pageIndex(targetCharOffset, pages)
        }
        val resolvedOffset = when {
            pages.isEmpty() -> 0
            goToLastPage -> pages[pageIdx].startOffset
            else -> targetCharOffset.coerceIn(0, (cleanText.length - 1).coerceAtLeast(0))
        }

        _state.update {
            it.copy(
                previousPageText = if (recordTransition && it.currentChapterIndex != chapterIndex) it.currentPageText else it.previousPageText,
                previousChapterTitle = if (recordTransition && it.currentChapterIndex != chapterIndex) it.currentChapterTitle else it.previousChapterTitle,
                previousPageNumber = if (recordTransition && it.currentChapterIndex != chapterIndex) it.currentPageIndex + 1 else it.previousPageNumber,
                previousPageCount = if (recordTransition && it.currentChapterIndex != chapterIndex) it.totalPagesInChapter else it.previousPageCount,
                currentChapterIndex = chapterIndex,
                currentChapterTitle = chapterTitle,
                currentChapterText = cleanText,
                pages = pages,
                currentPageIndex = pageIdx,
                currentCharOffset = resolvedOffset,
                chapterLoadStatus = ChapterLoadStatus.Idle,
                activeHighlightSpans = prepared.highlightSpans,
                chapterComments = commentsByChapter[chapterIndex] ?: ChapterCommentsBundle.EMPTY,
                bilingualPairs = emptyList(),
                activeSourceName = newSourceName ?: it.activeSourceName,
                statusBannerMessage = bannerOverride ?: it.statusBannerMessage,
                pageTransitionVersion = if (recordTransition) it.pageTransitionVersion + 1L else it.pageTransitionVersion,
                transitionOrigin = origin,
                transitionForward = isForward
            )
        }
        onPositionChanged(chapterIndex, resolvedOffset)
    }

    private fun schedulePreloadAround(chapterIndex: Int) {
        val loader = chapterContentLoader ?: return
        val cur = _state.value
        val preloadCount = clampedChapterPreloadCount(cur.chapterPreloadCount)
        val startIdx = chapterIndex + 1
        val endIdx = minOf(cur.chapters.lastIndex, chapterIndex + preloadCount)
        if (startIdx > endIdx) return

        val snapshotChapters = cur.chapters
        val generation = loadGeneration.get()
        activePreloadJob?.cancel()
        activePreloadJob = scope.launch {
            for (idx in startIdx..endIdx) {
                if (loadGeneration.get() != generation) return@launch
                if (rawContentCache.containsKey(idx)) continue
                val targetChapter = snapshotChapters.getOrNull(idx) ?: continue
                if (targetChapter.content.isNotEmpty()) {
                    rawContentCache[idx] = targetChapter.content
                    continue
                }
                val loaded = runCatching { loader(targetChapter.toChapterMeta()) }
                    .getOrNull()
                    ?.getOrNull()
                if (!loaded.isNullOrEmpty() && loadGeneration.get() == generation) {
                    cacheLoadedChapter(idx, loaded)
                }
            }
        }
    }

    private fun cacheLoadedChapter(chapterIndex: Int, content: String) {
        rawContentCache[chapterIndex] = content
        onChapterContentCached(chapterIndex, content)
        _state.update { current ->
            if (chapterIndex !in current.chapters.indices) return@update current
            val updatedChapters = current.chapters.toMutableList()
            val existing = updatedChapters[chapterIndex]
            if (!existing.isCached || existing.content != content) {
                updatedChapters[chapterIndex] = existing.copy(content = content, isCached = true)
            }
            current.copy(chapters = updatedChapters)
        }
    }

    private fun prepareChapter(
        chapterTitle: String,
        rawContent: String,
        state: ReaderUiState
    ) = TextPaginator.prepareChapterContent(
        chapterTitle = chapterTitle,
        rawContent = rawContent,
        bookTitle = state.bookTitle,
        replaceRules = state.replaceRules.map { it.toSnapshot() },
        highlightRules = state.highlightRules.map { it.toDomain() }
    )

    private fun paginateCurrentText(
        text: String,
        widthDp: Float,
        heightDp: Float,
        typography: ReaderTypographyConfig
    ): List<PageSlice> {
        if (text.isEmpty()) return emptyList()
        return TextPaginator.paginate(
            text = text,
            pageWidth = widthDp,
            pageHeight = heightDp,
            config = typography,
            measurer = measurer
        )
    }

    companion object {
        const val MIN_PRELOAD_COUNT = 1
        const val MAX_PRELOAD_COUNT = 5
        const val DEFAULT_PRELOAD_COUNT = 2

        fun clampedChapterPreloadCount(raw: Int): Int =
            raw.coerceIn(MIN_PRELOAD_COUNT, MAX_PRELOAD_COUNT)

        fun normalizeTitleForSwitch(raw: String): String {
            val (kicker, main) = ChapterTitleThemeConfig.splitHeading(raw)
            val combined = (kicker ?: "") + main
            return combined.filterNot { it.isWhitespace() }.lowercase()
        }

        fun findMatchingChapterIndex(
            targetTitle: String,
            fallbackIndex: Int,
            chapters: List<ReaderChapterItem>
        ): Int {
            if (chapters.isEmpty()) return 0
            val normalizedTarget = normalizeTitleForSwitch(targetTitle)
            if (normalizedTarget.isNotEmpty()) {
                val exactIdx = chapters.indexOfFirst { normalizeTitleForSwitch(it.title) == normalizedTarget }
                if (exactIdx >= 0) return exactIdx
                val (_, targetMain) = ChapterTitleThemeConfig.splitHeading(targetTitle)
                val normalizedMain = targetMain.filterNot { it.isWhitespace() }.lowercase()
                if (normalizedMain.length >= 2) {
                    val mainIdx = chapters.indexOfFirst { ch ->
                        val (_, main) = ChapterTitleThemeConfig.splitHeading(ch.title)
                        main.filterNot { it.isWhitespace() }.lowercase() == normalizedMain
                    }
                    if (mainIdx >= 0) return mainIdx
                }
            }
            return fallbackIndex.coerceIn(0, chapters.lastIndex)
        }
    }
}
