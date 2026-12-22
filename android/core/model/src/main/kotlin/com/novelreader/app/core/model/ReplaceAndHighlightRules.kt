package com.novelreader.app.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

@Serializable
data class ReplaceRuleSnapshot(
    val name: String,
    val pattern: String,
    val replacement: String = "",
    val isRegex: Boolean = true,
    val isEnabled: Boolean = true,
    val scope: String = ""
)

@Serializable
data class HighlightRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val pattern: String,
    val isRegex: Boolean = false,
    val colorHex: String = HighlightInkColor.CINNABAR.hex,
    val style: HighlightRuleStyle = HighlightRuleStyle.TEXT_COLOR,
    val isEnabled: Boolean = true,
    val scope: String = ""
) {
    fun appliesToBookTitle(bookTitle: String): Boolean {
        val trimmedScope = scope.trim()
        if (trimmedScope.isEmpty()) return true
        if (bookTitle.isEmpty()) return false
        return bookTitle.contains(trimmedScope, ignoreCase = true)
    }

    fun compiledPattern(): Pattern? {
        val trimmed = pattern.trim()
        if (!isEnabled || trimmed.isEmpty()) return null
        if (isRegex) {
            return CompiledPatternCache.compile(trimmed, 0)
        }
        val tokens = trimmed
            .split('|', ',', '，', '、', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        val escaped = tokens
            .sortedByDescending { it.length }
            .joinToString("|") { Pattern.quote(it) }
        return CompiledPatternCache.compile(escaped, 0)
    }

    fun matchRanges(inText: String): List<IntRange> {
        if (inText.isEmpty()) return emptyList()
        val compiled = compiledPattern() ?: return emptyList()
        val matcher = compiled.matcher(inText)
        val hits = ArrayList<IntRange>()
        while (matcher.find()) {
            if (matcher.end() > matcher.start()) {
                hits.add(matcher.start() until matcher.end())
            }
        }
        return hits
    }

    companion object {
        val starterTemplates: List<HighlightRule> = listOf(
            HighlightRule(
                name = "中文对话染色",
                pattern = """[“「『][^”」』\n]+[”」』]""",
                isRegex = true,
                colorHex = "#B85D34",
                style = HighlightRuleStyle.TEXT_COLOR
            ),
            HighlightRule(
                name = "系统提示【】底块",
                pattern = """【[^】\n]+】""",
                isRegex = true,
                colorHex = HighlightInkColor.CELADON.hex,
                style = HighlightRuleStyle.BACKGROUND_TINT
            ),
            HighlightRule(
                name = "括号旁白/心理",
                pattern = """[（(][^）)\n]+[）)]""",
                isRegex = true,
                colorHex = HighlightInkColor.INDIGO.hex,
                style = HighlightRuleStyle.TEXT_COLOR
            ),
            HighlightRule(
                name = "书名/功法《》",
                pattern = """《[^》\n]+》""",
                isRegex = true,
                colorHex = HighlightInkColor.CINNABAR.hex,
                style = HighlightRuleStyle.UNDERLINE
            ),
            HighlightRule(
                name = "技能/面板［］[]",
                pattern = """[\[［][^\]］\n]+[\]］]""",
                isRegex = true,
                colorHex = HighlightInkColor.CELADON.hex,
                style = HighlightRuleStyle.LIQUID_GLASS_PILL
            ),
            HighlightRule(
                name = "修仙/境界等级",
                pattern = """(?:炼气|筑基|金丹|元婴|化神|炼虚|合体|大乘|渡劫|飞升|先天|宗师|大宗师|半圣|圣人|天仙|金仙|大罗|准圣)(?:[一二三四五六七八九十\d]+[层重阶品境]|初期|中期|后期|巅峰|圆满)?""",
                isRegex = true,
                colorHex = "#7A4E9D",
                style = HighlightRuleStyle.HIGHLIGHTER_STROKE
            )
        )
    }
}

/**
 * Bounded thread-safe compiled Java regex cache shared by replace & highlight rules.
 */
object CompiledPatternCache {
    private const val MAX_ENTRIES = 256
    private val cache = ConcurrentHashMap<String, Pattern>()

    fun compile(pattern: String, flags: Int = 0): Pattern? {
        val key = "$flags|$pattern"
        cache[key]?.let { return it }
        val compiled = runCatching { Pattern.compile(pattern, flags) }.getOrNull() ?: return null
        if (cache.size >= MAX_ENTRIES) {
            cache.clear()
        }
        cache[key] = compiled
        return compiled
    }
}

/**
 * Exact Kotlin port of iOS `ReplaceRuleEngine`, supporting literal & regex rules,
 * scope matching, tracked source spans, and Legado 3.0 replace-rule JSON import.
 */
object ReplaceRuleEngine {
    @Serializable
    private data class LegadoReplaceRuleDTO(
        val name: String? = null,
        val pattern: String,
        val replacement: String? = null,
        val isRegex: Boolean? = null,
        val isEnabled: Boolean? = null,
        val scope: String? = null
    )

    data class TextSpan(val start: Int, val length: Int) {
        val end: Int get() = start + length
    }

    data class TrackedRange(
        val range: TextSpan,
        val wasReplaced: Boolean = false
    ) {
        fun applyReplacement(matchStart: Int, matchLength: Int, replacementLength: Int): TrackedRange {
            val end = range.end
            val matchEnd = matchStart + matchLength
            val delta = replacementLength - matchLength
            return when {
                matchEnd <= range.start -> copy(range = TextSpan(range.start + delta, range.length))
                matchStart < end -> {
                    val newStart = minOf(range.start, matchStart)
                    val newEnd = if (end > matchEnd) end + delta else matchStart + replacementLength
                    TrackedRange(
                        range = TextSpan(newStart, (newEnd - newStart).coerceAtLeast(0)),
                        wasReplaced = true
                    )
                }
                else -> this
            }
        }
    }

    data class TrackedResult(
        val text: String,
        val ranges: List<TrackedRange>
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun apply(rules: List<ReplaceRuleSnapshot>, text: String, bookTitle: String): String =
        apply(rules, text, bookTitle, emptyList()).text

    fun apply(
        rules: List<ReplaceRuleSnapshot>,
        text: String,
        bookTitle: String,
        tracking: List<TextSpan>
    ): TrackedResult {
        var result = text
        var tracked = tracking.map { TrackedRange(it) }

        for (rule in rules) {
            if (!rule.isEnabled || rule.pattern.isEmpty()) continue
            if (!matchesScope(rule.scope, bookTitle)) continue

            if (rule.isRegex) {
                val compiled = CompiledPatternCache.compile(rule.pattern, Pattern.MULTILINE) ?: continue
                val matcher = compiled.matcher(result)
                val sb = StringBuffer()
                val replacements = if (tracked.isNotEmpty()) ArrayList<Triple<Int, Int, Int>>() else null
                var lastEnd = 0
                while (matcher.find()) {
                    val start = matcher.start()
                    val matchedStr = matcher.group()
                    val unchangedPrefixLen = start - lastEnd
                    val beforeLen = sb.length
                    runCatching { matcher.appendReplacement(sb, rule.replacement) }
                        .onFailure {
                            matcher.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(rule.replacement))
                        }
                    if (replacements != null) {
                        val repStart = beforeLen + unchangedPrefixLen
                        val exactRep = sb.substring(repStart)
                        if (exactRep != matchedStr) {
                            replacements.add(Triple(start, matchedStr.length, exactRep.length))
                        }
                    }
                    lastEnd = matcher.end()
                }
                matcher.appendTail(sb)
                if (replacements != null) {
                    for ((mStart, mLen, rLen) in replacements.asReversed()) {
                        tracked = tracked.map { it.applyReplacement(mStart, mLen, rLen) }
                    }
                }
                result = sb.toString()
            } else {
                if (tracked.isNotEmpty()) {
                    val matches = ArrayList<Int>()
                    var start = 0
                    while (start < result.length) {
                        val idx = result.indexOf(rule.pattern, startIndex = start)
                        if (idx < 0) break
                        matches.add(idx)
                        start = idx + rule.pattern.length
                    }
                    if (rule.replacement != rule.pattern) {
                        for (mStart in matches.asReversed()) {
                            tracked = tracked.map { it.applyReplacement(mStart, rule.pattern.length, rule.replacement.length) }
                        }
                    }
                }
                result = result.replace(rule.pattern, rule.replacement)
            }
        }
        return TrackedResult(result, tracked)
    }

    fun decodeLegadoRules(rawJson: String): List<ReplaceRuleSnapshot> {
        val single = runCatching { json.decodeFromString<LegadoReplaceRuleDTO>(rawJson) }.getOrNull()
        if (single != null && single.pattern.isNotEmpty()) {
            return listOf(toSnapshot(single))
        }
        val list = json.decodeFromString<List<LegadoReplaceRuleDTO>>(rawJson)
            .filter { it.pattern.isNotEmpty() }
            .map(::toSnapshot)
        require(list.isNotEmpty()) { "未解析到有效的替换净化规则" }
        return list
    }

    private fun toSnapshot(dto: LegadoReplaceRuleDTO): ReplaceRuleSnapshot = ReplaceRuleSnapshot(
        name = dto.name?.takeIf { it.isNotEmpty() } ?: dto.pattern,
        pattern = dto.pattern,
        replacement = dto.replacement ?: "",
        isRegex = dto.isRegex ?: true,
        isEnabled = dto.isEnabled ?: true,
        scope = dto.scope ?: ""
    )

    fun matchesScope(scope: String, bookTitle: String): Boolean {
        val trimmed = scope.trim()
        if (trimmed.isEmpty()) return true
        val tokens = trimmed
            .split(',', '，', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return true
        return tokens.any { bookTitle.contains(it, ignoreCase = true) }
    }
}
