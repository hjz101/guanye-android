package com.novelreader.app.feature.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.providers.ExploreCategory
import com.novelreader.app.core.providers.SearchBookResult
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

/**
 * Phase 2 Liquid Glass Discover screen with:
 * - Aggregated multi-source search trigger pill
 * - Enabled-source Explore category storefronts (`ExploreCategory` chips + book grid/list)
 * - Source list fallback / import prompt
 */
@Composable
fun DiscoverScreen(
    sources: List<DiscoverSourceSummary> = emptyList(),
    exploreBooks: List<SearchBookResult> = emptyList(),
    isLoadingExplore: Boolean = false,
    isLoadingMoreExplore: Boolean = false,
    exploreHasMore: Boolean = false,
    exploreError: String? = null,
    onOpenSearchOverlay: () -> Unit = {},
    onSelectSource: (DiscoverSourceSummary) -> Unit = {},
    onSelectExploreCategory: (source: DiscoverSourceSummary, category: ExploreCategory) -> Unit = { _, _ -> },
    onLoadNextExplorePage: (source: DiscoverSourceSummary, category: ExploreCategory) -> Unit = { _, _ -> },
    onOpenBookDetail: (result: SearchBookResult, alternates: List<SearchBookResult>) -> Unit = { _, _ -> },
    onManageSources: () -> Unit = {},
    booklistPlazaItems: List<CommunityBooklistUi> = emptyList(),
    isLoadingBooklistPlaza: Boolean = false,
    booklistPlazaError: String? = null,
    onOpenBooklistPlaza: (() -> Unit)? = null,
    onRefreshBooklistPlaza: (BooklistPlazaSort, String) -> Unit = { _, _ -> },
    onToggleBooklistLike: (String) -> Unit = {},
    onImportBooklistBook: (booklistId: String, bookTitle: String) -> Unit = { _, _ -> },
    onPublishBooklist: (title: String, description: String, bookTitles: List<String>) -> Unit = { _, _, _ -> },
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    var showInlineBooklistPlaza by rememberSaveable { mutableStateOf(false) }
    if (showInlineBooklistPlaza) {
        BooklistPlazaScreen(
            booklists = booklistPlazaItems,
            isLoading = isLoadingBooklistPlaza,
            errorMessage = booklistPlazaError,
            onBack = { showInlineBooklistPlaza = false },
            onRefresh = onRefreshBooklistPlaza,
            onToggleLike = onToggleBooklistLike,
            onImportOrSearchBook = onImportBooklistBook,
            onPublishBooklist = onPublishBooklist,
            dockVisibility = dockVisibility,
            modifier = modifier
        )
        return
    }
    val holder = remember { DiscoverStateHolder(initialSources = sources) }
    LaunchedEffect(sources) { holder.setSources(sources) }
    LaunchedEffect(exploreBooks, exploreError, isLoadingExplore) {
        if (isLoadingExplore) {
            holder.setExploreLoading(true)
        } else {
            holder.setExploreBooks(exploreBooks, exploreError)
        }
    }
    val state by holder.uiState.collectAsState()
    val palette = LocalAppSkinPalette.current
    val scrollConnection = dockVisibility?.let { rememberDockScrollCollapseConnection(it) }
    val scrollModifier = if (scrollConnection != null) {
        Modifier.nestedScroll(scrollConnection)
    } else {
        Modifier
    }

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val columns = AdaptiveLayoutMetrics.discoverGridColumns(maxWidth.value)

            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .then(scrollModifier),
                contentPadding = PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = 14.dp,
                    bottom = 112.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Legado 3.0 聚合书城与 OPDS",
                                    fontSize = 12.sp,
                                    color = palette.inkMuted
                                )
                                Text(
                                    text = "发现",
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.inkPrimary
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LiquidGlassCapsuleButton(
                                    onClick = {
                                        if (onOpenBooklistPlaza != null) {
                                            onOpenBooklistPlaza()
                                        } else {
                                            showInlineBooklistPlaza = true
                                        }
                                    },
                                    palette = palette
                                ) {
                                    Text("书荒广场", fontSize = 12.sp)
                                }
                                LiquidGlassIconOrb(
                                    onClick = onManageSources,
                                    palette = palette,
                                    contentDescription = "导入或管理书源"
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }

                        // Aggregated Liquid Glass search pill
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .liquidGlassSurface(
                                    palette = palette,
                                    shape = CapsuleShape,
                                    interactive = true
                                )
                                .clickable(onClick = onOpenSearchOverlay)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = palette.inkSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "多源聚合搜索书名、作者或关键词",
                                fontSize = 14.sp,
                                color = palette.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Explore storefront source selector + ExploreCategory chips
                        if (state.exploreSources.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                state.exploreSources.forEach { src ->
                                    val isActive = state.activeExploreSource?.id == src.id
                                    DiscoverGroupChip(
                                        label = src.name,
                                        selected = isActive,
                                        palette = palette,
                                        onClick = {
                                            holder.selectExploreSource(src.id)
                                            src.exploreCategories
                                                .firstOrNull { !DiscoverExploreHelper.isSettingsActionCategory(it) }
                                                ?.let { firstCat -> onSelectExploreCategory(src, firstCat) }
                                        }
                                    )
                                }
                            }

                            state.activeExploreSource?.let { activeSource ->
                                val visibleCategories = remember(activeSource.exploreCategories) {
                                    activeSource.exploreCategories.filterNot {
                                        DiscoverExploreHelper.isSettingsActionCategory(it)
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    visibleCategories.forEach { category ->
                                        val selected = state.selectedExploreCategoryUrl == category.url
                                        Box(
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 40.dp)
                                                .liquidGlassSurface(
                                                    palette = palette,
                                                    shape = CapsuleShape,
                                                    interactive = true,
                                                    tintOverride = if (selected) {
                                                        palette.accent.copy(alpha = 0.16f)
                                                    } else null
                                                )
                                                .clickable {
                                                    holder.selectExploreCategory(category.url)
                                                    onSelectExploreCategory(activeSource, category)
                                                }
                                                .padding(horizontal = 14.dp, vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = category.title,
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = if (selected) palette.accent else palette.inkPrimary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (state.availableGroups.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DiscoverGroupChip(
                                    label = "全部书源",
                                    selected = state.activeGroupFilter == null,
                                    palette = palette,
                                    onClick = { holder.selectGroupFilter(null) }
                                )
                                state.availableGroups.forEach { group ->
                                    DiscoverGroupChip(
                                        label = group,
                                        selected = state.activeGroupFilter == group,
                                        palette = palette,
                                        onClick = { holder.selectGroupFilter(group) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Storefront books when Explore results are loaded
                if (state.isLoadingExplore) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "explore-loading") {
                        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "正在加载发现分类榜单...",
                                fontSize = 14.sp,
                                color = palette.inkSecondary,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else if (!state.exploreError.isNullOrBlank()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "explore-error") {
                        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = state.exploreError.orEmpty(),
                                fontSize = 13.sp,
                                color = palette.destructiveInk,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else if (state.exploreBooks.isNotEmpty()) {
                    items(
                        state.exploreBooks,
                        key = { "${it.sourceIdentifier}:${it.bookUrl}" }
                    ) { result ->
                        DiscoverResultBookCard(
                            result = result,
                            sourceCount = 1,
                            palette = palette,
                            onClick = { onOpenBookDetail(result, emptyList()) }
                        )
                    }
                    val activeSrc = state.activeExploreSource
                    val activeCat = activeSrc?.exploreCategories?.firstOrNull { it.url == state.selectedExploreCategoryUrl }
                    if (activeSrc != null && activeCat != null) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "explore-pagination-footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    isLoadingMoreExplore -> {
                                        Text(
                                            text = "正在加载下一页…",
                                            fontSize = 13.sp,
                                            color = palette.inkSecondary
                                        )
                                    }
                                    exploreHasMore -> {
                                        if (state.exploreBooks.size >= 6) {
                                            LaunchedEffect(state.exploreBooks.size, activeSrc.id, activeCat.url) {
                                                onLoadNextExplorePage(activeSrc, activeCat)
                                            }
                                        }
                                        LiquidGlassCapsuleButton(
                                            onClick = { onLoadNextExplorePage(activeSrc, activeCat) },
                                            palette = palette
                                        ) {
                                            Text("加载更多", fontSize = 13.sp, color = palette.accent)
                                        }
                                    }
                                    else -> {
                                        Text(
                                            text = "已加载全部 ${state.exploreBooks.size} 本",
                                            fontSize = 12.sp,
                                            color = palette.inkMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (state.enabledSources.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "暂未启用发现书源",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.inkPrimary
                                )
                                Text(
                                    text = "导入 Legado 3.0 JSON 书源或配置自有 API / OPDS 后，即可在此按分类探索书城榜单。",
                                    fontSize = 13.sp,
                                    color = palette.inkSecondary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                LiquidGlassProminentButton(
                                    onClick = onManageSources,
                                    palette = palette
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text("导入书源")
                                }
                            }
                        }
                    }
                } else {
                    items(state.enabledSources, key = { it.id }) { source ->
                        LightweightStudyCard(
                            palette = palette,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSource(source) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 64.dp)
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = source.name,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (source.exploreCategories.isNotEmpty()) {
                                            "${source.group} · ${source.exploreCategories.size} 个发现分类"
                                        } else {
                                            source.group
                                        },
                                        fontSize = 12.sp,
                                        color = palette.inkSecondary
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = palette.inkMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Aggregated Multi-Source Search & Local Full-Library Search screen mounted by the detached
 * **+1 circular Liquid Glass Search orb** (`RootTab.SEARCH`).
 * - Segmented Liquid Glass pill switches between **"全网聚合搜书"** and **"本地全库检索"**.
 */
@Composable
fun SearchOverlayScreen(
    initialQuery: String = "",
    initialMode: SearchOverlayMode = SearchOverlayMode.ONLINE_AGGREGATE,
    focusToken: Int = 0,
    aggregatedState: AggregatedSearchUiState? = null,
    localSearchState: LocalLibrarySearchUiState = LocalLibrarySearchUiState(),
    onQueryChange: ((String) -> Unit)? = null,
    onSubmitSearch: (String) -> Unit = {},
    onSubmitLocalSearch: (String) -> Unit = {},
    onOpenBookDetail: (result: SearchBookResult, alternates: List<SearchBookResult>) -> Unit = { _, _ -> },
    onOpenLocalHit: (bookId: String, chapterIndex: Int, charOffset: Int) -> Unit = { _, _, _ -> },
    onClearHistory: (() -> Unit)? = null,
    onClose: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val internalHolder = remember { AggregatedSearchStateHolder() }
    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank() && aggregatedState == null) {
            internalHolder.updateQuery(initialQuery)
        }
    }
    val internalState by internalHolder.uiState.collectAsState()
    val effectiveState = aggregatedState ?: internalState

    SearchOverlayScreen(
        state = effectiveState,
        localSearchState = localSearchState,
        initialMode = initialMode,
        focusToken = focusToken,
        onQueryChange = { next ->
            if (onQueryChange != null) onQueryChange(next)
            else internalHolder.updateQuery(next)
        },
        onSubmitSearch = { raw ->
            if (aggregatedState == null) {
                internalHolder.beginSearch(raw, emptyList())?.let(onSubmitSearch)
            } else {
                val trimmed = raw.trim()
                if (trimmed.isNotEmpty()) onSubmitSearch(trimmed)
            }
        },
        onSubmitLocalSearch = { raw ->
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty()) onSubmitLocalSearch(trimmed)
        },
        onSelectRecentQuery = { keyword ->
            if (onQueryChange != null) onQueryChange(keyword)
            else internalHolder.updateQuery(keyword)
            onSubmitSearch(keyword)
        },
        onOpenBookDetail = onOpenBookDetail,
        onOpenLocalHit = onOpenLocalHit,
        onClearHistory = onClearHistory ?: internalHolder::clearHistory,
        onClose = onClose,
        modifier = modifier
    )
}

@Composable
fun SearchOverlayScreen(
    state: AggregatedSearchUiState,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onSelectRecentQuery: (String) -> Unit,
    onOpenBookDetail: (result: SearchBookResult, alternates: List<SearchBookResult>) -> Unit,
    onClearHistory: () -> Unit,
    onClose: () -> Unit,
    localSearchState: LocalLibrarySearchUiState = LocalLibrarySearchUiState(),
    initialMode: SearchOverlayMode = SearchOverlayMode.ONLINE_AGGREGATE,
    focusToken: Int = 0,
    onSubmitLocalSearch: (String) -> Unit = {},
    onOpenLocalHit: (bookId: String, chapterIndex: Int, charOffset: Int) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)
    val palette = LocalAppSkinPalette.current
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(focusToken) {
        runCatching {
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }
    var modeName by rememberSaveable(initialMode) { mutableStateOf(initialMode.name) }
    val activeMode = remember(modeName) {
        SearchOverlayMode.entries.firstOrNull { it.name == modeName }
            ?: SearchOverlayMode.ONLINE_AGGREGATE
    }
    var localKindFilter by rememberSaveable { mutableStateOf<String?>(null) }

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .liquidGlassSurface(
                            palette = palette,
                            shape = CapsuleShape,
                            interactive = true
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (state.query.isEmpty()) {
                            Text(
                                text = if (activeMode == SearchOverlayMode.ONLINE_AGGREGATE) {
                                    "多源聚合搜索书名、作者或关键词..."
                                } else {
                                    "检索本地书籍、章节正文、书签与笔记..."
                                },
                                fontSize = 14.sp,
                                color = palette.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = state.query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = palette.inkPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(palette.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (activeMode == SearchOverlayMode.ONLINE_AGGREGATE) {
                                        onSubmitSearch(state.query)
                                    } else {
                                        onSubmitLocalSearch(state.query)
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocusRequester)
                        )
                    }
                    if (state.query.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CapsuleShape)
                                .clickable { onQueryChange("") },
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
                }

                LiquidGlassIconOrb(
                    onClick = onClose,
                    palette = palette,
                    contentDescription = "关闭搜索"
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = palette.inkPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Segmented mode pill: "全网聚合搜书" vs "本地全库检索"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassSurface(palette = palette, shape = CapsuleShape, interactive = true)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SearchOverlayMode.entries.forEach { mode ->
                    val selected = mode == activeMode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(CapsuleShape)
                            .background(
                                if (selected) palette.accent.copy(alpha = 0.14f)
                                else palette.cardSurface.copy(alpha = 0f)
                            )
                            .clickable {
                                modeName = mode.name
                                if (state.query.isNotBlank()) {
                                    if (mode == SearchOverlayMode.LOCAL_LIBRARY) {
                                        onSubmitLocalSearch(state.query)
                                    } else {
                                        onSubmitSearch(state.query)
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.displayName,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) palette.accent else palette.inkPrimary,
                            maxLines = 1
                        )
                    }
                }
            }

            if (activeMode == SearchOverlayMode.LOCAL_LIBRARY) {
                LocalLibrarySearchBody(
                    query = state.query.ifBlank { localSearchState.query },
                    localSearchState = localSearchState,
                    selectedKind = localKindFilter,
                    onSelectKind = { localKindFilter = it },
                    onOpenLocalHit = onOpenLocalHit,
                    palette = palette,
                    modifier = Modifier.weight(1f)
                )
            } else {
                // Live per-source aggregated progress strip
                if (state.totalSources > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlassSurface(palette = palette, shape = CapsuleShape)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (state.isSearching) {
                                "聚合搜索中 · 已完成 ${state.completedSources}/${state.totalSources} 源"
                            } else {
                                "聚合完成 · ${state.groups.size} 本书（共 ${state.totalHits} 条源命中）"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.inkPrimary
                        )
                        if (state.failedSources > 0) {
                            Text(
                                text = "${state.failedSources} 源失败",
                                fontSize = 11.sp,
                                color = palette.inkMuted
                            )
                        }
                    }
                }

                if (state.groups.isEmpty() && state.recentQueries.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "最近搜索",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkSecondary
                        )
                        LiquidGlassCapsuleButton(onClick = onClearHistory, palette = palette) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                            Text("清空", fontSize = 12.sp)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.recentQueries.forEach { keyword ->
                            LiquidGlassCapsuleButton(
                                onClick = { onSelectRecentQuery(keyword) },
                                palette = palette
                            ) {
                                Text(keyword, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                if (state.groups.isEmpty()) {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = when {
                                    state.isSearching -> "正在并行检索已启用的书源..."
                                    state.query.isBlank() -> "准备开始聚合搜索"
                                    else -> "搜索「${state.query}」暂无结果"
                                },
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "同名同作者结果将自动合并为一个卡片，并展示可用书源数量，点击可一键换源。",
                                fontSize = 13.sp,
                                color = palette.inkSecondary
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 112.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(state.groups, key = { it.groupKey }) { group ->
                            DiscoverResultBookCard(
                                result = group.primaryResult,
                                sourceCount = group.sourceCount,
                                palette = palette,
                                onClick = { onOpenBookDetail(group.primaryResult, group.alternateResults) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalLibrarySearchBody(
    query: String,
    localSearchState: LocalLibrarySearchUiState,
    selectedKind: String?,
    onSelectKind: (String?) -> Unit,
    onOpenLocalHit: (bookId: String, chapterIndex: Int, charOffset: Int) -> Unit,
    palette: AppSkinPalette,
    modifier: Modifier = Modifier
) {
    val displayedHits = remember(localSearchState.hits, selectedKind) {
        if (selectedKind == null) localSearchState.hits
        else localSearchState.hits.filter { it.matchKindLabel == selectedKind }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (localSearchState.availableMatchKinds.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DiscoverGroupChip(
                    label = "全部(${localSearchState.hits.size})",
                    selected = selectedKind == null,
                    palette = palette,
                    onClick = { onSelectKind(null) }
                )
                localSearchState.availableMatchKinds.forEach { kind ->
                    DiscoverGroupChip(
                        label = kind,
                        selected = selectedKind == kind,
                        palette = palette,
                        onClick = { onSelectKind(kind) }
                    )
                }
            }
        }

        when {
            localSearchState.isSearching -> {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "正在检索本地书架、缓存章节、书签与笔记...",
                        fontSize = 14.sp,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }

            !localSearchState.errorMessage.isNullOrBlank() -> {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = localSearchState.errorMessage.orEmpty(),
                        fontSize = 13.sp,
                        color = palette.destructiveInk,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }

            displayedHits.isEmpty() -> {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (query.isBlank()) "本地全库全文检索" else "本地未找到「$query」",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "跨书检索本地 TXT 字节索引、已缓存章节正文、书签与划线笔记，点击结果精准跳转至正文位置。",
                            fontSize = 13.sp,
                            color = palette.inkSecondary
                        )
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(displayedHits, key = { it.id }) { hit ->
                        LightweightStudyCard(
                            palette = palette,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenLocalHit(hit.bookId, hit.chapterIndex, hit.charOffset) }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = hit.bookTitle,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(CapsuleShape)
                                            .background(palette.accent.copy(alpha = 0.14f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = hit.matchKindLabel,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.accent
                                        )
                                    }
                                }

                                if (hit.chapterTitle.isNotBlank()) {
                                    Text(
                                        text = hit.chapterTitle,
                                        fontSize = 12.sp,
                                        color = palette.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Text(
                                    text = buildHighlightedSnippet(hit.snippet, query, palette),
                                    fontSize = 13.sp,
                                    color = palette.inkPrimary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 19.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildHighlightedSnippet(
    snippet: String,
    query: String,
    palette: AppSkinPalette
) = buildAnnotatedString {
    val cleanQuery = query.trim()
    if (cleanQuery.isEmpty()) {
        append(snippet)
        return@buildAnnotatedString
    }
    var cursor = 0
    while (cursor < snippet.length) {
        val idx = snippet.indexOf(cleanQuery, startIndex = cursor, ignoreCase = true)
        if (idx < 0) {
            append(snippet.substring(cursor))
            break
        }
        if (idx > cursor) append(snippet.substring(cursor, idx))
        withStyle(
            SpanStyle(
                color = palette.accent,
                fontWeight = FontWeight.Bold,
                background = palette.accent.copy(alpha = 0.14f)
            )
        ) {
            append(snippet.substring(idx, idx + cleanQuery.length))
        }
        cursor = idx + cleanQuery.length
    }
}

@Composable
internal fun DiscoverResultBookCard(
    result: SearchBookResult,
    sourceCount: Int,
    palette: AppSkinPalette,
    onClick: () -> Unit
) {
    val cloth = remember(result.id) { AppSkinPalette.covers.cloth(result.id) }
    LightweightStudyCard(
        palette = palette,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(78.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Brush.verticalGradient(listOf(cloth.top, cloth.bottom)))
                    .padding(6.dp),
                contentAlignment = Alignment.TopStart
            ) {
                Text(
                    text = result.title,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppSkinPalette.covers.titleInk,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 13.sp
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = result.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(CapsuleShape)
                            .background(palette.accent.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = if (sourceCount > 1) "$sourceCount 个书源" else result.sourceName,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accent,
                            maxLines = 1
                        )
                    }
                }

                Text(
                    text = listOfNotNull(
                        result.author.takeIf { it.isNotBlank() },
                        result.kind?.takeIf { it.isNotBlank() },
                        result.wordCount?.takeIf { it.isNotBlank() }
                    ).joinToString(" · "),
                    fontSize = 12.sp,
                    color = palette.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (result.intro.isNotBlank()) {
                    Text(
                        text = result.intro.trim(),
                        fontSize = 12.sp,
                        color = palette.inkMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 16.sp
                    )
                }

                result.latestChapter?.takeIf { it.isNotBlank() }?.let { latest ->
                    Text(
                        text = "最新：$latest",
                        fontSize = 11.sp,
                        color = palette.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverGroupChip(
    label: String,
    selected: Boolean,
    palette: AppSkinPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(CapsuleShape)
            .background(
                if (selected) palette.accent.copy(alpha = 0.14f) else palette.cardSurface
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) palette.accent else palette.inkPrimary,
            maxLines = 1
        )
    }
}
