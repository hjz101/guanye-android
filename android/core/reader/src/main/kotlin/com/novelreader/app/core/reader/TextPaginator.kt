package com.novelreader.app.core.reader

import com.novelreader.app.core.model.ChapterCommentsBundle
import com.novelreader.app.core.model.HighlightRule
import com.novelreader.app.core.model.HighlightRuleStyle
import com.novelreader.app.core.model.ReplaceRuleEngine
import com.novelreader.app.core.model.ReplaceRuleSnapshot
import com.novelreader.app.core.theme.ChapterTitleThemeConfig
import java.util.regex.Pattern
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Character width measurer abstraction so pagination is 100% deterministic in JVM unit tests
 * and can be backed by Android `TextPaint.measureText` at runtime.
 */
fun interface ReaderTextMeasurer {
    fun measureCharAdvance(ch: Char, fontSize: Float, letterSpacing: Float): Float
}

/**
 * Deterministic CJK + Latin proportional width measurer used as default & in JVM tests.
 */
object DeterministicCjkTextMeasurer : ReaderTextMeasurer {
    override fun measureCharAdvance(ch: Char, fontSize: Float, letterSpacing: Float): Float {
        val base = when {
            ch == '\t' -> fontSize * 2f
            ch == ' ' -> fontSize * 0.33f
            ch == '\u3000' -> fontSize
            ch.code in 0x20..0x7E -> when (ch) {
                'i', 'l', 'I', '!', '.', ',', ':', ';', '\'' -> fontSize * 0.30f
                'm', 'w', 'M', 'W' -> fontSize * 0.78f
                else -> fontSize * 0.54f
            }
            else -> fontSize
        }
        return (base + letterSpacing).coerceAtLeast(1f)
    }
}

data class HighlightSpan(
    val start: Int,
    val end: Int,
    val colorHex: String,
    val style: HighlightRuleStyle,
    val ruleName: String
)

data class StrippedTitleResult(
    val text: String,
    val comments: ChapterCommentsBundle?
)

data class PreparedChapterContent(
    val text: String,
    val comments: ChapterCommentsBundle?,
    val highlightSpans: List<HighlightSpan>,
    val dialogueRanges: List<IntRange>
)

/**
 * Deterministic pagination engine matching iOS `TextPaginator.swift`:
 * - Duplicate leading chapter title stripping (+ comment anchor remapping)
 * - Single-column wide-screen padding & landscape dual-column spread rect math
 * - CJK kinsoku (no-line-start / no-line-end punctuation) line breaking & pagination
 * - O(log N) character-offset recovery across font/layout changes
 * - Dialogue detection, replace-rule purification, and highlight-rule span extraction
 */
object TextPaginator {

    private val DIALOGUE_PATTERN: Pattern = Pattern.compile("""[“「『][^”」』\n]+[”」』]""")

    private val KINSOKU_NO_LINE_START: Set<Char> = setOf(
        '，', '。', '！', '？', '；', '：', '、', '》', '）', '」', '』', '】', '”', '’',
        ',', '.', '!', '?', ';', ':', ')', ']', '}', '…', '—'
    )

    private val KINSOKU_NO_LINE_END: Set<Char> = setOf(
        '（', '《', '「', '『', '【', '“', '‘', '(', '[', '{'
    )

    private val DIALOGUE_PAIRS: List<Pair<Char, Char>> = listOf(
        '“' to '”',
        '「' to '」',
        '『' to '』',
        '"' to '"'
    )

    // MARK: - Duplicate Leading Title Stripping

    /**
     * Removes a duplicated leading chapter title line that many online sources repeat at the top of prose.
     */
    fun stripDuplicateLeadingTitle(chapterTitle: String, content: String): String =
        stripDuplicateLeadingTitle(chapterTitle, content, null).text

    /**
     * Strips a duplicated leading title and remaps paragraph-based comment anchors to the resulting text.
     */
    fun stripDuplicateLeadingTitle(
        chapterTitle: String,
        content: String,
        comments: ChapterCommentsBundle?
    ): StrippedTitleResult {
        val normalizedTitle = normalizeHeadingForMatch(chapterTitle)
        if (normalizedTitle.length < 2) return StrippedTitleResult(content, comments)

        val lines = content.replace("\r\n", "\n").split('\n')
        val firstNonEmptyIdx = lines.indexOfFirst { it.trim().isNotEmpty() }
        if (firstNonEmptyIdx < 0) return StrippedTitleResult(content, comments)

        val firstLine = lines[firstNonEmptyIdx]
        val normalizedFirst = normalizeHeadingForMatch(firstLine)
        if (normalizedFirst.isEmpty() || normalizedFirst != normalizedTitle) {
            return StrippedTitleResult(content, comments)
        }

        val remaining = lines.toMutableList()
        remaining.removeAt(firstNonEmptyIdx)
        val strippedText = remaining.joinToString("\n")
        if (comments == null) return StrippedTitleResult(strippedText, null)

        val remapped = comments.anchors.map { anchor ->
            if (anchor.paragraphIndex > 0) {
                anchor.copy(paragraphIndex = anchor.paragraphIndex - 1)
            } else {
                anchor
            }
        }
        return StrippedTitleResult(strippedText, ChapterCommentsBundle(remapped))
    }

    private fun normalizeHeadingForMatch(raw: String): String {
        val (kicker, mainTitle) = ChapterTitleThemeConfig.splitHeading(raw)
        val heading = (kicker ?: "") + mainTitle
        val sb = StringBuilder(heading.length)
        for (ch in heading) {
            if (!ch.isWhitespace()) {
                sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString()
    }

    // MARK: - Layout Geometry (Single Column & Landscape Dual-Column)

    fun singleColumnHorizontalPadding(
        containerWidth: Float,
        baseLeft: Float,
        baseRight: Float,
        mode: ReaderSingleColumnWidthMode
    ): Pair<Float, Float> {
        val maxMeasure = mode.maxContentWidthDp
        if (!containerWidth.isFinite() || containerWidth <= 0f || maxMeasure == null) {
            return baseLeft to baseRight
        }
        val naturalUsable = containerWidth - baseLeft - baseRight
        if (naturalUsable <= maxMeasure) {
            return baseLeft to baseRight
        }
        val extra = floor((naturalUsable - maxMeasure) * 0.5f)
        return (baseLeft + extra) to (baseRight + extra)
    }

    /**
     * Returns whether landscape dual-column spread typesetting should activate for this viewport.
     * Matches iOS `TextPaginator.isDualColumnActive`:
     * `dualColumnInLandscape && width >= 600 && width > height && usableWidth >= 440`.
     */
    fun isDualColumnActive(pageWidth: Float, pageHeight: Float, config: ReaderTypographyConfig): Boolean {
        if (!config.dualColumnInLandscape ||
            !pageWidth.isFinite() || !pageHeight.isFinite() ||
            pageWidth < 600f ||
            pageWidth <= pageHeight
        ) {
            return false
        }
        val usableWidth = pageWidth - config.leftMargin - config.rightMargin
        return usableWidth >= 440f
    }

    fun textRenderRect(pageWidth: Float, pageHeight: Float, config: ReaderTypographyConfig): PageRect {
        val constrainSingle = !config.verticalWritingEnabled && !isDualColumnActive(pageWidth, pageHeight, config)
        val (padLeft, padRight) = if (constrainSingle) {
            singleColumnHorizontalPadding(pageWidth, config.leftMargin, config.rightMargin, config.singleColumnWidthMode)
        } else {
            config.leftMargin to config.rightMargin
        }
        val width = max(40f, pageWidth - padLeft - padRight)
        val height = max(60f, pageHeight - config.verticalInsetTop - config.verticalInsetBottom)
        return PageRect(left = padLeft, top = config.verticalInsetTop, width = width, height = height)
    }

    /**
     * Computes 1 column rect (portrait / narrow / disabled) or 2 balanced book-spread column rects with center gutter.
     */
    fun columnRects(pageWidth: Float, pageHeight: Float, config: ReaderTypographyConfig): List<PageRect> {
        val single = textRenderRect(pageWidth, pageHeight, config)
        if (config.verticalWritingEnabled || !isDualColumnActive(pageWidth, pageHeight, config)) {
            return listOf(single)
        }
        val gutter = max(36f, min(56f, floor(pageWidth * 0.055f)))
        val colWidth = floor((single.width - gutter) * 0.5f)
        if (colWidth < 180f) {
            return listOf(single)
        }
        val leftRect = PageRect(left = single.left, top = single.top, width = colWidth, height = single.height)
        val rightRect = PageRect(left = single.left + colWidth + gutter, top = single.top, width = colWidth, height = single.height)
        return listOf(leftRect, rightRect)
    }

    fun hasValidTypography(config: ReaderTypographyConfig): Boolean {
        val title = config.chapterTitleStyle
        val values = listOf(
            config.fontSize.toDouble(),
            config.lineSpacing.toDouble(),
            config.paragraphSpacing.toDouble(),
            (config.fontSize * 2f).toDouble(),
            (config.fontSize * 1.52f).toDouble(),
            config.fontSize + title.sizeDelta,
            title.topSpacing,
            title.bottomSpacing,
            config.commentStyle.bubbleOpacity,
            config.commentStyle.bubbleFontScale
        )
        return values.all { it.isFinite() } &&
            config.fontSize > 0f &&
            config.fontSize + title.sizeDelta > 0.0 &&
            config.lineSpacing >= 0f &&
            config.paragraphSpacing >= 0f &&
            title.topSpacing >= 0.0 &&
            title.bottomSpacing >= 0.0
    }

    // MARK: - Content Preparation (Title Strip + Replace Rules + Highlight Rules)

    fun prepareChapterContent(
        chapterTitle: String,
        rawContent: String,
        bookTitle: String,
        replaceRules: List<ReplaceRuleSnapshot> = emptyList(),
        highlightRules: List<HighlightRule> = emptyList(),
        comments: ChapterCommentsBundle? = null
    ): PreparedChapterContent {
        val stripped = stripDuplicateLeadingTitle(chapterTitle, rawContent, comments)
        val purified = if (replaceRules.isEmpty()) {
            stripped.text
        } else {
            ReplaceRuleEngine.apply(replaceRules, stripped.text, bookTitle)
        }
        val highlights = applyHighlightRules(highlightRules, purified, bookTitle)
        val dialogues = dialogueRanges(purified)
        return PreparedChapterContent(
            text = purified,
            comments = stripped.comments,
            highlightSpans = highlights,
            dialogueRanges = dialogues
        )
    }

    // MARK: - Deterministic Pagination

    /**
     * Slices `text` into contiguous `PageSlice` pages covering `[0, text.length)` for single-column
     * or landscape dual-column spreads.
     */
    fun paginate(
        text: String,
        pageWidth: Float,
        pageHeight: Float,
        config: ReaderTypographyConfig,
        measurer: ReaderTextMeasurer = DeterministicCjkTextMeasurer
    ): List<PageSlice> {
        val totalLength = text.length
        if (totalLength == 0 || !hasValidTypography(config)) return emptyList()
        val layoutValues = listOf(
            pageWidth, pageHeight, config.fontSize, config.lineSpacing,
            config.paragraphSpacing, config.leftMargin, config.rightMargin,
            config.verticalInsetTop, config.verticalInsetBottom
        )
        if (layoutValues.any { !it.isFinite() }) return emptyList()
        if (pageWidth <= 40f || pageHeight <= 80f || config.fontSize <= 0f ||
            config.lineSpacing < 0f || config.paragraphSpacing < 0f ||
            config.leftMargin < 0f || config.rightMargin < 0f ||
            config.verticalInsetTop < 0f || config.verticalInsetBottom < 0f
        ) {
            return emptyList()
        }
        val usableWidth = pageWidth - config.leftMargin - config.rightMargin
        val usableHeight = pageHeight - config.verticalInsetTop - config.verticalInsetBottom
        if (!usableWidth.isFinite() || !usableHeight.isFinite() || usableWidth < 40f || usableHeight < 60f) {
            return emptyList()
        }

        val columns = columnRects(pageWidth, pageHeight, config)
        val lineHeight = config.fontSize * 1.25f + config.lineSpacing
        val indentWidth = if (config.firstLineIndentEnabled) config.fontSize * 2f else 0f

        val slices = ArrayList<PageSlice>()
        var currentOffset = 0

        while (currentOffset < totalLength) {
            val spreadStart = currentOffset
            var spreadEnd = spreadStart

            for (colRect in columns) {
                if (spreadEnd >= totalLength) break
                val colEnd = paginateSingleColumn(
                    text = text,
                    startOffset = spreadEnd,
                    colWidth = colRect.width,
                    colHeight = colRect.height,
                    lineHeight = lineHeight,
                    paragraphSpacing = config.paragraphSpacing,
                    indentWidth = indentWidth,
                    fontSize = config.fontSize,
                    letterSpacing = config.letterSpacing,
                    measurer = measurer
                )
                if (colEnd <= spreadEnd) {
                    if (spreadEnd == spreadStart) return emptyList()
                    break
                }
                spreadEnd = colEnd
            }

            if (spreadEnd <= spreadStart) return emptyList()
            val previewEnd = min(spreadEnd, spreadStart + 60)
            val preview = text.substring(spreadStart, previewEnd)
                .replace('\n', ' ')
                .trim()
            slices.add(
                PageSlice(
                    pageIndex = slices.size,
                    startOffset = spreadStart,
                    endOffset = spreadEnd,
                    plainTextPreview = preview
                )
            )
            currentOffset = spreadEnd
        }

        return slices
    }

    private fun paginateSingleColumn(
        text: String,
        startOffset: Int,
        colWidth: Float,
        colHeight: Float,
        lineHeight: Float,
        paragraphSpacing: Float,
        indentWidth: Float,
        fontSize: Float,
        letterSpacing: Float,
        measurer: ReaderTextMeasurer
    ): Int {
        val total = text.length
        var cursor = startOffset
        var usedHeight = 0f

        while (cursor < total) {
            val nextHeight = usedHeight + lineHeight
            if (cursor > startOffset && nextHeight > colHeight + 0.01f) {
                break
            }

            val isParagraphStart = cursor == 0 || text[cursor - 1] == '\n'
            val lineStart = cursor

            // Handle blank newline line
            if (text[cursor] == '\n') {
                cursor += 1
                usedHeight += lineHeight + paragraphSpacing
                continue
            }

            var lineWidth = if (isParagraphStart) indentWidth else 0f
            var lineEnd = cursor

            while (lineEnd < total && text[lineEnd] != '\n') {
                val ch = text[lineEnd]
                val adv = measurer.measureCharAdvance(ch, fontSize, letterSpacing)
                if (lineEnd > lineStart && lineWidth + adv > colWidth) {
                    break
                }
                lineWidth += adv
                lineEnd += 1
            }

            // Guarantee forward progress even if a single glyph exceeds colWidth
            if (lineEnd == lineStart && lineEnd < total) {
                lineEnd += 1
            }

            // Kinsoku adjustments (only if we wrapped mid-paragraph and have >= 2 chars on line)
            if (lineEnd < total && text[lineEnd] != '\n' && lineEnd - lineStart >= 2) {
                if (text[lineEnd] in KINSOKU_NO_LINE_START && lineEnd - lineStart > 2) {
                    // Pull one char down to next line so forbidden closing punctuation doesn't start next line alone
                    lineEnd -= 1
                } else if (text[lineEnd - 1] in KINSOKU_NO_LINE_END && lineEnd - lineStart > 2) {
                    lineEnd -= 1
                }
            }

            // Consume trailing newline if paragraph ended on this line
            var endedParagraph = false
            if (lineEnd < total && text[lineEnd] == '\n') {
                lineEnd += 1
                endedParagraph = true
            }

            cursor = lineEnd
            usedHeight += lineHeight + if (endedParagraph) paragraphSpacing else 0f
        }

        return cursor
    }

    // MARK: - Character Offset Recovery (O(log N))

    /**
     * Maps a saved character offset back to the page containing it after re-pagination (O(log N)),
     * matching iOS `TextPaginator.pageIndex(forCharOffset:in:)` 1:1.
     */
    fun pageIndex(forCharOffset: Int, slices: List<PageSlice>): Int {
        if (slices.isEmpty()) return 0
        val clampedOffset = max(0, forCharOffset)
        var low = 0
        var high = slices.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val slice = slices[mid]
            when {
                clampedOffset < slice.startOffset -> high = mid - 1
                clampedOffset >= slice.endOffset -> low = mid + 1
                else -> return slice.pageIndex
            }
        }
        return if (clampedOffset < slices.first().startOffset) {
            slices.first().pageIndex
        } else {
            slices.last().pageIndex
        }
    }

    // MARK: - Dialogue & Highlight Rules

    fun dialogueRanges(text: String): List<IntRange> {
        if (text.isEmpty()) return emptyList()
        val matcher = DIALOGUE_PATTERN.matcher(text)
        val result = ArrayList<IntRange>()
        while (matcher.find()) {
            if (matcher.end() > matcher.start()) {
                result.add(matcher.start() until matcher.end())
            }
        }
        return result
    }

    /**
     * Detects whether a paragraph is a standalone quoted dialogue turn (e.g. `“……”`, `「……」`, `『……』`).
     * Rejects mixed narration+dialogue paragraphs like `“你好，”他说，“再见。”`.
     */
    fun standaloneDialogueText(paragraph: String, stripQuotes: Boolean): String? {
        val trimmed = paragraph.trim { it.isWhitespace() || it == '\u3000' }
        if (trimmed.length < 3) return null
        val first = trimmed.first()
        val last = trimmed.last()
        if (DIALOGUE_PAIRS.none { it.first == first && it.second == last }) return null
        val inner = trimmed.substring(1, trimmed.length - 1)
        if (inner.contains(last)) return null
        val cleanedInner = inner.trim { it.isWhitespace() || it == '\u3000' }
        if (cleanedInner.isEmpty()) return null
        return if (stripQuotes) cleanedInner else trimmed
    }

    fun applyHighlightRules(
        rules: List<HighlightRule>,
        text: String,
        bookTitle: String = ""
    ): List<HighlightSpan> {
        if (text.isEmpty() || rules.isEmpty()) return emptyList()
        val spans = ArrayList<HighlightSpan>()
        for (rule in rules) {
            if (!rule.isEnabled) continue
            if (bookTitle.isNotEmpty() && !rule.appliesToBookTitle(bookTitle)) continue
            for (range in rule.matchRanges(text)) {
                spans.add(
                    HighlightSpan(
                        start = range.first,
                        end = range.last + 1,
                        colorHex = rule.colorHex,
                        style = rule.style,
                        ruleName = rule.name
                    )
                )
            }
        }
        return spans
    }
}
