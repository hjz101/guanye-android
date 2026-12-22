package com.novelreader.app.core.reader

import com.novelreader.app.core.model.ChapterMeta
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile
import javax.xml.XMLConstants
import javax.xml.parsers.SAXParserFactory

class EpubParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class ParsedEpubBook(
    val title: String,
    val author: String,
    val intro: String,
    val coverRelativePath: String?,
    val chapters: List<ChapterMeta>
)

data class ParsedChapterUrl(
    val filePath: String,
    val startFragment: String?,
    val endFragment: String?
)

/**
 * EPUB 2 & EPUB 3 archive extractor and parser matching iOS `LocalEPUBProvider.swift`
 * & `LocalArchiveSafety.swift` with zip-slip & zip-bomb defenses and Jsoup XHTML extraction.
 */
object LocalEpubParser {
    const val MAXIMUM_ENTRY_COUNT = 10_000
    const val MAXIMUM_FILE_BYTES = 64L * 1024 * 1024
    const val MAXIMUM_TOTAL_BYTES = 256L * 1024 * 1024
    const val MAXIMUM_COMPRESSION_RATIO = 200.0

    private const val FRAGMENT_MARKER = "#guanye_frag="

    private val BLOCK_TAGS = setOf(
        "h1", "h2", "h3", "h4", "h5", "h6",
        "p", "div", "li", "blockquote", "pre",
        "section", "article", "header", "footer", "tr", "dt", "dd"
    )

    private val GENERIC_PLACEHOLDERS = setOf(
        "unknown", "untitled", "未知", "无标题", "index", "document", "body", "text", "chapter"
    )

    /**
     * Safely extracts `epubZip` into `destinationDir` with zip-slip & decompression-bomb guards,
     * then parses OPF metadata, EPUB 3 NAV / EPUB 2 NCX TOC, and spine chapters.
     */
    fun extractAndParse(
        epubZip: File,
        destinationDir: File,
        fallbackTitle: String = epubZip.nameWithoutExtension
    ): ParsedEpubBook {
        if (!epubZip.isFile) throw EpubParseException("EPUB 文件不存在：${epubZip.name}")
        if (destinationDir.exists()) {
            destinationDir.deleteRecursively()
        }
        destinationDir.mkdirs()

        try {
            extractArchiveSafely(epubZip, destinationDir)
            return parseExtractedEpub(destinationDir, fallbackTitle)
        } catch (t: Throwable) {
            destinationDir.deleteRecursively()
            if (t is EpubParseException) throw t
            throw EpubParseException("解析 EPUB 失败：${t.message}", t)
        }
    }

    fun extractArchiveSafely(zipFile: File, destinationDir: File) {
        val canonicalRoot = destinationDir.canonicalFile
        ZipFile(zipFile).use { zip ->
            val entries = zip.entries().toList()
            if (entries.size > MAXIMUM_ENTRY_COUNT) {
                throw EpubParseException("压缩包条目数量超过安全上限")
            }

            var declaredTotal = 0L
            for (entry in entries) {
                val target = resolveSandboxedFile(
                    reference = entry.name,
                    relativeTo = canonicalRoot,
                    root = canonicalRoot,
                    percentEncoded = false,
                    allowRoot = entry.isDirectory
                )
                val declaredSize = entry.size
                if (declaredSize > MAXIMUM_FILE_BYTES) {
                    throw EpubParseException("单文件体积超过安全上限：${entry.name}")
                }
                if (declaredSize > 0) {
                    if (declaredSize > MAXIMUM_TOTAL_BYTES - declaredTotal) {
                        throw EpubParseException("压缩包总解压体积超过安全上限")
                    }
                    val compressed = entry.compressedSize.coerceAtLeast(1L)
                    if (declaredSize > 1024L * 1024L &&
                        declaredSize.toDouble() > compressed.toDouble() * MAXIMUM_COMPRESSION_RATIO
                    ) {
                        throw EpubParseException("检测到异常压缩比（Zip Bomb）")
                    }
                    declaredTotal += declaredSize
                }
                @Suppress("UNUSED_VARIABLE")
                val validatedPath = target
            }

            var actualTotalWritten = 0L
            val seenFiles = HashSet<String>()
            val buffer = ByteArray(8192)
            for (entry in entries) {
                val target = resolveSandboxedFile(
                    reference = entry.name,
                    relativeTo = canonicalRoot,
                    root = canonicalRoot,
                    percentEncoded = false,
                    allowRoot = entry.isDirectory
                )
                if (entry.isDirectory) {
                    target.mkdirs()
                    continue
                }
                if (!seenFiles.add(target.canonicalPath)) {
                    throw EpubParseException("压缩包包含重复文件路径：${entry.name}")
                }
                target.parentFile?.mkdirs()
                var fileWritten = 0L
                zip.getInputStream(entry).use { input ->
                    FileOutputStream(target).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            fileWritten += read
                            actualTotalWritten += read
                            if (fileWritten > MAXIMUM_FILE_BYTES || actualTotalWritten > MAXIMUM_TOTAL_BYTES) {
                                throw EpubParseException("实际解压体积超过安全上限")
                            }
                            if (entry.size >= 0 && fileWritten > entry.size) {
                                throw EpubParseException("实际解压大小超过声明值")
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                }
            }
        }
    }

    fun parseExtractedEpub(rootDir: File, fallbackTitle: String = ""): ParsedEpubBook {
        val canonicalRoot = rootDir.canonicalFile
        val containerFile = File(canonicalRoot, "META-INF/container.xml")
        if (!containerFile.isFile) {
            throw EpubParseException("缺少 META-INF/container.xml")
        }
        val opfRelPath = parseContainerOpfPath(containerFile.readBytes())
        val opfFile = resolveSandboxedFile(opfRelPath, canonicalRoot, canonicalRoot, percentEncoded = true)
        if (!opfFile.isFile) {
            throw EpubParseException("缺少 OPF 文件：$opfRelPath")
        }

        val opf = parseOpfPackage(opfFile.readBytes())
        val opfDir = opfFile.parentFile ?: canonicalRoot
        val rootPrefix = canonicalRoot.path + File.separator

        fun relativeToRoot(href: String, dir: File = opfDir): String {
            val file = resolveSandboxedFile(href, dir, canonicalRoot, percentEncoded = true)
            return file.path.removePrefix(rootPrefix).replace(File.separatorChar, '/')
        }

        data class TocEntry(
            val relPath: String,
            val fragment: String?,
            val label: String,
            val depth: Int
        )

        // Parse EPUB 3 NAV document
        val navEntries = ArrayList<TocEntry>()
        var navRelPath: String? = null
        val navItem = opf.manifest.values.firstOrNull { (it.properties ?: "").contains("nav") }
        if (navItem != null) {
            val navFile = runCatching {
                resolveSandboxedFile(navItem.href, opfDir, canonicalRoot, percentEncoded = true)
            }.getOrNull()
            navRelPath = runCatching { relativeToRoot(navItem.href) }.getOrNull()
            if (navFile != null && navFile.isFile) {
                val navHtml = TxtEncodingSniffer.sniffAndDecode(navFile.readBytes()).text
                val doc = Jsoup.parse(navHtml)
                val navElements = doc.select("nav")
                val tocNavs = navElements.filter { nav ->
                    val epubType = nav.attr("epub:type").lowercase()
                    val role = nav.attr("role").lowercase()
                    epubType.contains("toc") || role == "doc-toc"
                }
                val fallbackNavs = navElements.filter { nav ->
                    val epubType = nav.attr("epub:type").lowercase()
                    !epubType.contains("landmarks") && !epubType.contains("page-list")
                }
                val selectedNavs = if (tocNavs.isNotEmpty()) tocNavs else fallbackNavs
                val navDir = navFile.parentFile ?: canonicalRoot
                for (nav in selectedNavs) {
                    for (link in nav.select("a[href]")) {
                        val href = link.attr("href")
                        val label = link.text().trim()
                        if (label.isEmpty()) continue
                        val (path, fragment) = splitHrefFragment(href)
                        if (path.isEmpty()) continue
                        val key = runCatching { relativeToRoot(path, navDir) }.getOrNull() ?: continue
                        navEntries.add(TocEntry(key, fragment, label, nestingDepth(link, nav)))
                    }
                }
            }
        }

        // Parse EPUB 2 NCX document
        val ncxEntries = ArrayList<TocEntry>()
        val ncxId = opf.spineTocId
            ?: opf.manifest.entries.firstOrNull { it.value.mediaType.contains("dtbncx") }?.key
        val ncxItem = ncxId?.let { opf.manifest[it] }
        if (ncxItem != null) {
            val ncxFile = runCatching {
                resolveSandboxedFile(ncxItem.href, opfDir, canonicalRoot, percentEncoded = true)
            }.getOrNull()
            if (ncxFile != null && ncxFile.isFile) {
                val ncxDir = ncxFile.parentFile ?: canonicalRoot
                for (entry in parseNcx(ncxFile.readBytes())) {
                    val (path, fragment) = splitHrefFragment(entry.src)
                    if (path.isEmpty()) continue
                    val key = runCatching { relativeToRoot(path, ncxDir) }.getOrNull() ?: continue
                    ncxEntries.add(TocEntry(key, fragment, entry.label, entry.depth))
                }
            }
        }

        val primaryToc = if (navEntries.size >= ncxEntries.size) navEntries else ncxEntries
        val secondaryToc = if (navEntries.size >= ncxEntries.size) ncxEntries else navEntries

        val tocByPath = HashMap<String, MutableList<TocEntry>>()
        for (entry in primaryToc) {
            tocByPath.getOrPut(entry.relPath) { ArrayList() }.add(entry)
        }
        val secondaryTitleByPath = HashMap<String, String>()
        for (entry in secondaryToc) {
            secondaryTitleByPath.putIfAbsent(entry.relPath, entry.label)
        }

        val chapters = ArrayList<ChapterMeta>()
        val hasMultipleSpineItems = opf.spineIdRefs.size > 1
        for (idref in opf.spineIdRefs) {
            val item = opf.manifest[idref] ?: continue
            val relPath = relativeToRoot(item.href)
            if (hasMultipleSpineItems &&
                ((item.properties ?: "").contains("nav") || relPath == navRelPath)
            ) {
                continue
            }

            val fileEntries = tocByPath[relPath].orEmpty()
            val distinctAnchored = ArrayList<TocEntry>()
            val seenFragments = HashSet<String>()
            for (entry in fileEntries) {
                if (!entry.fragment.isNullOrEmpty() && seenFragments.add(entry.fragment)) {
                    distinctAnchored.add(entry)
                }
            }

            if (distinctAnchored.size >= 2) {
                for (i in distinctAnchored.indices) {
                    val current = distinctAnchored[i]
                    val nextFrag = if (i + 1 < distinctAnchored.size) distinctAnchored[i + 1].fragment else null
                    val encodedUrl = encodeChapterUrl(relPath, current.fragment, nextFrag)
                    chapters.add(
                        ChapterMeta(
                            index = chapters.size,
                            title = current.label,
                            url = encodedUrl
                        )
                    )
                }
                continue
            }

            val bestTocTitle = fileEntries.maxByOrNull { it.depth }?.label
                ?: secondaryTitleByPath[relPath]
            val chapterTitle = bestTocTitle
                ?: extractHeadingTitle(File(canonicalRoot, relPath), opf.title)
                ?: "第 ${chapters.size + 1} 章"
            chapters.add(
                ChapterMeta(
                    index = chapters.size,
                    title = chapterTitle,
                    url = relPath
                )
            )
        }

        if (chapters.isEmpty()) {
            throw EpubParseException("未在 spine 中找到可读章节")
        }

        val coverItem = opf.coverItemId?.let { opf.manifest[it] }
            ?: opf.manifest.values.firstOrNull { (it.properties ?: "").contains("cover-image") }
        val coverRelPath = coverItem?.let { runCatching { "epub/" + relativeToRoot(it.href) }.getOrNull() }

        return ParsedEpubBook(
            title = opf.title.ifEmpty { fallbackTitle.ifEmpty { "未命名电子书" } },
            author = opf.author.ifEmpty { "未知作者" },
            intro = opf.description.ifEmpty { "EPUB 电子书 · 共 ${chapters.size} 章" },
            coverRelativePath = coverRelPath,
            chapters = chapters
        )
    }

    /**
     * Reads a chapter from an extracted EPUB directory, respecting `#guanye_frag=` slice anchors.
     */
    fun readChapterPlainText(extractedRootDir: File, chapterUrl: String): String {
        val canonicalRoot = extractedRootDir.canonicalFile
        val parsed = parseChapterUrl(chapterUrl)
        val file = resolveSandboxedFile(parsed.filePath, canonicalRoot, canonicalRoot, percentEncoded = false)
        if (!file.isFile) {
            throw EpubParseException("章节文件不存在：$chapterUrl")
        }
        val fullHtml = TxtEncodingSniffer.sniffAndDecode(file.readBytes()).text
        val targetHtml = if (parsed.startFragment != null) {
            extractFragmentHtml(fullHtml, parsed.startFragment, parsed.endFragment) ?: fullHtml
        } else {
            fullHtml
        }
        return extractPlainText(targetHtml)
    }

    /**
     * Converts EPUB XHTML content into cleanly paragraphed plain text matching iOS `LocalEPUBProvider.extractPlainText`.
     */
    fun extractPlainText(xhtml: String): String {
        val doc = Jsoup.parse(xhtml)
        doc.select("script, style, head, rt, rp").remove()
        val body = doc.body()

        val paragraphs = ArrayList<String>()
        val buffer = StringBuilder()

        fun flushBuffer() {
            if (buffer.isEmpty()) return
            val collapsed = collapseWhitespace(buffer.toString())
            if (collapsed.isNotEmpty()) {
                paragraphs.add(collapsed)
            }
            buffer.setLength(0)
        }

        fun walk(node: Node) {
            if (node is TextNode) {
                buffer.append(node.wholeText)
                return
            }
            if (node !is Element) return
            val tag = node.tagName().lowercase()
            if (tag == "br") {
                flushBuffer()
                return
            }
            val isBlock = tag in BLOCK_TAGS
            if (isBlock) flushBuffer()
            for (child in node.childNodes()) {
                walk(child)
            }
            if (isBlock) flushBuffer()
        }

        walk(body)
        flushBuffer()

        if (paragraphs.isEmpty()) {
            val fallback = body.text().trim()
            if (fallback.isNotEmpty()) paragraphs.add(fallback)
        }
        return paragraphs.joinToString("\n")
    }

    fun extractFragmentHtml(xhtml: String, startId: String, endId: String?): String? {
        val doc = Jsoup.parse(xhtml)
        val body = doc.body()

        fun findAnchor(id: String): Element? {
            doc.getElementById(id)?.let { return it }
            val escaped = id.replace("\"", "\\\"")
            return body.select("[id=\"$escaped\"], [name=\"$escaped\"]").first()
        }

        fun promoteInlineAnchor(el: Element): Element {
            val tag = el.tagName().lowercase()
            if ((tag == "a" || tag == "span") && el.text().trim().isEmpty()) {
                val parent = el.parent()
                if (parent != null && parent.tagName().lowercase() in setOf("h1", "h2", "h3", "h4", "h5", "h6", "p", "div")) {
                    return parent
                }
            }
            return el
        }

        val startEl = findAnchor(startId)?.let(::promoteInlineAnchor) ?: return null
        val endEl = endId?.let(::findAnchor)?.let(::promoteInlineAnchor)

        fun ancestors(el: Element): Set<Element> {
            val set = HashSet<Element>()
            var cur: Element? = el
            while (cur != null) {
                set.add(cur)
                cur = cur.parent()
            }
            return set
        }

        val startAncestors = ancestors(startEl)
        val endAncestors = endEl?.let(::ancestors) ?: emptySet()
        var collecting = false
        var stopped = false
        val chunks = ArrayList<String>()

        fun walk(node: Node) {
            if (stopped) return
            if (node === endEl) {
                stopped = true
                return
            }
            if (!collecting) {
                if (node === startEl) {
                    collecting = true
                    if (node in endAncestors) {
                        for (child in node.childNodes()) walk(child)
                    } else {
                        chunks.add(node.outerHtml())
                    }
                    return
                }
                if (node is Element && node in startAncestors) {
                    for (child in node.childNodes()) walk(child)
                }
                return
            }
            if (node is Element && node in endAncestors) {
                for (child in node.childNodes()) walk(child)
            } else {
                chunks.add(node.outerHtml())
            }
        }

        for (child in body.childNodes()) {
            walk(child)
            if (stopped) break
        }
        if (chunks.isEmpty()) return null
        return "<html><body>${chunks.joinToString("\n")}</body></html>"
    }

    fun resolveSandboxedFile(
        reference: String,
        relativeTo: File,
        root: File,
        percentEncoded: Boolean = true,
        allowRoot: Boolean = false
    ): File {
        val rawPath = if (percentEncoded) {
            val withoutFragment = reference.substringBefore('#')
            val withoutQuery = withoutFragment.substringBefore('?')
            if (withoutQuery.startsWith("//")) {
                throw EpubParseException("非法压缩包链接：$reference")
            }
            val colonIdx = withoutQuery.indexOf(':')
            if (colonIdx >= 0 && !withoutQuery.substring(0, colonIdx).contains('/')) {
                throw EpubParseException("非法压缩包链接：$reference")
            }
            runCatching { URLDecoder.decode(withoutQuery.replace("+", "%2B"), StandardCharsets.UTF_8.name()) }
                .getOrDefault(withoutQuery)
        } else {
            reference
        }

        if (rawPath.startsWith("/") || rawPath.contains('\\') || rawPath.contains('\u0000')) {
            throw EpubParseException("非法压缩包路径：$reference")
        }

        val canonicalRoot = root.canonicalFile
        val resolved = File(relativeTo, rawPath).canonicalFile
        val rootPath = canonicalRoot.path
        val resolvedPath = resolved.path
        val insideRoot = resolvedPath.startsWith(rootPath + File.separator) || (allowRoot && resolvedPath == rootPath)
        if (!insideRoot) {
            throw EpubParseException("压缩包路径超出书籍目录：$reference")
        }
        return resolved
    }

    fun splitHrefFragment(href: String): Pair<String, String?> {
        val hashIdx = href.indexOf('#')
        if (hashIdx < 0) return href to null
        val path = href.substring(0, hashIdx)
        val rawFrag = href.substring(hashIdx + 1)
        val decoded = runCatching {
            URLDecoder.decode(rawFrag.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrDefault(rawFrag).trim()
        return path to decoded.ifEmpty { null }
    }

    fun encodeChapterUrl(filePath: String, startFragment: String?, endFragment: String?): String {
        if (startFragment.isNullOrEmpty()) return filePath
        val encStart = URLEncoder.encode(startFragment, StandardCharsets.UTF_8.name()).replace("+", "%20")
        return if (!endFragment.isNullOrEmpty()) {
            val encEnd = URLEncoder.encode(endFragment, StandardCharsets.UTF_8.name()).replace("+", "%20")
            "$filePath$FRAGMENT_MARKER$encStart&end=$encEnd"
        } else {
            "$filePath$FRAGMENT_MARKER$encStart"
        }
    }

    fun parseChapterUrl(chapterUrl: String): ParsedChapterUrl {
        val idx = chapterUrl.indexOf(FRAGMENT_MARKER)
        if (idx < 0) return ParsedChapterUrl(chapterUrl, null, null)
        val filePath = chapterUrl.substring(0, idx)
        val payload = chapterUrl.substring(idx + FRAGMENT_MARKER.length)
        val parts = payload.split("&end=", limit = 2)
        val start = parts.firstOrNull()?.let {
            runCatching { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }.getOrDefault(it)
        }?.ifEmpty { null }
        val end = parts.getOrNull(1)?.let {
            runCatching { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }.getOrDefault(it)
        }?.ifEmpty { null }
        return ParsedChapterUrl(filePath, start, end)
    }

    private fun nestingDepth(link: Element, nav: Element): Int {
        var depth = 0
        var cur = link.parent()
        while (cur != null && cur !== nav) {
            val tag = cur.tagName().lowercase()
            if (tag == "ol" || tag == "ul") depth++
            cur = cur.parent()
        }
        return maxOf(1, depth)
    }

    private fun extractHeadingTitle(file: File, bookTitle: String): String? {
        if (!file.isFile) return null
        val prefix = file.inputStream().use { input ->
            val buf = ByteArray(16_384)
            val n = input.read(buf)
            if (n <= 0) return null
            buf.copyOf(n)
        }
        val html = TxtEncodingSniffer.sniffAndDecode(prefix).text
        val doc = Jsoup.parse(html)
        val normalizedBookTitle = bookTitle.trim()

        fun validHeading(candidate: String?): String? {
            val raw = candidate?.trim() ?: return null
            if (raw.isEmpty() || raw.length > 80) return null
            if (raw.lowercase() in GENERIC_PLACEHOLDERS) return null
            if (normalizedBookTitle.isNotEmpty() && raw == normalizedBookTitle) return null
            return raw
        }

        validHeading(doc.select("h1, h2, h3, h4").first()?.text())?.let { return it }
        validHeading(doc.select("[class*=title], [class*=head], [class*=chap]").first()?.text())?.let { return it }
        for (p in doc.select("p").take(4)) {
            val text = validHeading(p.text()) ?: continue
            if (text.length <= 48 && TxtChapterScanner.defaultHeadingPattern.matcher(text).find()) {
                return text
            }
        }
        return validHeading(doc.title())
    }

    private fun collapseWhitespace(input: String): String {
        val sb = StringBuilder(input.length)
        var pendingSpace = false
        for (ch in input) {
            if (ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n' || ch == '\u00A0') {
                if (sb.isNotEmpty()) pendingSpace = true
            } else {
                if (pendingSpace) {
                    sb.append(' ')
                    pendingSpace = false
                }
                sb.append(ch)
            }
        }
        return sb.toString().trim()
    }

    // MARK: - Secure SAX XML Parsers (XXE disabled)

    private fun secureSaxParserFactory(): SAXParserFactory {
        val factory = SAXParserFactory.newInstance()
        factory.isNamespaceAware = false
        runCatching { factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        return factory
    }

    private fun parseContainerOpfPath(xmlBytes: ByteArray): String {
        var opfPath: String? = null
        val handler = object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
                if (qName.lowercase().endsWith("rootfile")) {
                    val path = attributes.getValue("full-path")
                    if (!path.isNullOrBlank()) opfPath = path
                }
            }
        }
        secureSaxParserFactory().newSAXParser().parse(ByteArrayInputStream(xmlBytes), handler)
        return opfPath ?: throw EpubParseException("container.xml 中未找到 rootfile")
    }

    private data class OpfManifestItem(
        val id: String,
        val href: String,
        val mediaType: String,
        val properties: String?
    )

    private class OpfPackage {
        var title: String = ""
        var author: String = ""
        var description: String = ""
        var coverItemId: String? = null
        var spineTocId: String? = null
        val manifest = LinkedHashMap<String, OpfManifestItem>()
        val spineIdRefs = ArrayList<String>()
    }

    private fun parseOpfPackage(xmlBytes: ByteArray): OpfPackage {
        val pkg = OpfPackage()
        val textBuf = StringBuilder()
        val handler = object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
                val local = qName.substringAfterLast(':').lowercase()
                textBuf.setLength(0)
                when (local) {
                    "meta" -> {
                        if (attributes.getValue("name")?.equals("cover", ignoreCase = true) == true) {
                            attributes.getValue("content")?.let { pkg.coverItemId = it }
                        }
                    }
                    "item" -> {
                        val id = attributes.getValue("id")
                        val href = attributes.getValue("href")
                        if (!id.isNullOrEmpty() && !href.isNullOrEmpty()) {
                            pkg.manifest[id] = OpfManifestItem(
                                id = id,
                                href = href,
                                mediaType = attributes.getValue("media-type").orEmpty(),
                                properties = attributes.getValue("properties")
                            )
                        }
                    }
                    "spine" -> pkg.spineTocId = attributes.getValue("toc")
                    "itemref" -> {
                        val idref = attributes.getValue("idref")
                        val linear = attributes.getValue("linear")
                        if (!idref.isNullOrEmpty() && !linear.equals("no", ignoreCase = true)) {
                            pkg.spineIdRefs.add(idref)
                        }
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                textBuf.append(ch, start, length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                val local = qName.substringAfterLast(':').lowercase()
                val trimmed = textBuf.toString().trim()
                if (trimmed.isNotEmpty()) {
                    when (local) {
                        "title" -> if (pkg.title.isEmpty()) pkg.title = trimmed
                        "creator" -> if (pkg.author.isEmpty()) pkg.author = trimmed
                        "description" -> if (pkg.description.isEmpty()) pkg.description = trimmed
                    }
                }
                textBuf.setLength(0)
            }
        }
        try {
            secureSaxParserFactory().newSAXParser().parse(ByteArrayInputStream(xmlBytes), handler)
        } catch (t: Throwable) {
            throw EpubParseException("OPF XML 语法无效：${t.message}", t)
        }
        return pkg
    }

    private data class NcxEntry(val src: String, val label: String, val depth: Int)

    private fun parseNcx(xmlBytes: ByteArray): List<NcxEntry> {
        val entries = ArrayList<NcxEntry>()
        var navPointDepth = 0
        var inNavLabel = false
        var inText = false
        val labelBuf = StringBuilder()

        val handler = object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
                val local = qName.substringAfterLast(':').lowercase()
                when {
                    local == "navpoint" -> {
                        navPointDepth++
                        labelBuf.setLength(0)
                    }
                    local == "navlabel" -> {
                        inNavLabel = true
                        labelBuf.setLength(0)
                    }
                    local == "text" && inNavLabel -> inText = true
                    local == "content" -> {
                        val src = attributes.getValue("src")
                        val label = labelBuf.toString().trim()
                        if (!src.isNullOrBlank() && label.isNotEmpty()) {
                            entries.add(NcxEntry(src, label, maxOf(1, navPointDepth)))
                        }
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inText) labelBuf.append(ch, start, length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                val local = qName.substringAfterLast(':').lowercase()
                when (local) {
                    "text" -> inText = false
                    "navlabel" -> inNavLabel = false
                    "navpoint" -> navPointDepth = (navPointDepth - 1).coerceAtLeast(0)
                }
            }
        }
        // NCX files frequently include a DOCTYPE declaration (`<!DOCTYPE ncx ...>`); allow DOCTYPE safely
        // while still disabling external entity resolution.
        runCatching {
            val factory = SAXParserFactory.newInstance()
            factory.isNamespaceAware = false
            runCatching { factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            factory.newSAXParser().parse(ByteArrayInputStream(xmlBytes), handler)
        }
        return entries
    }
}
