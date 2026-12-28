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

    @Test
    fun inlineSearchFiltersByTitleAndAuthorAndDismissClearsQuery() {
        val holder = BookshelfStateHolder(sampleBooks())
        assertFalse(holder.uiState.value.isSearchBarVisible)
        assertEquals("3 册", holder.uiState.value.scopeLabel(null))
        assertEquals(1, holder.uiState.value.mediaCount(BookMediaCategory.NOVEL))
        assertEquals(1, holder.uiState.value.mediaCount(BookMediaCategory.MANGA))
        assertEquals(1, holder.uiState.value.mediaCount(BookMediaCategory.AUDIO))
        assertEquals(0, holder.uiState.value.mediaCount(BookMediaCategory.VIDEO))

        holder.toggleSearchBar()
        assertTrue(holder.uiState.value.isSearchBarVisible)

        holder.updateSearchQuery("刘慈欣")
        assertEquals(listOf("b3"), holder.uiState.value.displayedBooks.map { it.id })

        holder.updateSearchQuery("海贼")
        assertEquals(listOf("b2"), holder.uiState.value.displayedBooks.map { it.id })

        holder.dismissSearchBar()
        assertFalse(holder.uiState.value.isSearchBarVisible)
        assertEquals("", holder.uiState.value.searchQuery)
        assertEquals(3, holder.uiState.value.displayedBooks.size)

        holder.selectCategory(BookMediaCategory.MANGA)
        assertEquals("漫画", holder.uiState.value.scopeLabel(null))
        assertEquals("我的合集 · 漫画", holder.uiState.value.scopeLabel("我的合集"))

        holder.selectCategory(null)
        assertEquals("我的合集", holder.uiState.value.scopeLabel("我的合集"))
    }

    @Test
    fun mediaBadgeRecognizesMobiAzw3AndStandardFormats() {
        val mobiBook = BookEntity(
            id = "m1",
            title = "剑来",
            sourceTypeRaw = "localMOBI",
            bookURL = "jianlai.mobi"
        )
        val azw3Book = BookEntity(
            id = "m2",
            title = "诡秘之主",
            sourceTypeRaw = "localMOBI",
            bookURL = "lord_of_mysteries.azw3"
        )
        val txtBook = BookEntity(
            id = "t1",
            title = "雪中悍刀行",
            sourceTypeRaw = BookSourceType.LOCAL_TXT.rawValue,
            bookURL = "snow.txt"
        )
        assertEquals("MOBI", bookMediaBadgeLabel(mobiBook))
        assertEquals("AZW3", bookMediaBadgeLabel(azw3Book))
        assertNull(bookMediaBadgeLabel(txtBook))
    }

    @Test
    fun batchEditPrivateVaultAndBlindBoxWorkEndToEnd() {
        val holder = BookshelfStateHolder(sampleBooks())
        assertEquals(3, holder.uiState.value.inShelfBooks.size)

        holder.toggleBatchEditing()
        assertTrue(holder.uiState.value.isBatchEditing)
        holder.toggleBatchBookSelection("b1")
        holder.toggleBatchBookSelection("b2")
        assertEquals(setOf("b1", "b2"), holder.uiState.value.selectedBatchBookIds)

        // Move b1 to private vault -> hidden from main shelf, visible in privateBooks
        holder.setBooksPrivate(setOf("b1"), isPrivate = true)
        assertEquals(listOf("b1"), holder.uiState.value.privateBooks.map { it.id })
        assertFalse(holder.uiState.value.displayedBooks.any { it.id == "b1" })

        // Unhide b1
        holder.setBooksPrivate(setOf("b1"), isPrivate = false)
        assertTrue(holder.uiState.value.privateBooks.isEmpty())
        assertTrue(holder.uiState.value.displayedBooks.any { it.id == "b1" })

        // Batch pin & status mutation
        holder.batchTogglePin(setOf("b1"))
        assertTrue(holder.uiState.value.allBooks.first { it.id == "b1" }.isPinned)
        holder.batchUpdateReadingStatus(setOf("b2"), BookReadingStatus.WANT_TO_READ)
        assertEquals(
            BookReadingStatus.WANT_TO_READ,
            holder.uiState.value.allBooks.first { it.id == "b2" }.readingStatus
        )

        // Blind box prefers want-to-read / unread books and avoids immediate repeat
        val drawn1 = BookshelfBlindBoxEngine.pickNext(holder.uiState.value.inShelfBooks)
        assertTrue(drawn1 != null)
        val drawn2 = BookshelfBlindBoxEngine.pickNext(
            holder.uiState.value.inShelfBooks,
            previousBookId = drawn1!!.id
        )
        assertTrue(drawn2 != null && drawn2.id != drawn1.id)

        holder.batchDeleteBooks(setOf("b2"))
        assertFalse(holder.uiState.value.allBooks.any { it.id == "b2" })
        holder.exitBatchEditing()
        assertFalse(holder.uiState.value.isBatchEditing)
    }
}
