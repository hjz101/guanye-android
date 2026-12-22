package com.novelreader.app.feature.bookshelf

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookMediaCategory
import com.novelreader.app.core.model.BookReadingStatus
import com.novelreader.app.core.model.BookSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfStateTest {

    private fun sampleBooks(): List<BookEntity> = listOf(
        BookEntity(
            id = "b1",
            title = "雪中悍刀行",
            author = "烽火戏诸侯",
            sourceTypeRaw = BookSourceType.LOCAL_TXT.rawValue,
            addedAt = 1000L,
            lastReadAt = 2000L,
            lastNewChapterAt = 3000L
        ),
        BookEntity(
            id = "b2",
            title = "海贼王",
            author = "尾田荣一郎",
            sourceTypeRaw = BookSourceType.LEGADO_MANGA.rawValue,
            addedAt = 1500L,
            lastReadAt = 5000L,
            lastNewChapterAt = 8000L,
            unreadChapterCount = 4
        ),
        BookEntity(
            id = "b3",
            title = "三体广播剧",
            author = "刘慈欣",
            sourceTypeRaw = BookSourceType.LOCAL_AUDIO.rawValue,
            isPinned = true,
            addedAt = 500L,
            lastReadAt = 1000L
        ),
        BookEntity(
            id = "preview-only",
            title = "临时预览书",
            isPreviewOnly = true
        )
    )

    @Test
    fun excludesPreviewBooksAndKeepsPinnedFirst() {
        val holder = BookshelfStateHolder(sampleBooks())
        val displayed = holder.uiState.value.displayedBooks
        assertEquals(listOf("b3", "b2", "b1"), displayed.map { it.id })
    }

    @Test
    fun categoryFilterAndPopoutChoicesMatchIosContract() {
        val holder = BookshelfStateHolder(sampleBooks())
        assertEquals(
            listOf(
                BookMediaCategory.NOVEL,
                BookMediaCategory.MANGA,
                BookMediaCategory.AUDIO,
                BookMediaCategory.VIDEO
            ),
            holder.uiState.value.popoutChoices
        )

        holder.selectCategory(BookMediaCategory.MANGA)
        assertEquals(listOf("b2"), holder.uiState.value.displayedBooks.map { it.id })
        assertEquals(
            listOf(null, BookMediaCategory.NOVEL, BookMediaCategory.AUDIO, BookMediaCategory.VIDEO),
            holder.uiState.value.popoutChoices
        )

        holder.selectCategory(null)
        assertEquals(3, holder.uiState.value.displayedBooks.size)
    }

    @Test
    fun sortModesApplyRecentlyUpdatedAndTitleOrder() {
        val holder = BookshelfStateHolder(sampleBooks())

        holder.setSortMode(BookshelfSortMode.RECENTLY_UPDATED)
        // Pinned b3 stays first; then b2 (lastNewChapterAt=8000) before b1 (3000)
        assertEquals(listOf("b3", "b2", "b1"), holder.uiState.value.displayedBooks.map { it.id })

        holder.setSortMode(BookshelfSortMode.RECENTLY_ADDED)
        assertEquals(listOf("b3", "b2", "b1"), holder.uiState.value.displayedBooks.map { it.id })
    }

    @Test
    fun actionSheetMutationsUpdatePinStatusAndDeletion() {
        val holder = BookshelfStateHolder(sampleBooks())
        val b1 = holder.uiState.value.allBooks.first { it.id == "b1" }

        holder.openActionSheet(b1)
        assertEquals("b1", holder.uiState.value.actionSheetBook?.id)

        holder.togglePin("b1")
        assertTrue(holder.uiState.value.allBooks.first { it.id == "b1" }.isPinned)
        assertNull(holder.uiState.value.actionSheetBook)

        holder.updateReadingStatus("b1", BookReadingStatus.MASTERPIECE)
        assertEquals(
            BookReadingStatus.MASTERPIECE,
            holder.uiState.value.allBooks.first { it.id == "b1" }.readingStatus
        )

        holder.deleteBook("b1")
        assertFalse(holder.uiState.value.allBooks.any { it.id == "b1" })
    }

    @Test
    fun layoutModeCyclesGridListWoodenPlankAnd3DSpines() {
        val holder = BookshelfStateHolder()
        assertEquals(BookshelfLayoutMode.GRID, holder.uiState.value.layoutMode)
        holder.cycleLayoutMode()
        assertEquals(BookshelfLayoutMode.LIST, holder.uiState.value.layoutMode)
        holder.cycleLayoutMode()
        assertEquals(BookshelfLayoutMode.WOODEN_PLANK, holder.uiState.value.layoutMode)
        holder.cycleLayoutMode()
        assertEquals(BookshelfLayoutMode.SPINE_3D, holder.uiState.value.layoutMode)
        holder.cycleLayoutMode()
        assertEquals(BookshelfLayoutMode.CURVED_SPINE_3D, holder.uiState.value.layoutMode)
        holder.cycleLayoutMode()
        assertEquals(BookshelfLayoutMode.GRID, holder.uiState.value.layoutMode)
    }
}
