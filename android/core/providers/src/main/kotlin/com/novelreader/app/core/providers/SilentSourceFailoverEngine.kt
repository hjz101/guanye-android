package com.novelreader.app.core.providers

import com.novelreader.app.core.model.ChapterMeta
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

sealed interface SilentFailoverReason {
    data object NetworkOrEmptyError : SilentFailoverReason
    data class CriticalQualityIssue(val summary: String) : SilentFailoverReason
}

sealed interface SilentFailoverDecision {
    data object None : SilentFailoverDecision
    data object CircuitBreakerTripped : SilentFailoverDecision
    data class BorrowedChapter(
        val sourceName: String,
        val sourceUrl: String,
        val content: String,
        val matchedChapterTitle: String
    ) : SilentFailoverDecision
}

/**
 * Pure deterministic policy & chapter-matching rules for silent source failover,
 * matching iOS `SilentFailoverPolicy` (`SilentSourceFailoverEngine.swift`).
 */
object SilentFailoverPolicy {
    const val MAX_PROBE_CANDIDATES = 4
    const val PER_CANDIDATE_TIMEOUT_MS = 4_500L
    const val MINIMUM_HEALTHY_LENGTH = 40

    private val chapterNumRegex = Regex("""第\s*([0-9一二三四五六七八九十百千万零两〇]+)\s*[章节回卷集话]|Chapter\s*(\d+)""", RegexOption.IGNORE_CASE)

    fun shouldTrigger(
        autoEnabled: Boolean,
        isOnlineNovel: Boolean,
        text: String?,
        hadError: Boolean
    ): SilentFailoverReason? {
        if (!autoEnabled || !isOnlineNovel) return null
        if (hadError) return SilentFailoverReason.NetworkOrEmptyError
        val trimmed = text?.trim().orEmpty()
        if (trimmed.isEmpty()) return SilentFailoverReason.NetworkOrEmptyError
        if (trimmed.length < MINIMUM_HEALTHY_LENGTH &&
            (trimmed.contains("章节内容正在手打") || trimmed.contains("请稍后刷新") || trimmed.contains("404") || trimmed.contains("VIP章节"))
        ) {
            return SilentFailoverReason.CriticalQualityIssue("章节疑似防盗/占位残缺")
        }
        return null
    }

    fun isReplacementAcceptable(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < MINIMUM_HEALTHY_LENGTH) return false
        if (trimmed.contains("章节内容正在手打") && trimmed.length < 120) return false
        return true
    }

    fun matchChapterIndex(
        chapters: List<ChapterMeta>,
        targetTitle: String,
        targetIndex: Int
    ): Int? {
        if (chapters.isEmpty()) return null
        val normTarget = normalizeChapterTitle(targetTitle)
        if (normTarget.isNotEmpty()) {
            val exact = chapters.indexOfFirst { normalizeChapterTitle(it.title) == normTarget }
            if (exact >= 0) return exact
        }
        val targetNum = extractChapterNumber(targetTitle)
        if (targetNum != null) {
            val byNum = chapters.indexOfFirst { extractChapterNumber(it.title) == targetNum }
            if (byNum >= 0) return byNum
        }
        return if (targetIndex in chapters.indices) targetIndex else null
    }

    fun normalizeChapterTitle(raw: String): String =
        raw.lowercase().filter { ch -> ch.isLetterOrDigit() || ch.code in 0x4E00..0x9FFF }

    fun extractChapterNumber(title: String): Int? {
        val m = chapterNumRegex.find(title) ?: return null
        val digits = m.groupValues[2].ifEmpty { m.groupValues[1] }
        digits.toIntOrNull()?.let { return it }
        return parseSimpleChineseNumber(digits)
    }

    private fun parseSimpleChineseNumber(raw: String): Int? {
        val digitMap = mapOf(
            '零' to 0, '〇' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3,
            '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9
        )
        val unitMap = mapOf('十' to 10, '百' to 100, '千' to 1000, '万' to 10000)
        var total = 0
        var section = 0
        var current = 0
        var sawAny = false
        for (ch in raw) {
            val d = digitMap[ch]
            if (d != null) {
                current = d
                sawAny = true
            } else {
                val u = unitMap[ch] ?: return null
                sawAny = true
                if (u == 10000) {
                    section = (section + current) * u
                    total += section
                    section = 0
                    current = 0
                } else {
                    val mult = if (current == 0 && u == 10) 1 else current
                    section += mult * u
                    current = 0
                }
            }
        }
        return if (sawAny) total + section + current else null
    }
}

/**
 * Session-scoped circuit breaker guaranteeing at most 1 automatic failover probe per `(bookId, chapterIndex)`.
 */
class SilentFailoverTracker {
    private val lock = Any()
    private val attemptedKeys = mutableSetOf<String>()

    fun canAttempt(bookId: String, chapterIndex: Int): Boolean = synchronized(lock) {
        key(bookId, chapterIndex) !in attemptedKeys
    }

    fun recordAttempt(bookId: String, chapterIndex: Int) {
        synchronized(lock) { attemptedKeys.add(key(bookId, chapterIndex)) }
    }

    fun reset(bookId: String) {
        synchronized(lock) { attemptedKeys.removeAll { it.startsWith("$bookId|") } }
    }

    fun resetAll() {
        synchronized(lock) { attemptedKeys.clear() }
    }

    private fun key(bookId: String, chapterIndex: Int) = "$bookId|$chapterIndex"
}

/**
 * Probes top alternative book sources concurrently with a strict timeout and borrows a clean chapter
 * without mutating the book's primary source binding.
 */
object SilentSourceFailoverEngine {

    /**
     * Injectable candidate prober returning `(matchedTitle, content)` from an alternate [LegadoBookSource].
     */
    fun interface CandidateProber {
        suspend fun probe(
            source: LegadoBookSource,
            bookTitle: String,
            bookAuthor: String,
            chapterIndex: Int,
            chapterTitle: String
        ): Pair<String, String>?
    }

    suspend fun attemptBorrow(
        bookId: String,
        bookTitle: String,
        bookAuthor: String,
        currentSourceUrl: String,
        chapterIndex: Int,
        chapterTitle: String,
        enabledSources: List<LegadoBookSource>,
        tracker: SilentFailoverTracker = SilentFailoverTracker(),
        circuitBreaker: SourceCircuitBreakerStore? = null,
        perCandidateTimeoutMs: Long = SilentFailoverPolicy.PER_CANDIDATE_TIMEOUT_MS,
        prober: CandidateProber
    ): SilentFailoverDecision {
        if (!tracker.canAttempt(bookId, chapterIndex)) {
            return SilentFailoverDecision.CircuitBreakerTripped
        }
        tracker.recordAttempt(bookId, chapterIndex)

        val candidatesRaw = enabledSources.filter {
            it.enabled && it.bookSourceType == 0 && it.bookSourceUrl != currentSourceUrl
        }
        val ordered = circuitBreaker?.partitionForAggregate(candidatesRaw)?.active ?: candidatesRaw
        val candidates = ordered.take(SilentFailoverPolicy.MAX_PROBE_CANDIDATES)
        if (candidates.isEmpty()) return SilentFailoverDecision.None

        val results = coroutineScope {
            candidates.map { source ->
                async {
                    val outcome = withTimeoutOrNull(perCandidateTimeoutMs) {
                        runCatching {
                            prober.probe(source, bookTitle, bookAuthor, chapterIndex, chapterTitle)
                        }.getOrNull()
                    }
                    if (outcome != null && SilentFailoverPolicy.isReplacementAcceptable(outcome.second)) {
                        circuitBreaker?.recordSuccess(source.bookSourceUrl)
                        SilentFailoverDecision.BorrowedChapter(
                            sourceName = source.bookSourceName,
                            sourceUrl = source.bookSourceUrl,
                            content = outcome.second,
                            matchedChapterTitle = outcome.first
                        )
                    } else {
                        if (outcome == null) {
                            circuitBreaker?.recordFailure(source.bookSourceUrl, "静音换源探测失败或超时")
                        }
                        null
                    }
                }
            }.awaitAll()
        }

        return results.firstOrNull { it != null } ?: SilentFailoverDecision.None
    }
}
