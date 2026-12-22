package com.novelreader.app.feature.journal

import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.model.ReaderNoteEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesAndVocabStateTest {

    @Test
    fun notesHubGroupsByBookFiltersByColorAndKeywordAndDeletes() {
        val notes = listOf(
            ReaderNoteEntity(
                id = "n1",
                bookId = "b1",
                bookTitle = "剑来",
                chapterIndex = 0,
                chapterTitle = "第一章",
                paragraphIndex = 3,
                paragraphExcerpt = "遇事不决，可问春风",
                content = "很喜欢这句意境",
                highlightColorHex = HighlightInkColor.CELADON.hex,
                createdAt = 2000L
            ),
            ReaderNoteEntity(
                id = "n2",
                bookId = "b2",
                bookTitle = "诡秘之主",
                chapterIndex = 1,
                chapterTitle = "第二章",
                paragraphIndex = 5,
                paragraphExcerpt = "非凡特性守恒",
                content = "核心世界观设定",
                highlightColorHex = HighlightInkColor.CINNABAR.hex,
                createdAt = 3000L
            )
        )
        val holder = NotesHubStateHolder(notes)
        assertEquals(2, holder.uiState.value.groupedByBook.size)
        assertEquals("b2", holder.uiState.value.groupedByBook.first().bookId)

        holder.selectHighlightColor(HighlightInkColor.CELADON)
        assertEquals(listOf("n1"), holder.uiState.value.filteredNotes.map { it.id })

        holder.selectHighlightColor(null)
        holder.updateSearchQuery("世界观")
        assertEquals(listOf("n2"), holder.uiState.value.filteredNotes.map { it.id })

        holder.deleteNote("n2")
        assertTrue(holder.uiState.value.filteredNotes.isEmpty())
    }

    @Test
    fun vocabularyStateSupportsMasteryFilterFlashcardFlipAndToggleMastered() {
        val items = listOf(
            VocabularyItemUi("v1", "serendipity", "/ˌserənˈdɪpəti/", "意外发现珍奇事物的运气", masteryLevel = 0),
            VocabularyItemUi("v2", "ephemeral", "/ɪˈfemərəl/", "短暂的", masteryLevel = 2)
        )
        val holder = VocabularyStateHolder(items)
        assertEquals(1, holder.uiState.value.masteredCount)

        holder.setFlashcardMode(true)
        assertTrue(holder.uiState.value.isFlashcardMode)
        assertEquals("v1", holder.uiState.value.currentFlashcard?.id)
        assertFalse(holder.uiState.value.isCardFlipped)

        holder.flipCard()
        assertTrue(holder.uiState.value.isCardFlipped)

        holder.nextCard()
        assertEquals("v2", holder.uiState.value.currentFlashcard?.id)
        assertFalse(holder.uiState.value.isCardFlipped)

        holder.prevCard()
        assertEquals("v1", holder.uiState.value.currentFlashcard?.id)

        holder.toggleMastered("v1")
        assertEquals(2, holder.uiState.value.masteredCount)

        holder.selectMasteryFilter(VocabularyMasteryLevel.NEW)
        assertTrue(holder.uiState.value.filteredItems.isEmpty())
    }
}
