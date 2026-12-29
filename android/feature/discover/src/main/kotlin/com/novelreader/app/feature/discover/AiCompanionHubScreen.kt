package com.novelreader.app.feature.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.LightweightStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import com.novelreader.app.core.uiglass.PorcelainBentoCard
import com.novelreader.app.core.uiglass.SettingsBentoGlaze
import com.novelreader.app.core.uiglass.liquidGlassSurface
import com.novelreader.app.core.uiglass.rememberDockScrollCollapseConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

/**
 * Serial catch-up brief item shown in the top Reading Butler carousel (`AICompanionHubView.swift`).
 */
data class ButlerCatchupBriefUi(
    val bookId: String,
    val bookTitle: String,
    val badgeText: String,
    val recapLine: String
)

/**
 * Daily reading memory echo card (`DailyMemoryEcho`).
 */
data class DailyMemoryEchoUi(
    val bookId: String,
    val bookTitle: String,
    val chapterTitle: String,
    val excerpt: String,
    val note: String
)

/**
 * Archived book AI knowledge summary card (`BookArchiveSummary`).
 */
data class ArchivedBookAiCardUi(
    val bookId: String,
    val bookTitle: String,
    val author: String = "未知作者",
    val characterCount: Int = 0,
    val clueCount: Int = 0,
    val codexCount: Int = 0,
    val digestCount: Int = 0,
    val sessionCount: Int = 0,
    val currentChapterIndex: Int = 0,
    val pendingChapterCount: Int = 0,
    val lastCollectedLabel: String = ""
) {
    val totalItems: Int
        get() = characterCount + clueCount + codexCount + digestCount + sessionCount
}

/**
 * Spoiler-safe Plot Mind Map node (`BookPlotMindMapView.swift`).
 */
data class PlotMindMapNodeUi(
    val id: String,
    val bookId: String,
    val title: String,
    val summary: String,
    val chapterIndex: Int,
    val chapterRangeLabel: String,
    val categoryLabel: String = "主线",
    val parentId: String? = null
)

/**
 * Cross-book on-device BM25 Knowledge Brain hit (`GlobalAIKnowledgeBrainSheet.swift`).
 */
data class GlobalKnowledgeBrainHitUi(
    val id: String,
    val bookId: String,
    val bookTitle: String,
    val chapterTitle: String,
    val snippet: String,
    val matchKindLabel: String,
    val bm25Score: Double = 0.0
)

enum class AiHubOverlayRoute {
    ROOT,
    PLOT_MIND_MAP,
    KNOWLEDGE_BRAIN
}

data class AiCompanionHubUiState(
    val searchQuery: String = "",
    val todayReadingMinutes: Int = 0,
    val weeklyMinutes: Int = 0,
    val weeklyActiveDays: Int = 0,
    val dailyEcho: DailyMemoryEchoUi? = null,
    val catchupBriefs: List<ButlerCatchupBriefUi> = emptyList(),
    val archivedBooks: List<ArchivedBookAiCardUi> = emptyList(),
    val unarchivedBookCount: Int = 0,
    val activeOverlay: AiHubOverlayRoute = AiHubOverlayRoute.ROOT,
    val mindMapBookId: String? = null,
    val mindMapSpoilerChapterCap: Int = Int.MAX_VALUE,
    val mindMapNodes: List<PlotMindMapNodeUi> = emptyList(),
    val brainQuery: String = "",
    val brainCategoryFilter: String? = null,
    val brainHits: List<GlobalKnowledgeBrainHitUi> = emptyList(),
    val isBrainSearching: Boolean = false
) {
    val filteredArchivedBooks: List<ArchivedBookAiCardUi>
        get() {
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) return archivedBooks
            return archivedBooks.filter {
                it.bookTitle.lowercase().contains(q) || it.author.lowercase().contains(q)
            }
        }

    val totalArchiveItems: Int
        get() = archivedBooks.sumOf { it.totalItems }

    val visibleMindMapNodes: List<PlotMindMapNodeUi>
        get() = mindMapNodes
            .filter { node ->
                (mindMapBookId == null || node.bookId == mindMapBookId) &&
                    node.chapterIndex <= mindMapSpoilerChapterCap
            }
            .sortedBy { it.chapterIndex }

    val filteredBrainHits: List<GlobalKnowledgeBrainHitUi>
        get() = brainHits.filter { hit ->
            brainCategoryFilter == null || hit.matchKindLabel == brainCategoryFilter
        }
}

/**
 * Pure, unit-testable state holder for the 3rd primary tab `伴读` (`AICompanionHubView.swift`).
 */
class AiCompanionHubStateHolder(
    initialState: AiCompanionHubUiState = AiCompanionHubUiState()
) {
    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<AiCompanionHubUiState> = _uiState.asStateFlow()

    fun syncData(
        todayReadingMinutes: Int,
        weeklyMinutes: Int,
        weeklyActiveDays: Int,
        dailyEcho: DailyMemoryEchoUi?,
        catchupBriefs: List<ButlerCatchupBriefUi>,
        archivedBooks: List<ArchivedBookAiCardUi>,
        unarchivedBookCount: Int,
        mindMapNodes: List<PlotMindMapNodeUi>,
        brainHits: List<GlobalKnowledgeBrainHitUi>
    ) {
        _uiState.update {
            it.copy(
                todayReadingMinutes = todayReadingMinutes,
                weeklyMinutes = weeklyMinutes,
                weeklyActiveDays = weeklyActiveDays,
                dailyEcho = dailyEcho,
                catchupBriefs = catchupBriefs,
                archivedBooks = archivedBooks,
                unarchivedBookCount = unarchivedBookCount,
                mindMapNodes = mindMapNodes,
                brainHits = brainHits
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun openPlotMindMap(bookId: String, spoilerChapterCap: Int) {
        _uiState.update {
            it.copy(
                activeOverlay = AiHubOverlayRoute.PLOT_MIND_MAP,
                mindMapBookId = bookId,
                mindMapSpoilerChapterCap = spoilerChapterCap.coerceAtLeast(0)
            )
        }
    }

    fun updateMindMapSpoilerCap(maxChapterIndex: Int) {
        _uiState.update { it.copy(mindMapSpoilerChapterCap = maxChapterIndex.coerceAtLeast(0)) }
    }

    fun openKnowledgeBrain() {
        _uiState.update { it.copy(activeOverlay = AiHubOverlayRoute.KNOWLEDGE_BRAIN) }
    }

    fun updateBrainQuery(query: String) {
        _uiState.update { it.copy(brainQuery = query) }
    }

    fun selectBrainCategory(category: String?) {
        _uiState.update { it.copy(brainCategoryFilter = category) }
    }

    fun setBrainResults(hits: List<GlobalKnowledgeBrainHitUi>, isSearching: Boolean = false) {
        _uiState.update { it.copy(brainHits = hits, isBrainSearching = isSearching) }
    }

    fun closeOverlay() {
        _uiState.update { it.copy(activeOverlay = AiHubOverlayRoute.ROOT) }
    }
}

/**
 * 3rd primary tab `伴读` mirroring iOS v0.3.21 `AICompanionHubView.swift`:
 * - Swipeable Reading Butler carousel (Daily Echo, Serial Catch-up Briefs, Weekly Review)
 * - Archived Books AI knowledge cards (character/clue/codex/digest counts, search filter)
 * - Interactive spoiler-safe Plot Mind Map canvas (`BookPlotMindMapView`)
 * - Global Cross-Book BM25 Knowledge Brain search modal (`GlobalAIKnowledgeBrainSheet`)
 * - Dual-Host AI Podcast Studio trigger (`onOpenPodcastStudio`)
 */
@Composable
fun AiCompanionHubScreen(
    todayReadingMinutes: Int = 0,
    weeklyMinutes: Int = 0,
    weeklyActiveDays: Int = 0,
    dailyEcho: DailyMemoryEchoUi? = null,
    catchupBriefs: List<ButlerCatchupBriefUi> = emptyList(),
    archivedBooks: List<ArchivedBookAiCardUi> = emptyList(),
    unarchivedBookCount: Int = 0,
    mindMapNodes: List<PlotMindMapNodeUi> = emptyList(),
    brainHits: List<GlobalKnowledgeBrainHitUi> = emptyList(),
    onSubmitBrainSearch: (String) -> Unit = {},
    onOpenBrainHit: (GlobalKnowledgeBrainHitUi) -> Unit = {},
    onOpenBookArchive: (bookId: String) -> Unit = {},
    onTriggerBookCollection: (bookId: String) -> Unit = {},
    onOpenPodcastStudio: (bookId: String?) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    val holder = remember { AiCompanionHubStateHolder() }
    LaunchedEffect(
        todayReadingMinutes,
        weeklyMinutes,
        weeklyActiveDays,
        dailyEcho,
        catchupBriefs,
        archivedBooks,
        unarchivedBookCount,
        mindMapNodes,
        brainHits
    ) {
        holder.syncData(
            todayReadingMinutes = todayReadingMinutes,
            weeklyMinutes = weeklyMinutes,
            weeklyActiveDays = weeklyActiveDays,
            dailyEcho = dailyEcho,
            catchupBriefs = catchupBriefs,
            archivedBooks = archivedBooks,
            unarchivedBookCount = unarchivedBookCount,
            mindMapNodes = mindMapNodes,
            brainHits = brainHits
        )
    }
    val state by holder.uiState.collectAsState()
    val palette = LocalAppSkinPalette.current

    BackHandler(enabled = state.activeOverlay != AiHubOverlayRoute.ROOT) {
        holder.closeOverlay()
    }

    when (state.activeOverlay) {
        AiHubOverlayRoute.PLOT_MIND_MAP -> {
            HideMainDockEffect(active = true, dockVisibility = dockVisibility)
            val targetBook = state.archivedBooks.firstOrNull { it.bookId == state.mindMapBookId }
            val maxChapter = remember(state.mindMapNodes, state.mindMapBookId, targetBook) {
                maxOf(
                    targetBook?.currentChapterIndex ?: 0,
                    state.mindMapNodes
                        .filter { state.mindMapBookId == null || it.bookId == state.mindMapBookId }
                        .maxOfOrNull { it.chapterIndex } ?: 10
                ).coerceAtLeast(1)
            }
            PlotMindMapOverlay(
                bookTitle = targetBook?.bookTitle ?: "剧情脑图",
                nodes = state.visibleMindMapNodes,
                spoilerCap = state.mindMapSpoilerChapterCap.coerceAtMost(maxChapter),
                maxChapter = maxChapter,
                palette = palette,
                onChangeSpoilerCap = holder::updateMindMapSpoilerCap,
                onBack = holder::closeOverlay,
                modifier = modifier
            )
            return
        }

        AiHubOverlayRoute.KNOWLEDGE_BRAIN -> {
            HideMainDockEffect(active = true, dockVisibility = dockVisibility)
            GlobalKnowledgeBrainOverlay(
                query = state.brainQuery,
                selectedCategory = state.brainCategoryFilter,
                hits = state.filteredBrainHits,
                allCategories = state.brainHits.map { it.matchKindLabel }.distinct(),
                palette = palette,
                onQueryChange = { q ->
                    holder.updateBrainQuery(q)
                    onSubmitBrainSearch(q)
                },
                onSelectCategory = holder::selectBrainCategory,
                onOpenHit = onOpenBrainHit,
                onBack = holder::closeOverlay,
                modifier = modifier
            )
            return
        }

        AiHubOverlayRoute.ROOT -> Unit
    }

    val scrollConnection = dockVisibility?.let { rememberDockScrollCollapseConnection(it) }
    val scrollModifier = if (scrollConnection != null) {
        Modifier.nestedScroll(scrollConnection)
    } else {
        Modifier
    }

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .then(scrollModifier),
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 12.dp,
                bottom = 112.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "跨书知识库 · 剧情脑图 · 双人播客",
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                        Text(
                            text = "伴读",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LiquidGlassIconOrb(
                            onClick = holder::openKnowledgeBrain,
                            palette = palette,
                            contentDescription = "全局跨书知识库检索"
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Psychology,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        LiquidGlassIconOrb(
                            onClick = { onOpenPodcastStudio(state.archivedBooks.firstOrNull()?.bookId) },
                            palette = palette,
                            contentDescription = "双人 AI 播客工坊"
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = palette.inkPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        LiquidGlassIconOrb(
                            onClick = onOpenAiSettings,
                            palette = palette,
                            contentDescription = "AI 伴读设置"
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                tint = palette.inkPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Quick Bento actions strip: Global BM25 Knowledge Brain + Dual-Host AI Podcast Studio
            item(key = "quick_tools") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PorcelainBentoCard(
                        glaze = SettingsBentoGlaze.TWILIGHT_INDIGO,
                        palette = palette,
                        cornerRadius = 20.dp,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = holder::openKnowledgeBrain)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 84.dp)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Psychology,
                                contentDescription = null,
                                tint = SettingsBentoGlaze.TWILIGHT_INDIGO.tintColor(palette),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "全局知识库",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = "跨书 BM25 检索 · ${state.totalArchiveItems} 条",
                                fontSize = 11.sp,
                                color = palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    PorcelainBentoCard(
                        glaze = SettingsBentoGlaze.ROSE_ACCENT,
                        palette = palette,
                        cornerRadius = 20.dp,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpenPodcastStudio(state.archivedBooks.firstOrNull()?.bookId) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 84.dp)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = SettingsBentoGlaze.ROSE_ACCENT.tintColor(palette),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "双人 AI 播客",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = "章节深度对谈 · 边听边聊",
                                fontSize = 11.sp,
                                color = palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Reading Butler Carousel (Daily Echo + Serial Catch-up Briefs + Weekly Digest)
            item(key = "butler_carousel") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "阅读管家简报",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Weekly summary card
                        PorcelainBentoCard(
                            glaze = SettingsBentoGlaze.CELADON_JADE,
                            palette = palette,
                            cornerRadius = 20.dp,
                            modifier = Modifier.width(248.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "本周阅读脉搏",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SettingsBentoGlaze.CELADON_JADE.tintColor(palette)
                                )
                                Text(
                                    text = "今日 ${state.todayReadingMinutes} 分钟 · 本周 ${state.weeklyMinutes} 分钟",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "近 7 日活跃 ${state.weeklyActiveDays} 天 · 已归档 ${state.archivedBooks.size} 册伴读档案",
                                    fontSize = 12.sp,
                                    color = palette.inkSecondary,
                                    maxLines = 2
                                )
                            }
                        }

                        // Daily memory echo card
                        state.dailyEcho?.let { echo ->
                            PorcelainBentoCard(
                                glaze = SettingsBentoGlaze.PARCHMENT_AMBER,
                                palette = palette,
                                cornerRadius = 20.dp,
                                modifier = Modifier
                                    .width(268.dp)
                                    .clickable { onOpenBookArchive(echo.bookId) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = "每日记忆回响 · ${echo.bookTitle}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SettingsBentoGlaze.PARCHMENT_AMBER.tintColor(palette),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = echo.excerpt,
                                        fontSize = 13.sp,
                                        color = palette.inkPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (echo.note.isNotBlank()) {
                                        Text(
                                            text = echo.note,
                                            fontSize = 11.sp,
                                            color = palette.inkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        // Serial catch-up brief cards
                        state.catchupBriefs.forEach { brief ->
                            PorcelainBentoCard(
                                glaze = SettingsBentoGlaze.PLUM_LAVENDER,
                                palette = palette,
                                cornerRadius = 20.dp,
                                modifier = Modifier
                                    .width(256.dp)
                                    .clickable { onOpenBookArchive(brief.bookId) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = brief.bookTitle,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.inkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(CapsuleShape)
                                                .background(palette.accent.copy(alpha = 0.14f))
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = brief.badgeText,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.accent
                                            )
                                        }
                                    }
                                    Text(
                                        text = brief.recapLine,
                                        fontSize = 12.sp,
                                        color = palette.inkSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Search archived books bar
            item(key = "archive_search") {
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
                        tint = palette.inkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (state.searchQuery.isEmpty()) {
                            Text(
                                text = "筛选已归档伴读书籍（书名 / 作者）…",
                                fontSize = 13.sp,
                                color = palette.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                    if (state.searchQuery.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { holder.updateSearchQuery("") },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = "清空筛选",
                                tint = palette.inkMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Archived Books Section
            item(key = "archived_title") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "已归档书籍档案 (${state.filteredArchivedBooks.size})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkSecondary
                    )
                    if (state.unarchivedBookCount > 0) {
                        Text(
                            text = "另有 ${state.unarchivedBookCount} 册待整理",
                            fontSize = 11.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            if (state.filteredArchivedBooks.isEmpty()) {
                item(key = "empty_archives") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "尚无已归档的 AI 伴读档案",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "在阅读器中启用人物志、伏笔追踪或世界观词典后，每册书的专属剧情档案与脑图将自动汇集于此。",
                                fontSize = 12.sp,
                                color = palette.inkSecondary
                            )
                            LiquidGlassProminentButton(
                                onClick = onOpenAiSettings,
                                palette = palette
                            ) {
                                Text("配置 AI 伴读服务商")
                            }
                        }
                    }
                }
            } else {
                items(state.filteredArchivedBooks, key = { it.bookId }) { card ->
                    GroupedStudyCard(
                        palette = palette,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenBookArchive(card.bookId) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = card.bookTitle,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${card.author} · 第 ${card.currentChapterIndex + 1} 章" +
                                            if (card.lastCollectedLabel.isNotBlank()) " · ${card.lastCollectedLabel}" else "",
                                        fontSize = 12.sp,
                                        color = palette.inkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (card.pendingChapterCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CapsuleShape)
                                            .background(palette.accent.copy(alpha = 0.14f))
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "待整理 +${card.pendingChapterCount}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.accent
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AiArchiveStatBadge("人物 ${card.characterCount}", palette)
                                AiArchiveStatBadge("伏笔 ${card.clueCount}", palette)
                                AiArchiveStatBadge("词典 ${card.codexCount}", palette)
                                AiArchiveStatBadge("摘要 ${card.digestCount}", palette)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LiquidGlassCapsuleButton(
                                    onClick = {
                                        holder.openPlotMindMap(
                                            bookId = card.bookId,
                                            spoilerChapterCap = card.currentChapterIndex
                                        )
                                    },
                                    palette = palette
                                ) {
                                    Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Text("剧情脑图", fontSize = 12.sp)
                                }
                                LiquidGlassCapsuleButton(
                                    onClick = { onOpenPodcastStudio(card.bookId) },
                                    palette = palette
                                ) {
                                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Text("播客", fontSize = 12.sp)
                                }
                                if (card.pendingChapterCount > 0) {
                                    LiquidGlassCapsuleButton(
                                        onClick = { onTriggerBookCollection(card.bookId) },
                                        palette = palette
                                    ) {
                                        Text("增量整理", fontSize = 12.sp)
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

@Composable
private fun AiArchiveStatBadge(label: String, palette: AppSkinPalette) {
    Box(
        modifier = Modifier
            .clip(CapsuleShape)
            .background(palette.groupedCanvas)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = palette.inkSecondary
        )
    }
}

@Composable
private fun PlotMindMapOverlay(
    bookTitle: String,
    nodes: List<PlotMindMapNodeUi>,
    spoilerCap: Int,
    maxChapter: Int,
    palette: AppSkinPalette,
    onChangeSpoilerCap: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LiquidGlassIconOrb(onClick = onBack, palette = palette, contentDescription = "返回伴读主页") {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$bookTitle · 剧情脑图",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "防剧透上限：仅展示至第 ${spoilerCap + 1} 章",
                        fontSize = 12.sp,
                        color = palette.accent
                    )
                }
            }

            GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "防剧透章节上限滑块（第 1 章 ~ 第 ${maxChapter + 1} 章）",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.inkSecondary
                    )
                    Slider(
                        value = spoilerCap.toFloat(),
                        onValueChange = { onChangeSpoilerCap(it.roundToInt()) },
                        valueRange = 0f..maxChapter.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.accent,
                            inactiveTrackColor = palette.cardBorder
                        )
                    )
                }
            }

            if (nodes.isEmpty()) {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "当前进度范围内暂无剧情节点，拖动上方防剧透滑块或在阅读器触发 AI 摘要收集即可生成。",
                        fontSize = 13.sp,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                // Visual connected spine canvas preview + detailed node cards
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .padding(horizontal = 24.dp, vertical = 18.dp)
                    ) {
                        val count = nodes.size.coerceAtMost(8)
                        val stepX = if (count <= 1) 0f else size.width / (count - 1).toFloat()
                        val centerY = size.height / 2f
                        if (count > 1) {
                            drawLine(
                                color = palette.accent.copy(alpha = 0.45f),
                                start = Offset(0f, centerY),
                                end = Offset(size.width, centerY),
                                strokeWidth = 4f
                            )
                        }
                        for (i in 0 until count) {
                            val cx = if (count == 1) size.width / 2f else i * stepX
                            drawCircle(
                                color = palette.cardElevated,
                                radius = 12f,
                                center = Offset(cx, centerY)
                            )
                            drawCircle(
                                color = palette.accent,
                                radius = 7f,
                                center = Offset(cx, centerY)
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(nodes, key = { it.id }) { node ->
                        LightweightStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = node.title,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${node.categoryLabel} · ${node.chapterRangeLabel}",
                                        fontSize = 11.sp,
                                        color = palette.accent
                                    )
                                }
                                Text(
                                    text = node.summary,
                                    fontSize = 13.sp,
                                    color = palette.inkSecondary,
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

@Composable
private fun GlobalKnowledgeBrainOverlay(
    query: String,
    selectedCategory: String?,
    hits: List<GlobalKnowledgeBrainHitUi>,
    allCategories: List<String>,
    palette: AppSkinPalette,
    onQueryChange: (String) -> Unit,
    onSelectCategory: (String?) -> Unit,
    onOpenHit: (GlobalKnowledgeBrainHitUi) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LiquidGlassIconOrb(onClick = onBack, palette = palette, contentDescription = "返回伴读主页") {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(20.dp))
                }
                Column {
                    Text(
                        text = "全局跨书知识库（BM25）",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary
                    )
                    Text(
                        text = "端侧离线跨书检索人物、设定、伏笔与划线笔记",
                        fontSize = 12.sp,
                        color = palette.inkMuted
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 46.dp)
                    .liquidGlassSurface(palette = palette, shape = CapsuleShape, interactive = true)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = "输入人物名、法宝设定、系列彩蛋或伏笔关键词…",
                            fontSize = 13.sp,
                            color = palette.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = palette.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { onQueryChange("") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Clear, contentDescription = "清空", tint = palette.inkMuted, modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (allCategories.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val chips = listOf<String?>(null) + allCategories
                    chips.forEach { cat ->
                        val selected = selectedCategory == cat
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(CapsuleShape)
                                .background(if (selected) palette.accent.copy(alpha = 0.16f) else palette.cardSurface)
                                .clickable { onSelectCategory(cat) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = cat ?: "全部",
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) palette.accent else palette.inkPrimary
                            )
                        }
                    }
                }
            }

            if (hits.isEmpty()) {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (query.isBlank()) "输入关键词开始跨书 BM25 语义检索。" else "未找到与「$query」匹配的跨书记录。",
                        fontSize = 13.sp,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(hits, key = { it.id }) { hit ->
                        LightweightStudyCard(
                            palette = palette,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenHit(hit) }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = hit.bookTitle,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = hit.matchKindLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.accent
                                    )
                                }
                                if (hit.chapterTitle.isNotBlank()) {
                                    Text(
                                        text = hit.chapterTitle,
                                        fontSize = 12.sp,
                                        color = palette.inkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                HorizontalDivider(color = palette.cardBorder)
                                Text(
                                    text = hit.snippet,
                                    fontSize = 13.sp,
                                    color = palette.inkSecondary,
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
