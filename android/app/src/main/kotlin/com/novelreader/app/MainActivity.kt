package com.novelreader.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.glance.appwidget.updateAll
import com.novelreader.app.core.model.BookCollectionEntity
import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookProgressLogic
import com.novelreader.app.core.model.BookReadingStatus
import com.novelreader.app.core.model.BookSourceEntity
import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.model.BookshelfHealthChecker
import com.novelreader.app.core.model.BookshelfHealthIssueKind
import com.novelreader.app.core.model.ChapterEntity
import com.novelreader.app.core.model.ChapterMeta
import com.novelreader.app.core.providers.AiChapterContextSlice
import com.novelreader.app.core.providers.AiChatMessage
import com.novelreader.app.core.providers.AiChatRole
import com.novelreader.app.core.providers.AiReadingContext
import com.novelreader.app.core.providers.AiStreamEvent
import com.novelreader.app.core.providers.BilingualTargetLanguage
import com.novelreader.app.core.providers.BookDescriptor
import com.novelreader.app.core.providers.CustomAPIConfig
import com.novelreader.app.core.providers.CustomAPIProvider
import com.novelreader.app.core.providers.DebugTraceStep
import com.novelreader.app.core.providers.DiagnosticLogCategory
import com.novelreader.app.core.providers.DiagnosticLogLevel
import com.novelreader.app.core.providers.LegadoBookSource
import com.novelreader.app.core.providers.LocalLibraryBookSearchSource
import com.novelreader.app.core.providers.LocalLibrarySearchService
import com.novelreader.app.core.providers.MonthlyReportCalculator
import com.novelreader.app.core.providers.OfflineDownloadKind
import com.novelreader.app.core.providers.OfflineDownloadState
import com.novelreader.app.core.providers.OfflineDownloadTask
import com.novelreader.app.core.providers.RadarBookJob
import com.novelreader.app.core.providers.RadarEntryState
import com.novelreader.app.core.providers.SearchBookResult
import com.novelreader.app.core.providers.SilentFailoverDecision
import com.novelreader.app.core.providers.SilentFailoverPolicy
import com.novelreader.app.core.providers.SilentSourceFailoverEngine
import com.novelreader.app.core.reader.media.ShortDramaEpisode
import com.novelreader.app.core.reader.media.ShortDramaPlaybackController
import com.novelreader.app.core.reader.tts.TtsEngineKind
import com.novelreader.app.core.sync.NotesAndVocabularyExporter
import com.novelreader.app.core.sync.ObsidianExportOptions
import com.novelreader.app.core.sync.ReadingWidgetSnapshot
import com.novelreader.app.core.sync.VocabularyExportItem
import com.novelreader.app.core.theme.JournalWidgetCodec
import com.novelreader.app.core.theme.JournalWidgetDefinition
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.theme.ProvideAppSkinPalette
import com.novelreader.app.core.theme.ThemeColorUtils
import com.novelreader.app.core.uiglass.AdaptiveGlassNavigationScaffold
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockOwnerTab
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import com.novelreader.app.core.uiglass.RootTab
import com.novelreader.app.feature.bookshelf.BookCollectionUi
import com.novelreader.app.feature.bookshelf.BookCollectionUiState
import com.novelreader.app.feature.bookshelf.BookshelfHealthIssueUi
import com.novelreader.app.feature.bookshelf.BookshelfHealthSeverity
import com.novelreader.app.feature.bookshelf.BookshelfHealthUiState
import com.novelreader.app.feature.bookshelf.BookshelfRadarUiState
import com.novelreader.app.feature.bookshelf.BookshelfScreen
import com.novelreader.app.feature.bookshelf.FattenGoalBookUi
import com.novelreader.app.feature.bookshelf.FattenGoalUiState
import com.novelreader.app.feature.bookshelf.OfflineDownloadCenterUiState
import com.novelreader.app.feature.bookshelf.OfflineDownloadTaskStatus
import com.novelreader.app.feature.bookshelf.OfflineDownloadTaskUi
import com.novelreader.app.feature.discover.AggregatedSearchStateHolder
import com.novelreader.app.feature.discover.BookDetailScreen
import com.novelreader.app.feature.discover.DiscoverScreen
import com.novelreader.app.feature.discover.DiscoverSourceSummary
import com.novelreader.app.feature.discover.LocalLibraryHitUi
import com.novelreader.app.feature.discover.LocalLibrarySearchStateHolder
import com.novelreader.app.feature.discover.SearchOverlayMode
import com.novelreader.app.feature.discover.SearchOverlayScreen
import com.novelreader.app.feature.journal.DailyQuote
import com.novelreader.app.feature.journal.JournalScreen
import com.novelreader.app.feature.journal.JournalStatsCalculator
import com.novelreader.app.feature.journal.VocabularyItemUi
import com.novelreader.app.feature.reader.AiCompanionStreamDelta
import com.novelreader.app.feature.reader.AlternateSourceOption
import com.novelreader.app.feature.reader.AudiobookPlayerScreen
import com.novelreader.app.feature.reader.BilingualPair
import com.novelreader.app.feature.reader.MangaReaderScreen
import com.novelreader.app.feature.reader.PdfReaderScreen
import com.novelreader.app.feature.reader.ReaderChapterItem
import com.novelreader.app.feature.reader.ReaderController
import com.novelreader.app.feature.reader.ReaderScreen
import com.novelreader.app.feature.reader.ShortDramaPlayerScreen
import com.novelreader.app.feature.settings.AiSourceDiagnosticUiReport
import com.novelreader.app.feature.settings.BookSourceHealthStatus
import com.novelreader.app.feature.settings.DiagnosticLogCategoryUi
import com.novelreader.app.feature.settings.DiagnosticLogEntryUi
import com.novelreader.app.feature.settings.DiagnosticLogLevelUi
import com.novelreader.app.feature.settings.RuleDebugStage
import com.novelreader.app.feature.settings.RuleDebugStepStatus
import com.novelreader.app.feature.settings.RuleDebugStepUi
import com.novelreader.app.feature.settings.SettingsScreen
import com.novelreader.app.feature.settings.TtsEngineOption
import com.novelreader.app.widget.DailyQuoteGlanceWidget
import com.novelreader.app.widget.RecentReadingGlanceWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

class MainActivity : FragmentActivity() {

    private var pendingDeepLink by mutableStateOf<GuanyeDeepLink?>(null)
    private var pendingIncomingUri by mutableStateOf<Uri?>(null)
    private var activeReaderController: ReaderController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureIntent(intent)

        val app = application as GuanyeApp
        app.appLockController.applyWindowSecureFlag(window)

        setContent {
            GuanyeRootScreen(
                activity = this,
                app = app,
                pendingDeepLink = pendingDeepLink,
                onConsumeDeepLink = { pendingDeepLink = null },
                pendingIncomingUri = pendingIncomingUri,
                onConsumeIncomingUri = { pendingIncomingUri = null },
                onActiveReaderControllerChanged = { activeReaderController = it }
            )
        }
    }

    override fun onStart() {
        super.onStart()
        val app = application as GuanyeApp
        app.appLockController.onReturnForeground()
        app.appLockController.applyWindowSecureFlag(window)
    }

    override fun onStop() {
        val app = application as GuanyeApp
        app.appLockController.onEnterBackground()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureIntent(intent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val controller = activeReaderController
        if (controller != null &&
            (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                controller.onVolumeKey(isVolumeUp = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun captureIntent(intent: Intent?) {
        if (intent == null) return
        val data = intent.data
        val parsedDeepLink = GuanyeDeepLink.parse(data)
        if (parsedDeepLink != null) {
            pendingDeepLink = parsedDeepLink
            return
        }
        when (intent.action) {
            Intent.ACTION_VIEW -> if (data != null) pendingIncomingUri = data
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val streamUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (streamUri != null) {
                    pendingIncomingUri = streamUri
                } else {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    val sharedLink = GuanyeDeepLink.parse(sharedText)
                    if (sharedLink != null) pendingDeepLink = sharedLink
                }
            }
        }
    }
}

private sealed interface ActiveMediaSession {
    data class TextReader(
        val book: BookEntity,
        val chapters: List<ReaderChapterItem>,
        val initialChapterIndex: Int = book.currentChapterIndex,
        val initialCharOffset: Int = book.currentCharOffset
    ) : ActiveMediaSession

    data class MangaReader(
        val book: BookEntity,
        val pageModels: List<Any>
    ) : ActiveMediaSession

    data class PdfReader(
        val book: BookEntity,
        val pdfFile: File?
    ) : ActiveMediaSession

    data class AudiobookPlayer(
        val book: BookEntity,
        val chapters: List<ReaderChapterItem>
    ) : ActiveMediaSession

    data class ShortDramaPlayer(
        val book: BookEntity,
        val controller: ShortDramaPlaybackController
    ) : ActiveMediaSession
}

private data class ActiveBookDetailSession(
    val primary: SearchBookResult,
    val alternates: List<SearchBookResult>,
    val chapters: List<ChapterMeta> = emptyList(),
    val isLoadingToc: Boolean = true,
    val errorMessage: String? = null
)

@Composable
private fun GuanyeRootScreen(
    activity: FragmentActivity,
    app: GuanyeApp,
    pendingDeepLink: GuanyeDeepLink?,
    onConsumeDeepLink: () -> Unit,
    pendingIncomingUri: Uri?,
    onConsumeIncomingUri: () -> Unit,
    onActiveReaderControllerChanged: (ReaderController?) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val themeState by app.themeStudioStateHolder.uiState.collectAsState()
    val systemIsDark = isSystemInDarkTheme()
    val palette = remember(themeState, systemIsDark) {
        themeState.resolvePalette(systemIsDark = systemIsDark)
    }

    val lockState by app.appLockController.state.collectAsState()
    val books by app.database.bookDao().observeBookshelf().collectAsState(initial = emptyList())
    val bookSources by app.database.bookSourceDao().observeAll().collectAsState(initial = emptyList())
    val readingSessions by app.database.readingSessionDao().observeAll().collectAsState(initial = emptyList())
    val replaceRules by app.database.ruleDao().observeReplaceRules().collectAsState(initial = emptyList())
    val highlightRules by app.database.ruleDao().observeHighlightRules().collectAsState(initial = emptyList())
    val allNotes by app.database.bookmarkDao().observeAllNotes().collectAsState(initial = emptyList())
    val vocabularyEntities by app.database.vocabularyDao().observeAll().collectAsState(initial = emptyList())
    val bookCollections by app.database.bookCollectionDao().observeAll().collectAsState(initial = emptyList())
    val diagnosticLogEntries by app.diagnosticLogStore.entries.collectAsState()

    val vocabularyUiItems = remember(vocabularyEntities) {
        vocabularyEntities.map { v ->
            VocabularyItemUi(
                id = v.id,
                word = v.word,
                phonetic = v.phonetic,
                definition = v.definition,
                contextSentence = v.contextSentence,
                bookTitle = v.bookTitle,
                masteryLevel = v.masteryLevel,
                createdAt = v.createdAt
            )
        }
    }

    val diagnosticLogUiItems = remember(diagnosticLogEntries) {
        val formatter = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
        diagnosticLogEntries.map { entry ->
            DiagnosticLogEntryUi(
                id = entry.id,
                timestampText = formatter.format(Instant.ofEpochMilli(entry.timestampMs)),
                category = when (entry.category) {
                    DiagnosticLogCategory.SYNC -> DiagnosticLogCategoryUi.SYNC
                    DiagnosticLogCategory.PROVIDER -> DiagnosticLogCategoryUi.PROVIDER
                    DiagnosticLogCategory.READER -> DiagnosticLogCategoryUi.READER
                    DiagnosticLogCategory.THEME -> DiagnosticLogCategoryUi.THEME
                    DiagnosticLogCategory.AI -> DiagnosticLogCategoryUi.AI
                    DiagnosticLogCategory.SYSTEM -> DiagnosticLogCategoryUi.SYSTEM
                },
                level = when (entry.level) {
                    DiagnosticLogLevel.INFO -> DiagnosticLogLevelUi.INFO
                    DiagnosticLogLevel.WARN -> DiagnosticLogLevelUi.WARN
                    DiagnosticLogLevel.ERROR -> DiagnosticLogLevelUi.ERROR
                },
                message = entry.message
            )
        }
    }

    val fattenGoalUiState = remember(books) {
        val fattening = books
            .filter { it.isInBookshelf && it.readingStatus == BookReadingStatus.FATTENING }
            .map { b ->
                FattenGoalBookUi(
                    bookId = b.id,
                    bookTitle = b.title,
                    unreadChapters = b.unreadChapterCount,
                    targetChapters = b.resolvedFattenTarget
                )
            }
            .sortedByDescending { it.isReady }
        FattenGoalUiState(books = fattening)
    }

    val collectionUiState = remember(bookCollections) {
        BookCollectionUiState(
            collections = bookCollections.map { col ->
                BookCollectionUi(
                    id = col.id,
                    name = col.name,
                    bookIds = col.bookIds.toSet()
                )
            }
        )
    }

    var healthUiState by remember { mutableStateOf(BookshelfHealthUiState()) }
    var importedWidgets by remember { mutableStateOf<List<JournalWidgetDefinition>>(emptyList()) }

    val radarBatch by app.updateRadarService.state.collectAsState()
    val downloadSnapshot by app.offlineDownloadManager.snapshot.collectAsState()
    val wifiTransferState by app.wifiTransferStateHolder.uiState.collectAsState()

    var radarCollapsed by remember { mutableStateOf(false) }
    var radarDismissed by remember { mutableStateOf(false) }

    val radarUiState = remember(radarBatch, radarCollapsed, radarDismissed) {
        val total = radarBatch.entries.size
        val newlyUpdated = radarBatch.entries.count {
            (it.state as? RadarEntryState.Succeeded)?.addedCount?.let { n -> n > 0 } == true
        }
        val msg = when {
            radarDismissed && !radarBatch.isRunning -> null
            radarBatch.isRunning -> "追更雷达扫描中（3 路并发 · 单书限时 30s）"
            total > 0 && newlyUpdated > 0 -> "追更完成：发现 $newlyUpdated 本更新（+${radarBatch.totalNewChapters} 章）"
            total > 0 -> "追更完成：暂无新章节"
            else -> null
        }
        BookshelfRadarUiState(
            isRunning = radarBatch.isRunning,
            totalCount = total,
            activeCount = radarBatch.activeCount,
            succeededCount = radarBatch.succeededCount,
            failedCount = radarBatch.failedCount,
            cancelledCount = radarBatch.cancelledCount,
            newlyUpdatedBookCount = newlyUpdated,
            autoPrecacheLatestChapter = radarBatch.autoPrecacheLatestChapter,
            isCollapsed = radarCollapsed,
            lastMessage = msg
        )
    }

    val downloadCenterUiState = remember(downloadSnapshot) {
        val grouped = downloadSnapshot.tasks.groupBy { it.bookId }
        OfflineDownloadCenterUiState(
            tasks = grouped.entries.map { (bookId, list) ->
                val completed = list.count { it.state is OfflineDownloadState.Succeeded }
                val running = list.any { it.state is OfflineDownloadState.Running }
                val paused = list.any { it.state is OfflineDownloadState.Paused }
                val failed = list.firstOrNull { it.state is OfflineDownloadState.Failed }
                val status = when {
                    running -> OfflineDownloadTaskStatus.RUNNING
                    paused -> OfflineDownloadTaskStatus.PAUSED
                    completed == list.size && list.isNotEmpty() -> OfflineDownloadTaskStatus.COMPLETED
                    failed != null -> OfflineDownloadTaskStatus.FAILED
                    else -> OfflineDownloadTaskStatus.QUEUED
                }
                OfflineDownloadTaskUi(
                    id = bookId,
                    bookId = bookId,
                    bookTitle = list.first().bookTitle,
                    completedChapters = completed,
                    totalChapters = list.size,
                    status = status,
                    errorMessage = (failed?.state as? OfflineDownloadState.Failed)?.reason
                )
            }
        )
    }

    // Publish live progress notifications, dynamic launcher shortcuts, and Glance widget snapshot
    LaunchedEffect(radarBatch) {
        if (radarBatch.entries.isNotEmpty()) {
            val completed = radarBatch.succeededCount + radarBatch.failedCount + radarBatch.cancelledCount
            val updated = radarBatch.entries.count {
                (it.state as? RadarEntryState.Succeeded)?.addedCount?.let { n -> n > 0 } == true
            }
            app.liveNotificationManager.updateRadarProgress(
                completed = completed,
                total = radarBatch.entries.size,
                newlyUpdated = updated,
                isRunning = radarBatch.isRunning
            )
        }
    }

    LaunchedEffect(downloadCenterUiState.tasks) {
        val runningTask = downloadCenterUiState.tasks.firstOrNull {
            it.status == OfflineDownloadTaskStatus.RUNNING
        }
        if (runningTask != null) {
            app.liveNotificationManager.updateDownloadProgress(
                bookTitle = runningTask.bookTitle,
                completed = runningTask.completedChapters,
                total = runningTask.totalChapters,
                isRunning = true
            )
        }
    }

    LaunchedEffect(books, readingSessions, palette) {
        withContext(Dispatchers.IO) {
            app.liveNotificationManager.publishRecentBookShortcuts(books)
            val recentBook = books.maxByOrNull { it.lastReadAt }
            val todayKey = JournalStatsCalculator.todayKey()
            val heatmap = MonthlyReportCalculator.computeHeatmap(readingSessions)
            val todayMinutes = heatmap[todayKey] ?: 0
            val streakDays = MonthlyReportCalculator.computeCurrentStreakDays(heatmap.keys, todayKey)
            val snapshot = ReadingWidgetSnapshot(
                recentBookId = recentBook?.id,
                recentBookTitle = recentBook?.title.orEmpty(),
                recentBookAuthor = recentBook?.author.orEmpty(),
                recentBookChapterTitle = if (recentBook != null) {
                    "第 ${recentBook.currentChapterIndex + 1} 章"
                } else {
                    ""
                },
                recentBookProgress = recentBook?.shelfReadingProgress ?: 0.0,
                dailyQuoteText = DailyQuote.DEFAULT.text,
                dailyQuoteSource = DailyQuote.DEFAULT.source,
                todayReadingMinutes = todayMinutes,
                dailyGoalMinutes = 30,
                streakDays = streakDays,
                paletteCanvasHex = ThemeColorUtils.toHexString(palette.canvasTop),
                paletteCardHex = ThemeColorUtils.toHexString(palette.cardSurface),
                paletteInkHex = ThemeColorUtils.toHexString(palette.inkPrimary),
                paletteAccentHex = ThemeColorUtils.toHexString(palette.accent),
                updatedAtEpochMs = System.currentTimeMillis()
            )
            app.widgetSnapshotStore.save(snapshot)
            runCatching { DailyQuoteGlanceWidget().updateAll(context) }
            runCatching { RecentReadingGlanceWidget().updateAll(context) }
        }
    }

    val decodedSourcesByUrl = remember(bookSources) {
        bookSources.mapNotNull { entity ->
            app.decodeLegadoSource(entity)?.let { entity.sourceURL to it }
        }.toMap()
    }

    val discoverSources = remember(bookSources, decodedSourcesByUrl) {
        bookSources.map { src ->
            DiscoverSourceSummary(
                id = src.sourceURL,
                name = src.name,
                group = src.groupName.ifBlank { "默认分组" },
                enabled = src.enabled,
                exploreCategories = decodedSourcesByUrl[src.sourceURL]?.parsedExploreCategories.orEmpty()
            )
        }
    }

    val sourceHealthByUrl = remember(bookSources) {
        bookSources.associate { src ->
            val health = when {
                app.sourceCircuitBreaker.isCircuitOpen(src.sourceURL) -> BookSourceHealthStatus.CIRCUIT_OPEN
                app.sourceCircuitBreaker.failureCount(src.sourceURL) > 0 -> BookSourceHealthStatus.DEGRADED
                else -> BookSourceHealthStatus.HEALTHY
            }
            src.sourceURL to health
        }
    }

    var selectedTab by remember { mutableStateOf(RootTab.BOOKSHELF) }
    var lastPrimaryTab by remember { mutableStateOf(RootTab.BOOKSHELF) }
    var visitedTabs by remember { mutableStateOf(setOf(RootTab.BOOKSHELF)) }
    var searchFocusToken by remember { mutableIntStateOf(0) }
    var searchInitialQuery by remember { mutableStateOf("") }
    var searchInitialMode by remember { mutableStateOf(SearchOverlayMode.ONLINE_AGGREGATE) }

    val activeDockTab = if (selectedTab == RootTab.SEARCH) lastPrimaryTab else selectedTab
    val dockVisibility = remember { DockVisibilityStore() }

    fun selectTab(tab: RootTab) {
        if (tab != RootTab.SEARCH) {
            lastPrimaryTab = tab
        } else {
            searchFocusToken += 1
        }
        visitedTabs = visitedTabs + tab
        selectedTab = tab
        dockVisibility.resetScroll()
    }

    val journalMiniStats = remember(readingSessions) {
        val today = LocalDate.now()
        val todayKey = JournalStatsCalculator.todayKey()
        val heatmap = MonthlyReportCalculator.computeHeatmap(readingSessions)
        val todayMinutes = heatmap[todayKey] ?: 0
        val streak = MonthlyReportCalculator.computeCurrentStreakDays(heatmap.keys, todayKey)
        val last7 = (6 downTo 0).map { daysAgo ->
            heatmap[today.minusDays(daysAgo.toLong()).toString()] ?: 0
        }
        Triple(todayMinutes, streak, last7)
    }
    var exploreBooks by remember { mutableStateOf<List<SearchBookResult>>(emptyList()) }
    var isLoadingExplore by remember { mutableStateOf(false) }
    var exploreError by remember { mutableStateOf<String?>(null) }
    var bookDetailSession by remember { mutableStateOf<ActiveBookDetailSession?>(null) }
    var mediaSession by remember { mutableStateOf<ActiveMediaSession?>(null) }
    var pendingBackupPassword by remember { mutableStateOf<String?>(null) }
    var pendingTextExportContent by remember { mutableStateOf<String?>(null) }

    val aggregatedSearchHolder = remember { AggregatedSearchStateHolder() }
    val aggregatedSearchState by aggregatedSearchHolder.uiState.collectAsState()
    val localSearchHolder = remember { LocalLibrarySearchStateHolder() }
    val localSearchState by localSearchHolder.uiState.collectAsState()

    SideEffect {
        val window = activity.window
        val insetsController = WindowCompat.getInsetsController(window, view)
        insetsController.isAppearanceLightStatusBars = !palette.isDarkAppearance
        insetsController.isAppearanceLightNavigationBars = !palette.isDarkAppearance
        app.appLockController.applyWindowSecureFlag(window)
    }

    fun closeMediaSession() {
        mediaSession = null
        onActiveReaderControllerChanged(null)
    }

    fun openAudiobookForBook(book: BookEntity, startChapterIndex: Int = book.currentChapterIndex) {
        scope.launch {
            val loadedChapters = app.localBookImporter.loadReaderChapters(book)
            val chapters = if (loadedChapters.isNotEmpty()) {
                loadedChapters
            } else {
                listOf(ReaderChapterItem(index = 0, title = book.title, content = book.intro, isCached = true))
            }
            val targetIdx = startChapterIndex.coerceIn(0, chapters.lastIndex)
            val target = chapters[targetIdx]
            app.ttsPlaybackController.loadChapter(
                bookId = book.id,
                bookTitle = book.title,
                chapterIndex = target.index,
                chapterTitle = target.title,
                chapterContent = target.content.ifBlank { target.title },
                autoPlay = false
            )
            mediaSession = ActiveMediaSession.AudiobookPlayer(book = book, chapters = chapters)
        }
    }

    fun openBookByMediaType(
        book: BookEntity,
        overrideChapterIndex: Int? = null,
        overrideCharOffset: Int? = null
    ) {
        scope.launch {
            when (book.sourceType) {
                BookSourceType.LOCAL_CBZ, BookSourceType.LEGADO_MANGA -> {
                    val pages = app.localBookImporter.loadMangaPageModels(book)
                    mediaSession = ActiveMediaSession.MangaReader(book = book, pageModels = pages)
                }

                BookSourceType.LOCAL_PDF -> {
                    mediaSession = ActiveMediaSession.PdfReader(
                        book = book,
                        pdfFile = app.localBookImporter.localPdfFile(book)
                    )
                }

                BookSourceType.LOCAL_AUDIO, BookSourceType.LEGADO_AUDIO -> {
                    openAudiobookForBook(book, overrideChapterIndex ?: book.currentChapterIndex)
                }

                BookSourceType.LEGADO_VIDEO -> {
                    val chapters = withContext(Dispatchers.IO) {
                        app.database.chapterDao().getChaptersForBook(book.id)
                    }
                    val episodes = chapters.map { ch ->
                        ShortDramaEpisode(index = ch.index, title = ch.title, videoUrl = ch.url)
                    }
                    val controller = ShortDramaPlaybackController(
                        bookId = book.id,
                        seriesTitle = book.title,
                        episodes = episodes,
                        initialEpisodeIndex = (overrideChapterIndex ?: book.currentChapterIndex).coerceAtLeast(0)
                    )
                    mediaSession = ActiveMediaSession.ShortDramaPlayer(book = book, controller = controller)
                }

                else -> {
                    val loadedChapters = app.localBookImporter.loadReaderChapters(book)
                    val effectiveChapters = if (loadedChapters.isNotEmpty()) {
                        loadedChapters
                    } else {
                        listOf(ReaderChapterItem(index = 0, title = book.title, content = "", isCached = false))
                    }
                    mediaSession = ActiveMediaSession.TextReader(
                        book = book,
                        chapters = effectiveChapters,
                        initialChapterIndex = overrideChapterIndex ?: book.currentChapterIndex,
                        initialCharOffset = overrideCharOffset ?: book.currentCharOffset
                    )
                }
            }
        }
    }

    fun loadBookDetailToc(result: SearchBookResult, alternates: List<SearchBookResult>) {
        bookDetailSession = ActiveBookDetailSession(
            primary = result,
            alternates = alternates,
            isLoadingToc = true
        )
        scope.launch {
            runCatching {
                val decoded = decodedSourcesByUrl[result.sourceIdentifier]
                    ?: throw IllegalStateException("书源未找到：${result.sourceName}")
                val provider = app.createLegadoProvider(decoded)
                val descriptor = BookDescriptor(
                    id = result.id,
                    title = result.title,
                    sourceType = result.sourceType,
                    sourceIdentifier = result.sourceIdentifier,
                    bookUrl = result.bookUrl,
                    tocUrl = result.tocUrl
                )
                provider.fetchChapters(descriptor)
            }.onSuccess { toc ->
                bookDetailSession = bookDetailSession?.copy(
                    chapters = toc,
                    isLoadingToc = false,
                    errorMessage = null
                )
            }.onFailure { err ->
                bookDetailSession = bookDetailSession?.copy(
                    chapters = emptyList(),
                    isLoadingToc = false,
                    errorMessage = err.message ?: "目录加载失败"
                )
            }
        }
    }

    suspend fun persistOnlineBook(
        result: SearchBookResult,
        chapters: List<ChapterMeta>,
        initialChapterIndex: Int = 0
    ): BookEntity = withContext(Dispatchers.IO) {
        val existing = books.firstOrNull {
            it.sourceIdentifier == result.sourceIdentifier && it.bookURL == result.bookUrl
        }
        val bookId = existing?.id ?: UUID.randomUUID().toString()
        val entity = (existing ?: BookEntity(
            id = bookId,
            title = result.title,
            author = result.author.ifBlank { "未知作者" },
            intro = result.intro,
            sourceTypeRaw = result.sourceType.rawValue,
            sourceIdentifier = result.sourceIdentifier,
            bookURL = result.bookUrl,
            tocURL = result.tocUrl,
            coverRemoteURL = result.coverUrl,
            currentChapterIndex = initialChapterIndex,
            totalChapters = chapters.size
        )).copy(
            totalChapters = chapters.size,
            currentChapterIndex = initialChapterIndex
        )
        app.database.bookDao().upsert(entity)
        if (chapters.isNotEmpty()) {
            app.database.chapterDao().deleteForBook(bookId)
            app.database.chapterDao().upsertAll(
                chapters.map { meta ->
                    ChapterEntity(
                        bookId = bookId,
                        index = meta.index,
                        title = meta.title,
                        url = meta.url
                    )
                }
            )
        }
        entity
    }

    fun startUpdateRadar() {
        scope.launch(Dispatchers.IO) {
            radarDismissed = false
            radarCollapsed = false
            val jobs = books.mapNotNull { book ->
                if (!book.isOnlineNovel || book.autoUpdateDisabled) return@mapNotNull null
                val provider = app.resolveProviderForBook(book) ?: return@mapNotNull null
                RadarBookJob(
                    book = book,
                    existingChapters = app.database.chapterDao().getChaptersForBook(book.id),
                    provider = provider,
                    bookmarks = app.database.bookmarkDao().getForBook(book.id),
                    notes = app.database.bookmarkDao().getNotesForBook(book.id)
                )
            }
            if (jobs.isEmpty()) return@launch
            app.diagnosticLogStore.info(DiagnosticLogCategory.PROVIDER, "追更雷达启动：共 ${jobs.size} 本在线书")
            app.updateRadarService.runCheck(
                jobs = jobs,
                onCommitMerge = { mergeResult ->
                    app.database.applyDirectoryMerge(mergeResult)
                }
            )
        }
    }

    fun runHealthCheck() {
        scope.launch {
            healthUiState = healthUiState.copy(isScanning = true)
            val report = withContext(Dispatchers.IO) {
                val chapterCounts = books.associate { b ->
                    b.id to app.database.chapterDao().getChaptersForBook(b.id).size
                }
                val sourcesMap = bookSources.associateBy { it.sourceURL }
                BookshelfHealthChecker.audit(
                    books = books,
                    chapterCountsByBookId = chapterCounts,
                    sourcesByUrl = sourcesMap,
                    localFileExists = { b ->
                        when (b.sourceType) {
                            BookSourceType.LOCAL_TXT -> app.localBookImporter.localTxtFile(b) != null
                            BookSourceType.LOCAL_PDF -> app.localBookImporter.localPdfFile(b) != null
                            else -> true
                        }
                    }
                )
            }
            val uiIssues = report.issues.map { issue ->
                BookshelfHealthIssueUi(
                    id = issue.id,
                    bookId = issue.bookId,
                    bookTitle = issue.bookTitle,
                    severity = when (issue.kind) {
                        BookshelfHealthIssueKind.MISSING_LOCAL_FILE -> BookshelfHealthSeverity.ERROR
                        BookshelfHealthIssueKind.UNHEALTHY_SOURCE,
                        BookshelfHealthIssueKind.EMPTY_CHAPTERS -> BookshelfHealthSeverity.WARNING
                        BookshelfHealthIssueKind.DUPLICATE_BOOK -> BookshelfHealthSeverity.INFO
                    },
                    category = issue.kind.displayName,
                    description = issue.detail,
                    fixLabel = issue.suggestedAction
                )
            }
            healthUiState = BookshelfHealthUiState(
                issues = uiIssues,
                isScanning = false,
                statusMessage = if (uiIssues.isEmpty()) "书架健康：未发现异常" else "发现 ${uiIssues.size} 项可优化问题"
            )
        }
    }

    val importBookLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { app.localBookImporter.importBookFromUri(context, uri) }
                    .onSuccess { imported ->
                        selectTab(RootTab.BOOKSHELF)
                        openBookByMediaType(imported)
                    }
            }
        }
    }

    val importThemeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { app.localBookImporter.importThemeFromUri(context, uri) }
                    .onSuccess { result ->
                        app.themeStudioStateHolder.addImportedPack(result.pack, activate = true)
                    }
            }
        }
    }

    val importFontLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { app.localBookImporter.importFontFromUri(context, uri) }
                    .onSuccess { font ->
                        app.themeStudioStateHolder.addImportedFont(font)
                    }
            }
        }
    }

    val importWidgetLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@launch
                    val definition = JournalWidgetCodec.importJson(String(bytes, StandardCharsets.UTF_8))
                    withContext(Dispatchers.Main) {
                        importedWidgets = importedWidgets.filterNot { it.id == definition.id } + definition
                    }
                }
            }
        }
    }

    val importSourceFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(StandardCharsets.UTF_8)
                    } ?: return@launch
                    val decoded = LegadoBookSource.decodeSources(raw)
                    val now = System.currentTimeMillis()
                    app.database.bookSourceDao().upsertAll(
                        decoded.map { src ->
                            BookSourceEntity(
                                sourceURL = src.bookSourceUrl,
                                name = src.bookSourceName,
                                groupName = src.bookSourceGroup.orEmpty(),
                                enabled = src.enabled,
                                rawJSON = raw,
                                updatedAt = now
                            )
                        }
                    )
                }
            }
        }
    }

    val exportTextFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val content = pendingTextExportContent
        pendingTextExportContent = null
        if (uri != null && content != null) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray(StandardCharsets.UTF_8))
                    }
                }
            }
        }
    }

    val exportSnapshotLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val password = pendingBackupPassword
        pendingBackupPassword = null
        if (uri != null && password != null) {
            scope.launch {
                app.webdavSettingsStateHolder.setSyncing(true, "正在生成加密时光机快照...")
                runCatching {
                    val bytes = app.syncCoordinator.buildEncryptedSnapshotBytes(password)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: throw IllegalStateException("无法写入目标文件")
                    }
                }.onSuccess {
                    app.webdavSettingsStateHolder.setSyncing(false, "加密 .guanyebackup 快照导出成功")
                }.onFailure { err ->
                    app.webdavSettingsStateHolder.setSyncing(false, "导出失败：${err.message}")
                }
            }
        }
    }

    val importSnapshotLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val password = pendingBackupPassword
        pendingBackupPassword = null
        if (uri != null && password != null) {
            scope.launch {
                app.webdavSettingsStateHolder.setSyncing(true, "正在解密并恢复时光机快照...")
                runCatching {
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("无法读取备份文件")
                    }
                    app.syncCoordinator.restoreEncryptedSnapshotBytes(bytes, password)
                }.onSuccess { summary ->
                    app.webdavSettingsStateHolder.setSyncing(false, summary)
                }.onFailure { err ->
                    app.webdavSettingsStateHolder.setSyncing(false, "快照恢复失败：${err.message}")
                }
            }
        }
    }

    LaunchedEffect(pendingDeepLink, books) {
        val link = pendingDeepLink ?: return@LaunchedEffect
        when (link) {
            GuanyeDeepLink.Resume -> {
                val target = books.maxByOrNull { it.lastReadAt }
                if (target != null) openBookByMediaType(target)
            }
            GuanyeDeepLink.Appearance -> {
                closeMediaSession()
                selectTab(RootTab.SETTINGS)
            }
            GuanyeDeepLink.Notes -> {
                closeMediaSession()
                selectTab(RootTab.JOURNAL)
            }
            is GuanyeDeepLink.OpenBook -> {
                val target = link.bookId?.let { id -> books.firstOrNull { it.id == id } }
                    ?: books.maxByOrNull { it.lastReadAt }
                if (target != null) openBookByMediaType(target)
            }
            is GuanyeDeepLink.Search -> {
                closeMediaSession()
                searchInitialQuery = link.query.orEmpty()
                searchInitialMode = SearchOverlayMode.ONLINE_AGGREGATE
                selectTab(RootTab.SEARCH)
            }
            is GuanyeDeepLink.Audio -> {
                link.sleepMinutes?.let { app.ttsPlaybackController.setSleepTimerMinutes(it) }
                val target = books.maxByOrNull { it.lastReadAt }
                if (target != null) openAudiobookForBook(target)
            }
            is GuanyeDeepLink.Unknown -> {
                selectTab(RootTab.BOOKSHELF)
            }
        }
        onConsumeDeepLink()
    }

    LaunchedEffect(pendingIncomingUri) {
        val uri = pendingIncomingUri ?: return@LaunchedEffect
        val lower = uri.toString().lowercase()
        scope.launch {
            when {
                lower.endsWith(".qtheme") || lower.endsWith(".red") || lower.endsWith(".qitheme") ||
                    lower.endsWith(".qipreset") || lower.endsWith(".styles") -> {
                    runCatching { app.localBookImporter.importThemeFromUri(context, uri) }
                        .onSuccess { app.themeStudioStateHolder.addImportedPack(it.pack, activate = true) }
                }
                lower.endsWith(".ttf") || lower.endsWith(".otf") || lower.endsWith(".ttc") -> {
                    runCatching { app.localBookImporter.importFontFromUri(context, uri) }
                        .onSuccess { app.themeStudioStateHolder.addImportedFont(it) }
                }
                else -> {
                    runCatching { app.localBookImporter.importBookFromUri(context, uri) }
                        .onSuccess { openBookByMediaType(it) }
                }
            }
        }
        onConsumeIncomingUri()
    }

    ProvideAppSkinPalette(palette = palette) {
        CompositionLocalProvider(
            LocalDockVisibilityStore provides dockVisibility,
            LocalDockOwnerTab provides selectedTab
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                BackHandler(
                    enabled = mediaSession == null &&
                        bookDetailSession == null &&
                        (selectedTab == RootTab.SEARCH || selectedTab != RootTab.BOOKSHELF)
                ) {
                    if (selectedTab == RootTab.SEARCH) {
                        selectTab(lastPrimaryTab)
                    } else {
                        selectTab(RootTab.BOOKSHELF)
                    }
                }

                AdaptiveGlassNavigationScaffold(
                    selectedTab = selectedTab,
                    activeDockTab = activeDockTab,
                    onSelectTab = ::selectTab,
                    onSelectSearch = {
                        searchInitialMode = SearchOverlayMode.ONLINE_AGGREGATE
                        selectTab(RootTab.SEARCH)
                    },
                    dockVisibility = dockVisibility,
                    palette = palette
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        TabRootPage(
                            tab = RootTab.BOOKSHELF,
                            active = selectedTab == RootTab.BOOKSHELF,
                            visitedTabs = visitedTabs
                        ) {
                            BookshelfScreen(
                                books = books,
                                onOpenBook = { openBookByMediaType(it) },
                                onImportLocalBook = {
                                    importBookLauncher.launch(
                                        arrayOf(
                                            "text/plain",
                                            "application/epub+zip",
                                            "application/pdf",
                                            "application/zip",
                                            "audio/*",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                },
                                onTogglePin = { book ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.bookDao().upsert(book.copy(isPinned = !book.isPinned))
                                    }
                                },
                                onChangeReadingStatus = { book, status: BookReadingStatus ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.bookDao().upsert(book.copy(readingStatusRaw = status.rawValue))
                                    }
                                },
                                onDeleteBook = { book ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.bookDao().deleteById(book.id)
                                    }
                                },
                                onOpenGlobalSearch = {
                                    searchInitialMode = SearchOverlayMode.LOCAL_LIBRARY
                                    selectTab(RootTab.SEARCH)
                                },
                                onOpenJournal = { selectTab(RootTab.JOURNAL) },
                                onOpenAudioPlayer = { book ->
                                    openAudiobookForBook(book)
                                },
                                onStartMangaOfflineCache = { book ->
                                    scope.launch(Dispatchers.IO) {
                                        val chapters = app.database.chapterDao().getChaptersForBook(book.id)
                                        val tasks = chapters.map { ch ->
                                            OfflineDownloadTask.create(
                                                kind = OfflineDownloadKind.MANGA_PAGE,
                                                bookId = book.id,
                                                bookTitle = book.title,
                                                title = ch.title,
                                                chapterIndex = ch.index,
                                                chapterUrl = ch.url
                                            )
                                        }
                                        if (tasks.isNotEmpty()) {
                                            app.offlineDownloadManager.enqueue(tasks)
                                        }
                                    }
                                },
                                onExportBookNotes = { book ->
                                    scope.launch(Dispatchers.IO) {
                                        val notes = app.database.bookmarkDao().getNotesForBook(book.id)
                                        val bookmarks = app.database.bookmarkDao().getForBook(book.id)
                                        val entries = NotesAndVocabularyExporter.makeEntries(
                                            notes = notes,
                                            booksById = mapOf(book.id to book),
                                            bookmarks = bookmarks
                                        )
                                        val md = NotesAndVocabularyExporter.renderMarkdown(entries)
                                        withContext(Dispatchers.Main) {
                                            pendingTextExportContent = md
                                            val safe = NotesAndVocabularyExporter.sanitizeFilename(book.title)
                                            exportTextFileLauncher.launch("${safe}-notes.md")
                                        }
                                    }
                                },
                                radarState = radarUiState,
                                onStartRadar = ::startUpdateRadar,
                                onCancelRadar = { app.updateRadarService.cancel() },
                                onToggleAutoPrecache = {
                                    app.updateRadarService.setAutoPrecacheLatestChapter(
                                        !radarBatch.autoPrecacheLatestChapter
                                    )
                                },
                                onToggleRadarCollapsed = { radarCollapsed = !radarCollapsed },
                                onDismissRadarBanner = {
                                    if (radarBatch.isRunning) radarCollapsed = true
                                    else {
                                        radarDismissed = true
                                        app.updateRadarService.dismiss()
                                    }
                                },
                                downloadCenterState = downloadCenterUiState,
                                onPauseDownloadTask = { app.offlineDownloadManager.pause() },
                                onResumeDownloadTask = { app.offlineDownloadManager.resume() },
                                onCancelDownloadTask = { bookId ->
                                    app.offlineDownloadManager.cancelDownloadsForBook(bookId)
                                },
                                onClearFinishedDownloads = { app.offlineDownloadManager.clearCompleted() },
                                wifiTransferState = wifiTransferState,
                                onToggleWiFiTransfer = {
                                    if (app.wifiTransferServer.isRunning) {
                                        app.wifiTransferServer.stop()
                                        app.wifiTransferStateHolder.setStopped()
                                    } else {
                                        runCatching { app.wifiTransferServer.start() }
                                            .onSuccess { res ->
                                                app.wifiTransferStateHolder.setRunning(res.url, res.token)
                                            }
                                    }
                                },
                                onClearWiFiTransferLog = { app.wifiTransferStateHolder.clearLog() },
                                healthState = healthUiState,
                                onRunHealthScan = ::runHealthCheck,
                                onFixHealthIssue = { issue ->
                                    healthUiState = healthUiState.copy(
                                        issues = healthUiState.issues.filterNot { it.id == issue.id }
                                    )
                                },
                                onFixAllHealthIssues = {
                                    healthUiState = healthUiState.copy(
                                        issues = emptyList(),
                                        statusMessage = "已清理全部健康检查提示"
                                    )
                                },
                                fattenState = fattenGoalUiState,
                                onUpdateFattenTarget = { bookId, target ->
                                    scope.launch(Dispatchers.IO) {
                                        val existing = app.database.bookDao().getById(bookId) ?: return@launch
                                        app.database.bookDao().upsert(existing.copy(fattenTargetChapters = target))
                                    }
                                },
                                collectionState = collectionUiState,
                                onCreateCollection = { name ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.bookCollectionDao().upsert(
                                            BookCollectionEntity(name = name)
                                        )
                                    }
                                },
                                onDeleteCollection = { id ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.bookCollectionDao().deleteById(id)
                                    }
                                },
                                onExportBooklistPoster = { title, _, selected ->
                                    val md = buildString {
                                        appendLine("# $title")
                                        appendLine()
                                        selected.forEachIndexed { idx, b ->
                                            appendLine("${idx + 1}. 《${b.title}》 — ${b.author}")
                                        }
                                    }
                                    pendingTextExportContent = md
                                    exportTextFileLauncher.launch("guanye-booklist.md")
                                },
                                dockVisibility = dockVisibility
                            )
                        }

                        TabRootPage(
                            tab = RootTab.DISCOVER,
                            active = selectedTab == RootTab.DISCOVER,
                            visitedTabs = visitedTabs
                        ) {
                            DiscoverScreen(
                                sources = discoverSources,
                                exploreBooks = exploreBooks,
                                isLoadingExplore = isLoadingExplore,
                                exploreError = exploreError,
                                onOpenSearchOverlay = {
                                    searchInitialMode = SearchOverlayMode.ONLINE_AGGREGATE
                                    selectTab(RootTab.SEARCH)
                                },
                                onSelectExploreCategory = { source, category ->
                                    scope.launch {
                                        isLoadingExplore = true
                                        exploreError = null
                                        runCatching {
                                            val decoded = decodedSourcesByUrl[source.id]
                                                ?: throw IllegalStateException("书源不可用")
                                            app.createLegadoProvider(decoded).explore(category.url)
                                        }.onSuccess { results ->
                                            exploreBooks = results
                                            isLoadingExplore = false
                                        }.onFailure { err ->
                                            exploreError = err.message ?: "发现页加载失败"
                                            isLoadingExplore = false
                                        }
                                    }
                                },
                                onOpenBookDetail = { result, alternates ->
                                    loadBookDetailToc(result, alternates)
                                },
                                onManageSources = {
                                    selectTab(RootTab.SETTINGS)
                                },
                                dockVisibility = dockVisibility
                            )
                        }

                        TabRootPage(
                            tab = RootTab.JOURNAL,
                            active = selectedTab == RootTab.JOURNAL,
                            visitedTabs = visitedTabs
                        ) {
                            JournalScreen(
                                sessions = readingSessions,
                                notes = allNotes,
                                vocabularyItems = vocabularyUiItems,
                                onDeleteNote = { note ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.bookmarkDao().deleteNoteById(note.id)
                                    }
                                },
                                onOpenNote = { note ->
                                    val target = books.firstOrNull { it.id == note.bookId }
                                    if (target != null) {
                                        openBookByMediaType(target, overrideChapterIndex = note.chapterIndex)
                                    }
                                },
                                onExportNotesMarkdown = { selectedNotes ->
                                    val booksById = books.associateBy { it.id }
                                    val entries = NotesAndVocabularyExporter.makeEntries(
                                        notes = selectedNotes,
                                        booksById = booksById
                                    )
                                    pendingTextExportContent = NotesAndVocabularyExporter.renderMarkdown(entries)
                                    exportTextFileLauncher.launch("guanye-notes.md")
                                },
                                onExportNotesObsidian = { selectedNotes ->
                                    val booksById = books.associateBy { it.id }
                                    val entries = NotesAndVocabularyExporter.makeEntries(
                                        notes = selectedNotes,
                                        booksById = booksById
                                    )
                                    pendingTextExportContent = NotesAndVocabularyExporter.renderObsidianMarkdown(
                                        entries = entries,
                                        options = ObsidianExportOptions()
                                    )
                                    exportTextFileLauncher.launch("guanye-obsidian-notes.md")
                                },
                                onToggleVocabularyMastered = { item ->
                                    val nextLevel = if (item.masteryLevel >= 2) 0 else 2
                                    scope.launch(Dispatchers.IO) {
                                        app.database.vocabularyDao().setMasteryLevel(item.id, nextLevel)
                                    }
                                },
                                onDeleteVocabularyItem = { item ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.vocabularyDao().deleteById(item.id)
                                    }
                                },
                                onExportVocabularyCsv = { items ->
                                    val exportItems = items.map { ui ->
                                        VocabularyExportItem(
                                            id = ui.id,
                                            word = ui.word,
                                            phonetic = ui.phonetic,
                                            definition = ui.definition,
                                            contextSentence = ui.contextSentence,
                                            bookTitle = ui.bookTitle,
                                            masteryLevel = ui.masteryLevel,
                                            isMastered = ui.masteryLevel >= 2,
                                            createdAt = Instant.ofEpochMilli(ui.createdAt).toString()
                                        )
                                    }
                                    pendingTextExportContent = NotesAndVocabularyExporter.exportVocabularyCsv(exportItems)
                                    exportTextFileLauncher.launch("guanye-vocabulary.csv")
                                },
                                onExportVocabularyMarkdown = { items ->
                                    val exportItems = items.map { ui ->
                                        VocabularyExportItem(
                                            id = ui.id,
                                            word = ui.word,
                                            phonetic = ui.phonetic,
                                            definition = ui.definition,
                                            contextSentence = ui.contextSentence,
                                            bookTitle = ui.bookTitle,
                                            masteryLevel = ui.masteryLevel,
                                            isMastered = ui.masteryLevel >= 2,
                                            createdAt = Instant.ofEpochMilli(ui.createdAt).toString()
                                        )
                                    }
                                    pendingTextExportContent = NotesAndVocabularyExporter.exportVocabularyMarkdown(exportItems)
                                    exportTextFileLauncher.launch("guanye-vocabulary.md")
                                },
                                onExportReportPoster = { summary, _ ->
                                    val reportText = buildString {
                                        appendLine("# 观页阅读报告 · ${summary.periodTitle}")
                                        appendLine("- 总阅读时长：${summary.totalMinutes} 分钟")
                                        appendLine("- 活跃阅读天数：${summary.activeDays} 天")
                                        appendLine("- 连续阅读：${summary.currentStreakDays} 天")
                                    }
                                    pendingTextExportContent = reportText
                                    exportTextFileLauncher.launch("guanye-reading-report.md")
                                },
                                importedWidgets = importedWidgets,
                                onImportGuanyeWidget = {
                                    importWidgetLauncher.launch(arrayOf("application/json", "*/*"))
                                },
                                onExportGuanyeWidget = { widget ->
                                    pendingTextExportContent = JournalWidgetCodec.exportJson(widget)
                                    exportTextFileLauncher.launch("${widget.id}.guanyewidget.json")
                                },
                                dockVisibility = dockVisibility
                            )
                        }

                        TabRootPage(
                            tab = RootTab.SETTINGS,
                            active = selectedTab == RootTab.SETTINGS,
                            visitedTabs = visitedTabs
                        ) {
                            SettingsScreen(
                                themeState = themeState,
                                onSelectThemePack = { app.themeStudioStateHolder.selectPack(it) },
                                onSelectAppearanceMode = { app.themeStudioStateHolder.selectAppearanceMode(it) },
                                onImportThemeFile = {
                                    importThemeLauncher.launch(arrayOf("*/*"))
                                },
                                onToggleLiveBridge = { app.themeStudioStateHolder.toggleLiveBridge() },
                                onImportFontFile = {
                                    importFontLauncher.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream", "*/*"))
                                },
                                onDeleteFont = { fontId ->
                                    scope.launch(Dispatchers.IO) {
                                        app.customFontRegistry.deleteFont(fontId)
                                    }
                                    app.themeStudioStateHolder.removeImportedFont(fontId)
                                },
                                bookSources = bookSources,
                                sourceHealthByUrl = sourceHealthByUrl,
                                onToggleSourceEnabled = { src ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.bookSourceDao().setEnabled(
                                            sourceURL = src.sourceURL,
                                            enabled = !src.enabled,
                                            updatedAt = System.currentTimeMillis()
                                        )
                                    }
                                },
                                onDeleteSource = { src ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.bookSourceDao().deleteByUrl(src.sourceURL)
                                    }
                                },
                                onImportJsonSources = { entities ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.bookSourceDao().upsertAll(entities)
                                    }
                                },
                                onImportSourceFile = {
                                    importSourceFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                                onImportSourceUrl = { url ->
                                    scope.launch(Dispatchers.IO) {
                                        runCatching {
                                            val req = Request.Builder().url(url).get().build()
                                            val raw = OkHttpClient().newCall(req).execute().use { resp ->
                                                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                                                resp.body?.string().orEmpty()
                                            }
                                            val decoded = LegadoBookSource.decodeSources(raw)
                                            val now = System.currentTimeMillis()
                                            app.database.bookSourceDao().upsertAll(
                                                decoded.map { src ->
                                                    BookSourceEntity(
                                                        sourceURL = src.bookSourceUrl,
                                                        name = src.bookSourceName,
                                                        groupName = src.bookSourceGroup.orEmpty(),
                                                        enabled = src.enabled,
                                                        rawJSON = raw,
                                                        updatedAt = now
                                                    )
                                                }
                                            )
                                        }
                                    }
                                },
                                onRunSourceDebug = { entity, keyword, onStep, onDone ->
                                    scope.launch {
                                        runCatching {
                                            val decoded = app.decodeLegadoSource(entity)
                                                ?: throw IllegalStateException("书源 JSON 解析失败")
                                            val trace = app.createLegadoProvider(decoded).debugSource(keyword)
                                            trace.forEachIndexed { idx, step ->
                                                val stage = RuleDebugStage.entries.getOrElse(idx) {
                                                    RuleDebugStage.CONTENT
                                                }
                                                onStep(
                                                    RuleDebugStepUi(
                                                        stage = stage,
                                                        status = if (step.success) {
                                                            RuleDebugStepStatus.SUCCESS
                                                        } else {
                                                            RuleDebugStepStatus.FAILURE
                                                        },
                                                        durationMs = step.durationMs,
                                                        summary = step.summary,
                                                        rawPreview = step.detail
                                                    )
                                                )
                                            }
                                            val passed = trace.count { it.success }
                                            onDone("调试完成：$passed/${trace.size} 步通过")
                                        }.onFailure { err ->
                                            onDone("调试失败：${err.message}")
                                        }
                                    }
                                },
                                onRunAiSourceDiagnostic = { entity, steps, onResult ->
                                    scope.launch {
                                        val decoded = app.decodeLegadoSource(entity)
                                        if (decoded == null) {
                                            onResult(
                                                AiSourceDiagnosticUiReport(
                                                    summary = "书源 JSON 解析失败",
                                                    rootCause = "无法反序列化 Legado 3.0 JSON"
                                                )
                                            )
                                            return@launch
                                        }
                                        val traceSteps = steps.map { s ->
                                            DebugTraceStep(
                                                stage = s.stage.displayName,
                                                success = s.status == RuleDebugStepStatus.SUCCESS,
                                                summary = s.summary,
                                                detail = s.rawPreview,
                                                durationMs = s.durationMs
                                            )
                                        }
                                        val aiCfg = app.currentAiEndpointConfig().takeIf { it.isConfigured }
                                        val report = app.sourceAiDiagnosticService.diagnose(
                                            source = decoded,
                                            debugSteps = traceSteps,
                                            config = aiCfg
                                        )
                                        onResult(
                                            AiSourceDiagnosticUiReport(
                                                summary = report.summary,
                                                rootCause = report.rootCause,
                                                suggestedRuleFixes = report.suggestedRuleFixes.map { fix ->
                                                    "${fix.fieldPath}: ${fix.suggestedValue}（${fix.reason}）"
                                                }
                                            )
                                        )
                                    }
                                },
                                webdavStateHolder = app.webdavSettingsStateHolder,
                                onSaveWebDavCredentials = { url, user, pass ->
                                    app.syncCoordinator.saveWebDavCredentials(url, user, pass)
                                },
                                onManualWebDavBackup = { state ->
                                    scope.launch {
                                        app.syncCoordinator.runManualBackup(state, app.webdavSettingsStateHolder)
                                    }
                                },
                                onManualWebDavRestore = { state ->
                                    scope.launch {
                                        app.syncCoordinator.runManualRestoreMerge(state, app.webdavSettingsStateHolder)
                                    }
                                },
                                onApplyConflictResolution = { id, choice ->
                                    scope.launch {
                                        app.syncCoordinator.applyConflictChoice(id, choice, app.webdavSettingsStateHolder)
                                    }
                                },
                                onExportEncryptedSnapshot = { password ->
                                    pendingBackupPassword = password
                                    exportSnapshotLauncher.launch("guanye-backup.guanyebackup")
                                },
                                onImportEncryptedSnapshot = { password ->
                                    pendingBackupPassword = password
                                    importSnapshotLauncher.launch(arrayOf("*/*"))
                                },
                                customApiAndOpdsStateHolder = app.customApiAndOpdsStateHolder,
                                onSaveCustomApi = { baseUrl, token ->
                                    app.syncCoordinator.saveCustomApiConfig(baseUrl, token)
                                },
                                onTestCustomApi = { baseUrl, token ->
                                    scope.launch {
                                        app.customApiAndOpdsStateHolder.setCustomApiStatus("正在测试连接...")
                                        runCatching {
                                            val provider = CustomAPIProvider(CustomAPIConfig(baseUrl, token))
                                            provider.search("test")
                                        }.onSuccess { hits ->
                                            app.customApiAndOpdsStateHolder.setCustomApiStatus(
                                                "连接成功，检索接口返回 ${hits.size} 条结果"
                                            )
                                        }.onFailure { err ->
                                            app.customApiAndOpdsStateHolder.setCustomApiStatus(
                                                "连接失败：${err.message}"
                                            )
                                        }
                                    }
                                },
                                ttsStateHolder = app.ttsSettingsStateHolder,
                                onTtsConfigChanged = { cfg ->
                                    app.ttsPlaybackController.setSpeechRate(cfg.speechRate)
                                    app.ttsPlaybackController.setPitch(cfg.pitch)
                                    app.ttsPlaybackController.updateEngineConfig { existing ->
                                        existing.copy(
                                            activeEngine = when (cfg.engine) {
                                                TtsEngineOption.SYSTEM -> TtsEngineKind.SYSTEM
                                                TtsEngineOption.EDGE_TTS -> TtsEngineKind.EDGE_TTS
                                                TtsEngineOption.CUSTOM_HTTP -> TtsEngineKind.CUSTOM_HTTP
                                            },
                                            edgeVoiceId = if (cfg.engine == TtsEngineOption.EDGE_TTS) {
                                                cfg.selectedVoiceId
                                            } else {
                                                existing.edgeVoiceId
                                            },
                                            customHttp = existing.customHttp.copy(
                                                urlTemplate = cfg.customHttpEndpoint
                                            ),
                                            dualVoiceEnabled = cfg.multiVoiceDialogueEnabled
                                        )
                                    }
                                    app.ttsPlaybackController.updateSmartSpeed { existing ->
                                        existing.copy(enabled = cfg.smartSpeedSilenceSkip)
                                    }
                                },
                                replaceRules = replaceRules,
                                highlightRules = highlightRules,
                                onSaveReplaceRule = { rule ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.ruleDao().upsertReplaceRule(rule)
                                    }
                                },
                                onDeleteReplaceRule = { rule ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.ruleDao().deleteReplaceRuleById(rule.id)
                                    }
                                },
                                onSaveHighlightRule = { rule ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.ruleDao().upsertHighlightRule(rule)
                                    }
                                },
                                onDeleteHighlightRule = { rule ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.ruleDao().deleteHighlightRuleById(rule.id)
                                    }
                                },
                                onImportReplaceRules = { rules ->
                                    scope.launch(Dispatchers.IO) {
                                        app.database.ruleDao().upsertReplaceRules(rules)
                                    }
                                },
                                onExportReplaceRulesJson = { jsonText ->
                                    pendingTextExportContent = jsonText
                                    exportTextFileLauncher.launch("guanye-replace-rules.json")
                                },
                                translationOcrStateHolder = app.translationOcrStateHolder,
                                aiCompanionStateHolder = app.aiCompanionSettingsStateHolder,
                                onSaveAiCompanionConfig = { cfg ->
                                    app.diagnosticLogStore.info(
                                        DiagnosticLogCategory.AI,
                                        "已保存 AI 伴读配置（模型：${cfg.modelName}，无剧透护栏：${cfg.spoilerFreeGuardEnabled}）"
                                    )
                                },
                                onTestAiCompanionConnection = {
                                    scope.launch {
                                        app.aiCompanionSettingsStateHolder.setTesting(true, "正在测试 AI 伴读端点...")
                                        val res = app.aiCompanionService.testConnection(app.currentAiEndpointConfig())
                                        res.onSuccess { msg ->
                                            app.aiCompanionSettingsStateHolder.setTesting(false, msg)
                                        }.onFailure { err ->
                                            app.aiCompanionSettingsStateHolder.setTesting(
                                                false,
                                                "连接失败：${err.message}"
                                            )
                                        }
                                    }
                                },
                                privacyLockStateHolder = app.privacyLockStateHolder,
                                onPrivacyLockConfigChanged = { cfg ->
                                    app.appLockController.setBiometricEnabled(cfg.biometricLockEnabled)
                                    app.appLockController.setAutoLockGraceSeconds(cfg.autoLockGraceSeconds)
                                    app.appLockController.setFlagSecureEnabled(cfg.flagSecureScreenshotShield)
                                    app.appLockController.applyWindowSecureFlag(activity.window)
                                },
                                diagnosticLogs = diagnosticLogUiItems,
                                onClearDiagnosticLogs = { app.diagnosticLogStore.clear() },
                                onExportDiagnosticReport = {
                                    pendingTextExportContent = app.diagnosticLogStore.exportRedactedReport(
                                        mapOf("appVersion" to "0.3.9", "platform" to "Android")
                                    )
                                    exportTextFileLauncher.launch("guanye-diagnostics-redacted.txt")
                                },
                                todayReadingMinutes = journalMiniStats.first,
                                streakDays = journalMiniStats.second,
                                last7DayMinutes = journalMiniStats.third,
                                onOpenJournal = { selectTab(RootTab.JOURNAL) },
                                dockVisibility = dockVisibility
                            )
                        }

                        if (selectedTab == RootTab.SEARCH) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .zIndex(2f)
                            ) {
                                CompositionLocalProvider(LocalDockOwnerTab provides RootTab.SEARCH) {
                                    SearchOverlayScreen(
                                        initialQuery = searchInitialQuery,
                                        initialMode = searchInitialMode,
                                        focusToken = searchFocusToken,
                                        aggregatedState = aggregatedSearchState,
                                        localSearchState = localSearchState,
                                        onQueryChange = aggregatedSearchHolder::updateQuery,
                                        onSubmitSearch = { query ->
                                            searchInitialQuery = query
                                            val started = aggregatedSearchHolder.beginSearch(query, discoverSources)
                                            if (started != null) {
                                                scope.launch {
                                                    val enabledLegado = discoverSources.filter { it.enabled }.mapNotNull { ds ->
                                                        decodedSourcesByUrl[ds.id]?.let { ds to it }
                                                    }
                                                    enabledLegado.map { (ds, legadoSource) ->
                                                        async(Dispatchers.IO) {
                                                            runCatching {
                                                                val hits = app.createLegadoProvider(legadoSource).search(started)
                                                                app.sourceCircuitBreaker.recordSuccess(ds.id)
                                                                hits
                                                            }.onSuccess { hits ->
                                                                aggregatedSearchHolder.reportSourceResult(ds.id, hits)
                                                            }.onFailure { err ->
                                                                app.sourceCircuitBreaker.recordFailure(ds.id, err.message)
                                                                aggregatedSearchHolder.reportSourceResult(
                                                                    sourceId = ds.id,
                                                                    hits = emptyList(),
                                                                    errorMessage = err.message ?: "搜索失败"
                                                                )
                                                            }
                                                        }
                                                    }.awaitAll()
                                                    aggregatedSearchHolder.finishSearch()
                                                }
                                            }
                                        },
                                        onSubmitLocalSearch = { query ->
                                            val trimmed = localSearchHolder.startSearch(query) ?: return@SearchOverlayScreen
                                            scope.launch {
                                                runCatching {
                                                    val sources = withContext(Dispatchers.IO) {
                                                        books.map { b ->
                                                            LocalLibraryBookSearchSource(
                                                                book = b,
                                                                chapters = app.database.chapterDao().getChaptersForBook(b.id),
                                                                bookmarks = app.database.bookmarkDao().getForBook(b.id),
                                                                notes = app.database.bookmarkDao().getNotesForBook(b.id),
                                                                localTxtFile = app.localBookImporter.localTxtFile(b)
                                                            )
                                                        }
                                                    }
                                                    LocalLibrarySearchService().search(query = trimmed, books = sources)
                                                }.onSuccess { hits ->
                                                    localSearchHolder.setResults(
                                                        hits.map { h ->
                                                            LocalLibraryHitUi(
                                                                id = h.id,
                                                                bookId = h.bookId,
                                                                bookTitle = h.bookTitle,
                                                                matchKindLabel = h.matchKind.displayName,
                                                                chapterIndex = h.chapterIndex,
                                                                chapterTitle = h.chapterTitle,
                                                                charOffset = h.charOffset,
                                                                snippet = h.snippet
                                                            )
                                                        }
                                                    )
                                                }.onFailure { err ->
                                                    localSearchHolder.setResults(emptyList(), err.message ?: "本地检索失败")
                                                }
                                            }
                                        },
                                        onOpenBookDetail = { result, alternates ->
                                            loadBookDetailToc(result, alternates)
                                        },
                                        onOpenLocalHit = { bookId, chapterIndex, charOffset ->
                                            val target = books.firstOrNull { it.id == bookId }
                                            if (target != null) {
                                                selectTab(lastPrimaryTab)
                                                openBookByMediaType(
                                                    book = target,
                                                    overrideChapterIndex = chapterIndex,
                                                    overrideCharOffset = charOffset
                                                )
                                            }
                                        },
                                        onClearHistory = aggregatedSearchHolder::clearHistory,
                                        onClose = { selectTab(lastPrimaryTab) }
                                    )
                                }
                            }
                        }
                    }
                }

                val detail = bookDetailSession
                if (detail != null && mediaSession == null) {
                    BackHandler(onBack = { bookDetailSession = null })
                    val inShelf = books.any {
                        it.sourceIdentifier == detail.primary.sourceIdentifier &&
                            it.bookURL == detail.primary.bookUrl
                    }
                    BookDetailScreen(
                        result = detail.primary,
                        alternateSources = detail.alternates,
                        chapters = detail.chapters,
                        isInBookshelf = inShelf,
                        isLoadingToc = detail.isLoadingToc,
                        errorMessage = detail.errorMessage,
                        onBack = { bookDetailSession = null },
                        onSwitchSource = { switched ->
                            val newAlts = (listOf(detail.primary) + detail.alternates)
                                .filterNot { it.sourceIdentifier == switched.sourceIdentifier && it.bookUrl == switched.bookUrl }
                            loadBookDetailToc(switched, newAlts)
                        },
                        onAddToBookshelf = { selectedResult, toc ->
                            scope.launch {
                                persistOnlineBook(selectedResult, toc)
                            }
                        },
                        onStartReading = { selectedResult, toc, chapterIndex ->
                            scope.launch {
                                val saved = persistOnlineBook(selectedResult, toc, initialChapterIndex = chapterIndex)
                                bookDetailSession = null
                                openBookByMediaType(saved, overrideChapterIndex = chapterIndex)
                            }
                        },
                        dockVisibility = dockVisibility
                    )
                }

                when (val session = mediaSession) {
                    is ActiveMediaSession.MangaReader -> {
                        BackHandler(onBack = ::closeMediaSession)
                        MangaReaderScreen(
                            bookTitle = session.book.title,
                            chapterTitle = session.book.title,
                            pageModels = session.pageModels,
                            onBack = ::closeMediaSession
                        )
                    }

                    is ActiveMediaSession.PdfReader -> {
                        BackHandler(onBack = ::closeMediaSession)
                        PdfReaderScreen(
                            bookTitle = session.book.title,
                            pdfFile = session.pdfFile,
                            onBack = ::closeMediaSession,
                            initialPageIndex = session.book.currentChapterIndex,
                            onPageChanged = { pageIdx ->
                                scope.launch(Dispatchers.IO) {
                                    app.database.bookDao().updateReadingPosition(
                                        bookId = session.book.id,
                                        chapterIndex = pageIdx,
                                        charOffset = 0,
                                        lastReadAt = System.currentTimeMillis()
                                    )
                                }
                            }
                        )
                    }

                    is ActiveMediaSession.AudiobookPlayer -> {
                        BackHandler(onBack = ::closeMediaSession)
                        AudiobookPlayerScreen(
                            controller = app.ttsPlaybackController,
                            chapters = session.chapters,
                            onSelectChapter = { idx ->
                                val target = session.chapters.getOrNull(idx) ?: return@AudiobookPlayerScreen
                                app.ttsPlaybackController.loadChapter(
                                    bookId = session.book.id,
                                    bookTitle = session.book.title,
                                    chapterIndex = target.index,
                                    chapterTitle = target.title,
                                    chapterContent = target.content.ifBlank { target.title },
                                    autoPlay = true
                                )
                            },
                            onBack = ::closeMediaSession
                        )
                    }

                    is ActiveMediaSession.ShortDramaPlayer -> {
                        BackHandler(onBack = ::closeMediaSession)
                        ShortDramaPlayerScreen(
                            controller = session.controller,
                            onBack = ::closeMediaSession
                        )
                    }

                    is ActiveMediaSession.TextReader -> {
                        BackHandler(onBack = ::closeMediaSession)
                        val bookNotes = remember(allNotes, session.book.id) {
                            allNotes.filter { it.bookId == session.book.id }
                        }
                        val bookCharacters by app.database.characterDao()
                            .observeForBook(session.book.id)
                            .collectAsState(initial = emptyList())
                        val bookForeshadowings by app.database.foreshadowingDao()
                            .observeForBook(session.book.id)
                            .collectAsState(initial = emptyList())
                        val bookWorldbuilding by app.database.worldbuildingDao()
                            .observeForBook(session.book.id)
                            .collectAsState(initial = emptyList())

                        val alternateOptions = remember(bookSources, session.book) {
                            bookSources.filter { it.enabled && it.sourceURL != session.book.sourceIdentifier }
                                .map { src ->
                                    AlternateSourceOption(
                                        sourceId = src.sourceURL,
                                        sourceName = src.name
                                    )
                                }
                        }
                        val currentSourceName = remember(bookSources, session.book) {
                            bookSources.firstOrNull { it.sourceURL == session.book.sourceIdentifier }?.name
                                ?: session.book.sourceType.rawValue
                        }
                        ReaderScreen(
                            bookId = session.book.id,
                            bookTitle = session.book.title,
                            chapters = session.chapters,
                            onBack = ::closeMediaSession,
                            initialChapterIndex = session.initialChapterIndex,
                            initialCharOffset = session.initialCharOffset,
                            initialSourceName = currentSourceName,
                            initialAlternateSources = alternateOptions,
                            initialReplaceRuleEntities = replaceRules,
                            initialHighlightRuleEntities = highlightRules,
                            initialNotes = bookNotes,
                            initialCharacters = bookCharacters,
                            initialForeshadowings = bookForeshadowings,
                            initialWorldbuildingEntries = bookWorldbuilding,
                            chapterContentLoader = if (session.book.isOnlineNovel) {
                                { meta ->
                                    runCatching {
                                        val provider = app.resolveProviderForBook(session.book)
                                            ?: throw IllegalStateException("未找到可用书源")
                                        provider.fetchContent(session.book.toDescriptor(), meta)
                                    }
                                }
                            } else {
                                null
                            },
                            onChapterLoadFailedFallback = if (session.book.isOnlineNovel) {
                                { meta ->
                                    runCatching {
                                        val decision = SilentSourceFailoverEngine.attemptBorrow(
                                            bookId = session.book.id,
                                            bookTitle = session.book.title,
                                            bookAuthor = session.book.author,
                                            currentSourceUrl = session.book.sourceIdentifier,
                                            chapterIndex = meta.index,
                                            chapterTitle = meta.title,
                                            enabledSources = decodedSourcesByUrl.values.toList(),
                                            tracker = app.silentFailoverTracker,
                                            circuitBreaker = app.sourceCircuitBreaker,
                                            prober = { candidate, title, _, chIdx, chTitle ->
                                                val provider = app.createLegadoProvider(candidate)
                                                val hit = provider.search(title).firstOrNull() ?: return@attemptBorrow null
                                                val desc = BookDescriptor(
                                                    id = hit.id,
                                                    title = hit.title,
                                                    sourceType = BookSourceType.LEGADO_SOURCE,
                                                    sourceIdentifier = candidate.bookSourceUrl,
                                                    bookUrl = hit.bookUrl,
                                                    tocUrl = hit.tocUrl
                                                )
                                                val toc = provider.fetchChapters(desc)
                                                val matchIdx = SilentFailoverPolicy.matchChapterIndex(
                                                    chapters = toc,
                                                    targetTitle = chTitle,
                                                    targetIndex = chIdx
                                                ) ?: return@attemptBorrow null
                                                val matched = toc[matchIdx]
                                                val text = provider.fetchContent(desc, matched)
                                                matched.title to text
                                            }
                                        )
                                        when (decision) {
                                            is SilentFailoverDecision.BorrowedChapter ->
                                                decision.sourceName to decision.content
                                            else -> throw IllegalStateException("静音换源未命中可用章节")
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            onChapterContentCached = { chapterIndex, content ->
                                scope.launch(Dispatchers.IO) {
                                    val entity = app.database.chapterDao().getChapterByIndex(session.book.id, chapterIndex)
                                    if (entity != null) {
                                        app.database.chapterDao().updateCachedContent(entity.id, content)
                                    }
                                }
                            },
                            onSwitchSource = if (session.book.isOnlineNovel) {
                                { alt ->
                                    runCatching {
                                        val decoded = decodedSourcesByUrl[alt.sourceId]
                                            ?: throw IllegalStateException("目标书源不可用")
                                        val provider = app.createLegadoProvider(decoded)
                                        val hit = provider.search(session.book.title).firstOrNull()
                                            ?: throw IllegalStateException("目标书源未搜索到本书")
                                        val desc = BookDescriptor(
                                            id = session.book.id,
                                            title = session.book.title,
                                            sourceType = BookSourceType.LEGADO_SOURCE,
                                            sourceIdentifier = decoded.bookSourceUrl,
                                            bookUrl = hit.bookUrl,
                                            tocUrl = hit.tocUrl
                                        )
                                        val toc = provider.fetchChapters(desc)
                                        withContext(Dispatchers.IO) {
                                            app.database.bookDao().upsert(
                                                session.book.copy(
                                                    sourceIdentifier = decoded.bookSourceUrl,
                                                    bookURL = hit.bookUrl,
                                                    tocURL = hit.tocUrl,
                                                    totalChapters = toc.size
                                                )
                                            )
                                            app.database.chapterDao().deleteForBook(session.book.id)
                                            app.database.chapterDao().upsertAll(
                                                toc.map { meta ->
                                                    ChapterEntity(
                                                        bookId = session.book.id,
                                                        index = meta.index,
                                                        title = meta.title,
                                                        url = meta.url
                                                    )
                                                }
                                            )
                                        }
                                        toc.map { meta ->
                                            ReaderChapterItem(
                                                index = meta.index,
                                                title = meta.title,
                                                content = "",
                                                isCached = false,
                                                url = meta.url
                                            )
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            onStartOfflineDownload = { fromChapterIndex ->
                                val tasks = session.chapters
                                    .filter { it.index >= fromChapterIndex && !it.isCached }
                                    .map { ch ->
                                        OfflineDownloadTask.create(
                                            kind = OfflineDownloadKind.CHAPTER,
                                            bookId = session.book.id,
                                            bookTitle = session.book.title,
                                            title = ch.title,
                                            chapterIndex = ch.index,
                                            chapterUrl = ch.url
                                        )
                                    }
                                if (tasks.isNotEmpty()) {
                                    app.offlineDownloadManager.enqueue(tasks)
                                }
                            },
                            onOpenAudiobook = { chapterIndex, _ ->
                                openAudiobookForBook(session.book, startChapterIndex = chapterIndex)
                            },
                            onSaveNote = { note ->
                                scope.launch(Dispatchers.IO) {
                                    app.database.bookmarkDao().upsertNote(note)
                                }
                            },
                            onDeleteNote = { noteId ->
                                scope.launch(Dispatchers.IO) {
                                    app.database.bookmarkDao().deleteNoteById(noteId)
                                }
                            },
                            onSaveCorrectionRule = { rule ->
                                scope.launch(Dispatchers.IO) {
                                    app.database.ruleDao().upsertReplaceRule(rule)
                                }
                            },
                            onSaveVocabulary = { entry ->
                                scope.launch(Dispatchers.IO) {
                                    app.database.vocabularyDao().upsert(entry)
                                }
                            },
                            onTranslateChapter = { _, chapterText ->
                                runCatching {
                                    val translator = app.createBilingualTranslator()
                                        ?: throw IllegalStateException("请先在「设置 -> 翻译与 OCR」配置 OpenAI 兼容端点")
                                    val paragraphs = chapterText.lines()
                                        .map { it.trim() }
                                        .filter { it.isNotEmpty() }
                                    val indexed = paragraphs.mapIndexed { idx, line -> idx to line }.toMap()
                                    val targetLang = when (app.translationOcrStateHolder.uiState.value.targetLanguage) {
                                        "English" -> BilingualTargetLanguage.ENGLISH
                                        "日本語" -> BilingualTargetLanguage.JAPANESE
                                        else -> BilingualTargetLanguage.SIMPLIFIED_CHINESE
                                    }
                                    val translated = translator.translateParagraphs(
                                        paragraphs = indexed,
                                        targetLanguage = targetLang,
                                        bookId = session.book.id
                                    )
                                    paragraphs.mapIndexed { idx, orig ->
                                        BilingualPair(original = orig, translated = translated[idx].orEmpty())
                                    }
                                }
                            },
                            onStreamAiCompanion = { prompt, history, currentChapterIdx, currentCharOffset ->
                                val readSlices = session.chapters
                                    .filter { it.index <= currentChapterIdx }
                                    .map { ch ->
                                        AiChapterContextSlice(
                                            chapterIndex = ch.index,
                                            title = ch.title,
                                            content = ch.content
                                        )
                                    }
                                val currentTitle = session.chapters
                                    .firstOrNull { it.index == currentChapterIdx }?.title.orEmpty()
                                val aiContext = AiReadingContext(
                                    bookTitle = session.book.title,
                                    author = session.book.author,
                                    currentChapterIndex = currentChapterIdx,
                                    currentChapterTitle = currentTitle,
                                    currentCharOffset = currentCharOffset,
                                    readChapters = readSlices
                                )
                                val chatHistory = history.map { m ->
                                    AiChatMessage(
                                        role = if (m.isUser) AiChatRole.USER else AiChatRole.ASSISTANT,
                                        content = m.content
                                    )
                                } + AiChatMessage(role = AiChatRole.USER, content = prompt)
                                app.aiCompanionService.streamChat(
                                    config = app.currentAiEndpointConfig(),
                                    messages = chatHistory,
                                    context = aiContext
                                ).map { ev ->
                                    when (ev) {
                                        is AiStreamEvent.Delta -> AiCompanionStreamDelta.Text(ev.text)
                                        is AiStreamEvent.ReasoningDelta -> AiCompanionStreamDelta.Reasoning(ev.text)
                                        is AiStreamEvent.Completed -> AiCompanionStreamDelta.Completed
                                        is AiStreamEvent.Error -> AiCompanionStreamDelta.Error(ev.message)
                                    }
                                }
                            },
                            onSaveCharacter = { entity ->
                                scope.launch(Dispatchers.IO) { app.database.characterDao().upsert(entity) }
                            },
                            onDeleteCharacter = { id ->
                                scope.launch(Dispatchers.IO) { app.database.characterDao().deleteById(id) }
                            },
                            onSaveForeshadowing = { entity ->
                                scope.launch(Dispatchers.IO) { app.database.foreshadowingDao().upsert(entity) }
                            },
                            onDeleteForeshadowing = { id ->
                                scope.launch(Dispatchers.IO) { app.database.foreshadowingDao().deleteById(id) }
                            },
                            onSaveWorldbuilding = { entity ->
                                scope.launch(Dispatchers.IO) { app.database.worldbuildingDao().upsert(entity) }
                            },
                            onDeleteWorldbuilding = { id ->
                                scope.launch(Dispatchers.IO) { app.database.worldbuildingDao().deleteById(id) }
                            },
                            onPositionChanged = { chapterIndex, charOffset ->
                                scope.launch(Dispatchers.IO) {
                                    app.database.bookDao().updateReadingPosition(
                                        bookId = session.book.id,
                                        chapterIndex = chapterIndex,
                                        charOffset = charOffset,
                                        lastReadAt = System.currentTimeMillis()
                                    )
                                }
                            },
                            onChapterFinished = { finishedIndex ->
                                scope.launch(Dispatchers.IO) {
                                    val current = app.database.bookDao().getById(session.book.id) ?: return@launch
                                    val chapters = app.database.chapterDao().getChaptersForBook(session.book.id)
                                    val updated = BookProgressLogic.updateUnreadProgress(
                                        book = current,
                                        chapters = chapters,
                                        position = finishedIndex,
                                        finishedChapter = true
                                    )
                                    app.database.bookDao().upsert(updated)
                                }
                            },
                            onControllerReady = onActiveReaderControllerChanged
                        )
                    }

                    null -> Unit
                }

                if (lockState.isLocked) {
                    PrivacyLockOverlay(
                        errorMessage = lockState.lastError,
                        onUnlockClick = { app.appLockController.promptBiometricUnlock(activity) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PrivacyLockOverlay(
    errorMessage: String?,
    onUnlockClick: () -> Unit
) {
    val palette = LocalAppSkinPalette.current
    GroupedStudyCanvas(
        modifier = Modifier.fillMaxSize(),
        palette = palette
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "观页已开启隐私保护",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = palette.inkPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = errorMessage ?: "请验证生物识别或设备密码以继续阅读",
                fontSize = 14.sp,
                color = palette.inkSecondary
            )
            Spacer(modifier = Modifier.height(24.dp))
            LiquidGlassProminentButton(
                onClick = onUnlockClick,
                palette = palette
            ) {
                Text(text = "解锁观页")
            }
        }
    }
}

/**
 * Mirrors iOS `MainTabView.tabRootPage`: keeps visited primary tabs mounted with smooth
 * opacity/scale transition, per-tab [LocalDockOwnerTab], and pointer/accessibility isolation
 * when inactive so scroll positions and nested routes are never lost across tab switches.
 */
@Composable
private fun TabRootPage(
    tab: RootTab,
    active: Boolean,
    visitedTabs: Set<RootTab>,
    content: @Composable () -> Unit
) {
    if (!active && tab !in visitedTabs) return

    val pageAlpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "TabRootAlpha_${tab.rawValue}"
    )
    val pageScale by animateFloatAsState(
        targetValue = if (active) 1f else 0.988f,
        animationSpec = tween(durationMillis = 160),
        label = "TabRootScale_${tab.rawValue}"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(if (active) 1f else 0f)
            .graphicsLayer {
                alpha = pageAlpha
                scaleX = pageScale
                scaleY = pageScale
            }
            .then(
                if (!active) {
                    Modifier
                        .semantics { hideFromAccessibility() }
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                } else {
                    Modifier
                }
            )
    ) {
        CompositionLocalProvider(LocalDockOwnerTab provides tab) {
            content()
        }
    }
}
