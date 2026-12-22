package com.novelreader.app.core.sync

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookmarkEntity
import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.model.ReaderNoteEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Value-type snapshot of a reader highlight/note or bookmark for deterministic Markdown & Obsidian export,
 * aligned with iOS `NotesExportService.swift` and `ObsidianNotesExportService.swift`.
 */
data class NotesExportEntry(
    val id: String,
    val bookId: String,
    val bookTitle: String,
    val author: String = "",
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val paragraphIndex: Int = 0,
    val excerpt: String = "",
    val note: String = "",
    val highlightColorHex: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val isBookmark: Boolean = false
) {
    val highlightColorLabel: String?
        get() = HighlightInkColor.fromHex(highlightColorHex)?.displayName
}

data class ObsidianExportOptions(
    val includeYamlFrontmatter: Boolean = true,
    val useCalloutBlocks: Boolean = true,
    val tagPrefix: String = "reading/guanye",
    val extraTags: List<String> = listOf("reading-notes"),
    val statusLabel: String? = null,
    val progressPercent: Int? = null
)

/**
 * Portable vocabulary item bridging iOS `VocabularyEntry` (`translation`, `isMastered`)
 * and Android `VocabularyEntity` (`phonetic`, `definition`, `masteryLevel`).
 */
@Serializable
data class VocabularyExportItem(
    val id: String = UUID.randomUUID().toString(),
    val word: String,
    val phonetic: String = "",
    val definition: String = "",
    val translation: String = definition,
    val contextSentence: String = "",
    val bookTitle: String = "",
    val chapterTitle: String = "",
    val masteryLevel: Int = 0,
    val isMastered: Boolean = masteryLevel >= 2,
    val createdAt: String = Instant.now().toString()
) {
    val resolvedMeaning: String
        get() = definition.trim().ifEmpty { translation.trim() }

    val resolvedMastered: Boolean
        get() = isMastered || masteryLevel >= 2
}

/**
 * Deterministic exporter for book highlights, notes, bookmarks (Markdown / Obsidian Markdown / Vault ZIP)
 * and Vocabulary Books (JSON / RFC-4180 CSV / Markdown study sheet).
 */
object NotesAndVocabularyExporter {

    private val dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC)
    private val dateOnlyFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC)

    fun makeEntries(
        notes: List<ReaderNoteEntity>,
        booksById: Map<String, BookEntity> = emptyMap(),
        bookmarks: List<BookmarkEntity> = emptyList()
    ): List<NotesExportEntry> {
        val fromNotes = notes.map { note ->
            val book = booksById[note.bookId]
            val resolvedTitle = note.bookTitle.trim().ifEmpty { book?.title ?: "未命名书籍" }
            NotesExportEntry(
                id = note.id,
                bookId = note.bookId,
                bookTitle = resolvedTitle,
                author = book?.author.orEmpty(),
                chapterIndex = note.chapterIndex,
                chapterTitle = note.chapterTitle.trim(),
                paragraphIndex = note.paragraphIndex,
                excerpt = note.paragraphExcerpt.trim(),
                note = note.content.trim(),
                highlightColorHex = note.highlightColorHex.trim(),
                createdAtMs = note.createdAt,
                isBookmark = false
            )
        }
        val fromBookmarks = bookmarks.map { bm ->
            val book = booksById[bm.bookId]
            NotesExportEntry(
                id = bm.id,
                bookId = bm.bookId,
                bookTitle = book?.title ?: "未命名书籍",
                author = book?.author.orEmpty(),
                chapterIndex = bm.chapterIndex,
                chapterTitle = bm.chapterTitle.trim(),
                paragraphIndex = bm.charOffset,
                excerpt = bm.excerpt.trim(),
                note = bm.note.trim(),
                highlightColorHex = "",
                createdAtMs = bm.createdAt,
                isBookmark = true
            )
        }
        return fromNotes + fromBookmarks
    }

    /**
     * Renders clean standard Markdown grouped by book and chapter in reading order.
     */
    fun renderMarkdown(
        entries: List<NotesExportEntry>,
        generatedAtMs: Long = System.currentTimeMillis()
    ): String {
        if (entries.isEmpty()) return ""
        val grouped = entries.groupBy { it.bookTitle }
        val sortedTitles = grouped.keys.sorted()
        val exportedStamp = formatDateTime(generatedAtMs)

        val lines = mutableListOf<String>()
        lines += if (sortedTitles.size == 1) "# 《${sortedTitles[0]}》读书笔记" else "# 观页书房摘录与批注"
        lines += ""
        lines += "> 共 ${entries.size} 条摘录、书签与批注 · 导出于 $exportedStamp"
        lines += ""

        for (bookTitle in sortedTitles) {
            val bookEntries = sortInReadingOrder(grouped.getValue(bookTitle))
            val author = bookEntries.firstOrNull { it.author.isNotBlank() }?.author.orEmpty()
            if (sortedTitles.size > 1) {
                lines += if (author.isEmpty()) "## 《$bookTitle》" else "## 《$bookTitle》 · $author"
                lines += ""
            } else if (author.isNotEmpty()) {
                lines += "作者：$author"
                lines += ""
            }

            var lastChapter: String? = null
            for (entry in bookEntries) {
                val chapterHeading = entry.chapterTitle.ifEmpty { "第 ${maxOf(1, entry.chapterIndex + 1)} 章" }
                if (chapterHeading != lastChapter) {
                    lines += "### $chapterHeading"
                    lines += ""
                    lastChapter = chapterHeading
                }
                val metaParts = buildList {
                    if (entry.isBookmark) add("【书签】")
                    entry.highlightColorLabel?.let { add("【$it】") }
                    add(formatDateTime(entry.createdAtMs))
                }
                lines += "*${metaParts.joinToString(" · ")}*"
                if (entry.excerpt.isNotEmpty()) {
                    lines += prefixLines(entry.excerpt, "> ")
                }
                if (entry.note.isNotEmpty()) {
                    lines += ""
                    lines += "- **批注**：${entry.note.replace("\r\n", "\n").replace("\n", " ")}"
                }
                lines += ""
            }
        }
        return lines.joinToString("\n").trimEnd() + "\n"
    }

    /**
     * Renders Obsidian-ready Markdown with safe YAML frontmatter (`title`, `author`, `tags`, `updated`)
     * and Obsidian callout blocks (`> [!quote]` and `> [!note]`).
     */
    fun renderObsidianMarkdown(
        entries: List<NotesExportEntry>,
        options: ObsidianExportOptions = ObsidianExportOptions(),
        vocabulary: List<VocabularyExportItem> = emptyList(),
        generatedAtMs: Long = System.currentTimeMillis()
    ): String {
        if (entries.isEmpty() && vocabulary.isEmpty()) return ""
        val grouped = entries.groupBy { it.bookTitle }
        val sortedTitles = grouped.keys.sorted()
        val singleTitle = sortedTitles.singleOrNull()
        val singleAuthor = singleTitle?.let { t ->
            grouped[t].orEmpty().firstOrNull { it.author.isNotBlank() }?.author.orEmpty()
        }.orEmpty()
        val dateOnly = formatDateOnly(generatedAtMs)

        val lines = mutableListOf<String>()

        if (options.includeYamlFrontmatter) {
            val docTitle = if (singleTitle != null) "$singleTitle · 读书笔记" else "观页书房读书笔记"
            val tags = buildList {
                val cleanPrefix = options.tagPrefix.trim().trimStart('#')
                if (cleanPrefix.isNotEmpty()) add(cleanPrefix)
                options.extraTags.map { it.trim().trimStart('#') }.filter { it.isNotEmpty() }.forEach { add(it) }
            }.distinct()

            lines += "---"
            lines += "title: \"${escapeYaml(docTitle)}\""
            lines += "author: \"${escapeYaml(singleAuthor.ifEmpty { "佚名" })}\""
            options.statusLabel?.takeIf { it.isNotBlank() }?.let {
                lines += "status: \"${escapeYaml(it)}\""
            }
            options.progressPercent?.let {
                lines += "progress: ${it.coerceIn(0, 100)}%"
            }
            lines += "updated: \"$dateOnly\""
            lines += "source: \"观页 Guanye\""
            lines += "notes_count: ${entries.size}"
            if (tags.isNotEmpty()) {
                lines += "tags:"
                for (tag in tags) {
                    lines += "  - \"${escapeYaml(tag)}\""
                }
            }
            lines += "---"
            lines += ""
        }

        lines += if (singleTitle != null) "# 《$singleTitle》读书笔记" else "# 观页书房摘录与批注"
        lines += ""

        for (bookTitle in sortedTitles) {
            val bookEntries = sortInReadingOrder(grouped.getValue(bookTitle))
            val author = bookEntries.firstOrNull { it.author.isNotBlank() }?.author.orEmpty()
            if (sortedTitles.size > 1) {
                lines += if (author.isEmpty()) "## 《$bookTitle》" else "## 《$bookTitle》 · $author"
                lines += ""
            } else if (author.isNotEmpty()) {
                lines += "> 作者：$author · 共 ${bookEntries.size} 条摘录与批注"
                lines += ""
            }

            var lastChapter: String? = null
            for (entry in bookEntries) {
                val chapterHeading = entry.chapterTitle.ifEmpty { "第 ${maxOf(1, entry.chapterIndex + 1)} 章" }
                if (chapterHeading != lastChapter) {
                    lines += "### $chapterHeading"
                    lines += ""
                    lastChapter = chapterHeading
                }

                val metaParts = buildList {
                    if (entry.isBookmark) add("书签")
                    entry.highlightColorLabel?.let { add(it) }
                    add(formatDateTime(entry.createdAtMs))
                }
                val metaLabel = metaParts.joinToString(" · ")

                if (entry.excerpt.isNotEmpty()) {
                    if (options.useCalloutBlocks) {
                        lines += "> [!quote] $metaLabel"
                        lines += prefixLines(entry.excerpt, "> ")
                    } else {
                        lines += "*$metaLabel*"
                        lines += prefixLines(entry.excerpt, "> ")
                    }
                    lines += ""
                }
                if (entry.note.isNotEmpty()) {
                    if (options.useCalloutBlocks) {
                        val header = if (entry.excerpt.isEmpty()) "批注 · $metaLabel" else "批注"
                        lines += "> [!note] $header"
                        lines += prefixLines(entry.note, "> ")
                    } else {
                        if (entry.excerpt.isEmpty()) lines += "*$metaLabel*"
                        lines += "- **批注**：${entry.note}"
                    }
                    lines += ""
                }
            }
        }

        if (vocabulary.isNotEmpty()) {
            lines += "## 生词本（${vocabulary.size}）"
            lines += ""
            for (item in vocabulary) {
                val box = if (item.resolvedMastered) "[x]" else "[ ]"
                val phoneticPart = item.phonetic.trim().takeIf { it.isNotEmpty() }?.let { " `/$it/`" }.orEmpty()
                val meaning = item.resolvedMeaning.ifEmpty { "待补充释义" }
                lines += "- $box **${item.word}**$phoneticPart — $meaning"
                if (item.contextSentence.isNotBlank()) {
                    lines += prefixLines(item.contextSentence.trim(), "  > ")
                }
            }
            lines += ""
        }

        return lines.joinToString("\n").trimEnd() + "\n"
    }

    /**
     * Packages multi-book Obsidian Markdown files into a Vault-ready ZIP (`GuanyeNotes/<book>.md`).
     */
    fun buildObsidianVaultZip(
        entries: List<NotesExportEntry>,
        options: ObsidianExportOptions = ObsidianExportOptions(),
        generatedAtMs: Long = System.currentTimeMillis()
    ): ByteArray {
        val grouped = entries.groupBy { it.bookId }
        val usedNames = HashSet<String>()
        return ByteArrayOutputStream().use { bos ->
            ZipOutputStream(bos).use { zos ->
                for ((bookId, bookEntries) in grouped.entries.sortedBy { it.value.firstOrNull()?.bookTitle.orEmpty() }) {
                    val title = bookEntries.firstOrNull()?.bookTitle ?: "未命名书籍"
                    var base = sanitizeFilename(title)
                    if (!usedNames.add(base.lowercase())) {
                        base = "$base-${bookId.take(4)}"
                        usedNames.add(base.lowercase())
                    }
                    val md = renderObsidianMarkdown(bookEntries, options = options, generatedAtMs = generatedAtMs)
                    zos.putNextEntry(ZipEntry("GuanyeNotes/$base.md"))
                    zos.write(md.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
            bos.toByteArray()
        }
    }

    // MARK: - Vocabulary Export / Import (JSON, RFC-4180 CSV, Markdown)

    fun exportVocabularyJson(items: List<VocabularyExportItem>): String =
        WebDAVBackupJson.encodeToString(ListSerializer(VocabularyExportItem.serializer()), items)

    fun importVocabularyJson(rawJson: String): List<VocabularyExportItem> =
        WebDAVBackupJson.decodeFromString(ListSerializer(VocabularyExportItem.serializer()), rawJson)

    fun exportVocabularyMarkdown(items: List<VocabularyExportItem>): String {
        val lines = mutableListOf("# 观页生词本", "")
        for (entry in items) {
            val status = if (entry.resolvedMastered) "[x]" else "[ ]"
            val phoneticPart = entry.phonetic.trim().takeIf { it.isNotEmpty() }?.let { " `/$it/`" }.orEmpty()
            val meaning = entry.resolvedMeaning.ifEmpty { "待补充释义" }
            lines += "- $status **${entry.word}**$phoneticPart — $meaning"
            if (entry.contextSentence.isNotBlank()) {
                lines += prefixLines(entry.contextSentence.trim(), "  > ")
            }
            if (entry.bookTitle.isNotBlank()) {
                val ch = entry.chapterTitle.trim().takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty()
                lines += "  *来源：《${entry.bookTitle.trim()}》$ch*"
            }
        }
        return lines.joinToString("\n")
    }

    /**
     * Exports vocabulary entries as strict RFC-4180 CSV (proper quoting & `""` escaping for commas, quotes, newlines).
     */
    fun exportVocabularyCsv(items: List<VocabularyExportItem>): String {
        val sb = StringBuilder()
        sb.append("word,phonetic,definition,contextSentence,bookTitle,chapterTitle,masteryLevel,isMastered,createdAt\r\n")
        for (item in items) {
            val cols = listOf(
                item.word,
                item.phonetic,
                item.resolvedMeaning,
                item.contextSentence,
                item.bookTitle,
                item.chapterTitle,
                item.masteryLevel.toString(),
                item.resolvedMastered.toString(),
                item.createdAt
            )
            sb.append(cols.joinToString(",") { escapeCsvField(it) })
            sb.append("\r\n")
        }
        return sb.toString()
    }

    /**
     * Parses RFC-4180 CSV produced by [exportVocabularyCsv] back into [VocabularyExportItem] rows.
     */
    fun importVocabularyCsv(csv: String): List<VocabularyExportItem> {
        val rows = parseCsvRows(csv)
        if (rows.size <= 1) return emptyList()
        val header = rows.first().map { it.trim().lowercase() }
        fun col(row: List<String>, name: String, fallbackIdx: Int): String {
            val idx = header.indexOf(name.lowercase()).takeIf { it >= 0 } ?: fallbackIdx
            return row.getOrNull(idx).orEmpty()
        }
        return rows.drop(1).mapNotNull { row ->
            val word = col(row, "word", 0).trim()
            if (word.isEmpty()) return@mapNotNull null
            val definition = col(row, "definition", 2)
            val masteryLevel = col(row, "masterylevel", 6).toIntOrNull() ?: 0
            val isMastered = col(row, "ismastered", 7).equals("true", ignoreCase = true) || masteryLevel >= 2
            val createdAt = col(row, "createdat", 8).ifBlank { Instant.now().toString() }
            VocabularyExportItem(
                word = word,
                phonetic = col(row, "phonetic", 1),
                definition = definition,
                translation = definition,
                contextSentence = col(row, "contextsentence", 3),
                bookTitle = col(row, "booktitle", 4),
                chapterTitle = col(row, "chaptertitle", 5),
                masteryLevel = masteryLevel,
                isMastered = isMastered,
                createdAt = createdAt
            )
        }
    }

    // MARK: - Escaping & Sanitization Helpers

    fun escapeYaml(text: String): String = text
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\r\n", " ")
        .replace("\r", " ")
        .replace("\n", " ")

    fun sanitizeFilename(raw: String, fallback: String = "观页读书笔记"): String {
        val cleaned = raw
            .replace(Regex("""[/\\:*?"<>|]"""), "-")
            .replace(Regex("""[\r\n\t]+"""), " ")
            .trim()
            .trim('.')
        return cleaned.ifEmpty { fallback }
    }

    fun escapeCsvField(field: String): String {
        val needsQuotes = field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (!needsQuotes) field else "\"${field.replace("\"", "\"\"")}\""
    }

    private fun parseCsvRows(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < input.length && input[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                    }
                    '\r' -> {
                        if (i + 1 < input.length && input[i + 1] == '\n') i += 1
                        currentRow += field.toString()
                        field.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) rows += currentRow.toList()
                        currentRow.clear()
                    }
                    '\n' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) rows += currentRow.toList()
                        currentRow.clear()
                    }
                    else -> field.append(ch)
                }
            }
            i += 1
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += field.toString()
            if (currentRow.any { it.isNotEmpty() }) rows += currentRow.toList()
        }
        return rows
    }

    private fun sortInReadingOrder(entries: List<NotesExportEntry>): List<NotesExportEntry> =
        entries.sortedWith(
            compareBy<NotesExportEntry>({ it.chapterIndex }, { it.paragraphIndex }, { it.createdAtMs })
        )

    private fun prefixLines(text: String, prefix: String): String =
        text.replace("\r\n", "\n")
            .replace("\r", "\n")
            .split('\n')
            .joinToString("\n") { "$prefix$it" }

    private fun formatDateTime(epochMs: Long): String =
        dateTimeFormatter.format(Instant.ofEpochMilli(epochMs))

    private fun formatDateOnly(epochMs: Long): String =
        dateOnlyFormatter.format(Instant.ofEpochMilli(epochMs))
}
