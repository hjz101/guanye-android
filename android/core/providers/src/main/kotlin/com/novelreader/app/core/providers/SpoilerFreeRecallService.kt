package com.novelreader.app.core.providers

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
data class SpoilerFreeRecallResult(
    val recapSummary: String,
    val keyCharacters: List<String> = emptyList(),
    val openPlotThreads: List<String> = emptyList(),
    val ceilingChapterIndex: Int = 0,
    val scannedChapterCount: Int = 0,
    val usedAi: Boolean = false
)

data class SpoilerFreeRecallHit(
    val id: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val occurrenceCount: Int,
    val snippet: String,
    val charOffset: Int
)

/**
 * Generates structured "无剧透前情回顾" strictly capped at `0..currentChapterIndex` & `0..currentCharOffset`,
 * and searches character/term first appearances without ever touching unread future chapters.
 */
class SpoilerFreeRecallService(
    private val companionService: AiReadingCompanionService = AiReadingCompanionService()
) {

    fun buildRecallPrompt(context: AiReadingContext): Pair<String, String> {
        val safeExcerpt = AiReadingContextBuilder.buildReadingExcerpt(context)
        val systemPrompt = """
            你是「观页」无剧透前情回顾助手。
            严格规则：只能根据提供的已读章节文本整理回顾，严禁提及当前阅读位置之后的剧情、结局或未出场人物。
            请严格输出单个 JSON 对象（可用 ```json 包裹）：
            {
              "recapSummary": "150-300字的无剧透前情回顾",
              "keyCharacters": ["已出场核心人物及简短身份"],
              "openPlotThreads": ["当前尚未回收的悬念或主线目标"]
            }
        """.trimIndent()

        val userPrompt = buildString {
            append("作品：《").append(context.bookTitle).append("》\n")
            append("已读截止：第 ").append(context.currentChapterIndex + 1).append(" 章「")
            append(context.currentChapterTitle).append("」（字符偏移 ").append(context.currentCharOffset).append("）\n\n")
            append("【已读正文（已严格截断至当前进度）】\n")
            append(safeExcerpt)
        }
        return systemPrompt to userPrompt
    }

    suspend fun generateRecall(
        config: AiEndpointConfig?,
        context: AiReadingContext
    ): SpoilerFreeRecallResult {
        val eligibleChapters = context.readChapters
            .filter { it.chapterIndex in 0..context.currentChapterIndex }
            .sortedBy { it.chapterIndex }

        if (config != null && config.isConfigured) {
            val (sys, user) = buildRecallPrompt(context)
            val aiOutcome = companionService.completeOnce(config, sys, user, maxTokens = 1024)
            aiOutcome.getOrNull()?.let { raw ->
                return parseRecallJson(
                    raw = raw,
                    ceilingChapterIndex = context.currentChapterIndex,
                    scannedChapterCount = eligibleChapters.size,
                    usedAi = true
                )
            }
        }

        // Deterministic offline fallback strictly scoped to read chapters 0..currentChapterIndex
        val excerpt = AiReadingContextBuilder.buildReadingExcerpt(context)
        val summary = if (excerpt.isBlank()) {
            "暂无已读章节内容，开始阅读后可生成无剧透前情回顾。"
        } else {
            val chapterTitles = eligibleChapters.takeLast(3).joinToString(" → ") { it.title }
            val tailSnippet = excerpt.replace('\n', ' ').trim().takeLast(140)
            "已读至第 ${context.currentChapterIndex + 1} 章（$chapterTitles）。近期已读片段：$tailSnippet"
        }
        return SpoilerFreeRecallResult(
            recapSummary = summary,
            keyCharacters = emptyList(),
            openPlotThreads = emptyList(),
            ceilingChapterIndex = context.currentChapterIndex.coerceAtLeast(0),
            scannedChapterCount = eligibleChapters.size,
            usedAi = false
        )
    }

    /**
     * Scans strictly within `0..ceilingChapterIndex` to find first appearances and occurrence counts
     * without ever reading future chapters (matching iOS `SpoilerFreeRecallService.search`).
     */
    fun searchFirstAppearances(
        query: String,
        ceilingChapterIndex: Int,
        chapters: List<AiChapterContextSlice>,
        maxHits: Int = 20
    ): List<SpoilerFreeRecallHit> {
        val needle = query.trim()
        val ceiling = ceilingChapterIndex.coerceAtLeast(0)
        if (needle.isEmpty() || maxHits <= 0) return emptyList()

        val eligible = chapters
            .filter { it.chapterIndex in 0..ceiling && it.content.isNotEmpty() }
            .sortedBy { it.chapterIndex }

        val hits = mutableListOf<SpoilerFreeRecallHit>()
        for (chapter in eligible) {
            if (hits.size >= maxHits) break
            var count = 0
            var firstIdx = -1
            var cursor = 0
            while (cursor < chapter.content.length) {
                val found = chapter.content.indexOf(needle, startIndex = cursor, ignoreCase = true)
                if (found < 0) break
                if (firstIdx < 0) firstIdx = found
                count++
                cursor = found + needle.length
            }
            if (count > 0 && firstIdx >= 0) {
                val (snippet, _) = LocalLibraryMatcher.extractSnippet(
                    text = chapter.content,
                    matchStart = firstIdx,
                    matchEndExclusive = firstIdx + needle.length,
                    radius = 28
                )
                hits.add(
                    SpoilerFreeRecallHit(
                        id = "${chapter.chapterIndex}-$firstIdx",
                        chapterIndex = chapter.chapterIndex,
                        chapterTitle = chapter.title,
                        occurrenceCount = count,
                        snippet = snippet,
                        charOffset = firstIdx
                    )
                )
            }
        }
        return hits
    }

    companion object {
        fun parseRecallJson(
            raw: String,
            ceilingChapterIndex: Int,
            scannedChapterCount: Int = 0,
            usedAi: Boolean = true
        ): SpoilerFreeRecallResult {
            val cleaned = stripCodeFences(raw)
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start in 0 until end) {
                val obj = runCatching {
                    LegadoBookSource.legadoJson.parseToJsonElement(cleaned.substring(start, end + 1)) as? JsonObject
                }.getOrNull()
                if (obj != null) {
                    val summary = (obj["recapSummary"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    val chars = (obj["keyCharacters"] as? JsonArray).orEmpty()
                        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    val threads = (obj["openPlotThreads"] as? JsonArray).orEmpty()
                        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    if (summary.isNotEmpty()) {
                        return SpoilerFreeRecallResult(
                            recapSummary = summary,
                            keyCharacters = chars,
                            openPlotThreads = threads,
                            ceilingChapterIndex = ceilingChapterIndex.coerceAtLeast(0),
                            scannedChapterCount = scannedChapterCount,
                            usedAi = usedAi
                        )
                    }
                }
            }
            return SpoilerFreeRecallResult(
                recapSummary = cleaned.trim(),
                keyCharacters = emptyList(),
                openPlotThreads = emptyList(),
                ceilingChapterIndex = ceilingChapterIndex.coerceAtLeast(0),
                scannedChapterCount = scannedChapterCount,
                usedAi = usedAi
            )
        }

        private fun stripCodeFences(raw: String): String {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("```")) return trimmed
            val lines = trimmed.lines()
            val dropLast = if (lines.lastOrNull()?.trim()?.startsWith("```") == true) 1 else 0
            return lines.drop(1).dropLast(dropLast).joinToString("\n").trim()
        }
    }
}
