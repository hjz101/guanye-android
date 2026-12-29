package com.novelreader.app.feature.bookshelf

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookMediaCategory
import com.novelreader.app.core.model.BookReadingStatus
import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.AdaptiveLayoutMetrics
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.LightweightStudyCard
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import com.novelreader.app.core.uiglass.liquidGlassSurface
import com.novelreader.app.core.uiglass.rememberDockScrollCollapseConnection
import kotlin.math.roundToInt

/**
 * Convenience entrypoint backed by an internal [BookshelfStateHolder], ideal for `MainActivity` wiring.
 */
@Composable
fun BookshelfScreen(
    books: List<BookEntity> = emptyList(),
    onOpenBook: (BookEntity) -> Unit = {},
    onImportLocalBook: () -> Unit = {},
    onTogglePin: (BookEntity) -> Unit = {},
    onChangeReadingStatus: (BookEntity, BookReadingStatus) -> Unit = { _, _ -> },
    onDeleteBook: (BookEntity) -> Unit = {},
    onOpenJournal: () -> Unit = {},
    onOpenGlobalSearch: () -> Unit = {},
    onOpenAudioPlayer: (BookEntity) -> Unit = {},
    onStartMangaOfflineCache: (BookEntity) -> Unit = {},
    onExportBookNotes: (BookEntity) -> Unit = {},
    onConvertTxtToEpub: (BookEntity) -> Unit = {},
    onOpenTxtRepair: (BookEntity) -> Unit = {},
    radarState: BookshelfRadarUiState = BookshelfRadarUiState(),
    onStartRadar: () -> Unit = {},
    onCancelRadar: () -> Unit = {},
    onToggleAutoPrecache: () -> Unit = {},
    onToggleRadarCollapsed: () -> Unit = {},
    onDismissRadarBanner: () -> Unit = {},
    downloadCenterState: OfflineDownloadCenterUiState = OfflineDownloadCenterUiState(),
    onPauseDownloadTask: (String) -> Unit = {},
    onResumeDownloadTask: (String) -> Unit = {},
    onCancelDownloadTask: (String) -> Unit = {},
    onClearFinishedDownloads: () -> Unit = {},
    wifiTransferState: WiFiTransferUiState = WiFiTransferUiState(),
    onToggleWiFiTransfer: () -> Unit = {},
    onClearWiFiTransferLog: () -> Unit = {},
    healthState: BookshelfHealthUiState = BookshelfHealthUiState(),
    onRunHealthScan: () -> Unit = {},
    onFixHealthIssue: (BookshelfHealthIssueUi) -> Unit = {},
    onFixAllHealthIssues: () -> Unit = {},
    fattenState: FattenGoalUiState? = null,
    onUpdateFattenTarget: (bookId: String, targetChapters: Int) -> Unit = { _, _ -> },
    collectionState: BookCollectionUiState = BookCollectionUiState(),
    onCreateCollection: (String) -> Unit = {},
    onDeleteCollection: (String) -> Unit = {},
    onExportBooklistPoster: (title: String, paper: BooklistPosterPaper, selectedBooks: List<BookEntity>) -> Unit = { _, _, _ -> },
    privateBookIds: Set<String> = emptySet(),
    onAuthenticatePrivateShelf: (onSuccess: () -> Unit) -> Unit = { it() },
    onSetBooksPrivate: (books: List<BookEntity>, isPrivate: Boolean) -> Unit = { _, _ -> },
    onBatchTogglePin: (books: List<BookEntity>) -> Unit = {},
    onBatchChangeStatus: (books: List<BookEntity>, status: BookReadingStatus) -> Unit = { _, _ -> },
    onBatchDeleteBooks: (books: List<BookEntity>) -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    val holder = remember { BookshelfStateHolder(initialBooks = books) }
    LaunchedEffect(books, privateBookIds) {
        holder.setBooks(books, externalPrivateIds = if (privateBookIds.isNotEmpty()) privateBookIds else null)
    }
    val state by holder.uiState.collectAsState()
    val fallbackFattenHolder = remember { FattenGoalStateHolder() }
    LaunchedEffect(books) { fallbackFattenHolder.syncFromBooks(books) }
    val internalFatten by fallbackFattenHolder.uiState.collectAsState()
    val effectiveFatten = fattenState ?: internalFatten

    BookshelfScreen(
        state = state,
        onSelectCategory = holder::selectCategory,
        onToggleCategoryPopout = holder::toggleCategoryPopout,
        onSelectLayoutMode = holder::setLayoutMode,
        onToggleShowcaseFullscreen = holder::toggleShowcaseFullscreen,
        onSelectSortMode = holder::setSortMode,
        onToggleSearchBar = holder::toggleSearchBar,
        onSearchQueryChange = holder::updateSearchQuery,
        onDismissSearchBar = holder::dismissSearchBar,
        onCycleLayoutMode = holder::cycleLayoutMode,
        onCycleSortMode = holder::cycleSortMode,
        onOpenBook = onOpenBook,
        onImportLocalBook = onImportLocalBook,
        onOpenActionSheet = holder::openActionSheet,
        onDismissActionSheet = holder::dismissActionSheet,
        onTogglePin = { book ->
            holder.togglePin(book.id)
            onTogglePin(book)
        },
        onChangeReadingStatus = { book, status ->
            holder.updateReadingStatus(book.id, status)
            onChangeReadingStatus(book, status)
        },
        onDeleteBook = { book ->
            holder.deleteBook(book.id)
            onDeleteBook(book)
        },
        onOpenJournal = onOpenJournal,
        onOpenGlobalSearch = onOpenGlobalSearch,
        onOpenAudioPlayer = { book ->
            holder.dismissActionSheet()
            onOpenAudioPlayer(book)
        },
        onStartMangaOfflineCache = { book ->
            holder.dismissActionSheet()
            onStartMangaOfflineCache(book)
        },
        onExportBookNotes = { book ->
            holder.dismissActionSheet()
            onExportBookNotes(book)
        },
        onConvertTxtToEpub = { book ->
            holder.dismissActionSheet()
            onConvertTxtToEpub(book)
        },
        onOpenTxtRepair = { book ->
            holder.dismissActionSheet()
            onOpenTxtRepair(book)
        },
        radarState = radarState,
        onStartRadar = onStartRadar,
        onCancelRadar = onCancelRadar,
        onToggleAutoPrecache = onToggleAutoPrecache,
        onToggleRadarCollapsed = onToggleRadarCollapsed,
        onDismissRadarBanner = onDismissRadarBanner,
        downloadCenterState = downloadCenterState,
        onPauseDownloadTask = onPauseDownloadTask,
        onResumeDownloadTask = onResumeDownloadTask,
        onCancelDownloadTask = onCancelDownloadTask,
        onClearFinishedDownloads = onClearFinishedDownloads,
        wifiTransferState = wifiTransferState,
        onToggleWiFiTransfer = onToggleWiFiTransfer,
        onClearWiFiTransferLog = onClearWiFiTransferLog,
        healthState = healthState,
        onRunHealthScan = onRunHealthScan,
        onFixHealthIssue = onFixHealthIssue,
        onFixAllHealthIssues = onFixAllHealthIssues,
        fattenState = effectiveFatten,
        onUpdateFattenTarget = { bookId, target ->
            fallbackFattenHolder.setTargetChapters(bookId, target)
            onUpdateFattenTarget(bookId, target)
        },
        collectionState = collectionState,
        onSelectCollectionFilter = { col ->
            holder.selectCollectionFilter(col?.id, col?.bookIds)
        },
        onCreateCollection = onCreateCollection,
        onDeleteCollection = onDeleteCollection,
        onExportBooklistPoster = onExportBooklistPoster,
        onToggleBatchEditing = holder::toggleBatchEditing,
        onExitBatchEditing = holder::exitBatchEditing,
        onToggleBatchBookSelection = holder::toggleBatchBookSelection,
        onToggleSelectAllDisplayed = holder::toggleSelectAllDisplayed,
        onAuthenticatePrivateShelf = onAuthenticatePrivateShelf,
        onSetBooksPrivate = { targets, isPrivate ->
            holder.setBooksPrivate(targets.mapTo(mutableSetOf()) { it.id }, isPrivate)
            onSetBooksPrivate(targets, isPrivate)
        },
        onBatchTogglePin = { targets ->
            holder.batchTogglePin(targets.mapTo(mutableSetOf()) { it.id })
            onBatchTogglePin(targets)
        },
        onBatchChangeStatus = { targets, status ->
            holder.batchUpdateReadingStatus(targets.mapTo(mutableSetOf()) { it.id }, status)
            onBatchChangeStatus(targets, status)
        },
        onBatchDeleteBooks = { targets ->
            holder.batchDeleteBooks(targets.mapTo(mutableSetOf()) { it.id })
            onBatchDeleteBooks(targets)
        },
        dockVisibility = dockVisibility,
        modifier = modifier
    )
}

/**
 * Stateless Bookshelf screen with 1:1 iOS Liquid Glass fidelity:
 * - Clean header + media category popout capsule (`BookMediaCategory.popoutChoices`: 全部/小说/漫画/听书/短剧)
 * - Global Full-Text Search shortcut orb, layout switcher (`GRID` / `LIST` / `WOODEN_PLANK`) & sort switcher
 * - Bookshelf Update Radar trigger + pull-to-refresh + collapsible floating Liquid Glass progress capsule
 * - Offline Download Center & LAN Wi-Fi Transfer sheets
 * - Book cards using `AppSkinPalette.covers.cloth(book.id)` fallback + media-type badge pills (`漫画`/`听书`/`PDF`/`短剧`) + `+N` unread badge + progress
 * - Long-press action sheet (contextual media actions: 进入听书 / 漫画离线缓存 / 导出笔记, pin, 6 reading statuses, delete)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookshelfScreen(
    state: BookshelfUiState,
    onSelectCategory: (BookMediaCategory?) -> Unit,
    onToggleCategoryPopout: () -> Unit = {},
    onCycleLayoutMode: () -> Unit = {},
    onCycleSortMode: () -> Unit = {},
    onSelectLayoutMode: (BookshelfLayoutMode) -> Unit = { onCycleLayoutMode() },
    onToggleShowcaseFullscreen: () -> Unit = {},
    onSelectSortMode: (BookshelfSortMode) -> Unit = { onCycleSortMode() },
    onToggleSearchBar: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onDismissSearchBar: () -> Unit = {},
    onOpenBook: (BookEntity) -> Unit,
    onImportLocalBook: () -> Unit,
    onOpenActionSheet: (BookEntity) -> Unit,
    onDismissActionSheet: () -> Unit,
    onTogglePin: (BookEntity) -> Unit,
    onChangeReadingStatus: (BookEntity, BookReadingStatus) -> Unit,
    onDeleteBook: (BookEntity) -> Unit,
    onOpenJournal: () -> Unit = {},
    onOpenGlobalSearch: () -> Unit = {},
    onOpenAudioPlayer: (BookEntity) -> Unit = {},
    onStartMangaOfflineCache: (BookEntity) -> Unit = {},
    onExportBookNotes: (BookEntity) -> Unit = {},
    onConvertTxtToEpub: (BookEntity) -> Unit = {},
    onOpenTxtRepair: (BookEntity) -> Unit = {},
    radarState: BookshelfRadarUiState = BookshelfRadarUiState(),
    onStartRadar: () -> Unit = {},
    onCancelRadar: () -> Unit = {},
    onToggleAutoPrecache: () -> Unit = {},
    onToggleRadarCollapsed: () -> Unit = {},
    onDismissRadarBanner: () -> Unit = {},
    downloadCenterState: OfflineDownloadCenterUiState = OfflineDownloadCenterUiState(),
    onPauseDownloadTask: (String) -> Unit = {},
    onResumeDownloadTask: (String) -> Unit = {},
    onCancelDownloadTask: (String) -> Unit = {},
    onClearFinishedDownloads: () -> Unit = {},
    wifiTransferState: WiFiTransferUiState = WiFiTransferUiState(),
    onToggleWiFiTransfer: () -> Unit = {},
    onClearWiFiTransferLog: () -> Unit = {},
    healthState: BookshelfHealthUiState = BookshelfHealthUiState(),
    onRunHealthScan: () -> Unit = {},
    onFixHealthIssue: (BookshelfHealthIssueUi) -> Unit = {},
    onFixAllHealthIssues: () -> Unit = {},
    fattenState: FattenGoalUiState = FattenGoalUiState(),
    onUpdateFattenTarget: (bookId: String, targetChapters: Int) -> Unit = { _, _ -> },
    collectionState: BookCollectionUiState = BookCollectionUiState(),
    onSelectCollectionFilter: (BookCollectionUi?) -> Unit = {},
    onCreateCollection: (String) -> Unit = {},
    onDeleteCollection: (String) -> Unit = {},
    onExportBooklistPoster: (title: String, paper: BooklistPosterPaper, selectedBooks: List<BookEntity>) -> Unit = { _, _, _ -> },
    onToggleBatchEditing: () -> Unit = {},
    onExitBatchEditing: () -> Unit = {},
    onToggleBatchBookSelection: (String) -> Unit = {},
    onToggleSelectAllDisplayed: () -> Unit = {},
    onAuthenticatePrivateShelf: (onSuccess: () -> Unit) -> Unit = { it() },
    onSetBooksPrivate: (books: List<BookEntity>, isPrivate: Boolean) -> Unit = { _, _ -> },
    onBatchTogglePin: (books: List<BookEntity>) -> Unit = {},
    onBatchChangeStatus: (books: List<BookEntity>, status: BookReadingStatus) -> Unit = { _, _ -> },
    onBatchDeleteBooks: (books: List<BookEntity>) -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppSkinPalette.current
    var showOfflineDownloads by remember { mutableStateOf(false) }
    var showWiFiTransfer by remember { mutableStateOf(false) }
    var showHealthSheet by remember { mutableStateOf(false) }
    var showFattenSheet by remember { mutableStateOf(false) }
    var showCollectionSheet by remember { mutableStateOf(false) }
    var showPosterSheet by remember { mutableStateOf(false) }
    var showBlindBoxSheet by remember { mutableStateOf(false) }
    var showPrivateVaultSheet by remember { mutableStateOf(false) }

    val hasAnyBookshelfOverlay = state.isBatchEditing ||
        state.isSearchBarVisible ||
        state.actionSheetBook != null ||
        showOfflineDownloads ||
        showWiFiTransfer ||
        showHealthSheet ||
        showFattenSheet ||
        showCollectionSheet ||
        showPosterSheet ||
        showBlindBoxSheet ||
        showPrivateVaultSheet

    BackHandler(enabled = hasAnyBookshelfOverlay) {
        when {
            state.actionSheetBook != null -> onDismissActionSheet()
            showPrivateVaultSheet -> showPrivateVaultSheet = false
            showBlindBoxSheet -> showBlindBoxSheet = false
            showPosterSheet -> showPosterSheet = false
            showCollectionSheet -> showCollectionSheet = false
            showFattenSheet -> showFattenSheet = false
            showHealthSheet -> showHealthSheet = false
            showWiFiTransfer -> showWiFiTransfer = false
            showOfflineDownloads -> showOfflineDownloads = false
            state.isBatchEditing -> onExitBatchEditing()
            state.isSearchBarVisible -> onDismissSearchBar()
        }
    }

    val renderHeader: @Composable () -> Unit = {
        BookshelfHeader(
            state = state,
            collectionState = collectionState,
            palette = palette,
            radarRunning = radarState.isRunning,
            activeDownloadsCount = downloadCenterState.activeTasks.size,
            onSelectCategory = onSelectCategory,
            onSelectCollection = onSelectCollectionFilter,
            onSelectLayoutMode = onSelectLayoutMode,
            onToggleShowcaseFullscreen = onToggleShowcaseFullscreen,
            onSelectSortMode = onSelectSortMode,
            onToggleSearchBar = onToggleSearchBar,
            onSearchQueryChange = onSearchQueryChange,
            onDismissSearchBar = onDismissSearchBar,
            onOpenJournal = onOpenJournal,
            onStartRadar = onStartRadar,
            onOpenGlobalSearch = onOpenGlobalSearch,
            onOpenDownloadCenter = { showOfflineDownloads = true },
            onOpenWiFiTransfer = { showWiFiTransfer = true },
            onOpenCollections = { showCollectionSheet = true },
            onOpenBlindBox = { showBlindBoxSheet = true },
            onOpenFattenGoals = { showFattenSheet = true },
            onToggleBatchEditing = onToggleBatchEditing,
            onOpenPrivateVault = {
                onAuthenticatePrivateShelf { showPrivateVaultSheet = true }
            },
            onOpenHealthCheck = {
                showHealthSheet = true
                onRunHealthScan()
            },
            onOpenBooklistPoster = { showPosterSheet = true },
            onImportLocalBook = onImportLocalBook
        )
    }
    val scrollConnection = dockVisibility?.let { rememberDockScrollCollapseConnection(it) }
    val scrollModifier = if (scrollConnection != null) {
        Modifier.nestedScroll(scrollConnection)
    } else {
        Modifier
    }

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        PullToRefreshBox(
            isRefreshing = radarState.isRunning,
            onRefresh = onStartRadar,
            modifier = Modifier.fillMaxSize()
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val widthDp = maxWidth.value
                val displayed = state.displayedBooks

                when {
                    displayed.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .padding(horizontal = 18.dp)
                        ) {
                            renderHeader()
                            Spacer(modifier = Modifier.height(24.dp))
                            BookshelfEmptyCard(
                                selectedCategory = state.selectedCategory,
                                palette = palette,
                                onResetFilter = {
                                    onSelectCategory(null)
                                    onSelectCollectionFilter(null)
                                    onDismissSearchBar()
                                },
                                onImportLocalBook = onImportLocalBook
                            )
                        }
                    }

                    state.layoutMode == BookshelfLayoutMode.GRID -> {
                        val columns = AdaptiveLayoutMetrics.classicShelfColumns(widthDp)
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .then(scrollModifier),
                            contentPadding = PaddingValues(
                                start = 18.dp,
                                end = 18.dp,
                                top = 6.dp,
                                bottom = 128.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                renderHeader()
                            }
                            items(displayed, key = { it.id }) { book ->
                                BookshelfGridBookCard(
                                    book = book,
                                    palette = palette,
                                    isBatchEditing = state.isBatchEditing,
                                    isBatchSelected = book.id in state.selectedBatchBookIds,
                                    onClick = {
                                        if (state.isBatchEditing) onToggleBatchBookSelection(book.id)
                                        else onOpenBook(book)
                                    },
                                    onLongClick = {
                                        if (state.isBatchEditing) onToggleBatchBookSelection(book.id)
                                        else onOpenActionSheet(book)
                                    }
                                )
                            }
                        }
                    }

                    state.layoutMode == BookshelfLayoutMode.LIST -> {
                        val columns = AdaptiveLayoutMetrics.shelfListColumns(widthDp)
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .then(scrollModifier),
                            contentPadding = PaddingValues(
                                start = 18.dp,
                                end = 18.dp,
                                top = 6.dp,
                                bottom = 128.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                renderHeader()
                            }
                            items(displayed, key = { it.id }) { book ->
                                BookshelfListBookRow(
                                    book = book,
                                    palette = palette,
                                    isBatchEditing = state.isBatchEditing,
                                    isBatchSelected = book.id in state.selectedBatchBookIds,
                                    onClick = {
                                        if (state.isBatchEditing) onToggleBatchBookSelection(book.id)
                                        else onOpenBook(book)
                                    },
                                    onLongClick = {
                                        if (state.isBatchEditing) onToggleBatchBookSelection(book.id)
                                        else onOpenActionSheet(book)
                                    }
                                )
                            }
                        }
                    }

                    state.layoutMode.isInteractiveShowcase -> {
                        val columns = AdaptiveLayoutMetrics.classicShelfColumns(widthDp)
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .then(scrollModifier),
                            contentPadding = PaddingValues(
                                start = 18.dp,
                                end = 18.dp,
                                top = 6.dp,
                                bottom = 128.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
                                renderHeader()
                            }
                            item(span = { GridItemSpan(maxLineSpan) }, key = "creative_showcase_stage") {
                                BookshelfCreativeShowcaseStage(
                                    mode = state.layoutMode,
                                    books = displayed,
                                    isFullscreen = state.isShowcaseFullscreen,
                                    palette = palette,
                                    onToggleFullscreen = onToggleShowcaseFullscreen,
                                    onOpenBook = onOpenBook,
                                    onLongClickBook = onOpenActionSheet
                                )
                            }
                            if (!state.isShowcaseFullscreen) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "archive_index_header") {
                                    Text(
                                        text = "全部藏书索引（${displayed.size}）",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkSecondary,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                                items(displayed, key = { "showcase_idx_${it.id}" }) { book ->
                                    BookshelfGridBookCard(
                                        book = book,
                                        palette = palette,
                                        isBatchEditing = state.isBatchEditing,
                                        isBatchSelected = book.id in state.selectedBatchBookIds,
                                        onClick = {
                                            if (state.isBatchEditing) onToggleBatchBookSelection(book.id)
                                            else onOpenBook(book)
                                        },
                                        onLongClick = {
                                            if (state.isBatchEditing) onToggleBatchBookSelection(book.id)
                                            else onOpenActionSheet(book)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        val columns = AdaptiveLayoutMetrics.woodenPlankColumns(widthDp)
                        val rows = remember(displayed, columns) { displayed.chunked(columns) }
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .then(scrollModifier),
                            contentPadding = PaddingValues(
                                start = 18.dp,
                                end = 18.dp,
                                top = 6.dp,
                                bottom = 128.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            item(key = "header") {
                                renderHeader()
                            }
                            items(rows.indices.toList(), key = { idx -> "plank-$idx" }) { rowIdx ->
                                BookshelfWoodenPlankRow(
                                    rowBooks = rows[rowIdx],
                                    columns = columns,
                                    palette = palette,
                                    onOpenBook = onOpenBook,
                                    onOpenActionSheet = onOpenActionSheet
                                )
                            }
                        }
                    }
                }
            }
        }

        // Collapsible floating Liquid Glass Update Radar progress capsule
        if (radarState.isVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 18.dp, end = 18.dp, bottom = 84.dp)
            ) {
                BookshelfRadarProgressCapsule(
                    state = radarState,
                    onToggleCollapsed = onToggleRadarCollapsed,
                    onCancelRadar = onCancelRadar,
                    onToggleAutoPrecache = onToggleAutoPrecache,
                    onDismiss = onDismissRadarBanner,
                    palette = palette
                )
            }
        }

        state.actionSheetBook?.let { targetBook ->
            ModalBottomSheet(
                onDismissRequest = onDismissActionSheet,
                containerColor = palette.cardElevated,
                contentColor = palette.inkPrimary
            ) {
                BookActionSheetContent(
                    book = targetBook,
                    palette = palette,
                    onOpenAudioPlayer = { onOpenAudioPlayer(targetBook) },
                    onStartMangaOfflineCache = { onStartMangaOfflineCache(targetBook) },
                    onExportBookNotes = { onExportBookNotes(targetBook) },
                    onConvertTxtToEpub = { onConvertTxtToEpub(targetBook) },
                    onOpenTxtRepair = { onOpenTxtRepair(targetBook) },
                    onTogglePin = { onTogglePin(targetBook) },
                    onChangeStatus = { status -> onChangeReadingStatus(targetBook, status) },
                    onDelete = { onDeleteBook(targetBook) },
                    onDismiss = onDismissActionSheet
                )
            }
        }

        if (showOfflineDownloads) {
            OfflineDownloadCenterSheet(
                state = downloadCenterState,
                onPauseTask = onPauseDownloadTask,
                onResumeTask = onResumeDownloadTask,
                onCancelTask = onCancelDownloadTask,
                onClearFinished = onClearFinishedDownloads,
                onDismiss = { showOfflineDownloads = false },
                palette = palette
            )
        }

        if (showWiFiTransfer) {
            WiFiTransferSheet(
                state = wifiTransferState,
                onToggleServer = onToggleWiFiTransfer,
                onClearLog = onClearWiFiTransferLog,
                onDismiss = { showWiFiTransfer = false },
                palette = palette
            )
        }

        if (showHealthSheet) {
            BookshelfHealthCheckSheet(
                state = healthState,
                onRunScan = onRunHealthScan,
                onFixIssue = onFixHealthIssue,
                onFixAll = onFixAllHealthIssues,
                onDismiss = { showHealthSheet = false },
                palette = palette
            )
        }

        if (showFattenSheet) {
            FattenGoalManagerSheet(
                state = fattenState,
                onUpdateTarget = onUpdateFattenTarget,
                onOpenBook = { bookId ->
                    showFattenSheet = false
                    state.allBooks.firstOrNull { it.id == bookId }?.let(onOpenBook)
                },
                onDismiss = { showFattenSheet = false },
                palette = palette
            )
        }

        if (showCollectionSheet) {
            BookCollectionSheet(
                state = collectionState,
                onCreateCollection = onCreateCollection,
                onSelectCollection = onSelectCollectionFilter,
                onDeleteCollection = onDeleteCollection,
                onDismiss = { showCollectionSheet = false },
                palette = palette
            )
        }

        // Floating Liquid Glass Batch Edit Action Bar
        if (state.isBatchEditing) {
            val selectedTargets = remember(state.allBooks, state.selectedBatchBookIds) {
                state.allBooks.filter { it.id in state.selectedBatchBookIds }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 14.dp, end = 14.dp, bottom = 86.dp)
            ) {
                BookshelfBatchActionBar(
                    selectedCount = selectedTargets.size,
                    totalDisplayedCount = state.displayedBooks.size,
                    palette = palette,
                    onSelectAllToggle = onToggleSelectAllDisplayed,
                    onPinSelected = { onBatchTogglePin(selectedTargets) },
                    onMoveToPrivateVault = { onSetBooksPrivate(selectedTargets, true) },
                    onChangeStatus = { status -> onBatchChangeStatus(selectedTargets, status) },
                    onDeleteSelected = { onBatchDeleteBooks(selectedTargets) },
                    onFinish = onExitBatchEditing
                )
            }
        }

        if (showBlindBoxSheet) {
            BookshelfBlindBoxSheet(
                shelfBooks = state.inShelfBooks,
                palette = palette,
                onOpenBook = onOpenBook,
                onDismiss = { showBlindBoxSheet = false }
            )
        }

        if (showPrivateVaultSheet) {
            PrivateBookshelfSheet(
                privateBooks = state.privateBooks,
                palette = palette,
                onOpenBook = onOpenBook,
                onUnhideBook = { book -> onSetBooksPrivate(listOf(book), false) },
                onDismiss = { showPrivateVaultSheet = false }
            )
        }

        if (showPosterSheet) {
            BooklistPosterSheet(
                books = state.displayedBooks,
                onExportPoster = onExportBooklistPoster,
                onDismiss = { showPosterSheet = false },
                palette = palette
            )
        }
    }
}

/**
 * 1:1 iOS `studyHeader` (`BookshelfView+HeaderAndHero.swift`):
 * - Left: `书架` large title + 1 immediately adjacent Liquid Glass scope dropdown capsule
 *   (`"${displayedCount} 册 ⌄"` or active category/collection) opening a 2-section DropdownMenu
 *   (分组/合集筛选 + 媒介类型).
 * - Right: 1 unified Liquid Glass pill capsule holding ONLY 3 icon buttons:
 *   1) 手账, 2) + 导入 menu, 3) ··· 更多 menu consolidating all secondary shelf tools.
 * - Optional collapsible inline search bar when toggled from `··· 更多 -> 搜索书架`.
 */
@Composable
private fun BookshelfHeader(
    state: BookshelfUiState,
    collectionState: BookCollectionUiState,
    palette: AppSkinPalette,
    radarRunning: Boolean,
    activeDownloadsCount: Int,
    onSelectCategory: (BookMediaCategory?) -> Unit,
    onSelectCollection: (BookCollectionUi?) -> Unit,
    onSelectLayoutMode: (BookshelfLayoutMode) -> Unit,
    onToggleShowcaseFullscreen: () -> Unit,
    onSelectSortMode: (BookshelfSortMode) -> Unit,
    onToggleSearchBar: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onDismissSearchBar: () -> Unit,
    onOpenJournal: () -> Unit,
    onStartRadar: () -> Unit,
    onOpenGlobalSearch: () -> Unit,
    onOpenDownloadCenter: () -> Unit,
    onOpenWiFiTransfer: () -> Unit,
    onOpenCollections: () -> Unit,
    onOpenBlindBox: () -> Unit,
    onOpenFattenGoals: () -> Unit,
    onToggleBatchEditing: () -> Unit,
    onOpenPrivateVault: () -> Unit,
    onOpenHealthCheck: () -> Unit,
    onOpenBooklistPoster: () -> Unit,
    onImportLocalBook: () -> Unit
) {
    var showScopeMenu by remember { mutableStateOf(false) }
    var showImportMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var expandLayoutSubmenu by remember { mutableStateOf(false) }
    var expandSortSubmenu by remember { mutableStateOf(false) }

    val activeCollectionName = remember(state.selectedCollectionId, collectionState.collections) {
        collectionState.collections.firstOrNull { it.id == state.selectedCollectionId }?.name
    }
    val hasActiveFilter = state.selectedCategory != null || state.selectedCollectionId != null
    val scopeLabel = state.scopeLabel(activeCollectionName)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: "书架" + 1 adjacent Liquid Glass scope dropdown capsule
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "书架",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.inkPrimary
                )

                Box {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .liquidGlassSurface(
                                palette = palette,
                                shape = CapsuleShape,
                                interactive = true,
                                tintOverride = if (hasActiveFilter) palette.accent.copy(alpha = 0.12f) else null
                            )
                            .clickable { showScopeMenu = true }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = scopeLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (hasActiveFilter) palette.accent else palette.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "切换分组或媒介筛选",
                            tint = if (hasActiveFilter) palette.accent else palette.inkSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showScopeMenu,
                        onDismissRequest = { showScopeMenu = false },
                        containerColor = palette.cardElevated
                    ) {
                        Text(
                            text = "分组 / 合集筛选",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkMuted,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "全部书籍 (${state.inShelfBooks.size})",
                                    color = if (state.selectedCollectionId == null) palette.accent else palette.inkPrimary
                                )
                            },
                            trailingIcon = if (state.selectedCollectionId == null) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                onSelectCollection(null)
                                showScopeMenu = false
                            }
                        )
                        collectionState.collections.forEach { col ->
                            val isSelected = state.selectedCollectionId == col.id
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${col.name} (${col.bookIds.size})",
                                        color = if (isSelected) palette.accent else palette.inkPrimary
                                    )
                                },
                                trailingIcon = if (isSelected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp)) }
                                } else null,
                                onClick = {
                                    onSelectCollection(col)
                                    showScopeMenu = false
                                }
                            )
                        }

                        HorizontalDivider(color = palette.cardBorder, modifier = Modifier.padding(vertical = 4.dp))

                        Text(
                            text = "媒介类型",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkMuted,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "全部类型",
                                    color = if (state.selectedCategory == null) palette.accent else palette.inkPrimary
                                )
                            },
                            trailingIcon = if (state.selectedCategory == null) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                onSelectCategory(null)
                                showScopeMenu = false
                            }
                        )
                        BookMediaCategory.entries.forEach { category ->
                            val count = state.mediaCount(category)
                            val isSelected = state.selectedCategory == category
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${category.label} ($count)",
                                        color = if (isSelected) palette.accent else palette.inkPrimary
                                    )
                                },
                                trailingIcon = if (isSelected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp)) }
                                } else null,
                                onClick = {
                                    onSelectCategory(category)
                                    showScopeMenu = false
                                }
                            )
                        }
                    }
                }
            }

            // Right: 1 unified Liquid Glass pill capsule with ONLY 3 icon buttons (手账 / + 导入 / ··· 更多)
            Row(
                modifier = Modifier
                    .liquidGlassSurface(palette = palette, shape = CapsuleShape, interactive = true)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // 1) Journal shortcut
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = "阅读手账"
                        }
                        .clickable(onClick = onOpenJournal),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BarChart,
                        contentDescription = null,
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // 2) + Import menu
                Box {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .semantics {
                                role = Role.Button
                                contentDescription = "导入书籍或局域网传书"
                            }
                            .clickable { showImportMenu = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showImportMenu,
                        onDismissRequest = { showImportMenu = false },
                        containerColor = palette.cardElevated
                    ) {
                        DropdownMenuItem(
                            text = { Text("从文件导入书籍 / 主题 / 书源", color = palette.inkPrimary) },
                            onClick = {
                                showImportMenu = false
                                onImportLocalBook()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("局域网 Wi-Fi 传书", color = palette.inkPrimary) },
                            onClick = {
                                showImportMenu = false
                                onOpenWiFiTransfer()
                            }
                        )
                    }
                }

                // 3) ··· More menu consolidating all secondary shelf tools
                Box {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .semantics {
                                role = Role.Button
                                contentDescription = "更多书架功能"
                            }
                            .clickable {
                                expandLayoutSubmenu = false
                                expandSortSubmenu = false
                                showMoreMenu = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = null,
                            tint = if (radarRunning) palette.accent else palette.inkPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false },
                        containerColor = palette.cardElevated
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (state.isSearchBarVisible) "收起书架搜索" else "搜索书架",
                                    color = palette.inkPrimary
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onToggleSearchBar()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("全书库全文检索", color = palette.inkPrimary) },
                            onClick = {
                                showMoreMenu = false
                                onOpenGlobalSearch()
                            }
                        )

                        HorizontalDivider(color = palette.cardBorder)

                        DropdownMenuItem(
                            text = {
                                Text(
                                    "书架视图（${state.layoutMode.displayName}）",
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkPrimary
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = palette.inkMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            onClick = { expandLayoutSubmenu = !expandLayoutSubmenu }
                        )
                        if (expandLayoutSubmenu) {
                            BookshelfLayoutMode.entries.forEach { mode ->
                                val selected = state.layoutMode == mode
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "  · ${mode.displayName}",
                                            color = if (selected) palette.accent else palette.inkSecondary
                                        )
                                    },
                                    trailingIcon = if (selected) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp)) }
                                    } else null,
                                    onClick = {
                                        onSelectLayoutMode(mode)
                                        showMoreMenu = false
                                    }
                                )
                            }
                            if (state.layoutMode.isInteractiveShowcase) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (state.isShowcaseFullscreen) "  · 切换为展区 + 下方藏书网格" else "  · 切换为全屏沉浸展区",
                                            color = palette.accent
                                        )
                                    },
                                    onClick = {
                                        onToggleShowcaseFullscreen()
                                        showMoreMenu = false
                                    }
                                )
                            }
                        }

                        DropdownMenuItem(
                            text = {
                                Text(
                                    "排序方式（${state.sortMode.displayName}）",
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkPrimary
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = palette.inkMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            onClick = { expandSortSubmenu = !expandSortSubmenu }
                        )
                        if (expandSortSubmenu) {
                            BookshelfSortMode.entries.forEach { order ->
                                val selected = state.sortMode == order
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "  · ${order.displayName}",
                                            color = if (selected) palette.accent else palette.inkSecondary
                                        )
                                    },
                                    trailingIcon = if (selected) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp)) }
                                    } else null,
                                    onClick = {
                                        onSelectSortMode(order)
                                        showMoreMenu = false
                                    }
                                )
                            }
                        }

                        HorizontalDivider(color = palette.cardBorder)

                        DropdownMenuItem(
                            text = { Text("作品合集", color = palette.inkPrimary) },
                            onClick = {
                                showMoreMenu = false
                                onOpenCollections()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("书荒盲盒 · 今日抽书", color = palette.inkPrimary) },
                            onClick = {
                                showMoreMenu = false
                                onOpenBlindBox()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("书架一键体检", color = palette.inkPrimary) },
                            onClick = {
                                showMoreMenu = false
                                onOpenHealthCheck()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("养肥开宰提醒", color = palette.inkPrimary) },
                            onClick = {
                                showMoreMenu = false
                                onOpenFattenGoals()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (state.isBatchEditing) "完成批量管理" else "批量整理书籍",
                                    color = if (state.isBatchEditing) palette.accent else palette.inkPrimary
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onToggleBatchEditing()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (state.privateBooks.isNotEmpty()) "藏书暗格（${state.privateBooks.size}）" else "藏书暗格（私密书架）",
                                    color = palette.inkPrimary
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onOpenPrivateVault()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("书单海报", color = palette.inkPrimary) },
                            onClick = {
                                showMoreMenu = false
                                onOpenBooklistPoster()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (activeDownloadsCount > 0) "离线下载中心（$activeDownloadsCount）" else "离线下载中心",
                                    color = palette.inkPrimary
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onOpenDownloadCenter()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (radarRunning) "追更雷达（扫描中）" else "追更雷达",
                                    color = if (radarRunning) palette.accent else palette.inkPrimary
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onStartRadar()
                            }
                        )
                    }
                }
            }
        }

        // Collapsible inline shelf search bar (toggled via `··· 更多 -> 搜索书架`)
        AnimatedVisibility(
            visible = state.isSearchBarVisible,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 46.dp)
                    .liquidGlassSurface(palette = palette, shape = CapsuleShape, interactive = true)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = palette.inkSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (state.searchQuery.isEmpty()) {
                        Text("筛选当前书架书名或作者...", fontSize = 13.sp, color = palette.inkMuted)
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = palette.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (state.searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { onSearchQueryChange("") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = "清空搜索词",
                            tint = palette.inkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismissSearchBar),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭书架搜索",
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookshelfGridBookCard(
    book: BookEntity,
    palette: AppSkinPalette,
    isBatchEditing: Boolean = false,
    isBatchSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            BookCoverArtwork(
                book = book,
                palette = palette,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
            )
            if (isBatchEditing) {
                BatchSelectionBadge(
                    selected = isBatchSelected,
                    palette = palette,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                )
            }
        }
        Text(
            text = book.title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.inkPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatProgressLabel(book),
                fontSize = 11.sp,
                color = palette.inkMuted,
                maxLines = 1
            )
            if (book.isPinned) {
                Text(
                    text = "置顶",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.accent
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookshelfListBookRow(
    book: BookEntity,
    palette: AppSkinPalette,
    isBatchEditing: Boolean = false,
    isBatchSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    LightweightStudyCard(
        palette = palette,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isBatchEditing) {
                BatchSelectionBadge(selected = isBatchSelected, palette = palette)
            }
            BookCoverArtwork(
                book = book,
                palette = palette,
                compact = true,
                modifier = Modifier
                    .width(56.dp)
                    .height(78.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = book.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (book.isPinned) {
                        Text(
                            text = "置顶",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accent
                        )
                    }
                }
                Text(
                    text = "${book.author} · ${book.readingStatus.displayName}",
                    fontSize = 12.sp,
                    color = palette.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                BookProgressBar(progress = book.shelfReadingProgress.toFloat(), palette = palette)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatProgressLabel(book),
                        fontSize = 11.sp,
                        color = palette.inkMuted
                    )
                    if (book.unreadChapterCount > 0) {
                        UnreadChapterBadge(count = book.unreadChapterCount)
                    }
                }
            }
        }
    }
}

@Composable
private fun BookshelfWoodenPlankRow(
    rowBooks: List<BookEntity>,
    columns: Int,
    palette: AppSkinPalette,
    onOpenBook: (BookEntity) -> Unit,
    onOpenActionSheet: (BookEntity) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            for (index in 0 until columns) {
                val book = rowBooks.getOrNull(index)
                if (book != null) {
                    Box(modifier = Modifier.weight(1f)) {
                        BookshelfGridBookCard(
                            book = book,
                            palette = palette,
                            onClick = { onOpenBook(book) },
                            onLongClick = { onOpenActionSheet(book) }
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        // Wooden shelf plank using `AppSkinPalette.shelfTop` / `shelfBottom` / `shelfShadow`
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .shadow(
                    elevation = 6.dp,
                    shape = RoundedCornerShape(6.dp),
                    ambientColor = palette.shelfShadow,
                    spotColor = palette.shelfShadow
                )
                .clip(RoundedCornerShape(6.dp))
                .background(
                    Brush.verticalGradient(listOf(palette.shelfTop, palette.shelfBottom))
                )
        )
    }
}

@Composable
private fun BookCoverArtwork(
    book: BookEntity,
    palette: AppSkinPalette,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val cloth = remember(book.id) { AppSkinPalette.covers.cloth(book.id) }
    val shape = RoundedCornerShape(if (compact) 8.dp else 11.dp)

    Box(
        modifier = modifier
            .shadow(
                elevation = if (compact) 3.dp else 6.dp,
                shape = shape,
                ambientColor = palette.shelfShadow.copy(alpha = 0.55f),
                spotColor = palette.shelfShadow.copy(alpha = 0.55f)
            )
            .clip(shape)
            .background(Brush.verticalGradient(listOf(cloth.top, cloth.bottom)))
    ) {
        // Subtle spine fold crease on leading edge
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(if (compact) 4.dp else 6.dp)
                .fillMaxSize()
                .background(AppSkinPalette.covers.highlight.copy(alpha = 0.14f))
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (compact) 6.dp else 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = book.title,
                fontSize = if (compact) 10.sp else 13.sp,
                fontWeight = FontWeight.Bold,
                color = AppSkinPalette.covers.titleInk,
                maxLines = if (compact) 3 else 4,
                overflow = TextOverflow.Ellipsis,
                lineHeight = if (compact) 13.sp else 17.sp
            )

            if (!compact) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = book.author,
                        fontSize = 10.sp,
                        color = AppSkinPalette.covers.titleInk.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    BookProgressBar(
                        progress = book.shelfReadingProgress.toFloat(),
                        palette = palette,
                        trackColor = AppSkinPalette.covers.highlight.copy(alpha = 0.22f),
                        fillColor = cloth.accent
                    )
                }
            }
        }

        val mediaBadge = bookMediaBadgeLabel(book)
        if (mediaBadge != null && !compact) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(CapsuleShape)
                    .background(AppSkinPalette.covers.shade.copy(alpha = 0.56f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mediaBadge,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppSkinPalette.covers.titleInk,
                    maxLines = 1
                )
            }
        }

        if (book.unreadChapterCount > 0 && !compact) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
            ) {
                UnreadChapterBadge(count = book.unreadChapterCount)
            }
        }
    }
}

@Composable
private fun UnreadChapterBadge(count: Int) {
    val label = if (count > 99) "+99" else "+$count"
    Box(
        modifier = Modifier
            .clip(CapsuleShape)
            .background(AppSkinPalette.covers.updateBadge)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = AppSkinPalette.covers.titleInk,
            maxLines = 1
        )
    }
}

@Composable
private fun BookProgressBar(
    progress: Float,
    palette: AppSkinPalette,
    trackColor: androidx.compose.ui.graphics.Color = palette.cardBorder,
    fillColor: androidx.compose.ui.graphics.Color = palette.accent
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(CapsuleShape)
            .background(trackColor)
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .height(3.dp)
                    .clip(CapsuleShape)
                    .background(fillColor)
            )
        }
    }
}

@Composable
private fun BookshelfEmptyCard(
    selectedCategory: BookMediaCategory?,
    palette: AppSkinPalette,
    onResetFilter: () -> Unit,
    onImportLocalBook: () -> Unit
) {
    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (selectedCategory == null) "书架空空如也" else "暂无${selectedCategory.label}",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.inkPrimary
            )
            Text(
                text = if (selectedCategory == null) {
                    "导入本地 TXT / EPUB / MOBI / AZW3 电子书，或在发现页订阅书源开始阅读。"
                } else {
                    "当前分类下还没有书籍，可切换回全部或导入新书。"
                },
                fontSize = 13.sp,
                color = palette.inkSecondary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (selectedCategory != null) {
                    LiquidGlassCapsuleButton(onClick = onResetFilter, palette = palette) {
                        Text("查看全部")
                    }
                }
                LiquidGlassProminentButton(onClick = onImportLocalBook, palette = palette) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("导入本地电子书")
                }
            }
        }
    }
}

@Composable
private fun BookActionSheetContent(
    book: BookEntity,
    palette: AppSkinPalette,
    onOpenAudioPlayer: () -> Unit,
    onStartMangaOfflineCache: () -> Unit,
    onExportBookNotes: () -> Unit,
    onConvertTxtToEpub: () -> Unit,
    onOpenTxtRepair: () -> Unit,
    onTogglePin: () -> Unit,
    onChangeStatus: (BookReadingStatus) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${book.author} · ${book.sourceType.displayName}",
                    fontSize = 12.sp,
                    color = palette.inkMuted
                )
            }
            LiquidGlassIconOrb(
                onClick = onDismiss,
                palette = palette,
                contentDescription = "关闭操作菜单"
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }

        // Reading status selector row (all 6 iOS statuses)
        Text(
            text = "阅读状态",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.inkSecondary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BookReadingStatus.entries.forEach { status ->
                val selected = book.readingStatus == status
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(CapsuleShape)
                        .background(
                            if (selected) palette.accent.copy(alpha = 0.14f) else palette.cardSurface
                        )
                        .semantics {
                            role = Role.RadioButton
                            contentDescription = status.displayName
                        }
                        .clickable { onChangeStatus(status) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = status.displayName,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) palette.accent else palette.inkPrimary
                    )
                }
            }
        }

        HorizontalDivider(color = palette.cardBorder)

        // Contextual Phase 3 media & study actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!book.isVideoBook) {
                LiquidGlassCapsuleButton(onClick = onOpenAudioPlayer, palette = palette) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("进入听书", fontSize = 12.sp)
                }
            }
            if (book.isMangaBook) {
                LiquidGlassCapsuleButton(onClick = onStartMangaOfflineCache, palette = palette) {
                    Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("漫画离线缓存", fontSize = 12.sp)
                }
            }
            if (book.sourceType == BookSourceType.LOCAL_TXT) {
                LiquidGlassCapsuleButton(onClick = onConvertTxtToEpub, palette = palette) {
                    Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("净化转为 EPUB", fontSize = 12.sp)
                }
                LiquidGlassCapsuleButton(onClick = onOpenTxtRepair, palette = palette) {
                    Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("TXT 编码与分章修复", fontSize = 12.sp)
                }
            }
            LiquidGlassCapsuleButton(onClick = onExportBookNotes, palette = palette) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("导出笔记", fontSize = 12.sp)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiquidGlassCapsuleButton(
                onClick = onTogglePin,
                palette = palette,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(if (book.isPinned) "取消置顶" else "置顶书籍")
            }

            LiquidGlassCapsuleButton(
                onClick = onDelete,
                palette = palette,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = null,
                    tint = palette.destructiveInk,
                    modifier = Modifier.size(18.dp)
                )
                Text("移出书架", color = palette.destructiveInk)
            }
        }
    }
}

private fun formatProgressLabel(book: BookEntity): String {
    val pct = (book.shelfReadingProgress * 100.0).roundToInt().coerceIn(0, 100)
    return if (book.totalChapters > 0) {
        if (pct == 0) "未读 · 共 ${book.totalChapters} ${book.resolvedMediaCategory.unitLabel}"
        else "已读 $pct% · ${book.currentChapterIndex + 1}/${book.totalChapters}"
    } else {
        "未开始阅读"
    }
}
