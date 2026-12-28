package com.novelreader.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookProgressLogicTest {

    private fun makeOnlineBook(
        id: String = "book-1",
        currentChapterIndex: Int = 0,
        currentCharOffset: Int = 0,
        lastFinishedChapterIndex: Int? = null,
        lastNewChapterAt: Long? = null,
        addedAt: Long = 1_000L
    ): BookEntity = BookEntity(
        id = id,
        title = "诡秘之主",
        sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue,
        currentChapterIndex = currentChapterIndex,
        currentCharOffset = currentCharOffset,
        lastFinishedChapterIndex = lastFinishedChapterIndex,
        lastNewChapterAt = lastNewChapterAt,
        addedAt = addedAt,
        lastReadAt = addedAt
    )

    @Test
    fun `BookMediaCategory popoutChoices matches iOS 4-slot capsule behavior`() {
        assertEquals(
            listOf(
                BookMediaCategory.NOVEL,
                BookMediaCategory.MANGA,
                BookMediaCategory.AUDIO,
                BookMediaCategory.VIDEO
            ),
            BookMediaCategory.popoutChoices(null)
        )
        assertEquals(
            listOf(
                null,
                BookMediaCategory.MANGA,
                BookMediaCategory.AUDIO,
                BookMediaCategory.VIDEO
            ),
            BookMediaCategory.popoutChoices(BookMediaCategory.NOVEL)
        )
        assertEquals(
            listOf(
                null,
                BookMediaCategory.NOVEL,
                BookMediaCategory.MANGA,
                BookMediaCategory.VIDEO
            ),
            BookMediaCategory.popoutChoices(BookMediaCategory.AUDIO)
        )
    }

    @Test
    fun `BookSourceType covers all 11 cases and maps media categories`() {
        assertEquals(11, BookSourceType.entries.size)
        assertEquals(6, BookReadingStatus.entries.size)
        assertTrue(BookSourceType.LOCAL_AUDIO.isAudio)
        assertTrue(BookSourceType.LEGADO_AUDIO.isAudio)
        assertTrue(BookSourceType.LOCAL_CBZ.isManga)
        assertTrue(BookSourceType.LEGADO_MANGA.isManga)
        assertTrue(BookSourceType.LEGADO_VIDEO.isVideo)
        assertEquals(BookMediaCategory.NOVEL, BookSourceType.LOCAL_TXT.mediaCategory)
        assertEquals(BookMediaCategory.NOVEL, BookSourceType.LOCAL_MOBI.mediaCategory)
        assertEquals(BookMediaCategory.MANGA, BookSourceType.LOCAL_CBZ.mediaCategory)
        assertEquals(BookMediaCategory.AUDIO, BookSourceType.LEGADO_AUDIO.mediaCategory)
        assertEquals(BookMediaCategory.VIDEO, BookSourceType.LEGADO_VIDEO.mediaCategory)
    }

    @Test
    fun `updateUnreadProgress consumes prior chapters on enter and current on finish`() {
        val chapters = listOf(
            ChapterEntity(id = "c0", bookId = "book-1", index = 0, title = "第一章", url = "u0"),
            ChapterEntity(id = "c1", bookId = "book-1", index = 1, title = "第二章", url = "u1"),
            ChapterEntity(id = "c2", bookId = "book-1", index = 2, title = "第三章", url = "u2"),
            ChapterEntity(id = "c3", bookId = "book-1", index = 3, title = "第四章", url = "u3")
        )
        val initial = makeOnlineBook()

        // Entering chapter at position 2 consumes 0 and 1, leaving 2 and 3 unread (2 chapters).
        val entered = BookProgressLogic.updateUnreadProgress(initial, chapters, position = 2, finishedChapter = false)
        assertEquals(1, entered.lastFinishedChapterIndex)
        assertEquals(2, entered.unreadChapterCount)

        // Finishing chapter at position 2 leaves only chapter 3 unread (1 chapter).
        val finished = BookProgressLogic.updateUnreadProgress(entered, chapters, position = 2, finishedChapter = true)
        assertEquals(2, finished.lastFinishedChapterIndex)
        assertEquals(1, finished.unreadChapterCount)

        // Jumping backward to position 0 never regresses lastFinishedChapterIndex.
        val backward = BookProgressLogic.updateUnreadProgress(finished, chapters, position = 0, finishedChapter = true)
        assertEquals(2, backward.lastFinishedChapterIndex)
        assertEquals(1, backward.unreadChapterCount)
    }

    @Test
    fun `mergeOnlineDirectory preserves cached prose on URL shift and migrates reading position and bookmarks`() {
        val existingChapters = listOf(
            ChapterEntity(
                id = "c0", bookId = "book-1", index = 0, title = "第一章", url = "https://ex/1",
                cachedContent = "正文一"
            ),
            ChapterEntity(
                id = "c1", bookId = "book-1", index = 1, title = "第二章", url = "https://ex/2",
                cachedContent = "正文二"
            ),
            ChapterEntity(
                id = "c-orphan", bookId = "book-1", index = 2, title = "已删番外", url = "https://ex/deleted",
                cachedContent = "旧正文"
            )
        )
        val book = makeOnlineBook(currentChapterIndex = 1, currentCharOffset = 420, lastFinishedChapterIndex = 0)
        val bookmarks = listOf(
            BookmarkEntity(id = "bm1", bookId = "book-1", chapterIndex = 1, chapterTitle = "第二章", charOffset = 100, excerpt = "摘录"),
            BookmarkEntity(id = "bm-orphan", bookId = "book-1", chapterIndex = 2, chapterTitle = "已删番外", charOffset = 10, excerpt = "旧摘录")
        )
        val notes = listOf(
            ReaderNoteEntity(id = "n1", bookId = "book-1", chapterIndex = 1, paragraphIndex = 3, content = "笔记")
        )

        // Source inserted a notice chapter at index 0, shifting old chapters to indices 1 and 2, and added chapter 3.
        val fetched = listOf(
            ChapterMeta(index = 0, title = "上架感言", url = "https://ex/notice"),
            ChapterMeta(index = 1, title = "第一章", url = "https://ex/1"),
            ChapterMeta(index = 2, title = "第二章", url = "https://ex/2"),
            ChapterMeta(index = 3, title = "第三章", url = "https://ex/3")
        )

        val result = BookProgressLogic.mergeOnlineDirectory(
            book = book,
            existingChapters = existingChapters,
            fetched = fetched,
            discoveredAt = 9_999L,
            bookmarks = bookmarks,
            notes = notes
        )

        // Two brand new rows: index 0 (notice) and index 3 (chapter 3)
        //Wait: c-orphan was at index 2 (not reserved by stable URLs), while fetched index 2 is stably matched to c1.
        // Fetched index 0 has no existing row at index 0 that isn't reserved (c0 is reserved for index 1), so added!
        // Fetched index 3 has no existing row at index 3, so added!
        assertEquals(2, result.addedCount)
        assertEquals(4, result.book.totalChapters)
        assertEquals(listOf("c-orphan"), result.removedChapterIds)
        assertEquals(9_999L, result.book.lastNewChapterAt)
        assertEquals(9_999L, result.book.lastUnreadCheckAt)

        // Reading position moved from position 1 (c1) -> position 2 (c1) while keeping charOffset = 420.
        assertEquals(2, result.book.currentChapterIndex)
        assertEquals(420, result.book.currentCharOffset)

        // Cached content remained attached to the URL-matched chapters, not hijacked by the inserted notice.
        val byUrl = result.chapters.associateBy { it.url }
        assertNull(byUrl["https://ex/notice"]?.cachedContent)
        assertEquals("正文一", byUrl["https://ex/1"]?.cachedContent)
        assertEquals("正文二", byUrl["https://ex/2"]?.cachedContent)

        // Bookmarks & notes migrated to new position 2; removed chapter's bookmark detached to -1.
        assertEquals(2, result.bookmarks.first { it.id == "bm1" }.chapterIndex)
        assertEquals(-1, result.bookmarks.first { it.id == "bm-orphan" }.chapterIndex)
        assertEquals(2, result.notes.first { it.id == "n1" }.chapterIndex)
    }

    @Test
    fun `recentlyUpdatedBefore sorts by lastNewChapterAt desc then addedAt desc then id asc`() {
        val a = makeOnlineBook(id = "a", lastNewChapterAt = 5000L, addedAt = 100L)
        val b = makeOnlineBook(id = "b", lastNewChapterAt = 9000L, addedAt = 50L)
        val c = makeOnlineBook(id = "c", lastNewChapterAt = null, addedAt = 300L)
        val d = makeOnlineBook(id = "d", lastNewChapterAt = null, addedAt = 300L)

        val sorted = listOf(d, c, a, b).sortedWith(BookProgressLogic.recentlyUpdatedComparator)
        assertEquals(listOf("b", "a", "c", "d"), sorted.map { it.id })
        assertTrue(BookProgressLogic.recentlyUpdatedBefore(b, a))
        assertFalse(BookProgressLogic.recentlyUpdatedBefore(d, c))
    }

    @Test
    fun `migrateLegacyAudioProgressIfNeeded promotes charOffset once for audio sources`() {
        val legacyAudio = BookEntity(
            id = "a1",
            title = "有声书",
            sourceTypeRaw = BookSourceType.LOCAL_AUDIO.rawValue,
            currentCharOffset = 185,
            audioResumeSeconds = 0,
            audioProgressVersion = null
        )
        val migrated = BookProgressLogic.migrateLegacyAudioProgressIfNeeded(legacyAudio)
        assertEquals(185, migrated.audioResumeSeconds)
        assertEquals(1, migrated.audioProgressVersion)

        val legacyText = BookEntity(
            id = "t1",
            title = "文本书",
            sourceTypeRaw = BookSourceType.LOCAL_TXT.rawValue,
            currentCharOffset = 185,
            audioResumeSeconds = 0,
            audioProgressVersion = null
        )
        val migratedText = BookProgressLogic.migrateLegacyAudioProgressIfNeeded(legacyText)
        assertEquals(0, migratedText.audioResumeSeconds)
        assertEquals(1, migratedText.audioProgressVersion)
    }
}
