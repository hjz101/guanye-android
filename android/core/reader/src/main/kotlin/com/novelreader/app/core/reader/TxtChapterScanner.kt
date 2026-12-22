package com.novelreader.app.core.reader

import com.novelreader.app.core.model.ChapterMeta
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import java.util.regex.Pattern

sealed class TxtChapterRule {
    data object Automatic : TxtChapterRule()
    data object Chinese : TxtChapterRule()
    data object English : TxtChapterRule()
    data class Custom(val expression: String) : TxtChapterRule()

    val label: String
        get() = when (this) {
            Automatic -> "自动识别"
            Chinese -> "中文章节"
            English -> "英文 Chapter"
            is Custom -> "自定义正则"
        }

    val pattern: String
        get() = when (this) {
            Automatic -> TxtChapterScanner.DEFAULT_HEADING_PATTERN
            Chinese -> TxtChapterScanner.CHINESE_HEADING_PATTERN
            English -> TxtChapterScanner.ENGLISH_HEADING_PATTERN
            is Custom -> expression
        }
}

sealed class TxtRepairException(message: String) : Exception(message) {
    class InvalidRule(detail: String) : TxtRepairException("正则表达式无效：$detail")
    class NoMatches : TxtRepairException("没有匹配的标题行，原目录已保留。请更换模板或规则。")
    class TooManyChapters(val count: Int) :
        TxtRepairException("匹配到 $count 个标题行，超出 ${TxtChapterScanner.MAXIMUM_CHAPTERS} 章上限。")
    class TimedOut : TxtRepairException("扫描超时，已停止并保留原目录。")
    class Cancelled : TxtRepairException("扫描已取消。")
}

class TxtScanCancellation {
    private val cancelled = AtomicBoolean(false)
    fun cancel() = cancelled.set(true)
    val isCancelled: Boolean get() = cancelled.get()
}

/**
 * Tiered TXT chapter scanner and normalized UTF-8 byte-offset indexer
 * matching iOS `TXTChapterScanner.swift` & `LocalTXTProvider.swift` 1:1.
 */
object TxtChapterScanner {
    const val MAXIMUM_CHAPTERS = 10_000
    const val DEFAULT_FALLBACK_CHUNK_BYTES = 24_000

    const val DEFAULT_HEADING_PATTERN =
        """^[\t \u3000]*(?:(?:正文(?:卷)?|VIP卷?|番外卷?|作品相关)[\t \u3000：:·•\-—]+)?(?:[☆★◆◇■□●○※=#*\-—~·•]+[\t \u3000、.]*)?[【〔\[（(]?[\t \u3000]*(?:(?:(?:第[\t \u3000]*[零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟萬廿卅0-9０-９]{1,9}[\t \u3000]*[卷部篇集]|卷[\t \u3000]*[零〇一二两三四五六七八九十百千0-9０-９]{1,4})(?:[\t \u3000：:、.\-—·•]+[^\n]{0,24})?[\t \u3000]+)?第[\t \u3000]*[零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟萬廿卅0-9０-９]{1,9}[\t \u3000]*[章回节卷部篇集话](?:[\t \u3000：:、.\-—·•】〕\]）)（(【〔\[《「『]+[^\n]{0,48}|[】〕\]）)]*)?|(?:序[章言幕]?|前言|楔子|引子|尾声|终章|大结局|后记|完本感言|番外(?:[零〇一二两三四五六七八九十百千0-9０-９]{1,4})?|卷[\t \u3000]*[零〇一二两三四五六七八九十百千0-9０-９]{1,4}|[上中下][篇卷部])(?:[\t \u3000：:、.\-—·•】〕\]）)（(【〔\[《「『]+[^\n]{1,35}|[】〕\]）)]*)?|(?:Chapter|Part|Volume|Book|Section)[\t ]+(?:\d+|[IVXLCDM]+)(?:[\t :.\-—]+[^\n]{0,45})?|(?:Prologue|Epilogue)(?:[\t :.\-—]+[^\n]{0,40})?)$"""

    const val CHINESE_HEADING_PATTERN =
        """^[\t \u3000]*(?:(?:正文(?:卷)?|VIP卷?)[\t \u3000：:]+)?(?:[☆★◆◇※=#*\-—]+[\t \u3000、.]*)?[【〔\[（(]?(?:第[零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟萬廿卅0-9０-９]{1,9}[章回节卷部篇集](?:[\t \u3000：:、.\-—·•】〕\]）)]+[^\n]{0,45}|[】〕\]）)]*)?|(?:序[章言幕]?|前言|楔子|引子|尾声|终章|大结局|后记|番外(?:[零〇一二两三四五六七八九十百千0-9０-９]{1,4})?)(?:[\t \u3000：:、.\-—·•】〕\]）)]+[^\n]{0,35}|[】〕\]）)]*)?)$"""

    const val ENGLISH_HEADING_PATTERN =
        """^[\t ]*(?:Chapter|Part|Volume|Book|Section)[\t ]+(?:\d+|[IVXLCDM]+)(?:[\t :.\-—]+[^\n]{0,80})?$|^(?:[\t ]*(?:Prologue|Epilogue)(?:[\t :.\-—]+[^\n]{0,60})?)$"""

    const val CHAPTER_LEVEL_INDICATOR_PATTERN =
        """(?:第[\t \u3000]*[零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟萬廿卅0-9０-９]{1,9}[\t \u3000]*[章回节话集]|Chapter[\t ]+(?:\d+|[IVXLCDM]+))"""

    const val COMPACT_CHINESE_HEADING_PATTERN =
        """^[\t \u3000]*[【〔\[（(]?第[\t \u3000]*[零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟萬廿卅0-9０-９]{1,9}[\t \u3000]*[章回节话集][^\n]{1,32}$"""

    const val NUMERIC_HEADING_PATTERN =
        """^[\t \u3000]*(?:[【〔\[（(][\t \u3000]*(?:\d{1,5}|[零〇一二两三四五六七八九十百千]{1,6})[\t \u3000]*[】〕\]）)][\t \u3000：:、.\-—·•]*[^\n]{0,36}|(?:\d{1,5}|[零〇一二两三四五六七八九十百千]{1,6})(?:[\t \u3000]*[、.．:：\-—]|[\t \u3000]+)[^\n]{1,36})$"""

    val defaultHeadingPattern: Pattern = Pattern.compile(DEFAULT_HEADING_PATTERN, Pattern.CASE_INSENSITIVE)
    val chapterLevelIndicatorPattern: Pattern = Pattern.compile(CHAPTER_LEVEL_INDICATOR_PATTERN, Pattern.CASE_INSENSITIVE)
    val compactChineseHeadingPattern: Pattern = Pattern.compile(COMPACT_CHINESE_HEADING_PATTERN, Pattern.CASE_INSENSITIVE)
    val numericHeadingPattern: Pattern = Pattern.compile(NUMERIC_HEADING_PATTERN, Pattern.CASE_INSENSITIVE)

    private val genericBoilerplateLabels = setOf("序", "序言", "序章", "前言", "楔子", "引子", "后记", "完本感言")

    private data class Candidate(
        val title: String,
        val byteOffset: Int,
        val lineEndByteOffset: Int
    )

    fun scan(
        text: String,
        rule: TxtChapterRule = TxtChapterRule.Automatic,
        cancellation: TxtScanCancellation = TxtScanCancellation(),
        timeoutMs: Long = 10_000L
    ): List<ChapterMeta> {
        if (rule is TxtChapterRule.Automatic) {
            return scanAutomatic(text, DEFAULT_FALLBACK_CHUNK_BYTES, cancellation, timeoutMs)
        }
        val deadlineNanos = System.nanoTime() + minOf(10_000L, timeoutMs) * 1_000_000L
        fun check() {
            if (cancellation.isCancelled) throw TxtRepairException.Cancelled()
            if (System.nanoTime() >= deadlineNanos) throw TxtRepairException.TimedOut()
        }
        check()

        val patternStr = rule.pattern
        if (patternStr.isEmpty() || patternStr.length > 512 || patternStr.any { it == '\n' || it == '\r' }) {
            throw TxtRepairException.InvalidRule("请填写一行、最多 512 个字符的表达式")
        }
        val regex = runCatching { Pattern.compile(patternStr, Pattern.CASE_INSENSITIVE) }
            .getOrElse { throw TxtRepairException.InvalidRule(it.message ?: "语法错误") }
        check()

        val points = ArrayList<Pair<String, Int>>()
        var overflowCount = 0

        forEachUtf8Line(text) { line, byteOffset, _ ->
            check()
            val title = trimSpaces(line)
            if (line.length <= 1024 && title.isNotEmpty()) {
                val matcher = regex.matcher(line)
                if (matcher.find() && matcher.end() > matcher.start()) {
                    if (points.size < MAXIMUM_CHAPTERS) {
                        points.add(title to byteOffset)
                    } else {
                        overflowCount += 1
                    }
                }
            }
        }
        check()
        if (overflowCount > 0) throw TxtRepairException.TooManyChapters(points.size + overflowCount)
        if (points.isEmpty()) throw TxtRepairException.NoMatches()
        return materializeChapters(points, text, ::check)
    }

    fun scanAutomatic(
        text: String,
        fallbackChunkBytes: Int = DEFAULT_FALLBACK_CHUNK_BYTES,
        cancellation: TxtScanCancellation = TxtScanCancellation(),
        timeoutMs: Long = 10_000L
    ): List<ChapterMeta> {
        val deadlineNanos = System.nanoTime() + minOf(10_000L, timeoutMs) * 1_000_000L
        fun check() {
            if (cancellation.isCancelled) throw TxtRepairException.Cancelled()
            if (System.nanoTime() >= deadlineNanos) throw TxtRepairException.TimedOut()
        }
        check()
        if (text.isEmpty()) {
            return listOf(ChapterMeta(index = 0, title = "正文", byteOffset = 0L, byteLength = 0))
        }

        val tier1 = ArrayList<Candidate>()
        var tier1ChapterCount = 0
        val tier2 = ArrayList<Candidate>()
        val tier3 = ArrayList<Candidate>()
        var overflowCount = 0

        forEachUtf8Line(text) { rawLine, byteOffset, lineBytes ->
            check()
            if (lineBytes <= 0 || lineBytes > 240) return@forEachUtf8Line
            val title = trimInvisibleAndSpaces(rawLine)
            if (title.isEmpty() || title.length > 60 || isLikelyProseSentence(title)) return@forEachUtf8Line
            val lineEnd = byteOffset + lineBytes

            if (defaultHeadingPattern.matcher(title).find()) {
                if (tier1.size < MAXIMUM_CHAPTERS) {
                    tier1.add(Candidate(title, byteOffset, lineEnd))
                    if (chapterLevelIndicatorPattern.matcher(title).find()) {
                        tier1ChapterCount += 1
                    }
                } else {
                    overflowCount += 1
                }
                return@forEachUtf8Line
            }

            if (tier1ChapterCount < 2 && title.length <= 36 && compactChineseHeadingPattern.matcher(title).find()) {
                if (tier2.size < MAXIMUM_CHAPTERS) {
                    tier2.add(Candidate(title, byteOffset, lineEnd))
                }
                return@forEachUtf8Line
            }

            if (tier1ChapterCount < 2 && tier2.size < 2 && title.length <= 40 && numericHeadingPattern.matcher(title).find()) {
                if (tier3.size < MAXIMUM_CHAPTERS) {
                    tier3.add(Candidate(title, byteOffset, lineEnd))
                }
            }
        }
        check()
        if (overflowCount > 0) throw TxtRepairException.TooManyChapters(tier1.size + overflowCount)

        val utf8Bytes = text.toByteArray(StandardCharsets.UTF_8)
        val cleanedTier1 = stripEmptyTocBlocks(stripRepeatedBoilerplateLabels(tier1), utf8Bytes)

        val chosen: List<Candidate> = if (tier1ChapterCount >= 2) {
            cleanedTier1
        } else {
            val cleanedTier2 = stripEmptyTocBlocks(tier2, utf8Bytes)
            if (cleanedTier2.size >= 2) {
                stripEmptyTocBlocks(mergeByOffset(cleanedTier1, cleanedTier2), utf8Bytes)
            } else {
                val cleanedTier3 = stripEmptyTocBlocks(tier3, utf8Bytes)
                if (cleanedTier3.size >= 3 &&
                    cleanedTier3.size > cleanedTier1.size &&
                    hasSubstantialChapterBodies(cleanedTier3, utf8Bytes.size)
                ) {
                    stripEmptyTocBlocks(mergeByOffset(cleanedTier1, cleanedTier3), utf8Bytes)
                } else {
                    cleanedTier1
                }
            }
        }

        if (chosen.isEmpty()) {
            return splitByChunks(utf8Bytes, fallbackChunkBytes, ::check)
        }
        return materializeChapters(chosen.map { it.title to it.byteOffset }, utf8Bytes, ::check)
    }

    fun splitByChunks(
        utf8Text: String,
        maxChunkBytes: Int = DEFAULT_FALLBACK_CHUNK_BYTES,
        check: () -> Unit = {}
    ): List<ChapterMeta> = splitByChunks(utf8Text.toByteArray(StandardCharsets.UTF_8), maxChunkBytes, check)

    private fun splitByChunks(
        utf8Bytes: ByteArray,
        maxChunkBytes: Int,
        check: () -> Unit
    ): List<ChapterMeta> {
        val totalBytes = utf8Bytes.size
        if (totalBytes == 0) {
            return listOf(ChapterMeta(index = 0, title = "正文", byteOffset = 0L, byteLength = 0))
        }
        val chapters = ArrayList<ChapterMeta>()
        var byteCursor = 0
        val chunkLimit = maxOf(1, maxChunkBytes)

        while (byteCursor < totalBytes) {
            check()
            val remaining = totalBytes - byteCursor
            if (remaining <= chunkLimit) {
                chapters.add(
                    ChapterMeta(
                        index = chapters.size,
                        title = if (chapters.isEmpty()) "正文" else "第 ${chapters.size + 1} 节",
                        byteOffset = byteCursor.toLong(),
                        byteLength = remaining
                    )
                )
                break
            }

            val targetEnd = byteCursor + chunkLimit
            var splitPos = targetEnd
            while (splitPos > byteCursor) {
                if (utf8Bytes[splitPos - 1] == '\n'.code.toByte()) {
                    break
                }
                splitPos--
            }
            if (splitPos == byteCursor) {
                // No newline in chunk; align to valid UTF-8 code point boundary
                splitPos = targetEnd
                while (splitPos < totalBytes && (utf8Bytes[splitPos].toInt() and 0xC0) == 0x80) {
                    splitPos++
                }
            }
            val length = splitPos - byteCursor
            chapters.add(
                ChapterMeta(
                    index = chapters.size,
                    title = "第 ${chapters.size + 1} 节",
                    byteOffset = byteCursor.toLong(),
                    byteLength = length
                )
            )
            byteCursor = splitPos
        }
        return chapters
    }

    /**
     * O(1) random-access reader for normalized UTF-8 TXT files using `ChapterMeta.byteOffset`/`byteLength`.
     */
    fun readChapterContent(normalizedUtf8File: File, chapter: ChapterMeta): String {
        if (chapter.byteLength <= 0) return ""
        val buffer = ByteArray(chapter.byteLength)
        RandomAccessFile(normalizedUtf8File, "r").use { raf ->
            raf.seek(chapter.byteOffset.coerceAtLeast(0L))
            var offset = 0
            while (offset < buffer.size) {
                val read = raf.read(buffer, offset, buffer.size - offset)
                if (read <= 0) break
                offset += read
            }
            val raw = String(buffer, 0, offset, StandardCharsets.UTF_8)
            return cleanChapterBody(raw, chapter.title)
        }
    }

    fun cleanChapterBody(raw: String, title: String): String {
        val lines = raw.split('\n').toMutableList()
        while (lines.isNotEmpty() && lines.first().trim().isEmpty()) {
            lines.removeAt(0)
        }
        if (lines.isNotEmpty() && lines.first().trim() == title.trim()) {
            lines.removeAt(0)
        }
        val cleaned = lines.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        return cleaned.ifEmpty { raw.trim() }
    }

    private fun stripRepeatedBoilerplateLabels(candidates: List<Candidate>): List<Candidate> {
        val freq = HashMap<String, Int>()
        for (c in candidates) {
            if (c.title in genericBoilerplateLabels) {
                freq[c.title] = (freq[c.title] ?: 0) + 1
            }
        }
        val noise = freq.filterValues { it >= 3 }.keys
        if (noise.isEmpty()) return candidates
        return candidates.filter { it.title !in noise }
    }

    private fun stripEmptyTocBlocks(candidates: List<Candidate>, utf8Bytes: ByteArray): List<Candidate> {
        if (candidates.size < 4) return candidates
        val isEmptyBeforeNext = BooleanArray(candidates.size)
        for (i in 0 until candidates.size - 1) {
            val bodyStart = candidates[i].lineEndByteOffset
            val nextStart = candidates[i + 1].byteOffset
            if (nextStart < bodyStart) continue
            val gap = String(utf8Bytes, bodyStart, nextStart - bodyStart, StandardCharsets.UTF_8)
            val hasNonWhitespace = gap.any { !it.isWhitespace() }
            isEmptyBeforeNext[i] = !hasNonWhitespace
        }

        val filtered = ArrayList<Candidate>(candidates.size)
        var i = 0
        while (i < candidates.size) {
            if (isEmptyBeforeNext[i]) {
                var runEnd = i
                while (runEnd < candidates.size && isEmptyBeforeNext[runEnd]) {
                    runEnd++
                }
                if (runEnd - i >= 3) {
                    i = runEnd
                    continue
                }
            }
            filtered.add(candidates[i])
            i++
        }
        return if (filtered.isEmpty()) candidates else filtered
    }

    private fun mergeByOffset(lhs: List<Candidate>, rhs: List<Candidate>): List<Candidate> {
        val seen = HashSet<Int>()
        val merged = ArrayList<Candidate>(lhs.size + rhs.size)
        for (item in (lhs + rhs).sortedBy { it.byteOffset }) {
            if (seen.add(item.byteOffset)) {
                merged.add(item)
            }
        }
        return merged
    }

    private fun isLikelyProseSentence(title: String): Boolean {
        val first = title.firstOrNull() ?: return true
        val last = title.lastOrNull() ?: return true
        if (first in "“「『\"‘") return true
        if (last in "。，；：:") return true
        if ('，' in title && ('。' in title || '；' in title)) return true
        return false
    }

    private fun hasSubstantialChapterBodies(candidates: List<Candidate>, totalBytes: Int): Boolean {
        if (candidates.size < 3) return false
        val bodySizes = IntArray(candidates.size) { i ->
            val nextStart = if (i + 1 < candidates.size) candidates[i + 1].byteOffset else totalBytes
            (nextStart - candidates[i].lineEndByteOffset).coerceAtLeast(0)
        }
        bodySizes.sort()
        val median = bodySizes[bodySizes.size / 2]
        return median >= 120
    }

    private fun materializeChapters(
        points: List<Pair<String, Int>>,
        text: String,
        check: () -> Unit
    ): List<ChapterMeta> = materializeChapters(points, text.toByteArray(StandardCharsets.UTF_8), check)

    private fun materializeChapters(
        points: List<Pair<String, Int>>,
        utf8Bytes: ByteArray,
        check: () -> Unit
    ): List<ChapterMeta> {
        val chapters = ArrayList<ChapterMeta>(points.size + 1)
        val totalBytes = utf8Bytes.size
        val firstOffset = points.firstOrNull()?.second ?: 0
        if (firstOffset > 0) {
            val preamble = String(utf8Bytes, 0, firstOffset, StandardCharsets.UTF_8)
            if (preamble.trim().isNotEmpty()) {
                chapters.add(
                    ChapterMeta(
                        index = 0,
                        title = "序言",
                        byteOffset = 0L,
                        byteLength = firstOffset
                    )
                )
            }
        }
        for (i in points.indices) {
            check()
            val (title, startOffset) = points[i]
            val endOffset = if (i + 1 < points.size) points[i + 1].second else totalBytes
            chapters.add(
                ChapterMeta(
                    index = chapters.size,
                    title = title,
                    byteOffset = startOffset.toLong(),
                    byteLength = (endOffset - startOffset).coerceAtLeast(0)
                )
            )
        }
        return chapters
    }

    private inline fun forEachUtf8Line(
        text: String,
        action: (line: String, byteOffset: Int, lineBytes: Int) -> Unit
    ) {
        val len = text.length
        var i = 0
        var byteOffset = 0
        while (i < len) {
            val lineStart = i
            while (i < len && text[i] != '\n' && text[i] != '\r') {
                i++
            }
            val lineEnd = i
            val newlineStart = i
            if (i < len) {
                if (text[i] == '\r' && i + 1 < len && text[i + 1] == '\n') {
                    i += 2
                } else {
                    i += 1
                }
            }
            val line = text.substring(lineStart, lineEnd)
            val lineBytes = utf8ByteLength(text, lineStart, lineEnd)
            val newlineBytes = i - newlineStart
            action(line, byteOffset, lineBytes)
            byteOffset += lineBytes + newlineBytes
        }
    }

    private fun utf8ByteLength(s: String, start: Int, end: Int): Int {
        var count = 0
        var i = start
        while (i < end) {
            val c = s[i]
            when {
                c.code < 0x80 -> count += 1
                c.code < 0x800 -> count += 2
                Character.isHighSurrogate(c) && i + 1 < end && Character.isLowSurrogate(s[i + 1]) -> {
                    count += 4
                    i++
                }
                else -> count += 3
            }
            i++
        }
        return count
    }

    private fun trimSpaces(s: String): String =
        s.trim { it == ' ' || it == '\t' || it == '\u3000' }

    private fun trimInvisibleAndSpaces(s: String): String =
        s.trim { ch ->
            ch.isWhitespace() ||
                ch == '\u00A0' ||
                ch == '\u200B' ||
                ch == '\u200C' ||
                ch == '\u200D' ||
                ch == '\uFEFF'
        }
}
