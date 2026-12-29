package com.novelreader.app.feature.discover

import com.novelreader.app.core.model.ChapterMeta
import com.novelreader.app.core.providers.ExploreCategory
import com.novelreader.app.core.providers.SearchBookResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class DiscoverSourceSummary(
    val id: String,
    val name: String,
    val group: String = "默认分组",
    val enabled: Boolean = true,
    val exploreCategories: List<ExploreCategory> = emptyList()
)

data class DiscoverUiState(
    val query: String = "",
    val recentQueries: List<String> = emptyList(),
    val sources: List<DiscoverSourceSummary> = emptyList(),
    val activeGroupFilter: String? = null,
    val selectedExploreSourceId: String? = null,
    val selectedExploreCategoryUrl: String? = null,
    val exploreBooks: List<SearchBookResult> = emptyList(),
    val explorePage: Int = 1,
    val exploreHasMore: Boolean = true,
    val isLoadingExplore: Boolean = false,
    val isLoadingMoreExplore: Boolean = false,
    val exploreError: String? = null
) {
    val enabledSources: List<DiscoverSourceSummary>
        get() = sources.filter {
            it.enabled && (activeGroupFilter == null || it.group == activeGroupFilter)
        }

    val exploreSources: List<DiscoverSourceSummary>
        get() = enabledSources.filter { it.exploreCategories.isNotEmpty() }

    val activeExploreSource: DiscoverSourceSummary?
        get() = exploreSources.firstOrNull { it.id == selectedExploreSourceId } ?: exploreSources.firstOrNull()

    val availableGroups: List<String>
        get() = sources.filter { it.enabled }.map { it.group }.distinct()
}

/**
 * Aggregated search hit grouping identical books across multiple Legado / API sources
 * by normalized `title + author`.
 */
data class AggregatedBookGroup(
    val groupKey: String,
    val primaryResult: SearchBookResult,
    val alternateResults: List<SearchBookResult> = emptyList()
) {
    val allResults: List<SearchBookResult>
        get() = listOf(primaryResult) + alternateResults

    val sourceCount: Int
        get() = 1 + alternateResults.size
}

data class SearchSourceProgress(
    val sourceId: String,
    val sourceName: String,
    val completed: Boolean = false,
    val hitCount: Int = 0,
    val errorMessage: String? = null
)

data class AggregatedSearchUiState(
    val query: String = "",
    val recentQueries: List<String> = emptyList(),
    val isSearching: Boolean = false,
    val sourceProgress: List<SearchSourceProgress> = emptyList(),
    val groups: List<AggregatedBookGroup> = emptyList()
) {
    val totalSources: Int get() = sourceProgress.size
    val completedSources: Int get() = sourceProgress.count { it.completed }
    val failedSources: Int get() = sourceProgress.count { it.errorMessage != null }
    val totalHits: Int get() = groups.sumOf { it.sourceCount }
}

/**
 * Pure aggregation & normalization logic for multi-source search hits.
 */
object AggregatedSearchGrouping {
    private val noiseRegex = Regex("""[\s·•\-—_:：,，。!！?？()（）【】\[\]《》"'‘’“”]+""")

    fun normalizeKey(title: String, author: String): String {
        val normTitle = title.trim().lowercase().replace(noiseRegex, "")
        val normAuthor = author.trim().lowercase()
            .removePrefix("作者")
            .replace(noiseRegex, "")
        return "$normTitle|$normAuthor"
    }

    fun groupResults(results: List<SearchBookResult>): List<AggregatedBookGroup> {
        if (results.isEmpty()) return emptyList()
        val buckets = LinkedHashMap<String, MutableList<SearchBookResult>>()
        for (hit in results) {
            val key = normalizeKey(hit.title, hit.author)
            val list = buckets.getOrPut(key) { mutableListOf() }
            // Avoid exact duplicate from the same source + bookUrl
            if (list.none { it.sourceIdentifier == hit.sourceIdentifier && it.bookUrl == hit.bookUrl }) {
                list.add(hit)
            }
        }
        return buckets.entries.map { (key, hits) ->
            // Prefer a primary result that has coverUrl & intro populated
            val ranked = hits.sortedWith(
                compareByDescending<SearchBookResult> { !it.coverUrl.isNullOrBlank() }
                    .thenByDescending { it.intro.isNotBlank() }
                    .thenByDescending { !it.latestChapter.isNullOrBlank() }
            )
            AggregatedBookGroup(
                groupKey = key,
                primaryResult = ranked.first(),
                alternateResults = ranked.drop(1)
            )
        }.sortedWith(
            compareByDescending<AggregatedBookGroup> { it.sourceCount }
                .thenByDescending { !it.primaryResult.coverUrl.isNullOrBlank() }
        )
    }
}

/**
 * Pure, unit-testable state holder for [DiscoverScreen] and Explore storefronts.
 */
class DiscoverStateHolder(
    initialSources: List<DiscoverSourceSummary> = emptyList()
) {
    private val _uiState = MutableStateFlow(DiscoverUiState(sources = initialSources))
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    fun setSources(sources: List<DiscoverSourceSummary>) {
        _uiState.update { state ->
            val nextExploreSource = sources.firstOrNull {
                it.id == state.selectedExploreSourceId && it.enabled && it.exploreCategories.isNotEmpty()
            } ?: sources.firstOrNull { it.enabled && it.exploreCategories.isNotEmpty() }
            val nextCategoryUrl = state.selectedExploreCategoryUrl?.takeIf { url ->
                nextExploreSource?.exploreCategories?.any { it.url == url } == true
            } ?: nextExploreSource?.exploreCategories?.firstOrNull()?.url

            state.copy(
                sources = sources,
                selectedExploreSourceId = nextExploreSource?.id,
                selectedExploreCategoryUrl = nextCategoryUrl
            )
        }
    }

    fun selectExploreSource(sourceId: String) {
        _uiState.update { state ->
            val target = state.sources.firstOrNull { it.id == sourceId }
            state.copy(
                selectedExploreSourceId = sourceId,
                selectedExploreCategoryUrl = target?.exploreCategories?.firstOrNull()?.url,
                exploreError = null
            )
        }
    }

    fun selectExploreCategory(categoryUrl: String) {
        _uiState.update { it.copy(selectedExploreCategoryUrl = categoryUrl, exploreError = null) }
    }

    fun setExploreLoading(loading: Boolean) {
        _uiState.update { it.copy(isLoadingExplore = loading, exploreError = null) }
    }

    fun setExploreBooks(
        books: List<SearchBookResult>,
        error: String? = null,
        page: Int = 1,
        hasMore: Boolean = books.isNotEmpty()
    ) {
        val (deduped, _) = DiscoverExploreHelper.mergeUniqueBooks(emptyList(), books)
        _uiState.update {
            it.copy(
                exploreBooks = deduped,
                explorePage = page,
                exploreHasMore = hasMore && deduped.isNotEmpty(),
                isLoadingExplore = false,
                isLoadingMoreExplore = false,
                exploreError = error
            )
        }
    }

    fun appendExploreBooks(incoming: List<SearchBookResult>, nextPage: Int) {
        _uiState.update { state ->
            val (merged, addedCount) = DiscoverExploreHelper.mergeUniqueBooks(state.exploreBooks, incoming)
            state.copy(
                exploreBooks = merged,
                explorePage = if (addedCount > 0) nextPage else state.explorePage,
                exploreHasMore = addedCount > 0,
                isLoadingExplore = false,
                isLoadingMoreExplore = false,
                exploreError = null
            )
        }
    }

    fun updateQuery(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    fun submitSearch(rawQuery: String = _uiState.value.query): String? {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return null
        _uiState.update { state ->
            val updatedHistory = (listOf(trimmed) + state.recentQueries.filterNot { it == trimmed })
                .take(MAX_RECENT_QUERIES)
            state.copy(query = trimmed, recentQueries = updatedHistory)
        }
        return trimmed
    }

    fun selectGroupFilter(group: String?) {
        _uiState.update { it.copy(activeGroupFilter = group) }
    }

    fun clearHistory() {
        _uiState.update { it.copy(recentQueries = emptyList()) }
    }

    companion object {
        const val MAX_RECENT_QUERIES = 12
    }
}

/**
 * Pure Discover pagination & category filtering helpers matching iOS v0.3.22 `DiscoverView+LoadingEngine.swift` (`20ea6ce`):
 * - Deduplicates paginated explore feeds by `SearchBookResult.id` while reporting `addedCount` to avoid stall loops.
 * - Preserves real personal-bookshelf endpoints (e.g. `番茄个人中心 -> /bookshelf` or `}}/`) while filtering pure JS/login actions.
 */
object DiscoverExploreHelper {

    data class MergeResult(
        val merged: List<SearchBookResult>,
        val addedCount: Int
    )

    fun mergeUniqueBooks(
        existing: List<SearchBookResult>,
        incoming: List<SearchBookResult>
    ): MergeResult {
        val seen = existing.mapTo(HashSet(existing.size + incoming.size)) { it.id }
        val merged = ArrayList<SearchBookResult>(existing.size + incoming.size)
        merged.addAll(existing)
        var added = 0
        for (item in incoming) {
            if (seen.add(item.id)) {
                merged.add(item)
                added += 1
            }
        }
        return MergeResult(merged = merged, addedCount = added)
    }

    fun isPureJsActionUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim().lowercase()
        return trimmed.startsWith("@js:") ||
            trimmed.startsWith("<js>") ||
            trimmed.startsWith("javascript:")
    }

    fun isSettingsActionCategory(category: ExploreCategory): Boolean {
        val u = category.url.trim()
        val t = category.title.trim()
        if (u.contains("setVariable") ||
            u.contains("putVariable") ||
            u.contains("refreshExplore") ||
            u.contains("startBrowser") ||
            u.contains("longToast")
        ) {
            return true
        }
        val lowerUrl = u.lowercase()
        val isBookListEndpoint = u.isNotEmpty() && !isPureJsActionUrl(u) && (
            lowerUrl.startsWith("http://") ||
                lowerUrl.startsWith("https://") ||
                u.contains("}}/")
            )
        if (t.contains("个人中心")) {
            return !isBookListEndpoint
        }
        return t.startsWith("登录") || t.startsWith("登陆")
    }
}

/**
 * Pure, unit-testable state holder for Aggregated Multi-Source Search (`SearchOverlayScreen`).
 */
class AggregatedSearchStateHolder {
    private val _uiState = MutableStateFlow(AggregatedSearchUiState())
    val uiState: StateFlow<AggregatedSearchUiState> = _uiState.asStateFlow()

    private val rawHits = mutableListOf<SearchBookResult>()

    fun updateQuery(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    fun beginSearch(rawQuery: String, sources: List<DiscoverSourceSummary>): String? {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return null
        rawHits.clear()
        val enabled = sources.filter { it.enabled }
        _uiState.update { state ->
            val updatedHistory = (listOf(trimmed) + state.recentQueries.filterNot { it == trimmed })
                .take(DiscoverStateHolder.MAX_RECENT_QUERIES)
            state.copy(
                query = trimmed,
                recentQueries = updatedHistory,
                isSearching = enabled.isNotEmpty(),
                sourceProgress = enabled.map {
                    SearchSourceProgress(sourceId = it.id, sourceName = it.name)
                },
                groups = emptyList()
            )
        }
        return trimmed
    }

    fun reportSourceResult(
        sourceId: String,
        hits: List<SearchBookResult>,
        errorMessage: String? = null
    ) {
        rawHits.addAll(hits)
        val grouped = AggregatedSearchGrouping.groupResults(rawHits)
        _uiState.update { state ->
            val updatedProgress = state.sourceProgress.map { prog ->
                if (prog.sourceId == sourceId) {
                    prog.copy(completed = true, hitCount = hits.size, errorMessage = errorMessage)
                } else {
                    prog
                }
            }
            val stillRunning = updatedProgress.any { !it.completed }
            state.copy(
                isSearching = stillRunning,
                sourceProgress = updatedProgress,
                groups = grouped
            )
        }
    }

    fun finishSearch() {
        _uiState.update { it.copy(isSearching = false) }
    }

    fun clearHistory() {
        _uiState.update { it.copy(recentQueries = emptyList()) }
    }
}

data class BookDetailUiState(
    val selectedResult: SearchBookResult,
    val alternateSources: List<SearchBookResult> = emptyList(),
    val chapters: List<ChapterMeta> = emptyList(),
    val isInBookshelf: Boolean = false,
    val isLoadingToc: Boolean = false,
    val errorMessage: String? = null,
    val isSourcePickerVisible: Boolean = false,
    val tocAscending: Boolean = true
) {
    val allSources: List<SearchBookResult>
        get() = listOf(selectedResult) + alternateSources

    val displayedChapters: List<ChapterMeta>
        get() = if (tocAscending) chapters else chapters.reversed()
}

/**
 * Pure, unit-testable state holder for [BookDetailScreen].
 */
class BookDetailStateHolder(
    initialResult: SearchBookResult,
    alternateSources: List<SearchBookResult> = emptyList(),
    initiallyInBookshelf: Boolean = false
) {
    private val _uiState = MutableStateFlow(
        BookDetailUiState(
            selectedResult = initialResult,
            alternateSources = alternateSources.filterNot {
                it.sourceIdentifier == initialResult.sourceIdentifier && it.bookUrl == initialResult.bookUrl
            },
            isInBookshelf = initiallyInBookshelf
        )
    )
    val uiState: StateFlow<BookDetailUiState> = _uiState.asStateFlow()

    fun setLoadingToc(loading: Boolean) {
        _uiState.update { it.copy(isLoadingToc = loading, errorMessage = null) }
    }

    fun setChapters(chapters: List<ChapterMeta>, errorMessage: String? = null) {
        _uiState.update {
            it.copy(
                chapters = chapters,
                isLoadingToc = false,
                errorMessage = errorMessage
            )
        }
    }

    fun switchSource(target: SearchBookResult) {
        _uiState.update { state ->
            val pool = state.allSources
            if (pool.none { it.sourceIdentifier == target.sourceIdentifier && it.bookUrl == target.bookUrl }) {
                return@update state.copy(isSourcePickerVisible = false)
            }
            val remaining = pool.filterNot {
                it.sourceIdentifier == target.sourceIdentifier && it.bookUrl == target.bookUrl
            }
            state.copy(
                selectedResult = target,
                alternateSources = remaining,
                chapters = emptyList(),
                isLoadingToc = true,
                errorMessage = null,
                isSourcePickerVisible = false
            )
        }
    }

    fun toggleTocOrder() {
        _uiState.update { it.copy(tocAscending = !it.tocAscending) }
    }

    fun markInBookshelf(inShelf: Boolean = true) {
        _uiState.update { it.copy(isInBookshelf = inShelf) }
    }

    fun openSourcePicker() {
        _uiState.update { it.copy(isSourcePickerVisible = true) }
    }

    fun dismissSourcePicker() {
        _uiState.update { it.copy(isSourcePickerVisible = false) }
    }
}
