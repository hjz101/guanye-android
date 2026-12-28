package com.novelreader.app.core.providers

import com.novelreader.app.core.model.ChapterMeta
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Step-by-step live trace entry emitted by [LegadoProvider.debugSource].
 */
data class DebugTraceStep(
    val stage: String,
    val success: Boolean,
    val summary: String,
    val detail: String,
    val durationMs: Long
)

data class LegadoBookInfoMetadata(
    val name: String? = null,
    val author: String? = null,
    val intro: String? = null,
    val kind: String? = null,
    val lastChapter: String? = null,
    val coverUrl: String? = null,
    val tocUrl: String? = null,
    val wordCount: String? = null
) {
    val kindTags: List<String>
        get() {
            val raw = kind?.takeIf { it.isNotBlank() } ?: return emptyList()
            val seen = LinkedHashSet<String>()
            for (part in raw.split(',', '，', '/', '|', '·', '\n', '\r')) {
                val clean = part.trim()
                if (clean.isNotEmpty()) seen.add(clean)
            }
            return seen.toList()
        }

    val parsedStatus: String?
        get() {
            for (tag in kindTags) {
                if (tag in setOf("连载", "连载中", "更新中")) return "连载中"
                if (tag in setOf("完结", "已完结", "完本", "已完本")) return "已完结"
            }
            return null
        }

    val parsedRankBadge: String?
        get() = kindTags.firstOrNull { tag ->
            val lower = tag.lowercase()
            tag.contains("榜") || lower.contains("no.") || lower.contains("top") ||
                tag.contains("精选") || tag.contains("强推") || tag.contains("荣耀")
        }

    val displayTags: List<String>
        get() {
            val statusWords = setOf("连载", "连载中", "更新中", "完结", "已完结", "完本", "已完本")
            val filtered = kindTags.filterNot { it in statusWords }.toMutableList()
            val badge = parsedRankBadge
            if (badge != null) {
                val idx = filtered.indexOf(badge)
                if (idx > 0) {
                    filtered.removeAt(idx)
                    filtered.add(0, badge)
                }
            }
            return filtered
        }
}

data class AggregatedSearchGroup(
    val normalizedKey: String,
    val title: String,
    val author: String,
    val hits: List<SearchBookResult>
) {
    val primary: SearchBookResult get() = hits.first()
    val sourceCount: Int get() = hits.map { it.sourceIdentifier.ifBlank { it.sourceName } }.toSet().size
}

/**
 * Full Legado 3.0 [BookContentProvider] implementation matching iOS `LegadoProvider.swift`:
 * - Search, Explore, BookInfo (`init` sub-context), TOC (with `nextTocUrl` pagination),
 *   and Chapter Content (with `nextContentUrl` pagination + `replaceRegex`)
 * - Integrated sandboxed JS execution (`@js:`, `<js>...</js>`, `{{...}}`) via [jsSandbox]
 * - Aggregated multi-source concurrent search with [SourceCircuitBreakerStore]
 * - 4-stage `debugSource(keyword)` emitting [DebugTraceStep] trace records
 */
class LegadoProvider(
    val source: LegadoBookSource,
    private val networkClient: LegadoNetworkClient = LegadoNetworkClient(),
    private val jsSandbox: LegadoJsEvaluator = LegadoJsSandbox(),
    private val executionPool: LegadoExecutionPool = LegadoExecutionPool()
) : BookContentProvider {

    private fun makeEngine(
        baseUrl: String,
        keyword: String = "",
        page: Int = 1,
        variables: MutableMap<String, String> = linkedMapOf()
    ): LegadoRuleEngine = LegadoRuleEngine(
        baseUrl = baseUrl,
        keyword = keyword,
        page = page,
        variables = variables,
        jsEvaluator = jsSandbox,
        source = source,
        networkClient = networkClient
    )

    // MARK: - Search & Explore

    suspend fun search(keyword: String, page: Int = 1): List<SearchBookResult> {
        val rawSearchUrl = source.searchUrl?.takeIf { it.isNotBlank() }
            ?: throw BookProviderException.NotConfigured("书源「${source.bookSourceName}」未配置 searchUrl")
        val ruleSearch = source.ruleSearch
            ?: throw BookProviderException.NotConfigured("书源「${source.bookSourceName}」未配置 ruleSearch")

        val varBag = linkedMapOf<String, String>()
        val urlEngine = makeEngine(source.bookSourceUrl, keyword = keyword, page = page, variables = varBag)
        val resolvedUrlSpec = resolveUrlRule(rawSearchUrl, urlEngine)

        val response = networkClient.fetch(
            urlSpec = resolvedUrlSpec,
            baseUrl = source.bookSourceUrl,
            sourceHeaderJson = source.header,
            keyword = keyword,
            page = page,
            sourceKey = source.bookSourceUrl,
            enabledCookieJar = source.enabledCookieJar,
            concurrentRate = source.concurrentRate
        )
        return parseSearchResults(ruleSearch, response.body, response.finalUrl, keyword, page, varBag)
    }

    suspend fun explore(categoryUrl: String, page: Int = 1): List<SearchBookResult> {
        val rule = source.ruleExplore ?: source.ruleSearch
            ?: throw BookProviderException.NotConfigured("书源「${source.bookSourceName}」未配置发现或搜索规则")
        val varBag = linkedMapOf<String, String>()
        val urlEngine = makeEngine(source.bookSourceUrl, page = page, variables = varBag)
        val resolvedSpec = resolveUrlRule(categoryUrl, urlEngine)
        val response = networkClient.fetch(
            urlSpec = resolvedSpec,
            baseUrl = source.bookSourceUrl,
            sourceHeaderJson = source.header,
            page = page,
            sourceKey = source.bookSourceUrl,
            enabledCookieJar = source.enabledCookieJar,
            concurrentRate = source.concurrentRate
        )
        return parseSearchResults(rule, response.body, response.finalUrl, "", page, varBag)
    }

    private fun parseSearchResults(
        rule: LegadoRuleSearch,
        body: String,
        finalUrl: String,
        keyword: String,
        page: Int,
        varBag: MutableMap<String, String>
    ): List<SearchBookResult> {
        val engine = makeEngine(finalUrl.ifBlank { source.bookSourceUrl }, keyword = keyword, page = page, variables = varBag)
        val items = engine.evaluateList(rule.bookList, body)
        val results = mutableListOf<SearchBookResult>()
        val seenUrls = HashSet<String>()

        for (item in items) {
            val title = engine.evaluateString(rule.name, item).trim()
            val bookUrl = engine.evaluateString(rule.bookUrl, item, isUrl = true).trim()
            if (title.isEmpty() || bookUrl.isEmpty() || !seenUrls.add(bookUrl)) continue
            val author = engine.evaluateString(rule.author, item).trim().ifEmpty { "未知作者" }
            val intro = engine.evaluateString(rule.intro, item).trim()
            val coverUrl = engine.evaluateString(rule.coverUrl, item, isUrl = true).trim().takeIf { it.isNotEmpty() }
            val lastChapter = engine.evaluateString(rule.lastChapter, item).trim().takeIf { it.isNotEmpty() }
            val wordCount = engine.evaluateString(rule.wordCount, item).trim().takeIf { it.isNotEmpty() }
            val kind = engine.evaluateString(rule.kind, item).trim().takeIf { it.isNotEmpty() }

            results.add(
                SearchBookResult(
                    id = "${source.bookSourceUrl}::$bookUrl",
                    title = title,
                    author = author,
                    intro = intro,
                    coverUrl = coverUrl,
                    bookUrl = bookUrl,
                    tocUrl = bookUrl,
                    latestChapter = lastChapter,
                    sourceName = source.bookSourceName,
                    sourceIdentifier = source.bookSourceUrl,
                    sourceType = source.preferredBookSourceType,
                    wordCount = wordCount,
                    kind = kind
                )
            )
        }
        return results
    }

    // MARK: - Book Info

    suspend fun fetchBookInfo(bookUrl: String): LegadoBookInfoMetadata {
        val ruleInfo = source.ruleBookInfo ?: return LegadoBookInfoMetadata(tocUrl = bookUrl)
        val response = networkClient.fetch(
            urlSpec = bookUrl,
            baseUrl = source.bookSourceUrl,
            sourceHeaderJson = source.header,
            sourceKey = source.bookSourceUrl,
            enabledCookieJar = source.enabledCookieJar,
            concurrentRate = source.concurrentRate
        )
        val engine = makeEngine(response.finalUrl.ifBlank { bookUrl })
        val content = if (!ruleInfo.initRule.isNullOrBlank()) {
            engine.evaluateList(ruleInfo.initRule, response.body)
                .joinToString("\n")
                .ifBlank { response.body }
        } else {
            response.body
        }
        return LegadoBookInfoMetadata(
            name = engine.evaluateString(ruleInfo.name, content).trim().takeIf { it.isNotEmpty() },
            author = engine.evaluateString(ruleInfo.author, content).trim().takeIf { it.isNotEmpty() },
            intro = engine.evaluateString(ruleInfo.intro, content).trim().takeIf { it.isNotEmpty() },
            kind = engine.evaluateString(ruleInfo.kind, content).trim().takeIf { it.isNotEmpty() },
            lastChapter = engine.evaluateString(ruleInfo.lastChapter, content).trim().takeIf { it.isNotEmpty() },
            coverUrl = engine.evaluateString(ruleInfo.coverUrl, content, isUrl = true).trim().takeIf { it.isNotEmpty() },
            tocUrl = engine.evaluateString(ruleInfo.tocUrl, content, isUrl = true).trim().takeIf { it.isNotEmpty() } ?: response.finalUrl,
            wordCount = engine.evaluateString(ruleInfo.wordCount, content).trim().takeIf { it.isNotEmpty() }
        )
    }

    // MARK: - BookContentProvider (TOC & Content with Pagination)

    override suspend fun fetchChapters(book: BookDescriptor): List<ChapterMeta> {
        val ruleToc = source.ruleToc
            ?: throw BookProviderException.NotConfigured("书源「${source.bookSourceName}」未配置 ruleToc")
        var tocUrl = book.tocUrl.ifBlank { book.bookUrl }
        if (tocUrl.isBlank()) {
            throw BookProviderException.NotConfigured("书籍缺少目录地址")
        }

        // If bookInfo has a distinct tocUrl rule and tocUrl == bookUrl, resolve tocUrl from bookInfo first
        if (source.ruleBookInfo?.tocUrl?.isNotBlank() == true && tocUrl == book.bookUrl) {
            val resolvedToc = runCatching { fetchBookInfo(book.bookUrl) }.getOrNull()?.tocUrl
            if (!resolvedToc.isNullOrBlank()) {
                tocUrl = resolvedToc
            }
        }

        val allChapters = mutableListOf<ChapterMeta>()
        val visitedPages = LinkedHashSet<String>()
        var currentUrl: String? = tocUrl
        var pageGuard = 0

        while (!currentUrl.isNullOrBlank() && pageGuard < MAX_TOC_PAGES) {
            if (!visitedPages.add(currentUrl)) break
            pageGuard++

            val response = networkClient.fetch(
                urlSpec = currentUrl,
                baseUrl = source.bookSourceUrl,
                sourceHeaderJson = source.header,
                sourceKey = source.bookSourceUrl,
                enabledCookieJar = source.enabledCookieJar,
                concurrentRate = source.concurrentRate
            )
            val engine = makeEngine(response.finalUrl.ifBlank { currentUrl })
            val items = engine.evaluateList(ruleToc.chapterList, response.body)

            for (item in items) {
                val title = engine.evaluateString(ruleToc.chapterName, item).trim()
                val url = engine.evaluateString(ruleToc.chapterUrl, item, isUrl = true).trim()
                if (title.isEmpty()) continue
                allChapters.add(ChapterMeta(index = allChapters.size, title = title, url = url))
            }

            val nextUrl = ruleToc.nextTocUrl?.let { engine.evaluateString(it, response.body, isUrl = true).trim() }
            currentUrl = nextUrl?.takeIf { it.isNotEmpty() && it != currentUrl }
        }

        return allChapters
    }

    override suspend fun fetchContent(book: BookDescriptor, chapter: ChapterMeta): String {
        val ruleContent = source.ruleContent
            ?: throw BookProviderException.NotConfigured("书源「${source.bookSourceName}」未配置 ruleContent")
        if (chapter.url.isBlank()) {
            throw BookProviderException.NotConfigured("章节「${chapter.title}」缺少正文地址")
        }

        val pages = mutableListOf<String>()
        val visited = LinkedHashSet<String>()
        var currentUrl: String? = chapter.url
        var pageGuard = 0

        while (!currentUrl.isNullOrBlank() && pageGuard < MAX_CONTENT_PAGES) {
            if (!visited.add(currentUrl)) break
            pageGuard++

            val response = networkClient.fetch(
                urlSpec = currentUrl,
                baseUrl = source.bookSourceUrl,
                sourceHeaderJson = source.header,
                sourceKey = source.bookSourceUrl,
                enabledCookieJar = source.enabledCookieJar,
                concurrentRate = source.concurrentRate,
                forceWebView = ruleContent.webView == true,
                overrideWebJs = ruleContent.webJs
            )
            val engine = makeEngine(response.finalUrl.ifBlank { currentUrl })
            var text = engine.evaluateString(ruleContent.content, response.body).trim()
            if (!ruleContent.replaceRegex.isNullOrBlank() && text.isNotEmpty()) {
                for (regexRule in ruleContent.replaceRegex.lines()) {
                    val trimmed = regexRule.trim()
                    if (trimmed.isNotEmpty()) {
                        text = engine.applyRegexDirectives(text, if (trimmed.startsWith("##")) trimmed else "##$trimmed")
                    }
                }
            }
            if (text.isNotEmpty()) pages.add(text)

            val nextUrl = ruleContent.nextContentUrl?.let { engine.evaluateString(it, response.body, isUrl = true).trim() }
            currentUrl = nextUrl?.takeIf { it.isNotEmpty() && it != currentUrl }
        }

        val merged = pages.joinToString("\n").trim()
        if (merged.isEmpty()) {
            throw BookProviderException.ParseError("正文解析结果为空")
        }
        return merged
    }

    // MARK: - 4-Stage Source Rule Debugger

    suspend fun debugSource(keyword: String): List<DebugTraceStep> {
        val steps = mutableListOf<DebugTraceStep>()

        // Stage 1: Search
        val searchStart = System.currentTimeMillis()
        val searchResults = try {
            val res = search(keyword)
            val dur = System.currentTimeMillis() - searchStart
            steps.add(
                DebugTraceStep(
                    stage = "搜索 (ruleSearch)",
                    success = res.isNotEmpty(),
                    summary = "命中 ${res.size} 本书籍",
                    detail = res.take(3).joinToString("\n") { "《${it.title}》 · ${it.author} (${it.bookUrl})" },
                    durationMs = dur
                )
            )
            res
        } catch (t: Throwable) {
            steps.add(
                DebugTraceStep(
                    stage = "搜索 (ruleSearch)",
                    success = false,
                    summary = "搜索失败",
                    detail = t.message ?: t.javaClass.simpleName,
                    durationMs = System.currentTimeMillis() - searchStart
                )
            )
            return steps
        }

        val firstBook = searchResults.firstOrNull() ?: return steps

        // Stage 2: Book Info
        val infoStart = System.currentTimeMillis()
        val info = try {
            val meta = fetchBookInfo(firstBook.bookUrl)
            steps.add(
                DebugTraceStep(
                    stage = "详情 (ruleBookInfo)",
                    success = true,
                    summary = "目录地址：${meta.tocUrl ?: firstBook.bookUrl}",
                    detail = "作者：${meta.author ?: firstBook.author}\n简介：${(meta.intro ?: firstBook.intro).take(120)}",
                    durationMs = System.currentTimeMillis() - infoStart
                )
            )
            meta
        } catch (t: Throwable) {
            steps.add(
                DebugTraceStep(
                    stage = "详情 (ruleBookInfo)",
                    success = false,
                    summary = "详情解析失败",
                    detail = t.message ?: t.javaClass.simpleName,
                    durationMs = System.currentTimeMillis() - infoStart
                )
            )
            null
        }

        val descriptor = BookDescriptor(
            id = "debug-book",
            title = firstBook.title,
            sourceType = source.preferredBookSourceType,
            sourceIdentifier = source.bookSourceUrl,
            bookUrl = firstBook.bookUrl,
            tocUrl = info?.tocUrl ?: firstBook.tocUrl
        )

        // Stage 3: TOC
        val tocStart = System.currentTimeMillis()
        val chapters = try {
            val list = fetchChapters(descriptor)
            steps.add(
                DebugTraceStep(
                    stage = "目录 (ruleToc)",
                    success = list.isNotEmpty(),
                    summary = "共解析 ${list.size} 章",
                    detail = list.take(5).joinToString("\n") { "[${it.index + 1}] ${it.title} (${it.url})" },
                    durationMs = System.currentTimeMillis() - tocStart
                )
            )
            list
        } catch (t: Throwable) {
            steps.add(
                DebugTraceStep(
                    stage = "目录 (ruleToc)",
                    success = false,
                    summary = "目录解析失败",
                    detail = t.message ?: t.javaClass.simpleName,
                    durationMs = System.currentTimeMillis() - tocStart
                )
            )
            return steps
        }

        val firstChapter = chapters.firstOrNull() ?: return steps

        // Stage 4: Content
        val contentStart = System.currentTimeMillis()
        try {
            val text = fetchContent(descriptor, firstChapter)
            steps.add(
                DebugTraceStep(
                    stage = "正文 (ruleContent)",
                    success = text.isNotBlank(),
                    summary = "获取正文 ${text.length} 字",
                    detail = text.take(240),
                    durationMs = System.currentTimeMillis() - contentStart
                )
            )
        } catch (t: Throwable) {
            steps.add(
                DebugTraceStep(
                    stage = "正文 (ruleContent)",
                    success = false,
                    summary = "正文解析失败",
                    detail = t.message ?: t.javaClass.simpleName,
                    durationMs = System.currentTimeMillis() - contentStart
                )
            )
        }
        return steps
    }

    private fun resolveUrlRule(rawUrl: String, engine: LegadoRuleEngine): String {
        val trimmed = rawUrl.trim()
        val hasJsBlock = trimmed.contains("<js>") || trimmed.contains("@js:")
        val hasDynamicTemplate = trimmed.contains("{{") && trimmed.contains("}}") &&
            trimmed.replace("{{key}}", "").replace("{{page}}", "").replace("{{baseUrl}}", "").contains("{{")
        return if (hasJsBlock || hasDynamicTemplate) {
            engine.evaluateString(trimmed, "")
        } else {
            trimmed
        }
    }

    /** Purges all persisted runtime cookies, login headers, and sandbox KV for this source (`13b5ef6`). */
    fun purgeSourceData() {
        networkClient.cookieJar.purgeSourceState(source.bookSourceUrl)
        (jsSandbox as? LegadoJsSandbox)?.purgeSourceStorage(source.bookSourceUrl)
    }

    companion object {
        const val MAX_TOC_PAGES = 30
        const val MAX_CONTENT_PAGES = 15

        /**
         * Distinguishes pure JS action items (e.g. `{{java.startBrowser(...)}}`) from template explore
         * URLs (e.g. `{{jmBase()}}/latest?page={{page}}`) which contain path segments outside `{{...}}` (`7c85e0a`).
         */
        fun isPureJsActionUrl(rawUrl: String): Boolean {
            val trimmed = rawUrl.trim()
            if (!trimmed.startsWith("{{") || !trimmed.endsWith("}}")) return false
            val firstClose = trimmed.indexOf("}}")
            return firstClose == trimmed.length - 2
        }

        /**
         * Parses a Legado `exploreUrl` string (`title::url\n...` or JSON array), preserving template
         * explore URLs (`{{jmBase()}}/latest?page={{page}}`) while excluding pure JS action buttons.
         */
        fun parseExploreCategories(exploreUrl: String?): List<Pair<String, String>> {
            val raw = exploreUrl?.trim().orEmpty()
            if (raw.isEmpty()) return emptyList()
            val out = mutableListOf<Pair<String, String>>()
            for (rawLine in raw.split('\n', '&')) {
                val line = rawLine.trim()
                if (line.isEmpty() || !line.contains("::")) continue
                val title = line.substringBefore("::").trim()
                val url = line.substringAfter("::").trim()
                if (title.isEmpty() || url.isEmpty()) continue
                if (isPureJsActionUrl(url)) continue
                out.add(title to url)
            }
            return out
        }

        /**
         * Aggregated multi-source concurrent search grouped by normalized `title + author`,
         * automatically honoring [SourceCircuitBreakerStore].
         */
        suspend fun aggregatedSearch(
            sources: List<LegadoBookSource>,
            keyword: String,
            networkClient: LegadoNetworkClient = LegadoNetworkClient(),
            jsSandbox: LegadoJsEvaluator = LegadoJsSandbox(),
            circuitBreaker: SourceCircuitBreakerStore? = null,
            maxConcurrent: Int = LegadoExecutionPool.WORKER_LIMIT,
            onSourceCompleted: (sourceName: String, hitCount: Int, error: String?) -> Unit = { _, _, _ -> }
        ): List<AggregatedSearchGroup> {
            val enabled = sources.filter { it.enabled && !it.searchUrl.isNullOrBlank() && it.ruleSearch != null }
            val active = circuitBreaker?.partitionForAggregate(enabled)?.active ?: enabled
            if (active.isEmpty()) return emptyList()

            val semaphore = Semaphore(maxConcurrent.coerceAtLeast(1))
            val allHits = coroutineScope {
                active.map { src ->
                    async {
                        semaphore.withPermit {
                            val provider = LegadoProvider(src, networkClient = networkClient, jsSandbox = jsSandbox)
                            runCatching { provider.search(keyword) }.fold(
                                onSuccess = { hits ->
                                    circuitBreaker?.recordSuccess(src.bookSourceUrl)
                                    onSourceCompleted(src.bookSourceName, hits.size, null)
                                    hits
                                },
                                onFailure = { err ->
                                    circuitBreaker?.recordFailure(src.bookSourceUrl, err.message)
                                    onSourceCompleted(src.bookSourceName, 0, err.message ?: "搜索失败")
                                    emptyList()
                                }
                            )
                        }
                    }
                }.awaitAll().flatten()
            }

            return groupSearchResults(allHits)
        }

        fun groupSearchResults(results: List<SearchBookResult>): List<AggregatedSearchGroup> {
            val grouped = LinkedHashMap<String, MutableList<SearchBookResult>>()
            for (hit in results) {
                val key = "${normalizeKey(hit.title)}|${normalizeKey(hit.author)}"
                grouped.getOrPut(key) { mutableListOf() }.add(hit)
            }
            return grouped.entries.map { (key, list) ->
                AggregatedSearchGroup(
                    normalizedKey = key,
                    title = list.first().title,
                    author = list.first().author,
                    hits = list
                )
            }.sortedByDescending { it.sourceCount }
        }

        private fun normalizeKey(raw: String): String =
            raw.trim().lowercase().filter { it.isLetterOrDigit() || it.code in 0x4E00..0x9FFF }
    }
}
