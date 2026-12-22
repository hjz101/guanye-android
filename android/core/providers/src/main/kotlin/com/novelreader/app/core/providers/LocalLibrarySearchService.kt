package com.novelreader.app.core.providers

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookmarkEntity
import com.novelreader.app.core.model.ChapterEntity
import com.novelreader.app.core.model.ReaderNoteEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

enum class LocalLibraryMatchKind(val displayName: String) {
    CONTENT("正文"),
    BOOKMARK("书签"),
    NOTE("笔记")
}

data class LocalLibrarySearchHit(
    val id: String,
    val bookId: String,
    val bookTitle: String,
    val matchKind: LocalLibraryMatchKind,
    val chapterIndex: Int,
    val chapterTitle: String,
    val charOffset: Int,
    val snippet: String,
    val highlightStart: Int,
    val highlightEnd: Int,
    val paragraphIndex: Int = 0
)

/**
 * Input bundle representing one local or cached book to scan during cross-book full-library search.
 */
data class LocalLibraryBookSearchSource(
    val book: BookEntity,
    val chapters: List<ChapterEntity>,
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val notes: List<ReaderNoteEntity> = emptyList(),
    /** Optional normalized UTF-8 (or GB18030) local TXT file indexed by [ChapterEntity.byteOffset]/[ChapterEntity.byteLength]. */
    val localTxtFile: File? = null
)

/**
 * Pure, bounded case-insensitive text matcher & snippet extractor matching iOS `LocalLibraryMatcher`.
 */
object LocalLibraryMatcher {
    const val MAX_HITS_PER_BOOK: Int = 20
    const val MAX_HITS_PER_CHAPTER: Int = 5
    const val SNIPPET_RADIUS: Int = 36

    fun findRanges(keyword: String, text: String, limit: Int): List<IntRange> {
        val needle = keyword.trim()
        if (needle.isEmpty() || text.isEmpty() || limit <= 0) return emptyList()
        val results = mutableListOf<IntRange>()
        var cursor = 0
        while (results.size < limit && cursor < text.length) {
            val found = text.indexOf(needle, startIndex = cursor, ignoreCase = true)
            if (found < 0) break
            val endExclusive = found + needle.length
            results.add(found until endExclusive)
            cursor = endExclusive
        }
        return results
    }

    fun extractSnippet(
        text: String,
        matchStart: Int,
        matchEndExclusive: Int,
        radius: Int = SNIPPET_RADIUS
    ): Pair<String, IntRange> {
        val safeStart = matchStart.coerceIn(0, text.length)
        val safeEnd = matchEndExclusive.coerceIn(safeStart, text.length)
        val lower = (safeStart - radius).coerceAtLeast(0)
        val upper = (safeEnd + radius).coerceAtMost(text.length)
        val prefix = if (lower > 0) "…" else ""
        val suffix = if (upper < text.length) "…" else ""
        val piece = text.substring(lower, upper).replace('\n', ' ').replace('\r', ' ')
        val hlStart = prefix.length + (safeStart - lower)
        val hlEnd = hlStart + (safeEnd - safeStart)
        return (prefix + piece + suffix) to (hlStart until hlEnd)
    }

    fun paragraphIndexForOffset(text: String, charOffset: Int): Int {
        if (charOffset <= 0 || text.isEmpty()) return 0
        val limit = charOffset.coerceAtMost(text.length)
        var newlines = 0
        for (i in 0 until limit) {
            if (text[i] == '\n') newlines++
        }
        return newlines
    }
}

/**
 * Cross-book full-library search across local TXT byte-indexed files, cached online chapters,
 * bookmarks, and reader notes with per-chapter / per-book / total budgets and coroutine cancellation.
 */
class LocalLibrarySearchService {

    suspend fun search(
        query: String,
        books: List<LocalLibraryBookSearchSource>,
        maxTotalResults: Int = 100,
        maxHitsPerBook: Int = LocalLibraryMatcher.MAX_HITS_PER_BOOK,
        maxHitsPerChapter: Int = LocalLibraryMatcher.MAX_HITS_PER_CHAPTER
    ): List<LocalLibrarySearchHit> = withContext(Dispatchers.IO) {
        val needle = query.trim()
        if (needle.isEmpty() || books.isEmpty() || maxTotalResults <= 0) return@withContext emptyList()

        val allHits = mutableListOf<LocalLibrarySearchHit>()
        val bookCap = maxHitsPerBook.coerceAtLeast(1)
        val chapterCap = maxHitsPerChapter.coerceAtLeast(1)

        for (source in books) {
            ensureActive()
            if (allHits.size >= maxTotalResults) break

            val bookHits = mutableListOf<LocalLibrarySearchHit>()
            val remainingForBook = { minOf(bookCap - bookHits.size, maxTotalResults - allHits.size - bookHits.size) }

            // 1. Reader notes (highest signal — personal highlights & annotations)
            for (note in source.notes) {
                ensureActive()
                if (remainingForBook() <= 0) break
                val searchable = buildString {
                    if (note.content.isNotBlank()) append(note.content)
                    if (note.paragraphExcerpt.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(note.paragraphExcerpt)
                    }
                }
                val match = LocalLibraryMatcher.findRanges(needle, searchable, limit = 1).firstOrNull() ?: continue
                val (snippet, hl) = LocalLibraryMatcher.extractSnippet(searchable, match.first, match.last + 1)
                bookHits.add(
                    LocalLibrarySearchHit(
                        id = "note-${source.book.id}-${note.id}",
                        bookId = source.book.id,
                        bookTitle = source.book.title,
                        matchKind = LocalLibraryMatchKind.NOTE,
                        chapterIndex = note.chapterIndex,
                        chapterTitle = note.chapterTitle.ifBlank { "第 ${note.chapterIndex + 1} 章" },
                        charOffset = 0,
                        snippet = snippet,
                        highlightStart = hl.first,
                        highlightEnd = hl.last + 1,
                        paragraphIndex = note.paragraphIndex.coerceAtLeast(0)
                    )
                )
            }

            // 2. Bookmarks (note + excerpt + chapter title)
            for (bookmark in source.bookmarks) {
                ensureActive()
                if (remainingForBook() <= 0) break
                val searchable = buildString {
                    if (bookmark.note.isNotBlank()) append(bookmark.note)
                    if (bookmark.excerpt.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(bookmark.excerpt)
                    }
                    if (isEmpty() && bookmark.chapterTitle.isNotBlank()) append(bookmark.chapterTitle)
                }
                val match = LocalLibraryMatcher.findRanges(needle, searchable, limit = 1).firstOrNull() ?: continue
                val (snippet, hl) = LocalLibraryMatcher.extractSnippet(searchable, match.first, match.last + 1)
                bookHits.add(
                    LocalLibrarySearchHit(
                        id = "bookmark-${source.book.id}-${bookmark.id}",
                        bookId = source.book.id,
                        bookTitle = source.book.title,
                        matchKind = LocalLibraryMatchKind.BOOKMARK,
                        chapterIndex = bookmark.chapterIndex,
                        chapterTitle = bookmark.chapterTitle.ifBlank { "第 ${bookmark.chapterIndex + 1} 章" },
                        charOffset = bookmark.charOffset,
                        snippet = snippet,
                        highlightStart = hl.first,
                        highlightEnd = hl.last + 1,
                        paragraphIndex = 0
                    )
                )
            }

            // 3. Chapter contents (cached online text OR streaming byte-range slices from local TXT)
            val txtFile = source.localTxtFile?.takeIf { it.exists() && it.isFile }
            val raf = txtFile?.let { runCatching { RandomAccessFile(it, "r") }.getOrNull() }
            try {
                for (chapter in source.chapters.sortedBy { it.index }) {
                    ensureActive()
                    val budget = remainingForBook()
                    if (budget <= 0) break

                    val text = readChapterText(chapter, raf)
                    if (text.isNullOrEmpty()) continue

                    val ranges = LocalLibraryMatcher.findRanges(
                        keyword = needle,
                        text = text,
                        limit = minOf(chapterCap, budget)
                    )
                    for (range in ranges) {
                        val (snippet, hl) = LocalLibraryMatcher.extractSnippet(text, range.first, range.last + 1)
                        val paraIdx = LocalLibraryMatcher.paragraphIndexForOffset(text, range.first)
                        bookHits.add(
                            LocalLibrarySearchHit(
                                id = "content-${source.book.id}-${chapter.index}-${range.first}",
                                bookId = source.book.id,
                                bookTitle = source.book.title,
                                matchKind = LocalLibraryMatchKind.CONTENT,
                                chapterIndex = chapter.index,
                                chapterTitle = chapter.title,
                                charOffset = range.first,
                                snippet = snippet,
                                highlightStart = hl.first,
                                highlightEnd = hl.last + 1,
                                paragraphIndex = paraIdx
                            )
                        )
                    }
                }
            } finally {
                runCatching { raf?.close() }
            }

            allHits.addAll(bookHits)
        }

        // Rank: Notes & Bookmarks first (user annotations), then Content; preserve book & chapter order within kind.
        allHits.sortedWith(
            compareBy<LocalLibrarySearchHit> {
                when (it.matchKind) {
                    LocalLibraryMatchKind.NOTE -> 0
                    LocalLibraryMatchKind.BOOKMARK -> 1
                    LocalLibraryMatchKind.CONTENT -> 2
                }
            }
        )
    }

    private fun readChapterText(chapter: ChapterEntity, raf: RandomAccessFile?): String? {
        if (!chapter.cachedContent.isNullOrEmpty()) return chapter.cachedContent
        if (raf == null || chapter.byteLength <= 0 || chapter.byteOffset < 0L) return null
        val fileLength = runCatching { raf.length() }.getOrDefault(0L)
        if (chapter.byteOffset >= fileLength) return null
        val clampedLen = minOf(chapter.byteLength.toLong(), fileLength - chapter.byteOffset, MAX_CHAPTER_SLICE_BYTES).toInt()
        if (clampedLen <= 0) return null
        val bytes = ByteArray(clampedLen)
        return runCatching {
            raf.seek(chapter.byteOffset)
            raf.readFully(bytes)
            decodeUtf8OrGb18030(bytes)
        }.getOrNull()
    }

    private fun decodeUtf8OrGb18030(bytes: ByteArray): String {
        val utf8Decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return runCatching {
            utf8Decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        }.getOrElse {
            runCatching { String(bytes, Charset.forName("GB18030")) }
                .getOrElse { String(bytes, StandardCharsets.UTF_8) }
        }
    }

    companion object {
        private const val MAX_CHAPTER_SLICE_BYTES = 2L * 1024 * 1024
    }
}
