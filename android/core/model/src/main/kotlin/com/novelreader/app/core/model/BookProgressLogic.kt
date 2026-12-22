package com.novelreader.app.core.model

import java.util.UUID

data class DirectoryMergeResult(
    val book: BookEntity,
    val chapters: List<ChapterEntity>,
    val removedChapterIds: List<String>,
    val bookmarks: List<BookmarkEntity>,
    val notes: List<ReaderNoteEntity>,
    val addedCount: Int
)

/**
 * Pure Kotlin port of iOS `Book.swift` progress, unread tracking, online directory merge,
 * legacy audio migration, and "recently updated" sorting semantics.
 */
object BookProgressLogic {

    /**
     * One-time migration for legacy audio records that stored seconds inside `currentCharOffset`.
     */
    fun migrateLegacyAudioProgressIfNeeded(book: BookEntity): BookEntity {
        if (book.audioProgressVersion != null) return book
        val migratedSeconds = if (book.sourceType.isAudio && book.audioResumeSeconds == 0 && book.currentCharOffset > 0) {
            book.currentCharOffset
        } else {
            book.audioResumeSeconds
        }
        return book.copy(
            audioResumeSeconds = migratedSeconds,
            audioProgressVersion = 1
        )
    }

    /**
     * Records reader progress. `position` is a 0-based position in `sortedChapters` (sorted by `ChapterEntity.index`);
     * the mark itself is stored as a source `ChapterEntity.index` so it survives renumbering.
     */
    fun updateUnreadProgress(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        position: Int,
        finishedChapter: Boolean
    ): BookEntity {
        if (!book.isOnlineNovel) return book
        val ordered = chapters.sortedBy { it.index }
        // Jumping into a chapter consumes everything before it, but not the chapter itself.
        val target = if (finishedChapter) position else position - 1
        if (target !in ordered.indices) {
            return recalculateUnreadChapters(book, ordered)
        }
        val newMark = maxOf(book.lastFinishedChapterIndex ?: Int.MIN_VALUE, ordered[target].index)
        return recalculateUnreadChapters(
            book = book.copy(lastFinishedChapterIndex = newMark),
            chapters = ordered
        )
    }

    /**
     * Recomputes `unreadChapterCount` from `lastFinishedChapterIndex` (or `currentChapterIndex`
     * when nothing has been finished yet), matching iOS `Book.recalculateUnreadChapters`.
     */
    fun recalculateUnreadChapters(
        book: BookEntity,
        chapters: List<ChapterEntity>
    ): BookEntity {
        if (!book.isOnlineNovel) return book
        val stored = book.lastFinishedChapterIndex
        if (stored != null) {
            val unread = chapters.count { it.index > stored }
            return book.copy(unreadChapterCount = unread)
        }
        val ordered = chapters.sortedBy { it.index }
        // Never opened: everything from the resume chapter onwards is unread.
        val previous = book.currentChapterIndex - 1
        val mark = if (previous in ordered.indices) ordered[previous].index else Int.MIN_VALUE
        val unread = ordered.count { it.index > mark }
        return book.copy(unreadChapterCount = unread)
    }

    /**
     * Authoritative online directory merge matching iOS `Book.mergeOnlineDirectory(_:in:discoveredAt:)`:
     * - Reserves unique URL matches before reusing any index so inserted chapters cannot hijack cached prose.
     * - Drops orphan rows no longer present in the fetched directory.
     * - Migrates `currentChapterIndex`, `bookmarks`, and `notes` to preserved chapter identities (`-1` when detached).
     * - Advances `lastNewChapterAt` only when `added > 0`, always updates `lastUnreadCheckAt`, and recalculates unread count.
     */
    fun mergeOnlineDirectory(
        book: BookEntity,
        existingChapters: List<ChapterEntity>,
        fetched: List<ChapterMeta>,
        discoveredAt: Long,
        bookmarks: List<BookmarkEntity> = emptyList(),
        notes: List<ReaderNoteEntity> = emptyList(),
        idGenerator: () -> String = { UUID.randomUUID().toString() }
    ): DirectoryMergeResult {
        val previousPositions = existingChapters.sortedBy { it.index }.map { it.id }
        val byIndex = existingChapters.groupBy { it.index }
        val byURL = existingChapters.filter { it.url.isNotEmpty() }.groupBy { it.url }

        val seenIndices = HashSet<Int>()
        val directory = fetched.filter { seenIndices.add(it.index) }
        val fetchedByURL = directory.filter { it.url.isNotEmpty() }.groupBy { it.url }

        // Reserve stable URL matches before reusing any index.
        val stableMatches = HashMap<Int, ChapterEntity>()
        for (meta in directory) {
            if (fetchedByURL[meta.url]?.size == 1) {
                val candidates = byURL[meta.url]
                if (candidates != null && candidates.size == 1) {
                    stableMatches[meta.index] = candidates[0]
                }
            }
        }

        val reservedIds = stableMatches.values.mapTo(HashSet()) { it.id }
        val retainedIds = HashSet<String>()
        val preservedIdentityIds = HashSet<String>()
        val mergedChapters = ArrayList<ChapterEntity>(directory.size)

        var added = 0
        for (meta in directory) {
            val stable = stableMatches[meta.index]
            val fallback = byIndex[meta.index]?.firstOrNull {
                it.id !in reservedIds && it.id !in retainedIds
            }
            val existing = stable ?: fallback
            if (existing != null) {
                val identicalWithoutURL = meta.url.isEmpty() &&
                    existing.url.isEmpty() &&
                    byIndex[meta.index]?.size == 1 &&
                    existing.title == meta.title &&
                    existing.byteOffset == meta.byteOffset &&
                    existing.byteLength == meta.byteLength

                val clearCache = stable == null && !identicalWithoutURL
                if (stable != null || identicalWithoutURL) {
                    preservedIdentityIds.add(existing.id)
                }

                val updated = existing.copy(
                    index = meta.index,
                    title = meta.title,
                    url = meta.url,
                    byteOffset = meta.byteOffset,
                    byteLength = meta.byteLength,
                    cachedContent = if (clearCache) null else existing.cachedContent,
                    cachedCommentsJSON = if (clearCache) null else existing.cachedCommentsJSON
                )
                mergedChapters.add(updated)
                retainedIds.add(existing.id)
            } else {
                mergedChapters.add(
                    ChapterEntity(
                        id = idGenerator(),
                        bookId = book.id,
                        index = meta.index,
                        title = meta.title,
                        url = meta.url,
                        byteOffset = meta.byteOffset,
                        byteLength = meta.byteLength
                    )
                )
                added += 1
            }
        }

        val removedIds = existingChapters
            .filter { it.id !in retainedIds }
            .map { it.id }

        val ordered = mergedChapters.sortedBy { it.index }
        val positionsById = HashMap<String, Int>(preservedIdentityIds.size)
        ordered.forEachIndexed { position, chapter ->
            if (chapter.id in preservedIdentityIds) {
                positionsById[chapter.id] = position
            }
        }

        fun migratedPosition(position: Int): Int? {
            if (position !in previousPositions.indices) return null
            return positionsById[previousPositions[position]]
        }

        val newChapterPosition = migratedPosition(book.currentChapterIndex)
        val updatedChapterIndex = newChapterPosition ?: 0
        val updatedCharOffset = if (newChapterPosition != null) book.currentCharOffset else 0

        val updatedBookmarks = bookmarks.map { bookmark ->
            // Detached annotations retain their contents; -1 can never resolve to another chapter.
            bookmark.copy(chapterIndex = migratedPosition(bookmark.chapterIndex) ?: -1)
        }
        val updatedNotes = notes.map { note ->
            note.copy(chapterIndex = migratedPosition(note.chapterIndex) ?: -1)
        }

        val updatedBookBase = book.copy(
            totalChapters = seenIndices.size,
            currentChapterIndex = updatedChapterIndex,
            currentCharOffset = updatedCharOffset,
            lastNewChapterAt = if (added > 0) discoveredAt else book.lastNewChapterAt,
            lastUnreadCheckAt = discoveredAt
        )
        val finalBook = recalculateUnreadChapters(updatedBookBase, ordered)

        return DirectoryMergeResult(
            book = finalBook,
            chapters = ordered,
            removedChapterIds = removedIds,
            bookmarks = updatedBookmarks,
            notes = updatedNotes,
            addedCount = added
        )
    }

    /**
     * Exact parity with iOS `Book.recentlyUpdatedBefore(_:_:)`:
     * 1. Most recent `lastNewChapterAt` (`null` treated as `Long.MIN_VALUE`)
     * 2. Most recent `addedAt`
     * 3. Lexicographical ascending `id` tie-breaker
     */
    fun recentlyUpdatedBefore(lhs: BookEntity, rhs: BookEntity): Boolean {
        val left = lhs.lastNewChapterAt ?: Long.MIN_VALUE
        val right = rhs.lastNewChapterAt ?: Long.MIN_VALUE
        if (left != right) return left > right
        if (lhs.addedAt != rhs.addedAt) return lhs.addedAt > rhs.addedAt
        return lhs.id < rhs.id
    }

    val recentlyUpdatedComparator: Comparator<BookEntity> = Comparator { lhs, rhs ->
        when {
            lhs.id == rhs.id && lhs.lastNewChapterAt == rhs.lastNewChapterAt && lhs.addedAt == rhs.addedAt -> 0
            recentlyUpdatedBefore(lhs, rhs) -> -1
            recentlyUpdatedBefore(rhs, lhs) -> 1
            else -> 0
        }
    }
}
