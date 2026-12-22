package com.novelreader.app.core.providers

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.net.URI
import kotlin.math.max

/**
 * Core Legado 3.0 rule evaluator matching iOS `LegadoRuleEngine.swift`:
 * - CSS selectors & Legado shorthand (`class.foo.0@tag.a@href`, `id.x`, `text.foo`, `!0` exclusion, negative indices)
 * - Lightweight XPath (`//div[@id='content']/p/text()`, `//a[@class='next-page']/@href`, `contains(@class,'x')`)
 * - JSONPath (`$.data.items[*]`, `$..title`, `$.arr[-1]`, `$.items[?(@.isVip==false)]`, `@json:...`)
 * - Regex replacements (`##pattern##replacement` and `##pattern##replacement###`)
 * - Combinators (`||` fallback, `&&` concat, `%%` interleaved zip)
 * - Template interpolation (`{{key}}`, `{{page}}`, `{{baseUrl}}`, `{{$.path}}`, `{{selector@attr}}`)
 */
class LegadoRuleEngine(
    val baseUrl: String = "",
    val keyword: String = "",
    val page: Int = 1,
    val variables: MutableMap<String, String> = linkedMapOf(),
    val jsEvaluator: LegadoJsEvaluator? = null,
    val source: LegadoBookSource? = null,
    val networkClient: LegadoNetworkClient? = null,
    val book: BookDescriptor? = null
) {
    private data class ExtractedJs(
        val prefix: String,
        val script: String,
        val suffix: String
    )

    fun evaluateString(rule: String?, content: String, isUrl: Boolean = false): String {
        val rawRule = rule?.trim().orEmpty()
        if (rawRule.isEmpty()) return ""

        // 0. Handle `<prefix><js>...</js><suffix>` and `<prefix>@js:...` pipelines
        val jsSplit = extractJsSection(rawRule)
        if (jsSplit != null) {
            val topAlts = splitTopLevel(rawRule, "||", stopAtRegex = true)
            if (topAlts.size > 1) {
                for (branch in topAlts) {
                    val v = evaluateString(branch, content, isUrl = isUrl)
                    if (v.isNotEmpty()) return v
                }
                return ""
            }
            val intermediate = if (jsSplit.prefix.isNotEmpty()) {
                evaluateString(jsSplit.prefix, content, isUrl = false)
            } else {
                content
            }
            val jsOut = if (jsSplit.script.isNotEmpty()) {
                val evaluator = jsEvaluator
                    ?: throw BookProviderException.NotConfigured("书源规则包含 JS 脚本但未注入 LegadoJsSandbox")
                evaluator.evaluate(
                    script = jsSplit.script,
                    context = LegadoJsContext(
                        result = intermediate,
                        rawContent = content,
                        baseUrl = baseUrl,
                        keyword = keyword,
                        page = page,
                        source = source,
                        book = book,
                        variables = variables,
                        networkClient = networkClient,
                        ruleEngine = this
                    )
                )
            } else {
                intermediate
            }
            val finalVal = if (jsSplit.suffix.isNotEmpty()) {
                if (jsSplit.suffix.startsWith("##")) applyRegexDirectives(jsOut, jsSplit.suffix)
                else evaluateString(jsSplit.suffix, jsOut, isUrl = false)
            } else {
                jsOut
            }.trim()
            return if (isUrl) resolveUrl(finalVal) else finalVal
        }

        // 1. Combinator `||` (first non-empty branch wins)
        val alternatives = splitTopLevel(rawRule, "||", stopAtRegex = true)
        if (alternatives.size > 1) {
            for (branch in alternatives) {
                val value = evaluateString(branch, content, isUrl = isUrl)
                if (value.isNotEmpty()) return value
            }
            return ""
        }

        // 2. Combinator `&&` (concatenate non-empty branches)
        val concatenated = splitTopLevel(rawRule, "&&", stopAtRegex = true)
        if (concatenated.size > 1) {
            val joined = concatenated.map { evaluateString(it, content, isUrl = false) }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            return if (isUrl) resolveUrl(joined) else joined
        }

        // 3. Combinator `%%` (interleaved zip for strings joins interleaved lines)
        val interleaved = splitTopLevel(rawRule, "%%", stopAtRegex = true)
        if (interleaved.size > 1) {
            val lists = interleaved.map { evaluateList(it, content) }
            val zipped = interleaveLists(lists).joinToString("\n")
            return if (isUrl) resolveUrl(zipped) else zipped
        }

        // 4. Template interpolation `{{...}}`
        if (rawRule.contains("{{") && rawRule.contains("}}")) {
            val (templatePart, regexSuffix) = splitRegexSuffixOutsideTemplates(rawRule)
            var expanded = expandTemplates(templatePart, content)
            if (regexSuffix.isNotEmpty()) {
                expanded = applyRegexDirectives(expanded, regexSuffix)
            }
            val trimmed = expanded.trim()
            return if (isUrl) resolveUrl(trimmed) else trimmed
        }

        val result = evaluateSingleChainString(rawRule, content).trim()
        return if (isUrl) resolveUrl(result) else result
    }

    fun evaluateList(rule: String?, content: String): List<String> {
        val rawRule = rule?.trim().orEmpty()
        if (rawRule.isEmpty()) return emptyList()

        // 1. `||` fallback
        val alternatives = splitTopLevel(rawRule, "||", stopAtRegex = true)
        if (alternatives.size > 1) {
            for (branch in alternatives) {
                val list = evaluateList(branch, content)
                if (list.isNotEmpty()) return list
            }
            return emptyList()
        }

        // 2. `&&` concatenate lists
        val concatenated = splitTopLevel(rawRule, "&&", stopAtRegex = true)
        if (concatenated.size > 1) {
            return concatenated.flatMap { evaluateList(it, content) }
        }

        // 3. `%%` interleave lists ([a0, b0, a1, b1, ...])
        val interleaved = splitTopLevel(rawRule, "%%", stopAtRegex = true)
        if (interleaved.size > 1) {
            val lists = interleaved.map { evaluateList(it, content) }
            return interleaveLists(lists)
        }

        // 0. Handle `<prefix><js>...</js><suffix>` and `<prefix>@js:...` list pipelines
        val jsSplit = extractJsSection(rawRule)
        if (jsSplit != null) {
            val intermediate = if (jsSplit.prefix.isNotEmpty()) {
                evaluateString(jsSplit.prefix, content, isUrl = false)
            } else {
                content
            }
            val evaluator = jsEvaluator
                ?: throw BookProviderException.NotConfigured("书源列表规则包含 JS 脚本但未注入 LegadoJsSandbox")
            val jsOut = evaluator.evaluate(
                script = jsSplit.script,
                context = LegadoJsContext(
                    result = intermediate,
                    rawContent = content,
                    baseUrl = baseUrl,
                    keyword = keyword,
                    page = page,
                    source = source,
                    book = book,
                    variables = variables,
                    networkClient = networkClient,
                    ruleEngine = this
                )
            )
            if (jsSplit.suffix.isNotEmpty()) {
                return if (jsSplit.suffix.startsWith("##")) {
                    decodeJsListOutput(applyRegexDirectives(jsOut, jsSplit.suffix))
                } else {
                    evaluateList(jsSplit.suffix, jsOut)
                }
            }
            return decodeJsListOutput(jsOut)
        }

        val (coreRule, regexSuffix) = splitRegexSuffix(rawRule)
        val items: List<String> = when {
            isJsonRule(coreRule) -> evaluateJsonPathList(stripJsonPrefix(coreRule), content)
            isXPathRule(coreRule) -> {
                val (selector, attr) = translateXPath(stripXPathPrefix(coreRule))
                if (attr != null) selectHtmlAttributeList(selector, attr, content)
                else selectHtmlFragments(selector, content)
            }
            coreRule.startsWith("@css:", ignoreCase = true) -> {
                selectHtmlFragments(coreRule.drop(5).trim(), content)
            }
            else -> selectHtmlFragments(coreRule, content)
        }

        if (regexSuffix.isEmpty()) return items
        return items.mapNotNull { item ->
            applyRegexDirectives(item, regexSuffix).takeIf { it.isNotEmpty() }
        }
    }

    /** Expands URL templates such as `/search?q={{key}}&page={{page}}` and resolves relative URLs. */
    fun buildRequestUrl(urlTemplate: String, keywordOverride: String? = null, pageOverride: Int? = null): String {
        val kw = keywordOverride ?: keyword
        val pg = pageOverride ?: page
        val replaced = urlTemplate
            .replace("{{key}}", kw)
            .replace("{{page}}", pg.toString())
            .replace("{{baseUrl}}", baseUrl)
        return resolveUrl(replaced.trim())
    }

    fun resolveUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("data:", ignoreCase = true)
        ) {
            return trimmed
        }
        if (baseUrl.isBlank()) return trimmed
        return runCatching { URI(baseUrl).resolve(trimmed).toString() }.getOrDefault(trimmed)
    }

    // MARK: - Single Chain Evaluation

    private fun evaluateSingleChainString(rawRule: String, content: String): String {
        val (coreRule, regexSuffix) = splitRegexSuffix(rawRule)
        val baseValue = when {
            coreRule.isEmpty() -> content
            isJsonRule(coreRule) -> evaluateJsonPathString(stripJsonPrefix(coreRule), content)
            isXPathRule(coreRule) -> {
                val (selector, attr) = translateXPath(stripXPathPrefix(coreRule))
                extractHtmlString(selector, forcedAttr = attr, html = content)
            }
            coreRule.startsWith("@css:", ignoreCase = true) -> {
                extractHtmlString(coreRule.drop(5).trim(), forcedAttr = null, html = content)
            }
            else -> extractHtmlString(coreRule, forcedAttr = null, html = content)
        }
        return if (regexSuffix.isEmpty()) baseValue else applyRegexDirectives(baseValue, regexSuffix)
    }

    // MARK: - Template Interpolation

    private fun expandTemplates(template: String, content: String): String {
        val sb = StringBuilder(template.length)
        var i = 0
        while (i < template.length) {
            val open = template.indexOf("{{", i)
            if (open < 0) {
                sb.append(template, i, template.length)
                break
            }
            sb.append(template, i, open)
            val close = template.indexOf("}}", open + 2)
            if (close < 0) {
                sb.append(template, open, template.length)
                break
            }
            val expr = template.substring(open + 2, close).trim()
            val resolved = when {
                expr == "key" -> keyword
                expr == "page" -> page.toString()
                expr == "baseUrl" -> baseUrl
                variables.containsKey(expr) -> variables[expr].orEmpty()
                looksLikeJsExpression(expr) && jsEvaluator != null -> {
                    jsEvaluator.evaluate(
                        script = expr,
                        context = LegadoJsContext(
                            result = content,
                            rawContent = content,
                            baseUrl = baseUrl,
                            keyword = keyword,
                            page = page,
                            source = source,
                            book = book,
                            variables = variables,
                            networkClient = networkClient,
                            ruleEngine = this
                        )
                    )
                }
                else -> evaluateString(expr, content, isUrl = false)
            }
            sb.append(resolved)
            i = close + 2
        }
        return sb.toString()
    }

    private fun extractJsSection(raw: String): ExtractedJs? {
        val openTag = Regex("<js>", RegexOption.IGNORE_CASE).find(raw)
        if (openTag != null) {
            val closeTag = Regex("</js>", RegexOption.IGNORE_CASE).find(raw, openTag.range.last + 1)
            if (closeTag != null) {
                return ExtractedJs(
                    prefix = raw.substring(0, openTag.range.first).trim(),
                    script = raw.substring(openTag.range.last + 1, closeTag.range.first).trim(),
                    suffix = raw.substring(closeTag.range.last + 1).trim()
                )
            }
        }
        val atJs = Regex("@js:", RegexOption.IGNORE_CASE).find(raw)
        if (atJs != null) {
            return ExtractedJs(
                prefix = raw.substring(0, atJs.range.first).trim(),
                script = raw.substring(atJs.range.last + 1).trim(),
                suffix = ""
            )
        }
        return null
    }

    private fun decodeJsListOutput(raw: String): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("[")) {
            val parsed = runCatching { LegadoBookSource.legadoJson.parseToJsonElement(trimmed) }.getOrNull()
            if (parsed is JsonArray) {
                return parsed.map { stringifyJsonElement(it) }.filter { it.isNotEmpty() }
            }
        }
        return trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun looksLikeJsExpression(expr: String): Boolean {
        if (expr.startsWith("$.") || expr.startsWith("$[") || expr.startsWith("//") || expr.startsWith("./")) return false
        if (expr.contains("@")) return false
        return expr.contains("java.") ||
            expr.contains("source.") ||
            expr.contains("cookie.") ||
            expr.contains("book.") ||
            expr.contains("result") ||
            expr.contains("(") ||
            expr.contains("+") ||
            expr.contains("?")
    }

    // MARK: - Regex Directives (`##pattern##replacement[###]`)

    fun applyRegexDirectives(input: String, regexDirective: String): String {
        val trimmed = regexDirective.trim()
        if (!trimmed.startsWith("##")) return input
        val singleMatchOnly = trimmed.endsWith("###")
        val body = trimmed.removePrefix("##").let { if (singleMatchOnly) it.removeSuffix("###") else it }
        val parts = body.split("##", limit = 2)
        val pattern = parts[0]
        if (pattern.isEmpty()) return input
        val replacement = if (parts.size >= 2) parts[1] else ""
        val regex = runCatching { Regex(pattern, setOf(RegexOption.DOT_MATCHES_ALL)) }.getOrNull() ?: return input
        return if (singleMatchOnly) {
            val match = regex.find(input) ?: return ""
            if (replacement.isEmpty()) match.value else regex.replaceFirst(match.value, replacement)
        } else {
            regex.replace(input, replacement)
        }
    }

    // MARK: - HTML / CSS / Legado Shorthand (Jsoup)

    private fun parseHtmlRoot(html: String): Element {
        val prefix = html.take(512).lowercase()
        return if (prefix.contains("<html") || prefix.contains("<head") || prefix.contains("<!doctype")) {
            Jsoup.parse(html, baseUrl)
        } else {
            Jsoup.parseBodyFragment(html, baseUrl).body()
        }
    }

    private fun selectHtmlFragments(selectorChain: String, html: String): List<String> {
        val root = parseHtmlRoot(html)
        return resolveElements(selectorChain, listOf(root)).map { it.outerHtml() }
    }

    private fun selectHtmlAttributeList(selectorChain: String, attr: String, html: String): List<String> {
        val root = parseHtmlRoot(html)
        val elements = if (selectorChain.isBlank()) listOf(root) else resolveElements(selectorChain, listOf(root))
        return elements.mapNotNull { el ->
            when (attr.lowercase()) {
                "text" -> extractStructuredPlainText(el).takeIf { it.isNotEmpty() }
                "html" -> el.html().takeIf { it.isNotEmpty() }
                "outerhtml", "all" -> el.outerHtml().takeIf { it.isNotEmpty() }
                else -> el.attr(attr).trim().takeIf { it.isNotEmpty() }
            }
        }
    }

    private fun extractHtmlString(selectorChain: String, forcedAttr: String?, html: String): String {
        val root = parseHtmlRoot(html)
        val parts = selectorChain.split('@').map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
        var attr = forcedAttr
        if (attr == null && parts.isNotEmpty() && isTerminalAttributeToken(parts.last())) {
            attr = parts.removeAt(parts.lastIndex)
        }

        val elements = if (parts.isEmpty()) listOf(root) else resolveElements(parts.joinToString("@"), listOf(root))
        if (elements.isEmpty()) return ""

        val targetAttr = attr ?: "text"
        return when (targetAttr.lowercase()) {
            "text" -> elements.map { extractStructuredPlainText(it) }.filter { it.isNotEmpty() }.joinToString("\n")
            "textnodes" -> elements.flatMap { it.textNodes().map { tn -> tn.text().trim() } }.filter { it.isNotEmpty() }.joinToString("\n")
            "owntext" -> elements.map { it.ownText().trim() }.filter { it.isNotEmpty() }.joinToString("\n")
            "html" -> elements.joinToString("\n") { it.html() }
            "outerhtml", "all" -> elements.joinToString("\n") { it.outerHtml() }
            else -> {
                for (el in elements) {
                    val v = el.attr(targetAttr).trim()
                    if (v.isNotEmpty()) return v
                    if (parts.isEmpty()) {
                        val firstChild = el.children().firstOrNull()
                        val childVal = firstChild?.attr(targetAttr)?.trim().orEmpty()
                        if (childVal.isNotEmpty()) return childVal
                    }
                }
                ""
            }
        }
    }

    private fun resolveElements(chain: String, roots: List<Element>): List<Element> {
        val steps = chain.split('@').map { it.trim() }.filter { it.isNotEmpty() }
        var current = roots
        for (step in steps) {
            val (cssSelector, includeIndex, excludeIndices) = parseLegadoSelectorStep(step)
            val next = mutableListOf<Element>()
            for (el in current) {
                val matched = if (cssSelector.isEmpty()) listOf(el) else runCatching { el.select(cssSelector).toList() }.getOrDefault(emptyList())
                next.addAll(filterElements(matched, includeIndex, excludeIndices))
            }
            current = next
            if (current.isEmpty()) break
        }
        return current
    }

    private data class ParsedSelectorStep(val css: String, val includeIndex: Int?, val excludeIndices: Set<Int>)

    private fun parseLegadoSelectorStep(rawStep: String): ParsedSelectorStep {
        var step = rawStep
        val excludeIndices = mutableSetOf<Int>()

        val bangIdx = findTopLevelExcludeBang(step)
        if (bangIdx >= 0) {
            val suffix = step.substring(bangIdx + 1)
            step = step.substring(0, bangIdx)
            for (tok in suffix.split(':', ',')) {
                tok.trim().toIntOrNull()?.let { excludeIndices.add(it) }
            }
        }

        if (step == "children") return ParsedSelectorStep(":root > *", null, excludeIndices)

        return when {
            step.startsWith("class.") -> {
                val (core, idx) = splitTrailingIndex(step.drop(6))
                val css = core.split(' ').filter { it.isNotEmpty() }.joinToString("") { ".$it" }
                ParsedSelectorStep(css, idx, excludeIndices)
            }
            step.startsWith("id.") -> {
                val (core, idx) = splitTrailingIndex(step.drop(3))
                ParsedSelectorStep("#$core", idx, excludeIndices)
            }
            step.startsWith("tag.") -> {
                val (core, idx) = splitTrailingIndex(step.drop(4))
                ParsedSelectorStep(core, idx, excludeIndices)
            }
            step.startsWith("text.") -> {
                val (core, idx) = splitTrailingIndex(step.drop(5))
                ParsedSelectorStep(":contains($core)", idx, excludeIndices)
            }
            else -> {
                val (core, idx) = splitTrailingIndex(step)
                ParsedSelectorStep(normalizeQuotedContains(core), idx, excludeIndices)
            }
        }
    }

    private fun splitTrailingIndex(text: String): Pair<String, Int?> {
        val lastDot = text.lastIndexOf('.')
        if (lastDot <= 0) return text to null
        val tail = text.substring(lastDot + 1)
        val idx = tail.toIntOrNull() ?: return text to null
        val head = text.substring(0, lastDot)
        return if (head.isNotEmpty()) head to idx else text to null
    }

    private fun filterElements(elements: List<Element>, includeIndex: Int?, excludeIndices: Set<Int>): List<Element> {
        var result = elements
        if (excludeIndices.isNotEmpty()) {
            val count = result.size
            val resolved = excludeIndices.map { if (it < 0) count + it else it }.toSet()
            result = result.filterIndexed { i, _ -> i !in resolved }
        }
        if (includeIndex != null) {
            val resolved = if (includeIndex < 0) result.size + includeIndex else includeIndex
            return if (resolved in result.indices) listOf(result[resolved]) else emptyList()
        }
        return result
    }

    // MARK: - XPath Translator

    private fun isXPathRule(rule: String): Boolean =
        rule.startsWith("//") || rule.startsWith("./") ||
            rule.startsWith("@XPath:", ignoreCase = true) ||
            rule.startsWith("xpath:", ignoreCase = true)

    private fun stripXPathPrefix(rule: String): String = when {
        rule.startsWith("@XPath:", ignoreCase = true) -> rule.drop(7).trim()
        rule.startsWith("xpath:", ignoreCase = true) -> rule.drop(6).trim()
        else -> rule
    }

    internal fun translateXPath(rawXPath: String): Pair<String, String?> {
        var path = rawXPath.trim()
        var attribute: String? = null

        if (path.endsWith("/text()")) {
            attribute = "text"
            path = path.dropLast(7)
        } else {
            val attrMatch = xpathTrailingAttrRegex.find(path)
            if (attrMatch != null) {
                attribute = attrMatch.groupValues[1].drop(1)
                path = path.substring(0, attrMatch.range.first)
            } else if (path.startsWith("@")) {
                return "" to path.drop(1)
            }
        }

        path = path.removePrefix("./").removePrefix("//").removePrefix("/")
        val groups = path.split("//").map { group ->
            group.split('/').filter { it.isNotEmpty() }.joinToString(" > ") { translateXPathSegment(it) }
        }.filter { it.isNotEmpty() }
        return groups.joinToString(" ") to attribute
    }

    private fun translateXPathSegment(segment: String): String {
        var res = xpathContainsAttrRegex.replace(segment) { "[${it.groupValues[1]}*=\"${it.groupValues[2]}\"]" }
        res = xpathExactAttrRegex.replace(res) { "[${it.groupValues[1]}=\"${it.groupValues[2]}\"]" }
        res = xpathIndexRegex.replace(res) { ":nth-of-type(${it.groupValues[1]})" }
        return res
    }

    // MARK: - JSONPath Evaluator

    private fun isJsonRule(rule: String): Boolean =
        rule.startsWith("$.") || rule.startsWith("$[") || rule == "$" ||
            rule.startsWith("@json:", ignoreCase = true) || rule.startsWith("json:", ignoreCase = true)

    private fun stripJsonPrefix(rule: String): String = when {
        rule.startsWith("@json:", ignoreCase = true) -> rule.drop(6).trim()
        rule.startsWith("json:", ignoreCase = true) -> rule.drop(5).trim()
        else -> rule
    }

    private fun evaluateJsonPathList(path: String, jsonString: String): List<String> {
        val root = runCatching { LegadoBookSource.legadoJson.parseToJsonElement(jsonString) }.getOrNull() ?: return emptyList()
        val values = resolveJsonPath(path, root)
        val out = mutableListOf<String>()
        for (v in values) {
            if (v is JsonArray) {
                v.forEach { out.add(stringifyJsonElement(it)) }
            } else {
                out.add(stringifyJsonElement(v))
            }
        }
        return out
    }

    private fun evaluateJsonPathString(path: String, jsonString: String): String {
        val root = runCatching { LegadoBookSource.legadoJson.parseToJsonElement(jsonString) }.getOrNull() ?: return ""
        return resolveJsonPath(path, root)
            .map(::stringifyJsonElement)
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    internal fun resolveJsonPath(rawPath: String, root: JsonElement): List<JsonElement> {
        var path = rawPath.trim()
        if (path == "$") return listOf(root)
        if (path.startsWith("$")) path = path.drop(1)

        var current = listOf(root)
        var i = 0
        while (i < path.length) {
            when {
                path.startsWith("..", i) -> {
                    i += 2
                    val (key, next) = readIdentifier(path, i)
                    i = next
                    if (key.isEmpty()) break
                    current = current.flatMap { collectRecursive(key, it) }
                }
                path[i] == '.' -> {
                    i++
                    if (i < path.length && path[i] == '*') {
                        i++
                        current = current.flatMap(::expandWildcard)
                    } else {
                        val (key, next) = readIdentifier(path, i)
                        i = next
                        if (key.isEmpty()) break
                        current = current.mapNotNull { (it as? JsonObject)?.get(key) }
                    }
                }
                path[i] == '[' -> {
                    i++
                    val close = findClosingBracket(path, i)
                    if (close < 0) break
                    val token = path.substring(i, close).trim()
                    i = close + 1
                    current = when {
                        token == "*" -> current.flatMap(::expandWildcard)
                        token.startsWith("?(") && token.endsWith(")") -> {
                            val expr = token.drop(2).dropLast(1).trim()
                            current.flatMap { applyJsonFilter(expr, it) }
                        }
                        token.toIntOrNull() != null -> {
                            val idx = token.toInt()
                            current.mapNotNull { elem ->
                                val arr = elem as? JsonArray ?: return@mapNotNull null
                                val resolved = if (idx < 0) arr.size + idx else idx
                                if (resolved in arr.indices) arr[resolved] else null
                            }
                        }
                        else -> {
                            val key = token.trim('\'', '"')
                            current.mapNotNull { (it as? JsonObject)?.get(key) }
                        }
                    }
                }
                else -> {
                    val (key, next) = readIdentifier(path, i)
                    i = next
                    if (key.isEmpty()) break
                    current = current.mapNotNull { (it as? JsonObject)?.get(key) }
                }
            }
        }
        return current
    }

    private fun readIdentifier(path: String, start: Int): Pair<String, Int> {
        var i = start
        while (i < path.length && path[i] != '.' && path[i] != '[') i++
        return path.substring(start, i) to i
    }

    private fun findClosingBracket(path: String, start: Int): Int {
        var i = start
        var depth = 0
        var quote: Char? = null
        while (i < path.length) {
            val ch = path[i]
            if (quote != null) {
                if (ch == '\\') { i += 2; continue }
                if (ch == quote) quote = null
            } else {
                when (ch) {
                    '\'', '"' -> quote = ch
                    '[' -> depth++
                    ']' -> if (depth == 0) return i else depth--
                }
            }
            i++
        }
        return -1
    }

    private fun expandWildcard(node: JsonElement): List<JsonElement> = when (node) {
        is JsonArray -> node.toList()
        is JsonObject -> node.values.toList()
        else -> emptyList()
    }

    private fun collectRecursive(key: String, node: JsonElement): List<JsonElement> {
        val out = mutableListOf<JsonElement>()
        fun visit(cur: JsonElement) {
            when (cur) {
                is JsonObject -> {
                    cur[key]?.let { out.add(it) }
                    cur.values.forEach(::visit)
                }
                is JsonArray -> cur.forEach(::visit)
                else -> Unit
            }
        }
        visit(node)
        return out
    }

    private fun applyJsonFilter(predicate: String, node: JsonElement): List<JsonElement> {
        val candidates = when (node) {
            is JsonArray -> node.toList()
            is JsonObject -> listOf(node)
            else -> return emptyList()
        }
        return candidates.filter { matchesJsonPredicate(predicate, it) }
    }

    private fun matchesJsonPredicate(predicate: String, item: JsonElement): Boolean {
        val trimmed = predicate.trim()
        val ops = listOf("==", "!=", ">=", "<=", ">", "<")
        for (op in ops) {
            val idx = trimmed.indexOf(op)
            if (idx > 0) {
                val lhs = resolveFilterOperand(trimmed.substring(0, idx).trim(), item)
                val rhs = resolveFilterOperand(trimmed.substring(idx + op.length).trim(), item)
                return compareJsonPrimitives(lhs, rhs, op)
            }
        }
        val value = resolveFilterOperand(trimmed, item) ?: return false
        if (value is JsonNull) return false
        val p = value as? JsonPrimitive ?: return true
        p.booleanOrNull?.let { return it }
        p.doubleOrNull?.let { return it != 0.0 }
        return !p.contentOrNull.isNullOrEmpty()
    }

    private fun resolveFilterOperand(token: String, item: JsonElement): JsonElement? = when {
        token.startsWith("@.") -> resolveJsonPath("$" + token.drop(1), item).firstOrNull()
        token == "@" -> item
        token.equals("true", ignoreCase = true) -> JsonPrimitive(true)
        token.equals("false", ignoreCase = true) -> JsonPrimitive(false)
        token.equals("null", ignoreCase = true) -> JsonNull
        token.toDoubleOrNull() != null -> JsonPrimitive(token.toDouble())
        else -> JsonPrimitive(token.trim('\'', '"'))
    }

    private fun compareJsonPrimitives(lhs: JsonElement?, rhs: JsonElement?, op: String): Boolean {
        val lp = lhs as? JsonPrimitive
        val rp = rhs as? JsonPrimitive
        val ld = lp?.doubleOrNull
        val rd = rp?.doubleOrNull
        if (ld != null && rd != null) {
            return when (op) {
                "==" -> ld == rd
                "!=" -> ld != rd
                ">=" -> ld >= rd
                "<=" -> ld <= rd
                ">" -> ld > rd
                "<" -> ld < rd
                else -> false
            }
        }
        val ls = lp?.contentOrNull
        val rs = rp?.contentOrNull
        return when (op) {
            "==" -> ls == rs
            "!=" -> ls != rs
            else -> false
        }
    }

    private fun stringifyJsonElement(elem: JsonElement): String = when (elem) {
        is JsonNull -> ""
        is JsonPrimitive -> elem.contentOrNull.orEmpty()
        else -> elem.toString()
    }

    // MARK: - Combinator & Regex Splitting Helpers

    private fun splitTopLevel(input: String, token: String, stopAtRegex: Boolean = false): List<String> {
        val parts = mutableListOf<String>()
        var segStart = 0
        var i = 0
        var braceDepth = 0
        var bracketDepth = 0
        var parenDepth = 0
        var quote: Char? = null

        while (i < input.length) {
            val ch = input[i]
            if (quote != null) {
                if (ch == '\\') { i += 2; continue }
                if (ch == quote) quote = null
                i++
                continue
            }
            if (ch == '\'' || ch == '"') { quote = ch; i++; continue }
            when (ch) {
                '{' -> braceDepth++
                '}' -> braceDepth = max(0, braceDepth - 1)
                '[' -> bracketDepth++
                ']' -> bracketDepth = max(0, bracketDepth - 1)
                '(' -> parenDepth++
                ')' -> parenDepth = max(0, parenDepth - 1)
            }
            val atTop = braceDepth == 0 && bracketDepth == 0 && parenDepth == 0
            if (atTop && stopAtRegex && input.startsWith("##", i)) {
                break
            }
            if (atTop && input.startsWith(token, i)) {
                parts.add(input.substring(segStart, i).trim())
                i += token.length
                segStart = i
                continue
            }
            i++
        }
        parts.add(input.substring(segStart).trim())
        return parts
    }

    private fun splitRegexSuffix(rule: String): Pair<String, String> {
        val idx = rule.indexOf("##")
        if (idx < 0) return rule to ""
        return rule.substring(0, idx).trim() to rule.substring(idx)
    }

    private fun splitRegexSuffixOutsideTemplates(rule: String): Pair<String, String> {
        var i = 0
        var inTemplate = false
        while (i < rule.length) {
            if (!inTemplate && rule.startsWith("{{", i)) { inTemplate = true; i += 2; continue }
            if (inTemplate && rule.startsWith("}}", i)) { inTemplate = false; i += 2; continue }
            if (!inTemplate && rule.startsWith("##", i)) {
                return rule.substring(0, i).trim() to rule.substring(i)
            }
            i++
        }
        return rule to ""
    }

    private fun interleaveLists(lists: List<List<String>>): List<String> {
        val maxLen = lists.maxOfOrNull { it.size } ?: 0
        val out = mutableListOf<String>()
        for (idx in 0 until maxLen) {
            for (list in lists) {
                if (idx < list.size) out.add(list[idx])
            }
        }
        return out
    }

    companion object {
        private val structuredBlockTags = setOf(
            "h1", "h2", "h3", "h4", "h5", "h6",
            "p", "div", "li", "blockquote", "pre",
            "section", "article", "header", "footer", "tr", "dt", "dd"
        )

        private val terminalAttributeTokens = setOf(
            "text", "textnodes", "owntext", "html", "outerhtml", "all",
            "href", "src", "data-src", "data-original", "title", "alt", "content", "value"
        )

        private val quotedContainsRegex = Regex(""":(contains|containsOwn|containsData)\(\s*(['"])((?:\\.|(?!\2).)*)\2\s*\)""")
        private val xpathTrailingAttrRegex = Regex("""/(@[a-zA-Z0-9_\-]+)$""")
        private val xpathContainsAttrRegex = Regex("""\[contains\(@([a-zA-Z0-9_\-]+)\s*,\s*['"]([^'"]+)['"]\)\]""")
        private val xpathExactAttrRegex = Regex("""\[@([a-zA-Z0-9_\-]+)=['"]([^'"]+)['"]\]""")
        private val xpathIndexRegex = Regex("""\[(\d+)\]""")

        fun extractStructuredPlainText(root: Element, removingSelectors: String = "script, style"): String {
            val clone = root.clone()
            if (removingSelectors.isNotEmpty()) {
                runCatching { clone.select(removingSelectors).remove() }
            }
            val paragraphs = mutableListOf<String>()
            val buffer = StringBuilder()

            fun flush() {
                if (buffer.isEmpty()) return
                val collapsed = buffer.toString().replace(Regex("[ \\t\\r\\n\\u00A0]+"), " ").trim()
                if (collapsed.isNotEmpty()) paragraphs.add(collapsed)
                buffer.setLength(0)
            }

            fun walk(node: Node) {
                if (node is TextNode) {
                    buffer.append(node.wholeText)
                    return
                }
                val el = node as? Element ?: return
                val tag = el.tagName().lowercase()
                if (tag == "br") {
                    flush()
                    return
                }
                val isBlock = tag in structuredBlockTags
                if (isBlock) flush()
                for (child in el.childNodes()) walk(child)
                if (isBlock) flush()
            }

            for (child in clone.childNodes()) walk(child)
            flush()
            return if (paragraphs.isNotEmpty()) paragraphs.joinToString("\n") else clone.text().trim()
        }

        private fun isTerminalAttributeToken(token: String): Boolean {
            val lower = token.lowercase()
            if (lower in terminalAttributeTokens) return true
            if (lower.startsWith("data-") || lower.startsWith("aria-")) {
                return !lower.any { it in ".#[ >:!" }
            }
            return false
        }

        private fun normalizeQuotedContains(selector: String): String =
            if (!selector.contains(":contains")) selector
            else quotedContainsRegex.replace(selector) { ":${it.groupValues[1]}(${it.groupValues[3]})" }

        private fun findTopLevelExcludeBang(step: String): Int {
            var bracketDepth = 0
            var parenDepth = 0
            var quote: Char? = null
            var i = 0
            while (i < step.length) {
                val ch = step[i]
                if (quote != null) {
                    if (ch == '\\') { i += 2; continue }
                    if (ch == quote) quote = null
                } else {
                    when (ch) {
                        '\'', '"' -> quote = ch
                        '[' -> bracketDepth++
                        ']' -> bracketDepth = max(0, bracketDepth - 1)
                        '(' -> parenDepth++
                        ')' -> parenDepth = max(0, parenDepth - 1)
                        '!' -> if (bracketDepth == 0 && parenDepth == 0) {
                            val tail = step.substring(i + 1).trim()
                            if (tail.isNotEmpty() && tail.all { it.isDigit() || it in "-:, " }) return i
                        }
                    }
                }
                i++
            }
            return -1
        }
    }
}
