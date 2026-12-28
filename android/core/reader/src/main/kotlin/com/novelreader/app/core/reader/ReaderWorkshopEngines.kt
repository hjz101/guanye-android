package com.novelreader.app.core.reader

import kotlin.math.max
import kotlin.math.roundToInt

// MARK: - 1. RSVP Speed Reader Tokenizer

data class RsvpChunk(
    val text: String,
    val orpIndex: Int,
    val pauseWeight: Float = 1.0f
)

object RsvpTokenizer {

    private val sentenceEnders = setOf('。', '！', '？', '.', '!', '?')
    private val clausePauses = setOf('，', '；', '：', '、', ',', ';', ':', '—')

    fun tokenize(text: String): List<RsvpChunk> {
        if (text.isBlank()) return emptyList()
        val chunks = ArrayList<RsvpChunk>()
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val buf = StringBuilder()

        fun flush(extraWeight: Float = 1.0f) {
            val s = buf.toString().trim()
            buf.clear()
            if (s.isEmpty()) return
            val orp = computeOrpIndex(s)
            chunks.add(RsvpChunk(text = s, orpIndex = orp, pauseWeight = extraWeight))
        }

        var i = 0
        while (i < normalized.length) {
            val ch = normalized[i]
            when {
                ch.isWhitespace() -> {
                    flush(if (ch == '\n') 1.5f else 1.0f)
                }
                ch in sentenceEnders -> {
                    buf.append(ch)
                    flush(1.85f)
                }
                ch in clausePauses -> {
                    buf.append(ch)
                    flush(1.35f)
                }
                ch.code in 0x4E00..0x9FFF -> {
                    if (buf.isNotEmpty() && buf[0].code !in 0x4E00..0x9FFF) {
                        flush(1.0f)
                    }
                    buf.append(ch)
                    if (buf.length >= 3) {
                        flush(1.0f)
                    }
                }
                else -> {
                    if (buf.isNotEmpty() && buf[0].code in 0x4E00..0x9FFF) {
                        flush(1.0f)
                    }
                    buf.append(ch)
                }
            }
            i++
        }
        flush(1.0f)
        return chunks
    }

    fun computeOrpIndex(token: String): Int {
        val len = token.length
        return when {
            len <= 1 -> 0
            len <= 3 -> 1
            len <= 6 -> 2
            else -> ((len * 0.35f).toInt()).coerceIn(1, len - 1)
        }
    }

    fun delayMillisForChunk(chunk: RsvpChunk, wpm: Int): Long {
        val clampedWpm = wpm.coerceIn(150, 900)
        val baseMs = 60_000.0 / clampedWpm.toDouble()
        return (baseMs * chunk.pauseWeight.coerceIn(0.6f, 3.0f)).toLong().coerceAtLeast(45L)
    }
}

// MARK: - 2. Story Pacing Radar Analyzer

data class ChapterPacingPoint(
    val chapterIndex: Int,
    val chapterTitle: String,
    val wordCount: Int,
    val dialogueRatio: Float,
    val tensionScore: Float
)

object StoryPacingAnalyzer {

    private val quotedRegex = Regex("""[“「『"]([^”」』"\n]+)[”」』"]""")
    private val tensionKeywords = listOf(
        "杀", "剑", "战", "怒", "血", "死", "逃", "惊", "爆", "危", "瞬", "轰", "破", "震", "冷笑", "忽然"
    )

    fun analyze(chapters: List<Triple<Int, String, String>>): List<ChapterPacingPoint> {
        return chapters.map { (index, title, body) ->
            val trimmed = body.trim()
            val nonWsCount = trimmed.count { !it.isWhitespace() }
            if (nonWsCount == 0) {
                ChapterPacingPoint(index, title, 0, 0f, 0f)
            } else {
                val dialogueChars = quotedRegex.findAll(trimmed).sumOf { it.groupValues[1].length }
                val dialogueRatio = (dialogueChars.toFloat() / nonWsCount.toFloat()).coerceIn(0f, 1f)

                val exclamations = trimmed.count { it == '！' || it == '!' || it == '？' || it == '?' }
                val keywordHits = tensionKeywords.sumOf { kw -> countOccurrences(trimmed, kw) }
                val sentences = trimmed.split('。', '！', '？', '.', '!', '?', '\n').filter { it.isNotBlank() }
                val avgSentenceLen = if (sentences.isEmpty()) 40f else nonWsCount.toFloat() / sentences.size.toFloat()
                val cadenceBoost = ((35f - avgSentenceLen).coerceIn(0f, 25f) / 25f) * 0.25f

                val punctScore = ((exclamations * 12f) / max(1, nonWsCount).toFloat()).coerceIn(0f, 0.45f)
                val keywordScore = ((keywordHits * 18f) / max(1, nonWsCount).toFloat()).coerceIn(0f, 0.45f)
                val tension = (punctScore + keywordScore + cadenceBoost).coerceIn(0.05f, 1.0f)

                ChapterPacingPoint(
                    chapterIndex = index,
                    chapterTitle = title,
                    wordCount = nonWsCount,
                    dialogueRatio = dialogueRatio,
                    tensionScore = tension
                )
            }
        }
    }

    private fun countOccurrences(haystack: String, needle: String): Int {
        var count = 0
        var idx = haystack.indexOf(needle)
        while (idx >= 0) {
            count++
            idx = haystack.indexOf(needle, idx + needle.length)
        }
        return count
    }
}

// MARK: - 3. Deterministic Line-Level LCS Chapter Diff Engine

enum class DiffLineKind {
    EQUAL,
    ADDED,
    REMOVED
}

data class DiffLine(
    val kind: DiffLineKind,
    val text: String,
    val oldLineNumber: Int?,
    val newLineNumber: Int?
)

data class ChapterDiffSummary(
    val lines: List<DiffLine>,
    val addedCount: Int,
    val removedCount: Int,
    val equalCount: Int
)

object ChapterDiffEngine {

    fun diffLines(oldText: String, newText: String, maxLinesPerSide: Int = 400): ChapterDiffSummary {
        val oldLines = normalizeLines(oldText).take(maxLinesPerSide)
        val newLines = normalizeLines(newText).take(maxLinesPerSide)
        val m = oldLines.size
        val n = newLines.size

        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (oldLines[i] == newLines[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    max(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val out = ArrayList<DiffLine>(m + n)
        var i = 0
        var j = 0
        var added = 0
        var removed = 0
        var equal = 0
        while (i < m && j < n) {
            when {
                oldLines[i] == newLines[j] -> {
                    out.add(DiffLine(DiffLineKind.EQUAL, oldLines[i], i + 1, j + 1))
                    equal++
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    out.add(DiffLine(DiffLineKind.REMOVED, oldLines[i], i + 1, null))
                    removed++
                    i++
                }
                else -> {
                    out.add(DiffLine(DiffLineKind.ADDED, newLines[j], null, j + 1))
                    added++
                    j++
                }
            }
        }
        while (i < m) {
            out.add(DiffLine(DiffLineKind.REMOVED, oldLines[i], i + 1, null))
            removed++
            i++
        }
        while (j < n) {
            out.add(DiffLine(DiffLineKind.ADDED, newLines[j], null, j + 1))
            added++
            j++
        }
        return ChapterDiffSummary(lines = out, addedCount = added, removedCount = removed, equalCount = equal)
    }

    private fun normalizeLines(text: String): List<String> =
        text.replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
}

// MARK: - 4. SM-2 Spaced Repetition Scheduler

enum class ReviewQuality(val score: Int, val displayName: String) {
    AGAIN(1, "重来"),
    HARD(3, "困难"),
    GOOD(4, "良好"),
    EASY(5, "简单")
}

data class Sm2CardState(
    val repetitions: Int = 0,
    val intervalDays: Int = 0,
    val easeFactor: Double = 2.5,
    val nextDueAtMs: Long = 0L
)

object Sm2ReviewScheduler {

    private const val DAY_MS = 86_400_000L

    fun schedule(
        current: Sm2CardState,
        quality: ReviewQuality,
        nowMs: Long = System.currentTimeMillis()
    ): Sm2CardState {
        val q = quality.score
        val updatedEase = (current.easeFactor + (0.1 - (5 - q) * (0.08 + (5 - q) * 0.02)))
            .coerceAtLeast(1.3)

        val nextReps: Int
        val nextInterval: Int
        if (q < 3) {
            nextReps = 0
            nextInterval = 1
        } else {
            nextReps = current.repetitions + 1
            val baseInterval = when (nextReps) {
                1 -> 1
                2 -> 6
                else -> (current.intervalDays.coerceAtLeast(1) * updatedEase).roundToInt().coerceAtLeast(1)
            }
            nextInterval = when (quality) {
                ReviewQuality.HARD -> max(1, (baseInterval * 0.8).roundToInt())
                ReviewQuality.EASY -> max(baseInterval + 1, (baseInterval * 1.3).roundToInt())
                else -> baseInterval
            }
        }

        return Sm2CardState(
            repetitions = nextReps,
            intervalDays = nextInterval,
            easeFactor = updatedEase,
            nextDueAtMs = nowMs + nextInterval.toLong() * DAY_MS
        )
    }
}

// MARK: - 5. Contextual Typesetting Classifier

enum class ContextualBlockKind(val displayName: String) {
    PROSE("正文"),
    LETTER("书信/手札"),
    POEM("诗词/歌谣"),
    SYSTEM_PANEL("系统面板"),
    DIALOGUE("人物对话")
}

data class ContextualBlock(
    val paragraphIndex: Int,
    val kind: ContextualBlockKind,
    val text: String
)

object ContextualTypesettingEngine {

    private val systemRegex = Regex("""^(?:【[^】]+】|\[[^\]]+\]|叮[！!]|系统提示|属性面板|当前境界|生命值|经验值)""")
    private val letterMarkers = listOf("敬启", "亲启", "台鉴", "此致", "敬礼", "手书", "亲笔", "展信佳", "落款")
    private val poemCoupletRegex = Regex("""^[\u4E00-\u9FFF]{5,7}[，,][\u4E00-\u9FFF]{5,7}[。！？；]?$""")

    fun classifyParagraphs(text: String): List<ContextualBlock> {
        val paragraphs = text.replace("\r\n", "\n")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        return paragraphs.mapIndexed { idx, para ->
            ContextualBlock(
                paragraphIndex = idx,
                kind = classifySingle(para),
                text = para
            )
        }
    }

    fun classifySingle(paragraph: String): ContextualBlockKind {
        val p = paragraph.trim()
        if (p.isEmpty()) return ContextualBlockKind.PROSE
        if (systemRegex.containsMatchIn(p)) return ContextualBlockKind.SYSTEM_PANEL
        if (letterMarkers.any { p.contains(it) }) return ContextualBlockKind.LETTER
        if (poemCoupletRegex.matches(p)) return ContextualBlockKind.POEM
        val startsQuote = p.startsWith('“') || p.startsWith('「') || p.startsWith('『') || p.startsWith('"')
        val endsQuote = p.endsWith('”') || p.endsWith('」') || p.endsWith('』') || p.endsWith('"')
        if (startsQuote && endsQuote) return ContextualBlockKind.DIALOGUE
        return ContextualBlockKind.PROSE
    }
}
