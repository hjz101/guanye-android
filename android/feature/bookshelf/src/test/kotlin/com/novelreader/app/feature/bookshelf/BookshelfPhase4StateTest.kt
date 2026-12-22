package com.novelreader.app.feature.bookshelf

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookReadingStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfPhase4StateTest {

    @Test
    fun fattenGoalHolderEvaluatesReadyAndClampsTarget() {
        val books = listOf(
            BookEntity(
                id = "b1",
                title = "养肥书A",
                readingStatusRaw = BookReadingStatus.FATTENING.rawValue,
                unreadChapterCount = 35,
                fattenTargetChapters = 30
            ),
            BookEntity(
                id = "b2",
                title = "养肥书B",
                readingStatusRaw = BookReadingStatus.FATTENING.rawValue,
                unreadChapterCount = 10,
                fattenTargetChapters = 25
            )
        )
        val holder = FattenGoalStateHolder()
        holder.syncFromBooks(books)
        assertEquals(2, holder.uiState.value.books.size)
        assertEquals(1, holder.uiState.value.readyCount)
        assertEquals("b1", holder.uiState.value.books.first().bookId)

        holder.setTargetChapters("b2", 10)
        assertEquals(2, holder.uiState.value.readyCount)

        holder.setTargetChapters("b2", 9999)
        assertEquals(500, holder.uiState.value.books.first { it.bookId == "b2" }.targetChapters)
    }

    @Test
    fun collectionStateCreatesAssignsFiltersAndDeletes() {
        val holder = BookCollectionStateHolder()
        val col = holder.createCollection("封神榜")!!
        assertEquals(1, holder.uiState.value.collections.size)

        holder.toggleBookInCollection(col.id, "b1")
        holder.toggleBookInCollection(col.id, "b2")
        assertEquals(setOf("b1", "b2"), holder.uiState.value.collections.first().bookIds)

        holder.selectActiveCollection(col.id)
        assertEquals(col.id, holder.uiState.value.activeCollection?.id)

        holder.deleteCollection(col.id)
        assertTrue(holder.uiState.value.collections.isEmpty())
        assertNull(holder.uiState.value.activeCollectionId)
    }

    @Test
    fun healthStateTracksErrorsWarningsAndFixes() {
        val holder = BookshelfHealthStateHolder()
        holder.setIssues(
            listOf(
                BookshelfHealthIssueUi("i1", "b1", "残缺书", BookshelfHealthSeverity.ERROR, "文件缺失", "本地 TXT 丢失"),
                BookshelfHealthIssueUi("i2", "b2", "重复书", BookshelfHealthSeverity.WARNING, "重复书目", "存在同名条目")
            )
        )
        assertEquals(1, holder.uiState.value.errorCount)
        assertEquals(1, holder.uiState.value.warningCount)

        holder.markIssueFixed("i1")
        assertEquals(1, holder.uiState.value.issues.size)
        assertFalse(holder.uiState.value.issues.any { it.id == "i1" })

        holder.clearAllIssues()
        assertTrue(holder.uiState.value.issues.isEmpty())
    }
}
