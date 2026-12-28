package com.novelreader.app.core.reader

import com.novelreader.app.core.model.ReplaceRuleSnapshot
import com.novelreader.app.core.model.ReplaceRuleEngine
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// MARK: - 1. Non-Sequential Jump-Back History Stack (commit 2fc166f)

data class ReaderJumpOrigin(
    val chapterIndex: Int,
    val charOffset: Int,
    val chapterTitle: String,
    val reason: String = ""
)

class ReaderJumpHistoryStack(
    private val maxDepth: Int = 16
) {
    private val stack = ArrayDeque<ReaderJumpOrigin>()

    val depth: Int get() = stack.size
    val isEmpty: Boolean get() = stack.isEmpty()
    val latest: ReaderJumpOrigin? get() = stack.lastOrNull()

    fun push(origin: ReaderJumpOrigin) {
        val top = stack.lastOrNull()
        if (top != null && top.chapterIndex == origin.chapterIndex && kotlin.math.abs(top.charOffset - origin.charOffset) <= 12) {
            return
        }
        if (stack.size >= maxDepth) {
            stack.removeFirst()
        }
        stack.addLast(origin)
    }

    fun pop(): ReaderJumpOrigin? = stack.removeLastOrNull()

    fun clear() {
        stack.clear()
    }

    fun snapshot(): List<ReaderJumpOrigin> = stack.toList()
}

// MARK: - 2. Paragraph-Fingerprint Source-Switch Alignment (commit 1a8b052)

/**
 * Pure character-bigram paragraph aligner preserving exact reading sentence/paragraph position
 * across book source switches or failover replacements even when chapter splits differ.
 */
object ParagraphFingerprintMatcher {

    fun extractAnchorSnippet(
        text: String,
        aroundCharOffset: Int,
        maxChars: Int = 90
    ): String {
        if (text.isEmpty()) return ""
        val clamped = aroundCharOffset.coerceIn(0, text.length)
        val lineStart = if (clamped == 0) 0 else (text.lastIndexOf('\n', startIndex = clamped - 1) + 1)
        val rawEnd = text.indexOf('\n', startIndex = clamped)
        val lineEnd = if (rawEnd < 0) text.length else rawEnd
        val line = text.substring(lineStart, lineEnd).trim()
        if (line.length >= 12) {
            return line.take(maxChars)
        }
        val forwardEnd = (clamped + maxChars).coerceAtMost(text.length)
        return text.substring(clamped, forwardEnd)
            .replace('\n', ' ')
            .trim()
            .take(maxChars)
    }

    fun characterBigrams(raw: String): Set<String> {
        val filtered = buildString(raw.length) {
            for (ch in raw.lowercase()) {
                if (ch.isLetterOrDigit() || ch.code in 0x4E00..0x9FFF) {
                    append(ch)
                }
            }
        }
        if (filtered.length < 2) return emptySet()
        val bigrams = HashSet<String>(filtered.length)
        for (i in 0 until filtered.length - 1) {
            bigrams.add(filtered.substring(i, i + 2))
        }
        return bigrams
    }

    fun similarity(lhs: Set<String>, rhs: Set<String>): Double {
        if (lhs.isEmpty() || rhs.isEmpty()) return 0.0
        var intersection = 0
        val smaller = if (lhs.size <= rhs.size) lhs else rhs
        val larger = if (lhs.size <= rhs.size) rhs else lhs
        for (item in smaller) {
            if (item in larger) intersection++
        }
        if (intersection == 0) return 0.0
        val union = lhs.size + rhs.size - intersection
        val jaccard = intersection.toDouble() / maxOf(1, union).toDouble()
        val overlap = intersection.toDouble() / maxOf(1, smaller.size).toDouble()
        return 0.6 * overlap + 0.4 * jaccard
    }

    fun bestCharOffset(
        anchorSnippet: String,
        candidateText: String,
        minScore: Double = 0.32
    ): Int? {
        val anchorBigrams = characterBigrams(anchorSnippet)
        if (anchorBigrams.size < 4 || candidateText.isEmpty()) return null

        var bestScore = 0.0
        var bestOffset: Int? = null
        var cursor = 0
        val total = candidateText.length

        while (cursor < total) {
            val nl = candidateText.indexOf('\n', startIndex = cursor)
            val end = if (nl < 0) total else nl
            val len = end - cursor
            if (len >= 8) {
                val line = candidateText.substring(cursor, end)
                val score = similarity(anchorBigrams, characterBigrams(line))
                if (score > bestScore) {
                    bestScore = score
                    bestOffset = cursor
                }
            }
            if (nl < 0) break
            cursor = nl + 1
        }
        return if (bestScore >= minScore) bestOffset else null
    }
}

// MARK: - 3. 1-Tap Purified TXT-to-EPUB Converter (commit deabcc1)

data class EpubExportChapter(
    val index: Int,
    val title: String,
    val content: String
)

/**
 * Pure-Kotlin EPUB 3.0 + NCX builder converting purified TXT (or MOBI/online) chapters into a
 * valid, standards-compliant `.epub` ZIP archive readable by [LocalEpubParser] and external readers.
 */
object TxtToEpubConverter {

    fun buildEpubBytes(
        title: String,
        author: String = "未知作者",
        intro: String = "",
        chapters: List<EpubExportChapter>,
        replaceRules: List<ReplaceRuleSnapshot> = emptyList(),
        coverJpegBytes: ByteArray? = null
    ): ByteArray {
        val safeTitle = title.trim().ifEmpty { "未命名电子书" }
        val safeAuthor = author.trim().ifEmpty { "未知作者" }
        val bookUid = "urn:uuid:${UUID.randomUUID()}"
        val purifiedChapters = chapters.mapIndexed { idx, ch ->
            val cleanedBody = if (replaceRules.isNotEmpty()) {
                ReplaceRuleEngine.apply(replaceRules, ch.content, safeTitle)
            } else {
                ch.content
            }
            EpubExportChapter(
                index = idx,
                title = ch.title.trim().ifEmpty { "第 ${idx + 1} 章" },
                content = cleanedBody
            )
        }.ifEmpty {
            listOf(EpubExportChapter(0, safeTitle, ""))
        }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            // 1. Uncompressed `mimetype` MUST be the first entry in EPUB
            val mimeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimeBytes.size.toLong()
                compressedSize = mimeBytes.size.toLong()
                crc = CRC32().apply { update(mimeBytes) }.value
            }
            zos.putNextEntry(mimeEntry)
            zos.write(mimeBytes)
            zos.closeEntry()

            // 2. META-INF/container.xml
            writeUtf8Entry(
                zos,
                "META-INF/container.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>
                """.trimIndent()
            )

            // 3. Optional cover image
            val hasCover = coverJpegBytes != null && coverJpegBytes.isNotEmpty()
            if (hasCover) {
                zos.putNextEntry(ZipEntry("OEBPS/cover.jpg"))
                zos.write(coverJpegBytes)
                zos.closeEntry()
            }

            // 4. Chapters XHTML
            purifiedChapters.forEachIndexed { idx, ch ->
                val filename = "ch_${idx + 1}.xhtml"
                val paragraphsXml = ch.content
                    .replace("\r\n", "\n")
                    .lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString("\n") { "    <p>${escapeXml(it)}</p>" }
                val xhtml = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <!DOCTYPE html>
                    <html xmlns="http://www.w3.org/1999/xhtml" xml:lang="zh-CN">
                    <head>
                      <meta charset="utf-8"/>
                      <title>${escapeXml(ch.title)}</title>
                    </head>
                    <body>
                      <h1>${escapeXml(ch.title)}</h1>
                    $paragraphsXml
                    </body>
                    </html>
                """.trimIndent()
                writeUtf8Entry(zos, "OEBPS/$filename", xhtml)
            }

            // 5. OEBPS/nav.xhtml (EPUB 3 navigation)
            val navItems = purifiedChapters.mapIndexed { idx, ch ->
                """      <li><a href="ch_${idx + 1}.xhtml">${escapeXml(ch.title)}</a></li>"""
            }.joinToString("\n")
            writeUtf8Entry(
                zos,
                "OEBPS/nav.xhtml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE html>
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="zh-CN">
                <head><meta charset="utf-8"/><title>目录</title></head>
                <body>
                  <nav epub:type="toc" id="toc">
                    <h1>目录</h1>
                    <ol>
                $navItems
                    </ol>
                  </nav>
                </body>
                </html>
                """.trimIndent()
            )

            // 6. OEBPS/toc.ncx (EPUB 2 fallback)
            val navPoints = purifiedChapters.mapIndexed { idx, ch ->
                """
                    <navPoint id="navPoint-${idx + 1}" playOrder="${idx + 1}">
                      <navLabel><text>${escapeXml(ch.title)}</text></navLabel>
                      <content src="ch_${idx + 1}.xhtml"/>
                    </navPoint>
                """.trimIndent()
            }.joinToString("\n")
            writeUtf8Entry(
                zos,
                "OEBPS/toc.ncx",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                  <head><meta name="dtb:uid" content="$bookUid"/></head>
                  <docTitle><text>${escapeXml(safeTitle)}</text></docTitle>
                  <navMap>
                $navPoints
                  </navMap>
                </ncx>
                """.trimIndent()
            )

            // 7. OEBPS/content.opf
            val manifestItems = buildString {
                appendLine("""    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""")
                appendLine("""    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>""")
                if (hasCover) {
                    appendLine("""    <item id="cover-image" href="cover.jpg" media-type="image/jpeg" properties="cover-image"/>""")
                }
                purifiedChapters.forEachIndexed { idx, _ ->
                    appendLine("""    <item id="ch_${idx + 1}" href="ch_${idx + 1}.xhtml" media-type="application/xhtml+xml"/>""")
                }
            }.trimEnd()
            val spineItems = purifiedChapters.indices.joinToString("\n") { idx ->
                """    <itemref idref="ch_${idx + 1}"/>"""
            }
            val descTag = if (intro.isNotBlank()) "\n    <dc:description>${escapeXml(intro)}</dc:description>" else ""
            val coverMeta = if (hasCover) "\n    <meta name=\"cover\" content=\"cover-image\"/>" else ""
            writeUtf8Entry(
                zos,
                "OEBPS/content.opf",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="bookid">$bookUid</dc:identifier>
                    <dc:title>${escapeXml(safeTitle)}</dc:title>
                    <dc:creator>${escapeXml(safeAuthor)}</dc:creator>
                    <dc:language>zh-CN</dc:language>$descTag$coverMeta
                  </metadata>
                  <manifest>
                $manifestItems
                  </manifest>
                  <spine toc="ncx">
                $spineItems
                  </spine>
                </package>
                """.trimIndent()
            )
        }
        return baos.toByteArray()
    }

    fun convertToFile(
        outputFile: File,
        title: String,
        author: String = "未知作者",
        intro: String = "",
        chapters: List<EpubExportChapter>,
        replaceRules: List<ReplaceRuleSnapshot> = emptyList(),
        coverJpegBytes: ByteArray? = null
    ): File {
        outputFile.parentFile?.mkdirs()
        outputFile.writeBytes(buildEpubBytes(title, author, intro, chapters, replaceRules, coverJpegBytes))
        return outputFile
    }

    private fun writeUtf8Entry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.trimStart().toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun escapeXml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }
}

// MARK: - 4. TXT Live 2KB Encoding Preview & Manual Chapter Merge/Split Editor (commit 36e01b3)

data class EditableTxtChapter(
    val index: Int,
    val title: String,
    val content: String
)

data class TxtEncodingPreview(
    val charsetName: String,
    val previewText: String,
    val replacementCharCount: Int
)

object TxtManualChapterEditor {

    val SUPPORTED_ENCODINGS: List<String> = listOf("UTF-8", "GB18030", "Big5", "UTF-16LE", "UTF-16BE")

    fun previewEncoding(
        rawBytes: ByteArray,
        charsetName: String,
        maxBytes: Int = 2048
    ): TxtEncodingPreview {
        val slice = if (rawBytes.size > maxBytes) rawBytes.copyOf(maxBytes) else rawBytes
        val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
        val decoded = String(slice, charset).replace("\uFEFF", "")
        val badChars = decoded.count { it == '\uFFFD' }
        return TxtEncodingPreview(
            charsetName = charset.name(),
            previewText = decoded,
            replacementCharCount = badChars
        )
    }

    fun mergeWithPrevious(chapters: List<EditableTxtChapter>, targetIndex: Int): List<EditableTxtChapter> {
        if (targetIndex !in 1 until chapters.size) return chapters
        val prev = chapters[targetIndex - 1]
        val curr = chapters[targetIndex]
        val mergedBody = buildString {
            append(prev.content.trimEnd())
            if (prev.content.isNotBlank() && curr.content.isNotBlank()) append("\n\n")
            append(curr.content.trimStart())
        }
        val out = ArrayList<EditableTxtChapter>(chapters.size - 1)
        chapters.forEachIndexed { idx, ch ->
            when {
                idx == targetIndex - 1 -> out.add(ch.copy(content = mergedBody))
                idx == targetIndex -> Unit
                else -> out.add(ch)
            }
        }
        return out.mapIndexed { idx, ch -> ch.copy(index = idx) }
    }

    fun splitChapterAtOffset(
        chapters: List<EditableTxtChapter>,
        targetIndex: Int,
        splitCharOffset: Int,
        newChapterTitle: String
    ): List<EditableTxtChapter> {
        if (targetIndex !in chapters.indices) return chapters
        val ch = chapters[targetIndex]
        if (splitCharOffset !in 1 until ch.content.length) return chapters
        val partA = ch.content.substring(0, splitCharOffset).trimEnd()
        val partB = ch.content.substring(splitCharOffset).trimStart()
        if (partA.isEmpty() || partB.isEmpty()) return chapters

        val out = ArrayList<EditableTxtChapter>(chapters.size + 1)
        chapters.forEachIndexed { idx, item ->
            if (idx == targetIndex) {
                out.add(item.copy(content = partA))
                out.add(
                    EditableTxtChapter(
                        index = idx + 1,
                        title = newChapterTitle.trim().ifEmpty { "第 ${idx + 2} 章" },
                        content = partB
                    )
                )
            } else {
                out.add(item)
            }
        }
        return out.mapIndexed { idx, item -> item.copy(index = idx) }
    }

    fun renameChapter(
        chapters: List<EditableTxtChapter>,
        targetIndex: Int,
        newTitle: String
    ): List<EditableTxtChapter> {
        val clean = newTitle.trim()
        if (targetIndex !in chapters.indices || clean.isEmpty()) return chapters
        return chapters.mapIndexed { idx, ch ->
            if (idx == targetIndex) ch.copy(title = clean) else ch
        }
    }
}

// MARK: - 5. Video Audio-Only State, Highlight Markers & Timed Danmaku (commit 711265a)

@Serializable
data class VideoHighlightMarker(
    val id: String = UUID.randomUUID().toString(),
    val bookId: String,
    val episodeIndex: Int,
    val timeSeconds: Double,
    val label: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class DramaDanmakuItem(
    val id: String = UUID.randomUUID().toString(),
    val seriesKey: String,
    val episodeIndex: Int,
    val timeSec: Double,
    val text: String,
    val colorHex: String = "#FFFFFF",
    val authorName: String = "书友",
    val isLocalOnly: Boolean = true
)

data class ActiveDramaDanmakuTrack(
    val item: DramaDanmakuItem,
    /** Linear travel progress in `[0, 1]` from right edge to left edge. */
    val progress: Double,
    /** Deterministic horizontal lane index `0 until laneCount`. */
    val lane: Int
)

data class VideoAudioOnlyState(
    val audioOnlyEnabled: Boolean = false,
    val danmakuEnabled: Boolean = false,
    val danmakuOpacity: Float = 0.88f
)

object VideoAudioOnlyAndDanmaku {

    val QUICK_MARKER_PRESETS: List<String> = listOf("名场面", "高能反转", "神台词", "伏笔", "名曲BGM")

    fun seriesKey(title: String): String {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return "drama"
        return trimmed
            .split(Regex("""\s+"""))
            .filter { it.isNotEmpty() }
            .joinToString("-")
            .lowercase()
            .take(80)
    }

    fun stableLane(id: String, laneCount: Int): Int {
        val count = maxOf(1, laneCount)
        val trailingDigits = id.takeLastWhile { it in '0'..'9' }
        if (trailingDigits.isNotEmpty() && trailingDigits.length <= 9) {
            val parsed = trailingDigits.toIntOrNull()
            if (parsed != null && parsed > 0) return (parsed - 1) % count
        }
        var hash = 1469598103934665603UL
        for (byte in id.toByteArray(Charsets.UTF_8)) {
            hash = hash xor byte.toUByte().toULong()
            hash *= 1099511628211UL
        }
        return (hash % count.toULong()).toInt()
    }

    /**
     * Computes currently visible danmaku tracks at [currentTimeSeconds] across a [windowDurationSeconds] travel window.
     */
    fun activeDanmakuTracks(
        items: List<DramaDanmakuItem>,
        currentTimeSeconds: Double,
        windowDurationSeconds: Double = 6.5,
        laneCount: Int = 4
    ): List<ActiveDramaDanmakuTrack> {
        if (!currentTimeSeconds.isFinite() || windowDurationSeconds <= 0.5 || laneCount <= 0 || items.isEmpty()) {
            return emptyList()
        }
        val ordered = if (items.zipWithNext().all { (a, b) -> a.timeSec <= b.timeSec }) {
            items
        } else {
            items.sortedBy { it.timeSec }
        }
        val minStart = currentTimeSeconds - windowDurationSeconds
        val active = ArrayList<ActiveDramaDanmakuTrack>()
        for (item in ordered) {
            if (item.timeSec > currentTimeSeconds) break
            if (item.timeSec < minStart) continue
            val elapsed = currentTimeSeconds - item.timeSec
            val progress = (elapsed / windowDurationSeconds).coerceIn(0.0, 1.0)
            active.add(
                ActiveDramaDanmakuTrack(
                    item = item,
                    progress = progress,
                    lane = stableLane(item.id, laneCount)
                )
            )
        }
        return active
    }
}
