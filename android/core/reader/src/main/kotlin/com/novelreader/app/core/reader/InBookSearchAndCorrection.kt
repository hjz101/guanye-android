package com.novelreader.app.core.reader

import com.novelreader.app.core.model.ReplaceRuleEntity
import java.util.regex.Pattern

data class SearchableChapter(
    val index: Int,
    val title: String,
    val content: String
)

data class InBookSearchHit(
    val chapterIndex: Int,
    val chapterTitle: String,
    val charOffset: Int,
    val matchLength: Int,
    val snippet: String
)

/**
 * In-book chapter search engine supporting literal & regex queries with bounded hit counts
 * and contextual excerpts around each hit.
 */
object InBookSearchEngine {

    fun search(
        chapters: List<SearchableChapter>,
        query: String,
        isRegex: Boolean = false,
        ignoreCase: Boolean = true,
        maxHits: Int = 200
    ): List<InBookSearchHit> {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || maxHits <= 0) return emptyList()

        val flags = if (ignoreCase) Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE else 0
        val compiled = if (isRegex) {
            runCatching { Pattern.compile(trimmed, flags) }.getOrNull() ?: return emptyList()
        } else {
            Pattern.compile(Pattern.quote(trimmed), flags)
        }

        val hits = ArrayList<InBookSearchHit>()
        for (chapter in chapters) {
            if (chapter.content.isEmpty()) continue
            val matcher = compiled.matcher(chapter.content)
            while (matcher.find()) {
                val start = matcher.start()
                val end = matcher.end()
                if (end <= start) continue
                hits.add(
                    InBookSearchHit(
                        chapterIndex = chapter.index,
                        chapterTitle = chapter.title,
                        charOffset = start,
                        matchLength = end - start,
                        snippet = buildSnippet(chapter.content, start, end)
                    )
                )
                if (hits.size >= maxHits) return hits
            }
        }
        return hits
    }

    private fun buildSnippet(text: String, start: Int, end: Int, contextRadius: Int = 24): String {
        val snipStart = (start - contextRadius).coerceAtLeast(0)
        val snipEnd = (end + contextRadius).coerceAtMost(text.length)
        val raw = text.substring(snipStart, snipEnd).replace('\n', ' ').trim()
        val prefix = if (snipStart > 0) "…" else ""
        val suffix = if (snipEnd < text.length) "…" else ""
        return "$prefix$raw$suffix"
    }
}

/**
 * Generates book-scoped [ReplaceRuleEntity] instances from inline text typo corrections.
 */
object InlineTextCorrectionHelper {

    fun createScopedRule(
        bookTitle: String,
        selectedText: String,
        correctedText: String,
        useRegex: Boolean = false
    ): ReplaceRuleEntity? {
        val original = selectedText.trim()
        val replacement = correctedText.trim()
        if (original.isEmpty() || original == replacement) return null
        val preview = if (original.length > 12) original.take(12) + "…" else original
        return ReplaceRuleEntity(
            name = "纠错：$preview",
            pattern = original,
            replacement = replacement,
            isRegex = useRegex,
            isEnabled = true,
            scope = bookTitle.trim()
        )
    }
}
