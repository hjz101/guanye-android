package com.novelreader.app.core.theme

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Collections
import java.util.LinkedHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Security validator & extractor for inline SVG strings inside CSS `url(...)` values,
 * matching iOS `ReaderSVGRenderer.extractSVGXML(from:)` 1:1.
 */
object ReaderSVGValidator {
    const val MAX_SVG_BYTE_LENGTH = 32_768

    const val DIAMOND_DIVIDER_SVG =
        "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 160 12'>" +
            "<line x1='4' y1='6' x2='68' y2='6' stroke='currentColor' stroke-width='1' opacity='0.45'/>" +
            "<polygon points='80,1 85,6 80,11 75,6' fill='currentColor' opacity='0.85'/>" +
            "<line x1='92' y1='6' x2='156' y2='6' stroke='currentColor' stroke-width='1' opacity='0.45'/>" +
            "</svg>"

    fun extractSVGXML(rawValue: String): String? {
        var trimmed = rawValue.trim()
        if (trimmed.isEmpty()) return null

        if (trimmed.lowercase().startsWith("url(") && trimmed.endsWith(")")) {
            trimmed = trimmed.substring(4, trimmed.length - 1).trim()
        }
        if ((trimmed.startsWith("\"") && trimmed.endsWith("\"")) ||
            (trimmed.startsWith("'") && trimmed.endsWith("'"))
        ) {
            if (trimmed.length >= 2) {
                trimmed = trimmed.substring(1, trimmed.length - 1).trim()
            }
        }

        val lower = trimmed.lowercase()
        val xml: String = when {
            lower.startsWith("data:image/svg+xml") -> {
                val commaIdx = trimmed.indexOf(',')
                if (commaIdx < 0) return null
                val meta = trimmed.substring(0, commaIdx).lowercase()
                val payload = trimmed.substring(commaIdx + 1)
                if (meta.contains(";base64")) {
                    val decoded = decodeBase64Lenient(payload) ?: return null
                    String(decoded, StandardCharsets.UTF_8)
                } else {
                    runCatching { URLDecoder.decode(payload, "UTF-8") }.getOrDefault(payload)
                }
            }
            lower.contains("<svg") -> trimmed
            else -> return null
        }

        val cleaned = xml.trim()
        if (cleaned.toByteArray(StandardCharsets.UTF_8).size > MAX_SVG_BYTE_LENGTH) return null
        val lowered = cleaned.lowercase()
        if (!lowered.contains("<svg")) return null

        val withoutStdNamespaces = lowered
            .replace("http://www.w3.org/2000/svg", "")
            .replace("http://www.w3.org/1999/xlink", "")
        if (lowered.contains("<script") ||
            lowered.contains("<foreignobject") ||
            lowered.contains("javascript:") ||
            withoutStdNamespaces.contains("http://") ||
            withoutStdNamespaces.contains("https://")
        ) {
            return null
        }
        return cleaned
    }

    internal fun decodeBase64Lenient(raw: String): ByteArray? {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when {
                ch.isWhitespace() -> Unit
                ch == '-' -> sb.append('+')
                ch == '_' -> sb.append('/')
                else -> sb.append(ch)
            }
        }
        val rem = sb.length % 4
        if (rem > 0) repeat(4 - rem) { sb.append('=') }
        return runCatching { Base64.getDecoder().decode(sb.toString()) }.getOrNull()
    }
}

/**
 * Pure Kotlin CSS parser & resolver matching iOS `ReaderCSSStyleSheet.swift` 1:1.
 * Thread-safe and LRU-cached.
 */
object ReaderCSSStyleSheet {

    private const val MAX_CACHE_ENTRIES = 96
    private val parseCache: MutableMap<String, ParsedReaderCSSBlock> = Collections.synchronizedMap(
        object : LinkedHashMap<String, ParsedReaderCSSBlock>(MAX_CACHE_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ParsedReaderCSSBlock>?): Boolean =
                size > MAX_CACHE_ENTRIES
        }
    )

    private val supportedProperties = setOf(
        "color", "font-size", "font-weight", "font-style", "font-family",
        "letter-spacing", "line-height", "text-align", "opacity", "vertical-align",
        "display",
        "background", "background-color", "background-image", "background-size",
        "background-position", "background-repeat", "svg-cap-insets", "border-image-slice",
        "border", "border-top", "border-right", "border-bottom", "border-left",
        "border-width", "border-color", "border-style", "border-radius",
        "padding", "padding-top", "padding-right", "padding-bottom", "padding-left",
        "margin", "margin-top", "margin-right", "margin-bottom", "margin-left",
        "width", "min-width", "height", "min-height",
        "text-offset-x", "text-offset-y", "transform",
        "box-shadow", "content"
    )

    private val transformTranslateRegex = Regex("""translate(?:x|y)?\s*\(([^)]+)\)""", RegexOption.IGNORE_CASE)
    private val transformScaleRegex = Regex("""scale\s*\(\s*([0-9.]+)\s*\)""", RegexOption.IGNORE_CASE)

    fun parse(rawCSS: String, defaultScope: ReaderCSSScope): ParsedReaderCSSBlock {
        val key = "${defaultScope.rawValue}|${rawCSS.hashCode()}|${rawCSS.length}"
        parseCache[key]?.let { return it }

        val stripped = stripComments(rawCSS)
        val rules = mutableListOf<ParsedReaderCSSBlock.Rule>()
        val diagnostics = mutableListOf<ReaderCSSDiagnostic>()

        parseChunk(
            chunk = stripped,
            baseLine = 1,
            defaultScope = defaultScope.rawValue,
            inheritedDark = false,
            rules = rules,
            diagnostics = diagnostics
        )

        for (rule in rules) {
            for (decl in rule.declarations) {
                if (decl.property !in supportedProperties) {
                    diagnostics.add(
                        ReaderCSSDiagnostic(
                            line = decl.line,
                            severity = ReaderCSSDiagnostic.Severity.WARNING,
                            message = "未支持的属性「${decl.property}」将被忽略"
                        )
                    )
                } else if (decl.property == "background-image" || decl.property == "background") {
                    if (isSVGBackgroundValue(decl.value) && ReaderSVGValidator.extractSVGXML(decl.value) == null) {
                        diagnostics.add(
                            ReaderCSSDiagnostic(
                                line = decl.line,
                                severity = ReaderCSSDiagnostic.Severity.ERROR,
                                message = "SVG 语法无效或包含受限标签（不支持 script/外链）"
                            )
                        )
                    } else if (isRasterImageBackgroundValue(decl.value) && extractRasterImageData(decl.value) == null) {
                        diagnostics.add(
                            ReaderCSSDiagnostic(
                                line = decl.line,
                                severity = ReaderCSSDiagnostic.Severity.ERROR,
                                message = "内嵌图片 Base64 数据无效或体积超限（上限 8MB）"
                            )
                        )
                    }
                }
            }
        }

        val result = ParsedReaderCSSBlock(rules = rules, diagnostics = diagnostics)
        parseCache[key] = result
        return result
    }

    fun resolve(
        titleCSS: String?,
        bubbleCSS: String?,
        godCSS: String?,
        legacyTitle: ChapterTitleThemeConfig,
        legacyComments: CommentStyleThemeConfig,
        isDark: Boolean
    ): ResolvedReaderCSS {
        val nonBlankTitle = titleCSS?.takeIf { it.isNotBlank() }
        val nonBlankBubble = bubbleCSS?.takeIf { it.isNotBlank() }
        val nonBlankGod = godCSS?.takeIf { it.isNotBlank() }

        var titleBlock = if (nonBlankTitle != null) baselineChapterTitleBlock(legacyTitle) else legacyChapterTitleBlock(legacyTitle, isDark)
        var kickerBlock = legacyKickerBlock(legacyTitle)
        if (nonBlankTitle != null) {
            val parsed = parse(nonBlankTitle, ReaderCSSScope.CHAPTER_TITLE)
            titleBlock = applyParsed(
                parsed = parsed,
                isDark = isDark,
                primarySelector = ".chapter-title",
                initialPrimary = titleBlock,
                secondaryMap = mapOf(
                    ".chapter-kicker" to { b -> kickerBlock = kickerBlock.merge(b) },
                    ".kicker" to { b -> kickerBlock = kickerBlock.merge(b) }
                )
            )
        }

        var bubbleBlock = if (nonBlankBubble != null) CSSStyleBlock() else legacyCommentBubbleBlock(legacyComments)
        if (nonBlankBubble != null) {
            val parsed = parse(nonBlankBubble, ReaderCSSScope.COMMENT_BUBBLE)
            bubbleBlock = applyParsed(
                parsed = parsed,
                isDark = isDark,
                primarySelector = ".comment-bubble",
                initialPrimary = bubbleBlock,
                secondaryMap = emptyMap()
            )
        }
        bubbleBlock = applyCommentBubbleGeometryOverrides(legacyComments, bubbleBlock)

        var godBlock = if (nonBlankGod != null) CSSStyleBlock() else legacyGodCommentBlock(legacyComments)
        var godTagBlock = if (nonBlankGod != null) defaultGodTagBlock() else legacyGodTagBlock(legacyComments)
        var godTextBlock = defaultGodTextBlock()
        if (nonBlankGod != null) {
            val parsed = parse(nonBlankGod, ReaderCSSScope.GOD_COMMENT)
            var explicitTagAfter = false
            godBlock = applyParsed(
                parsed = parsed,
                isDark = isDark,
                primarySelector = ".god-comment",
                initialPrimary = godBlock,
                secondaryMap = mapOf(
                    ".god-comment-tag" to { b ->
                        if (b.after.text != null) explicitTagAfter = true
                        godTagBlock = godTagBlock.merge(b)
                    },
                    ".tag" to { b ->
                        if (b.after.text != null) explicitTagAfter = true
                        godTagBlock = godTagBlock.merge(b)
                    },
                    ".god-comment-text" to { b -> godTextBlock = godTextBlock.merge(b) },
                    ".text" to { b -> godTextBlock = godTextBlock.merge(b) }
                )
            )
            if (godTagBlock.hasBoxDecoration && !explicitTagAfter) {
                godTagBlock = godTagBlock.copy(after = godTagBlock.after.copy(text = null))
            }
        }

        return ResolvedReaderCSS(
            chapterTitle = titleBlock,
            chapterKicker = kickerBlock,
            commentBubble = bubbleBlock,
            godComment = godBlock,
            godCommentTag = godTagBlock,
            godCommentText = godTextBlock,
            usesCustomTitleCSS = nonBlankTitle != null,
            usesCustomBubbleCSS = nonBlankBubble != null,
            usesCustomGodCSS = nonBlankGod != null
        )
    }

    fun resolveCardBox(css: String?, isDark: Boolean): CSSStyleBlock? {
        if (css.isNullOrBlank()) return null
        val parsed = parse(css, ReaderCSSScope.GOD_COMMENT)
        var cardOverride = CSSStyleBlock()
        val primary = applyParsed(
            parsed = parsed,
            isDark = isDark,
            primarySelector = ".god-comment",
            initialPrimary = CSSStyleBlock(),
            secondaryMap = mapOf(
                ".card" to { b -> cardOverride = cardOverride.merge(b) },
                ".settings-card" to { b -> cardOverride = cardOverride.merge(b) }
            )
        )
        return primary.merge(cardOverride)
    }

    fun resolveCardOrnament(css: String?, fallbackCardCSS: String? = null, isDark: Boolean): CSSStyleBlock? {
        if (!css.isNullOrBlank()) {
            val parsed = parse(css, ReaderCSSScope.GOD_COMMENT)
            var specific = CSSStyleBlock()
            var block = CSSStyleBlock()
            block = applyParsed(
                parsed = parsed,
                isDark = isDark,
                primarySelector = ".god-comment",
                initialPrimary = block,
                secondaryMap = mapOf(
                    ".card" to { b -> block = block.merge(b) },
                    ".settings-card" to { b -> block = block.merge(b) },
                    ".chapter-title" to { b -> block = block.merge(b) },
                    ".comment-bubble" to { b -> block = block.merge(b) },
                    ".ornament" to { b -> specific = specific.merge(b) },
                    ".card-ornament" to { b -> specific = specific.merge(b) }
                )
            )
            val merged = block.merge(specific)
            if (hasVisibleElementStyle(merged)) return merged
        }
        if (!fallbackCardCSS.isNullOrBlank()) {
            val parsed = parse(fallbackCardCSS, ReaderCSSScope.GOD_COMMENT)
            var specific = CSSStyleBlock()
            applyParsed(
                parsed = parsed,
                isDark = isDark,
                primarySelector = ".god-comment",
                initialPrimary = CSSStyleBlock(),
                secondaryMap = mapOf(
                    ".ornament" to { b -> specific = specific.merge(b) },
                    ".card-ornament" to { b -> specific = specific.merge(b) }
                )
            )
            if (hasVisibleElementStyle(specific)) return specific
        }
        return null
    }

    fun resolveIconBadge(css: String?, fallbackCardCSS: String? = null, isDark: Boolean): CSSStyleBlock? {
        if (!css.isNullOrBlank()) {
            val parsed = parse(css, ReaderCSSScope.GOD_COMMENT)
            var specific = CSSStyleBlock()
            var block = CSSStyleBlock()
            block = applyParsed(
                parsed = parsed,
                isDark = isDark,
                primarySelector = ".god-comment",
                initialPrimary = block,
                secondaryMap = mapOf(
                    ".card" to { b -> block = block.merge(b) },
                    ".settings-card" to { b -> block = block.merge(b) },
                    ".chapter-title" to { b -> block = block.merge(b) },
                    ".comment-bubble" to { b -> block = block.merge(b) },
                    ".card-icon" to { b -> specific = specific.merge(b) },
                    ".icon-badge" to { b -> specific = specific.merge(b) }
                )
            )
            val merged = block.merge(specific)
            if (hasVisibleElementStyle(merged)) return merged
        }
        if (!fallbackCardCSS.isNullOrBlank()) {
            val parsed = parse(fallbackCardCSS, ReaderCSSScope.GOD_COMMENT)
            var specific = CSSStyleBlock()
            applyParsed(
                parsed = parsed,
                isDark = isDark,
                primarySelector = ".god-comment",
                initialPrimary = CSSStyleBlock(),
                secondaryMap = mapOf(
                    ".card-icon" to { b -> specific = specific.merge(b) },
                    ".icon-badge" to { b -> specific = specific.merge(b) }
                )
            )
            if (hasVisibleElementStyle(specific)) return specific
        }
        return null
    }

    private fun hasVisibleElementStyle(block: CSSStyleBlock): Boolean =
        block.hasBoxDecoration ||
            block.color != null ||
            block.borderRadius != null ||
            block.borderRadiusIsCapsule ||
            block.contentOverride != null ||
            block.before.text != null ||
            block.after.text != null

    // MARK: - Rule Application

    private fun applyParsed(
        parsed: ParsedReaderCSSBlock,
        isDark: Boolean,
        primarySelector: String,
        initialPrimary: CSSStyleBlock,
        secondaryMap: Map<String, (CSSStyleBlock) -> Unit>
    ): CSSStyleBlock {
        var primary = initialPrimary
        val usesJSTitleSplit = (primarySelector == ".chapter-title") && parsed.rules.any { rule ->
            val sel = rule.selector.trim().lowercase()
            (sel.endsWith("::before") || sel.endsWith(":before") || sel.endsWith("::after") || sel.endsWith(":after")) &&
                rule.declarations.any { it.property == "content" && isJSContentExpression(it.value) }
        }
        if (usesJSTitleSplit) {
            primary = primary.copy(prefersSplitHeading = true)
        }

        for (passDark in listOf(false, true)) {
            if (passDark && !isDark) continue
            for (rule in parsed.rules) {
                if (rule.isDark != passDark) continue
                val norm = rule.selector.trim().lowercase()
                val isBefore = norm.endsWith("::before") || norm.endsWith(":before")
                val isAfter = norm.endsWith("::after") || norm.endsWith(":after")
                val baseSelector = norm
                    .replace("::before", "")
                    .replace(":before", "")
                    .replace("::after", "")
                    .replace(":after", "")
                    .trim()

                val matchesPrimary = baseSelector.isEmpty() ||
                    baseSelector == primarySelector ||
                    baseSelector == "&" ||
                    baseSelector == ":root" ||
                    (primarySelector == ".chapter-title" && (baseSelector == "h1" || baseSelector == "h2"))

                var block = CSSStyleBlock()
                when {
                    isBefore -> {
                        if (usesJSTitleSplit && matchesPrimary) {
                            for (d in rule.declarations) {
                                if (d.property != "content") block = applyDeclaration(d.property, d.value, block)
                            }
                            secondaryMap[".chapter-kicker"]?.invoke(block)
                            continue
                        }
                        for (d in rule.declarations) {
                            if (d.property == "content" && !isJSContentExpression(d.value)) {
                                block = block.copy(before = block.before.copy(text = parseQuotedString(d.value)))
                            } else if (d.property == "color") {
                                block = block.copy(before = block.before.copy(color = parseColor(d.value)))
                            }
                        }
                    }
                    isAfter -> {
                        if (usesJSTitleSplit && matchesPrimary) {
                            for (d in rule.declarations) {
                                if (d.property != "content") block = applyDeclaration(d.property, d.value, block)
                            }
                            primary = primary.merge(block)
                            continue
                        }
                        for (d in rule.declarations) {
                            if (d.property == "content" && !isJSContentExpression(d.value)) {
                                block = block.copy(after = block.after.copy(text = parseQuotedString(d.value)))
                            } else if (d.property == "color") {
                                block = block.copy(after = block.after.copy(color = parseColor(d.value)))
                            }
                        }
                    }
                    else -> {
                        for (d in rule.declarations) {
                            block = applyDeclaration(d.property, d.value, block)
                        }
                    }
                }

                if (matchesPrimary) {
                    primary = primary.merge(block)
                } else {
                    secondaryMap[baseSelector]?.invoke(block)
                }
            }
        }
        return primary
    }

    // MARK: - Tokenizer / Chunk Parser

    private fun stripComments(input: String): String {
        val out = StringBuilder(input.length)
        var i = 0
        var inQuote: Char? = null
        while (i < input.length) {
            val c = input[i]
            if (inQuote != null) {
                out.append(c)
                if (c == '\\' && i + 1 < input.length) {
                    i++
                    out.append(input[i])
                } else if (c == inQuote) {
                    inQuote = null
                }
                i++
                continue
            }
            if (c == '"' || c == '\'') {
                inQuote = c
                out.append(c)
                i++
                continue
            }
            if (c == '/' && i + 1 < input.length && input[i + 1] == '*') {
                i += 2
                while (i + 1 < input.length && !(input[i] == '*' && input[i + 1] == '/')) {
                    if (input[i] == '\n') out.append('\n')
                    i++
                }
                i = min(input.length, i + 2)
                continue
            }
            out.append(c)
            i++
        }
        return out.toString()
    }

    private fun parseChunk(
        chunk: String,
        baseLine: Int,
        defaultScope: String,
        inheritedDark: Boolean,
        rules: MutableList<ParsedReaderCSSBlock.Rule>,
        diagnostics: MutableList<ReaderCSSDiagnostic>
    ) {
        var i = 0
        var currentLine = baseLine
        val looseDecls = mutableListOf<ParsedReaderCSSBlock.Declaration>()

        fun skipWhitespace() {
            while (i < chunk.length && chunk[i].isWhitespace()) {
                if (chunk[i] == '\n') currentLine++
                i++
            }
        }

        while (i < chunk.length) {
            skipWhitespace()
            if (i >= chunk.length) break

            val segmentStart = i
            val segmentStartLine = currentLine
            var inQuote: Char? = null
            var parenDepth = 0
            var foundBrace = false
            var foundSemicolon = false

            while (i < chunk.length) {
                val c = chunk[i]
                if (c == '\n') currentLine++
                if (inQuote != null) {
                    if (c == '\\' && i + 1 < chunk.length) {
                        i += 2
                        continue
                    }
                    if (c == inQuote) inQuote = null
                    i++
                    continue
                }
                if (c == '"' || c == '\'') {
                    inQuote = c
                    i++
                    continue
                }
                when {
                    c == '(' -> parenDepth++
                    c == ')' -> parenDepth = max(0, parenDepth - 1)
                    parenDepth == 0 && c == '{' -> {
                        foundBrace = true
                        break
                    }
                    parenDepth == 0 && c == ';' -> {
                        foundSemicolon = true
                        break
                    }
                }
                i++
            }

            val header = chunk.substring(segmentStart, i).trim()

            if (foundBrace) {
                i++ // skip '{'
                val bodyStart = i
                val bodyStartLine = currentLine
                var braceDepth = 1
                var bQuote: Char? = null
                while (i < chunk.length && braceDepth > 0) {
                    val c = chunk[i]
                    if (c == '\n') currentLine++
                    if (bQuote != null) {
                        if (c == '\\' && i + 1 < chunk.length) {
                            i += 2
                            continue
                        }
                        if (c == bQuote) bQuote = null
                        i++
                        continue
                    }
                    if (c == '"' || c == '\'') {
                        bQuote = c
                        i++
                        continue
                    }
                    if (c == '{') braceDepth++
                    else if (c == '}') {
                        braceDepth--
                        if (braceDepth == 0) break
                    }
                    i++
                }
                if (braceDepth != 0) {
                    diagnostics.add(
                        ReaderCSSDiagnostic(
                            line = segmentStartLine,
                            severity = ReaderCSSDiagnostic.Severity.ERROR,
                            message = "缺少闭合花括号 '}'"
                        )
                    )
                }
                val body = chunk.substring(bodyStart, min(i, chunk.length))
                if (i < chunk.length && chunk[i] == '}') i++

                val lowerHeader = header.lowercase()
                if (lowerHeader.startsWith("@media")) {
                    val isMediaDark = lowerHeader.contains("dark")
                    if (isMediaDark || !lowerHeader.contains("light")) {
                        parseChunk(body, bodyStartLine, defaultScope, inheritedDark || isMediaDark, rules, diagnostics)
                    }
                } else if (lowerHeader == "@dark" || lowerHeader.startsWith("@dark ")) {
                    parseChunk(body, bodyStartLine, defaultScope, true, rules, diagnostics)
                } else {
                    for (rawSel in header.split(',')) {
                        var sel = rawSel.trim()
                        var selDark = inheritedDark
                        val selLower = sel.lowercase()
                        if (selLower.startsWith(".dark ") || selLower == ".dark") {
                            selDark = true
                            sel = sel.drop(5).trim()
                        } else if (selLower.startsWith(".dark:")) {
                            selDark = true
                            sel = sel.drop(5)
                        }
                        if (sel.isEmpty()) sel = defaultScope
                        val decls = parseDeclarations(body, bodyStartLine)
                        if (decls.isNotEmpty()) {
                            rules.add(ParsedReaderCSSBlock.Rule(selector = sel, isDark = selDark, declarations = decls))
                        }
                    }
                }
            } else {
                if (foundSemicolon) i++
                if (header.isNotEmpty()) {
                    val pair = splitDeclaration(header)
                    if (pair != null) {
                        looseDecls.add(ParsedReaderCSSBlock.Declaration(pair.first, pair.second, segmentStartLine))
                    } else {
                        diagnostics.add(
                            ReaderCSSDiagnostic(
                                line = segmentStartLine,
                                severity = ReaderCSSDiagnostic.Severity.WARNING,
                                message = "无法解析声明「${header.take(24)}」"
                            )
                        )
                    }
                }
            }
        }

        if (looseDecls.isNotEmpty()) {
            rules.add(0, ParsedReaderCSSBlock.Rule(selector = defaultScope, isDark = inheritedDark, declarations = looseDecls))
        }
    }

    private fun parseDeclarations(body: String, startLine: Int): List<ParsedReaderCSSBlock.Declaration> {
        val result = mutableListOf<ParsedReaderCSSBlock.Declaration>()
        var i = 0
        var line = startLine
        var segStart = 0
        var segLine = startLine
        var inQuote: Char? = null
        var parenDepth = 0

        fun flush(endIdx: Int) {
            val raw = body.substring(segStart, endIdx).trim()
            if (raw.isNotEmpty()) {
                splitDeclaration(raw)?.let { (p, v) ->
                    result.add(ParsedReaderCSSBlock.Declaration(p, v, segLine))
                }
            }
        }

        while (i < body.length) {
            val c = body[i]
            if (c == '\n') line++
            if (inQuote != null) {
                if (c == '\\' && i + 1 < body.length) {
                    i += 2
                    continue
                }
                if (c == inQuote) inQuote = null
                i++
                continue
            }
            if (c == '"' || c == '\'') {
                inQuote = c
                i++
                continue
            }
            when {
                c == '(' -> parenDepth++
                c == ')' -> parenDepth = max(0, parenDepth - 1)
                parenDepth == 0 && c == ';' -> {
                    flush(i)
                    segStart = i + 1
                    segLine = line
                }
            }
            i++
        }
        if (segStart < body.length) flush(body.length)
        return result
    }

    private fun splitDeclaration(raw: String): Pair<String, String>? {
        val colon = raw.indexOf(':')
        if (colon < 0) return null
        val prop = raw.substring(0, colon).trim().lowercase()
        val valStr = raw.substring(colon + 1)
            .trim()
            .replace("!important", "", ignoreCase = true)
            .trim()
        if (prop.isEmpty() || valStr.isEmpty()) return null
        return prop to valStr
    }

    private fun isJSContentExpression(raw: String): Boolean {
        val lower = raw.trim().lowercase()
        return lower.startsWith("js(") && lower.endsWith(")")
    }

    private fun isSVGBackgroundValue(raw: String): Boolean {
        val lower = raw.lowercase()
        return lower.contains("data:image/svg") || lower.contains("<svg")
    }

    private fun isRasterImageBackgroundValue(raw: String): Boolean {
        val lower = raw.lowercase()
        return lower.contains("data:image/png") ||
            lower.contains("data:image/jpeg") ||
            lower.contains("data:image/jpg") ||
            lower.contains("data:image/webp") ||
            lower.contains("data:image/gif") ||
            lower.contains("data:image/heic") ||
            lower.contains("data:image/avif") ||
            lower.contains("data:image/bmp")
    }

    private fun extractFirstURLToken(rawValue: String): String? {
        val urlIdx = rawValue.indexOf("url(", ignoreCase = true)
        if (urlIdx < 0) return null
        var idx = urlIdx + 4
        while (idx < rawValue.length && rawValue[idx].isWhitespace()) idx++
        if (idx >= rawValue.length) return null
        val firstChar = rawValue[idx]
        return if (firstChar == '"' || firstChar == '\'') {
            idx++
            val start = idx
            while (idx < rawValue.length) {
                val c = rawValue[idx]
                if (c == '\\') {
                    idx += 2
                    continue
                }
                if (c == firstChar) return rawValue.substring(start, idx).trim()
                idx++
            }
            null
        } else {
            val start = idx
            while (idx < rawValue.length && rawValue[idx] != ')') idx++
            if (idx >= rawValue.length) return null
            rawValue.substring(start, idx).trim()
        }
    }

    fun extractRasterImageData(rawValue: String): ByteArray? {
        var trimmed = extractFirstURLToken(rawValue) ?: rawValue.trim()
        if (trimmed.isEmpty()) return null
        if ((trimmed.startsWith("\"") && trimmed.endsWith("\"")) ||
            (trimmed.startsWith("'") && trimmed.endsWith("'"))
        ) {
            if (trimmed.length >= 2) trimmed = trimmed.substring(1, trimmed.length - 1).trim()
        }
        val lower = trimmed.lowercase()
        val isSupported = lower.startsWith("data:image/png") ||
            lower.startsWith("data:image/jpeg") ||
            lower.startsWith("data:image/jpg") ||
            lower.startsWith("data:image/webp") ||
            lower.startsWith("data:image/gif") ||
            lower.startsWith("data:image/heic") ||
            lower.startsWith("data:image/avif") ||
            lower.startsWith("data:image/bmp")
        if (!isSupported) return null
        val commaIdx = trimmed.indexOf(',')
        if (commaIdx < 0) return null
        val meta = trimmed.substring(0, commaIdx).lowercase()
        if (!meta.contains("base64")) return null
        var payload = trimmed.substring(commaIdx + 1)
        if (payload.contains('%')) {
            payload = runCatching { URLDecoder.decode(payload, "UTF-8") }.getOrDefault(payload)
        }
        if (payload.length > 12_000_000) return null
        val data = ReaderSVGValidator.decodeBase64Lenient(payload) ?: return null
        if (data.isEmpty() || data.size > 8_388_608) return null
        return data
    }

    // MARK: - Declaration Application

    private fun applyDeclaration(property: String, value: String, block: CSSStyleBlock): CSSStyleBlock = when (property) {
        "color" -> block.copy(color = parseColor(value))
        "font-size" -> {
            val v = value.lowercase()
            if (v.endsWith("em")) {
                v.dropLast(2).trim().toFloatOrNull()?.let { block.copy(fontSizeEm = it) } ?: block
            } else {
                parseLength(v)?.let { block.copy(fontSize = it) } ?: block
            }
        }
        "font-weight" -> block.copy(fontWeight = parseFontWeight(value))
        "font-style" -> block.copy(isItalic = value.lowercase().let { it.contains("italic") || it.contains("oblique") })
        "font-family" -> {
            val first = value.split(',').firstOrNull()?.trim()?.trim('"', '\'')
            block.copy(fontFamilyName = first)
        }
        "letter-spacing" -> block.copy(letterSpacing = parseNumericPoints(value))
        "line-height" -> block.copy(lineHeight = parseNumericPoints(value))
        "text-align" -> block.copy(
            textAlignment = when (value.lowercase()) {
                "center" -> CSSTextAlignment.CENTER
                "right", "end" -> CSSTextAlignment.RIGHT
                else -> CSSTextAlignment.LEFT
            }
        )
        "opacity" -> value.toFloatOrNull()?.let { block.copy(opacity = it.coerceIn(0.05f, 1.0f)) } ?: block
        "vertical-align" -> when (value.lowercase()) {
            "super" -> block.copy(baselineOffset = 3.5f)
            "sub" -> block.copy(baselineOffset = -2.0f)
            "baseline" -> block.copy(baselineOffset = 0f)
            else -> parseNumericPoints(value)?.let { block.copy(baselineOffset = it) } ?: block
        }
        "background-color" -> block.copy(backgroundColor = parseColor(value))
        "background" -> {
            val lower = value.lowercase()
            when {
                lower == "none" -> block.copy(
                    backgroundSVGXML = null,
                    backgroundImageData = null,
                    backgroundGradient = null,
                    clearsBackgroundImage = true
                )
                lower.contains("linear-gradient(") -> block.copy(
                    backgroundGradient = parseLinearGradient(value),
                    clearsBackgroundImage = false
                )
                isSVGBackgroundValue(value) -> ReaderSVGValidator.extractSVGXML(value)?.let { xml ->
                    block.copy(backgroundSVGXML = xml, backgroundImageData = null, clearsBackgroundImage = false)
                } ?: block
                isRasterImageBackgroundValue(value) -> extractRasterImageData(value)?.let { data ->
                    val repeat = when {
                        lower.contains("no-repeat") -> CSSBackgroundRepeat.NO_REPEAT
                        lower.contains("repeat-x") -> CSSBackgroundRepeat.REPEAT_X
                        lower.contains("repeat-y") -> CSSBackgroundRepeat.REPEAT_Y
                        else -> block.backgroundRepeat
                    }
                    block.copy(
                        backgroundImageData = data,
                        backgroundSVGXML = null,
                        clearsBackgroundImage = false,
                        backgroundRepeat = repeat
                    )
                } ?: block
                else -> block.copy(backgroundColor = parseColor(value))
            }
        }
        "background-image" -> {
            val lower = value.lowercase()
            when {
                lower == "none" -> block.copy(
                    backgroundSVGXML = null,
                    backgroundImageData = null,
                    backgroundGradient = null,
                    clearsBackgroundImage = true
                )
                lower.contains("linear-gradient(") -> block.copy(
                    backgroundGradient = parseLinearGradient(value),
                    clearsBackgroundImage = false
                )
                isSVGBackgroundValue(value) -> ReaderSVGValidator.extractSVGXML(value)?.let { xml ->
                    block.copy(backgroundSVGXML = xml, backgroundImageData = null, clearsBackgroundImage = false)
                } ?: block
                isRasterImageBackgroundValue(value) -> extractRasterImageData(value)?.let { data ->
                    block.copy(backgroundImageData = data, backgroundSVGXML = null, clearsBackgroundImage = false)
                } ?: block
                else -> block
            }
        }
        "background-size" -> block.copy(backgroundSize = parseBackgroundSize(value))
        "background-position" -> block.copy(backgroundPosition = parseBackgroundPosition(value))
        "background-repeat" -> block.copy(backgroundRepeat = CSSBackgroundRepeat.fromRawValue(value))
        "svg-cap-insets", "border-image-slice" -> block.copy(svgCapInsets = parseBoxInsets(value))
        "border" -> {
            val edge = parseBorderEdge(value)
            block.copy(borders = CSSBorders(edge, edge, edge, edge))
        }
        "border-top" -> block.copy(borders = block.borders.copy(top = parseBorderEdge(value)))
        "border-right" -> block.copy(borders = block.borders.copy(right = parseBorderEdge(value)))
        "border-bottom" -> block.copy(borders = block.borders.copy(bottom = parseBorderEdge(value)))
        "border-left" -> block.copy(borders = block.borders.copy(left = parseBorderEdge(value)))
        "border-width" -> parseNumericPoints(value)?.let { w ->
            val st = if (block.borders.top.style == CSSBorderLineStyle.NONE) CSSBorderLineStyle.SOLID else block.borders.top.style
            block.copy(
                borders = CSSBorders(
                    top = block.borders.top.copy(width = w, style = st),
                    right = block.borders.right.copy(width = w, style = st),
                    bottom = block.borders.bottom.copy(width = w, style = st),
                    left = block.borders.left.copy(width = w, style = st)
                )
            )
        } ?: block
        "border-color" -> {
            val c = parseColor(value)
            block.copy(
                borders = CSSBorders(
                    top = block.borders.top.copy(color = c),
                    right = block.borders.right.copy(color = c),
                    bottom = block.borders.bottom.copy(color = c),
                    left = block.borders.left.copy(color = c)
                )
            )
        }
        "border-style" -> {
            val st = CSSBorderLineStyle.fromRawValue(value) ?: CSSBorderLineStyle.SOLID
            block.copy(
                borders = CSSBorders(
                    top = block.borders.top.copy(style = st),
                    right = block.borders.right.copy(style = st),
                    bottom = block.borders.bottom.copy(style = st),
                    left = block.borders.left.copy(style = st)
                )
            )
        }
        "border-radius" -> {
            val lower = value.lowercase()
            if (lower.contains("999") || lower.contains("50%")) {
                block.copy(borderRadiusIsCapsule = true, borderRadius = 999f)
            } else {
                parseNumericPoints(lower)?.let { r ->
                    block.copy(borderRadius = max(0f, r), borderRadiusIsCapsule = false)
                } ?: block
            }
        }
        "padding" -> block.copy(padding = parseBoxInsets(value))
        "padding-top" -> parseNumericPoints(value)?.let { block.copy(padding = block.padding.copy(top = max(0f, it))) } ?: block
        "padding-right" -> parseNumericPoints(value)?.let { block.copy(padding = block.padding.copy(right = max(0f, it))) } ?: block
        "padding-bottom" -> parseNumericPoints(value)?.let { block.copy(padding = block.padding.copy(bottom = max(0f, it))) } ?: block
        "padding-left" -> parseNumericPoints(value)?.let { block.copy(padding = block.padding.copy(left = max(0f, it))) } ?: block
        "margin" -> block.copy(margin = parseBoxInsets(value))
        "margin-top" -> parseNumericPoints(value)?.let { block.copy(margin = block.margin.copy(top = it)) } ?: block
        "margin-right" -> parseNumericPoints(value)?.let { block.copy(margin = block.margin.copy(right = it)) } ?: block
        "margin-bottom" -> parseNumericPoints(value)?.let { block.copy(margin = block.margin.copy(bottom = it)) } ?: block
        "margin-left" -> parseNumericPoints(value)?.let { block.copy(margin = block.margin.copy(left = it)) } ?: block
        "width" -> parseNumericPoints(value)?.takeIf { it > 0f }?.let { block.copy(width = it.coerceIn(10f, 160f)) } ?: block
        "min-width" -> parseNumericPoints(value)?.takeIf { it > 0f }?.let { block.copy(minWidth = it.coerceIn(10f, 160f)) } ?: block
        "height" -> parseNumericPoints(value)?.takeIf { it > 0f }?.let { block.copy(height = it.coerceIn(10f, 120f)) } ?: block
        "min-height" -> parseNumericPoints(value)?.takeIf { it > 0f }?.let { block.copy(minHeight = it.coerceIn(10f, 120f)) } ?: block
        "text-offset-x" -> parseNumericPoints(value)?.let { block.copy(textOffsetX = it.coerceIn(-36f, 36f)) } ?: block
        "text-offset-y" -> parseNumericPoints(value)?.let { block.copy(textOffsetY = it.coerceIn(-36f, 36f)) } ?: block
        "transform" -> applyTransform(value, block)
        "box-shadow" -> block.copy(shadow = parseShadow(value))
        "content" -> block.copy(contentOverride = parseQuotedString(value))
        else -> block
    }

    // MARK: - Value Parsers

    fun parseColor(raw: String): CSSColorToken? {
        val s = raw.trim()
        val lower = s.lowercase()
        if (lower == "transparent" || lower == "none") return CSSColorToken.Clear
        if (lower.startsWith("var(") && lower.endsWith(")")) {
            val inner = s.substring(4, s.length - 1).trim()
            val varName = inner.split(',').firstOrNull()?.trim() ?: inner
            return CSSColorToken.Variable(varName)
        }
        if (lower == "currentcolor") return CSSColorToken.Variable("--accent")
        if (s.startsWith("#")) {
            val hex = s.drop(1)
            val v = hex.toLongOrNull(16) ?: return null
            return when (hex.length) {
                3 -> CSSColorToken.Rgba(
                    r = ((v and 0xF00) shr 8) / 15f,
                    g = ((v and 0x0F0) shr 4) / 15f,
                    b = (v and 0x00F) / 15f,
                    a = 1f
                )
                6 -> CSSColorToken.Rgba(
                    r = ((v and 0xFF0000) shr 16) / 255f,
                    g = ((v and 0x00FF00) shr 8) / 255f,
                    b = (v and 0x0000FF) / 255f,
                    a = 1f
                )
                8 -> CSSColorToken.Rgba(
                    r = ((v and 0xFF000000) shr 24) / 255f,
                    g = ((v and 0x00FF0000) shr 16) / 255f,
                    b = ((v and 0x0000FF00) shr 8) / 255f,
                    a = (v and 0x000000FF) / 255f
                )
                else -> null
            }
        }
        if ((lower.startsWith("rgba(") || lower.startsWith("rgb(")) && lower.endsWith(")")) {
            val start = if (lower.startsWith("rgba(")) 5 else 4
            val body = s.substring(start, s.length - 1)
            val parts = body.split(',', '/').mapNotNull { it.trim().toFloatOrNull() }
            if (parts.size >= 3) {
                val a = if (parts.size >= 4) parts[3] else 1.0f
                return CSSColorToken.Rgba(
                    r = (parts[0] / 255f).coerceIn(0f, 1f),
                    g = (parts[1] / 255f).coerceIn(0f, 1f),
                    b = (parts[2] / 255f).coerceIn(0f, 1f),
                    a = a.coerceIn(0f, 1f)
                )
            }
        }
        return when (lower) {
            "white" -> CSSColorToken.Rgba(1f, 1f, 1f, 1f)
            "black" -> CSSColorToken.Rgba(0f, 0f, 0f, 1f)
            else -> null
        }
    }

    private fun parseNumericPoints(raw: String): Float? {
        val stripped = raw.trim().lowercase().replace("px", "").replace("pt", "").trim()
        val v = stripped.toDoubleOrNull() ?: return null
        if (!v.isFinite()) return null
        return v.coerceIn(-2048.0, 2048.0).toFloat()
    }

    private fun parseLength(raw: String): CSSLength? {
        val s = raw.trim().lowercase()
        if (s.endsWith("%")) {
            val v = s.dropLast(1).toDoubleOrNull() ?: return null
            if (!v.isFinite()) return null
            return CSSLength.Percent(v.coerceIn(-1000.0, 1000.0).toFloat())
        }
        return parseNumericPoints(s)?.let { CSSLength.Points(it) }
    }

    private fun parseFontWeight(raw: String): Int? = when (raw.trim().lowercase()) {
        "100", "200", "ultralight" -> 200
        "300", "light" -> 300
        "400", "normal", "regular" -> 400
        "500", "medium" -> 500
        "600", "semibold" -> 600
        "700", "bold" -> 700
        "800", "heavy" -> 800
        "900", "black" -> 900
        else -> null
    }

    private fun parseBoxInsets(raw: String): CSSEdgeInsets {
        val nums = raw.trim().split(Regex("\\s+")).mapNotNull { parseNumericPoints(it) }
        return when (nums.size) {
            1 -> CSSEdgeInsets(nums[0], nums[0], nums[0], nums[0])
            2 -> CSSEdgeInsets(nums[0], nums[1], nums[0], nums[1])
            3 -> CSSEdgeInsets(nums[0], nums[1], nums[2], nums[1])
            in 4..Int.MAX_VALUE -> CSSEdgeInsets(nums[0], nums[1], nums[2], nums[3])
            else -> CSSEdgeInsets.ZERO
        }
    }

    private fun parseBorderEdge(raw: String): CSSBorderEdge {
        val lower = raw.trim().lowercase()
        if (lower == "none" || lower == "0") return CSSBorderEdge(0f, CSSBorderLineStyle.NONE, null)
        var width = 1f
        var style = CSSBorderLineStyle.SOLID
        var color: CSSColorToken? = null
        for (tok in tokenizeRespectingParens(raw)) {
            val st = CSSBorderLineStyle.fromRawValue(tok)
            if (st != null) {
                style = st
            } else {
                val w = parseNumericPoints(tok)
                if (w != null) width = max(0f, w)
                else parseColor(tok)?.let { color = it }
            }
        }
        return CSSBorderEdge(width, style, color)
    }

    private fun parseLinearGradient(raw: String): CSSGradient? {
        val start = raw.indexOf("linear-gradient(", ignoreCase = true)
        val end = raw.lastIndexOf(')')
        if (start < 0 || end <= start + 16) return null
        val inner = raw.substring(start + 16, end)
        val parts = splitTopLevelCommas(inner)
        if (parts.size < 2) return null

        var angle = 180f
        var startIdx = 0
        val first = parts[0].trim().lowercase()
        if (first.endsWith("deg")) {
            first.dropLast(3).trim().toFloatOrNull()?.let {
                angle = it
                startIdx = 1
            }
        } else if (first.startsWith("to ")) {
            angle = when {
                first.contains("right") -> 90f
                first.contains("left") -> 270f
                first.contains("top") -> 0f
                else -> 180f
            }
            startIdx = 1
        }
        val colors = parts.drop(startIdx).mapNotNull { part ->
            val firstToken = tokenizeRespectingParens(part).firstOrNull() ?: part
            parseColor(firstToken)
        }
        if (colors.size < 2) return null
        return CSSGradient(angleDegrees = angle, stops = colors)
    }

    private fun parseShadow(raw: String): CSSShadow? {
        if (raw.trim().equals("none", ignoreCase = true)) return null
        val nums = mutableListOf<Float>()
        var color: CSSColorToken? = null
        for (tok in tokenizeRespectingParens(raw)) {
            val n = parseNumericPoints(tok)
            if (n != null) nums.add(n)
            else parseColor(tok)?.let { color = it }
        }
        if (nums.size < 2) return null
        return CSSShadow(
            offsetX = nums[0],
            offsetY = nums[1],
            blur = if (nums.size >= 3) max(0f, nums[2]) else 4f,
            color = color ?: CSSColorToken.Rgba(0f, 0f, 0f, 0.18f)
        )
    }

    private fun parseBackgroundSize(raw: String): CSSBackgroundSize {
        val lower = raw.trim().lowercase()
        return when (lower) {
            "cover" -> CSSBackgroundSize.Cover
            "contain" -> CSSBackgroundSize.Contain
            "auto" -> CSSBackgroundSize.Auto
            "100% 100%", "stretch" -> CSSBackgroundSize.Stretch
            else -> {
                val parts = lower.split(Regex("\\s+")).filter { it.isNotEmpty() }
                when {
                    parts.size == 1 -> CSSBackgroundSize.Explicit(parseLength(parts[0]), null)
                    parts.size >= 2 -> CSSBackgroundSize.Explicit(
                        width = if (parts[0] == "auto") null else parseLength(parts[0]),
                        height = if (parts[1] == "auto") null else parseLength(parts[1])
                    )
                    else -> CSSBackgroundSize.Stretch
                }
            }
        }
    }

    private fun parseBackgroundPosition(raw: String): CSSBackgroundPosition {
        val parts = raw.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        var hFrac = 0.5f
        var vFrac = 0.5f
        var offsetX: Float? = null
        var offsetY: Float? = null
        var numericAxis = 0
        for (p in parts) {
            when (p) {
                "left" -> { hFrac = 0f; offsetX = null; numericAxis = max(numericAxis, 1) }
                "right" -> { hFrac = 1f; offsetX = null; numericAxis = max(numericAxis, 1) }
                "top" -> { vFrac = 0f; offsetY = null }
                "bottom" -> { vFrac = 1f; offsetY = null }
                "center" -> numericAxis++
                else -> {
                    if (p.endsWith("%")) {
                        val pct = p.dropLast(1).toFloatOrNull()
                        if (pct != null && pct.isFinite()) {
                            val frac = (pct / 100f).coerceIn(0f, 1f)
                            if (numericAxis == 0) { hFrac = frac; offsetX = null } else { vFrac = frac; offsetY = null }
                            numericAxis++
                        }
                    } else {
                        parseNumericPoints(p)?.let { pts ->
                            if (numericAxis == 0) offsetX = pts else offsetY = pts
                            numericAxis++
                        }
                    }
                }
            }
        }
        return CSSBackgroundPosition(hFrac, vFrac, offsetX, offsetY)
    }

    private fun parseQuotedString(raw: String): String {
        val s = raw.trim()
        if (s.equals("none", ignoreCase = true)) return ""
        if (s.length >= 2 && ((s.startsWith("\"") && s.endsWith("\"")) || (s.startsWith("'") && s.endsWith("'")))) {
            return s.substring(1, s.length - 1)
        }
        return s
    }

    private fun tokenizeRespectingParens(raw: String): List<String> {
        val tokens = mutableListOf<String>()
        val cur = StringBuilder()
        var depth = 0
        for (c in raw) {
            when {
                c == '(' -> { depth++; cur.append(c) }
                c == ')' -> { depth = max(0, depth - 1); cur.append(c) }
                c.isWhitespace() && depth == 0 -> {
                    if (cur.isNotEmpty()) { tokens.add(cur.toString()); cur.setLength(0) }
                }
                else -> cur.append(c)
            }
        }
        if (cur.isNotEmpty()) tokens.add(cur.toString())
        return tokens
    }

    private fun splitTopLevelCommas(raw: String): List<String> {
        val parts = mutableListOf<String>()
        val cur = StringBuilder()
        var depth = 0
        for (c in raw) {
            when {
                c == '(' -> { depth++; cur.append(c) }
                c == ')' -> { depth = max(0, depth - 1); cur.append(c) }
                c == ',' && depth == 0 -> {
                    parts.add(cur.toString().trim())
                    cur.setLength(0)
                }
                else -> cur.append(c)
            }
        }
        if (cur.isNotEmpty()) parts.add(cur.toString().trim())
        return parts
    }

    private fun applyTransform(raw: String, initial: CSSStyleBlock): CSSStyleBlock {
        var block = initial
        for (match in transformTranslateRegex.findAll(raw)) {
            val whole = match.value.lowercase()
            val args = match.groupValues[1].split(',').map { it.trim() }
            when {
                whole.startsWith("translatex") ->
                    args.firstOrNull()?.let(::parseNumericPoints)?.let { block = block.copy(textOffsetX = it.coerceIn(-36f, 36f)) }
                whole.startsWith("translatey") ->
                    args.firstOrNull()?.let(::parseNumericPoints)?.let { block = block.copy(textOffsetY = it.coerceIn(-36f, 36f)) }
                else -> {
                    args.firstOrNull()?.let(::parseNumericPoints)?.let { block = block.copy(textOffsetX = it.coerceIn(-36f, 36f)) }
                    if (args.size >= 2) {
                        parseNumericPoints(args[1])?.let { block = block.copy(textOffsetY = it.coerceIn(-36f, 36f)) }
                    }
                }
            }
        }
        transformScaleRegex.find(raw)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let { s ->
            block = block.copy(bubbleScale = s.coerceIn(0.5f, 2.5f))
        }
        return block
    }

    private fun applyCommentBubbleGeometryOverrides(cfg: CommentStyleThemeConfig, initial: CSSStyleBlock): CSSStyleBlock {
        var block = initial
        if (abs(cfg.bubbleScale - 1.0) > 0.005) {
            block = block.copy(bubbleScale = cfg.bubbleScale.coerceIn(0.5, 2.5).toFloat())
        }
        if (cfg.bubbleWidth > 0.5) {
            block = block.copy(width = cfg.bubbleWidth.coerceIn(12.0, 120.0).toFloat())
        }
        if (cfg.bubbleHeight > 0.5) {
            block = block.copy(height = cfg.bubbleHeight.coerceIn(12.0, 96.0).toFloat())
        }
        if (cfg.bubbleTextSize > 0.5) {
            block = block.copy(
                fontSize = CSSLength.Points(cfg.bubbleTextSize.coerceIn(6.0, 36.0).toFloat()),
                fontSizeEm = null
            )
        }
        if (abs(cfg.bubbleTextOffsetX) > 0.05) {
            block = block.copy(textOffsetX = cfg.bubbleTextOffsetX.coerceIn(-36.0, 36.0).toFloat())
        }
        if (abs(cfg.bubbleTextOffsetY) > 0.05) {
            block = block.copy(textOffsetY = cfg.bubbleTextOffsetY.coerceIn(-36.0, 36.0).toFloat())
        }
        if (abs(cfg.bubbleBaselineOffset) > 0.05) {
            block = block.copy(baselineOffset = (block.baselineOffset ?: 0f) + cfg.bubbleBaselineOffset.coerceIn(-16.0, 16.0).toFloat())
        }
        return block
    }

    // MARK: - Legacy Fallback Translators

    private fun defaultKickerBlock() = CSSStyleBlock(
        fontSize = CSSLength.Points(12f),
        fontWeight = 500,
        opacity = 0.66f,
        margin = CSSEdgeInsets(bottom = 4f)
    )

    private fun defaultGodTagBlock() = CSSStyleBlock(
        color = CSSColorToken.Variable("--accent"),
        fontWeight = 600,
        contentOverride = "神评",
        after = CSSPseudoContent(text = "｜")
    )

    private fun defaultGodTextBlock() = CSSStyleBlock(
        color = CSSColorToken.Variable("--ink-secondary")
    )

    private fun legacyKickerBlock(cfg: ChapterTitleThemeConfig): CSSStyleBlock = defaultKickerBlock().copy(
        textAlignment = if (cfg.alignment == ChapterTitleAlignment.CENTER) CSSTextAlignment.CENTER else CSSTextAlignment.LEFT,
        color = cfg.colorHex?.let(::parseColor),
        margin = CSSEdgeInsets(top = cfg.topSpacing.toFloat(), bottom = 4f)
    )

    private fun baselineChapterTitleBlock(cfg: ChapterTitleThemeConfig): CSSStyleBlock = CSSStyleBlock(
        textAlignment = if (cfg.alignment == ChapterTitleAlignment.CENTER) CSSTextAlignment.CENTER else CSSTextAlignment.LEFT,
        fontWeight = if (cfg.isBold) 600 else 400,
        color = cfg.colorHex?.let(::parseColor),
        fontFamilyName = cfg.fontFamily?.rawValue,
        margin = CSSEdgeInsets(top = cfg.topSpacing.toFloat(), bottom = cfg.bottomSpacing.toFloat())
    )

    private fun legacyChapterTitleBlock(cfg: ChapterTitleThemeConfig, isDark: Boolean): CSSStyleBlock {
        val base = baselineChapterTitleBlock(cfg)
        return when (cfg.decoration) {
            ChapterTitleDecoration.NONE -> base
            ChapterTitleDecoration.THIN_LINE -> base.copy(
                borders = base.borders.copy(bottom = CSSBorderEdge(1.2f, CSSBorderLineStyle.SOLID, CSSColorToken.Variable("--accent"))),
                padding = base.padding.copy(bottom = 7f)
            )
            ChapterTitleDecoration.DOUBLE_BOOK_LINE -> base.copy(
                borders = base.borders.copy(bottom = CSSBorderEdge(1.2f, CSSBorderLineStyle.DOUBLE, CSSColorToken.Variable("--accent"))),
                padding = base.padding.copy(bottom = 7f)
            )
            ChapterTitleDecoration.CINNABAR_STAMP -> base.copy(
                before = CSSPseudoContent(text = "▍ ", color = CSSColorToken.Variable("--accent"))
            )
            ChapterTitleDecoration.BANNER_TINT -> base.copy(
                backgroundColor = if (isDark) CSSColorToken.Rgba(1f, 1f, 1f, 0.08f) else CSSColorToken.Rgba(0f, 0f, 0f, 0.05f),
                borderRadius = 8f,
                padding = CSSEdgeInsets(top = 6f, right = 10f, bottom = 6f, left = 10f)
            )
            ChapterTitleDecoration.DIAMOND_ORNAMENT -> base.copy(
                backgroundSVGXML = ReaderSVGValidator.DIAMOND_DIVIDER_SVG,
                backgroundSize = CSSBackgroundSize.Explicit(CSSLength.Points(130f), CSSLength.Points(10f)),
                backgroundPosition = if (cfg.alignment == ChapterTitleAlignment.CENTER) CSSBackgroundPosition.BOTTOM_CENTER else CSSBackgroundPosition(0f, 1f),
                padding = base.padding.copy(bottom = 14f)
            )
        }
    }

    private fun legacyCommentBubbleBlock(cfg: CommentStyleThemeConfig): CSSStyleBlock {
        var beforeText = if (cfg.bubbleShowIcon) "✦" else null
        var afterText: String? = null
        val color = cfg.bubbleTextHex?.let(::parseColor) ?: CSSColorToken.Variable("--accent")
        val fontWeight = if (cfg.bubbleStyle == CommentBubbleStyle.STAMP) 700 else 600
        var bg: CSSColorToken? = null
        var borders = CSSBorders()
        var radius: Float? = null
        var padding = CSSEdgeInsets.ZERO
        var baseline = 1.0f

        when (cfg.bubbleStyle) {
            CommentBubbleStyle.BRACKETS -> {
                beforeText = "〔" + (beforeText ?: "")
                afterText = "〕"
                baseline = 1.0f
            }
            CommentBubbleStyle.CAPSULE -> {
                bg = cfg.bubbleFillHex?.let(::parseColor)
                val edge = CSSBorderEdge(0.8f, CSSBorderLineStyle.SOLID, cfg.bubbleBorderHex?.let(::parseColor) ?: CSSColorToken.Variable("--accent"))
                borders = CSSBorders(edge, edge, edge, edge)
                radius = cfg.bubbleCornerRadius.coerceIn(4.0, 12.0).toFloat()
                padding = CSSEdgeInsets(top = 1.5f, right = 6f, bottom = 1.5f, left = 6f)
                baseline = 1.0f
            }
            CommentBubbleStyle.STAMP -> {
                bg = cfg.bubbleFillHex?.let(::parseColor)
                val edge = CSSBorderEdge(1.1f, CSSBorderLineStyle.SOLID, cfg.bubbleBorderHex?.let(::parseColor) ?: CSSColorToken.Variable("--accent"))
                borders = CSSBorders(edge, edge, edge, edge)
                radius = min(cfg.bubbleCornerRadius, 4.0).toFloat()
                padding = CSSEdgeInsets(top = 1.5f, right = 5f, bottom = 1.5f, left = 5f)
                baseline = 1.0f
            }
            CommentBubbleStyle.MINIMAL -> {
                baseline = 3.0f
            }
        }

        return CSSStyleBlock(
            fontSizeEm = cfg.bubbleFontScale.coerceIn(0.58, 0.92).toFloat(),
            opacity = cfg.bubbleOpacity.coerceIn(0.35, 1.0).toFloat(),
            color = color,
            fontWeight = fontWeight,
            backgroundColor = bg,
            borders = borders,
            borderRadius = radius,
            padding = padding,
            baselineOffset = baseline,
            before = CSSPseudoContent(text = beforeText),
            after = CSSPseudoContent(text = afterText)
        )
    }

    private fun legacyGodCommentBlock(cfg: CommentStyleThemeConfig): CSSStyleBlock {
        val margin = CSSEdgeInsets(top = 3f, right = 0f, bottom = 6f, left = 0f)
        return when (cfg.godCommentStyle) {
            GodCommentCardStyle.ACCENT_BAR -> CSSStyleBlock(
                borders = CSSBorders(left = CSSBorderEdge(2.8f, CSSBorderLineStyle.SOLID, CSSColorToken.Variable("--accent"))),
                padding = CSSEdgeInsets(top = 3f, right = 8f, bottom = 3f, left = 10f),
                margin = margin
            )
            GodCommentCardStyle.TINTED_CARD -> CSSStyleBlock(
                backgroundColor = CSSColorToken.Rgba(0.5f, 0.5f, 0.5f, 0.08f),
                borderRadius = 8f,
                padding = CSSEdgeInsets(top = 5f, right = 10f, bottom = 5f, left = 10f),
                margin = margin
            )
            GodCommentCardStyle.CLASSIC_BOX -> {
                val edge = CSSBorderEdge(0.8f, CSSBorderLineStyle.SOLID, CSSColorToken.Variable("--accent"))
                CSSStyleBlock(
                    backgroundColor = CSSColorToken.Rgba(0.5f, 0.5f, 0.5f, 0.04f),
                    borders = CSSBorders(edge, edge, edge, edge),
                    borderRadius = 5f,
                    padding = CSSEdgeInsets(top = 5f, right = 10f, bottom = 5f, left = 10f),
                    margin = margin
                )
            }
        }
    }

    private fun legacyGodTagBlock(cfg: CommentStyleThemeConfig): CSSStyleBlock =
        defaultGodTagBlock().copy(color = cfg.bubbleTextHex?.let(::parseColor) ?: CSSColorToken.Variable("--accent"))
}
