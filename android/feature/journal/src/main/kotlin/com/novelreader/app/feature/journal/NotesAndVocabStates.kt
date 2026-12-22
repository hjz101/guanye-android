package com.novelreader.app.feature.journal

import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.model.ReaderNoteEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class JournalRoute {
    ROOT,
    NOTES_HUB,
    VOCABULARY,
    REPORT_STUDIO
}

data class BookNotesGroup(
    val bookId: String,
    val bookTitle: String,
    val notes: List<ReaderNoteEntity>
)

data class NotesHubUiState(
    val notes: List<ReaderNoteEntity> = emptyList(),
    val searchQuery: String = "",
    val selectedHighlightColor: HighlightInkColor? = null,
    val statusMessage: String? = null
) {
    val filteredNotes: List<ReaderNoteEntity>
        get() {
            val q = searchQuery.trim().lowercase()
            return notes.filter { note ->
                val matchesColor = selectedHighlightColor == null ||
                    note.highlightColor == selectedHighlightColor
                val matchesQuery = q.isEmpty() ||
                    note.content.lowercase().contains(q) ||
                    note.paragraphExcerpt.lowercase().contains(q) ||
                    note.bookTitle.lowercase().contains(q) ||
                    note.chapterTitle.lowercase().contains(q)
                matchesColor && matchesQuery
            }
        }

    val groupedByBook: List<BookNotesGroup>
        get() = filteredNotes
            .groupBy { it.bookId }
            .map { (bookId, list) ->
                val title = list.firstOrNull { it.bookTitle.isNotBlank() }?.bookTitle ?: "未命名书籍"
                BookNotesGroup(
                    bookId = bookId,
                    bookTitle = title,
                    notes = list.sortedByDescending { it.createdAt }
                )
            }
            .sortedByDescending { it.notes.firstOrNull()?.createdAt ?: 0L }
}

class NotesHubStateHolder(
    initialNotes: List<ReaderNoteEntity> = emptyList()
) {
    private val _uiState = MutableStateFlow(NotesHubUiState(notes = initialNotes))
    val uiState: StateFlow<NotesHubUiState> = _uiState.asStateFlow()

    fun setNotes(notes: List<ReaderNoteEntity>) {
        _uiState.update { it.copy(notes = notes) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectHighlightColor(color: HighlightInkColor?) {
        _uiState.update { it.copy(selectedHighlightColor = color) }
    }

    fun deleteNote(noteId: String) {
        _uiState.update { state ->
            state.copy(
                notes = state.notes.filterNot { it.id == noteId },
                statusMessage = "已删除该条笔记"
            )
        }
    }

    fun setStatusMessage(message: String?) {
        _uiState.update { it.copy(statusMessage = message) }
    }
}

enum class VocabularyMasteryLevel(val level: Int, val displayName: String) {
    NEW(0, "新词"),
    LEARNING(1, "学习中"),
    MASTERED(2, "已掌握");

    companion object {
        fun fromLevel(level: Int): VocabularyMasteryLevel = when {
            level >= 2 -> MASTERED
            level == 1 -> LEARNING
            else -> NEW
        }
    }
}

data class VocabularyItemUi(
    val id: String,
    val word: String,
    val phonetic: String = "",
    val definition: String = "",
    val contextSentence: String = "",
    val bookTitle: String = "",
    val masteryLevel: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
    val mastery: VocabularyMasteryLevel
        get() = VocabularyMasteryLevel.fromLevel(masteryLevel)

    val isMastered: Boolean
        get() = mastery == VocabularyMasteryLevel.MASTERED
}

data class VocabularyUiState(
    val items: List<VocabularyItemUi> = emptyList(),
    val searchQuery: String = "",
    val selectedMastery: VocabularyMasteryLevel? = null,
    val isFlashcardMode: Boolean = false,
    val currentCardIndex: Int = 0,
    val isCardFlipped: Boolean = false,
    val statusMessage: String? = null
) {
    val filteredItems: List<VocabularyItemUi>
        get() {
            val q = searchQuery.trim().lowercase()
            return items.filter { item ->
                val matchesMastery = selectedMastery == null || item.mastery == selectedMastery
                val matchesQuery = q.isEmpty() ||
                    item.word.lowercase().contains(q) ||
                    item.definition.lowercase().contains(q) ||
                    item.contextSentence.lowercase().contains(q) ||
                    item.bookTitle.lowercase().contains(q)
                matchesMastery && matchesQuery
            }
        }

    val currentFlashcard: VocabularyItemUi?
        get() {
            val list = filteredItems
            if (list.isEmpty()) return null
            return list[currentCardIndex.coerceIn(0, list.lastIndex)]
        }

    val masteredCount: Int get() = items.count { it.isMastered }
}

class VocabularyStateHolder(
    initialItems: List<VocabularyItemUi> = emptyList()
) {
    private val _uiState = MutableStateFlow(VocabularyUiState(items = initialItems))
    val uiState: StateFlow<VocabularyUiState> = _uiState.asStateFlow()

    fun setItems(items: List<VocabularyItemUi>) {
        _uiState.update { state ->
            val clampedIdx = if (items.isEmpty()) 0 else state.currentCardIndex.coerceIn(0, items.lastIndex)
            state.copy(items = items, currentCardIndex = clampedIdx)
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query, currentCardIndex = 0, isCardFlipped = false) }
    }

    fun selectMasteryFilter(mastery: VocabularyMasteryLevel?) {
        _uiState.update { it.copy(selectedMastery = mastery, currentCardIndex = 0, isCardFlipped = false) }
    }

    fun setFlashcardMode(enabled: Boolean) {
        _uiState.update { it.copy(isFlashcardMode = enabled, isCardFlipped = false, currentCardIndex = 0) }
    }

    fun flipCard() {
        _uiState.update { it.copy(isCardFlipped = !it.isCardFlipped) }
    }

    fun nextCard() {
        _uiState.update { state ->
            val size = state.filteredItems.size
            if (size <= 1) state.copy(isCardFlipped = false)
            else state.copy(currentCardIndex = (state.currentCardIndex + 1) % size, isCardFlipped = false)
        }
    }

    fun prevCard() {
        _uiState.update { state ->
            val size = state.filteredItems.size
            if (size <= 1) state.copy(isCardFlipped = false)
            else state.copy(currentCardIndex = (state.currentCardIndex - 1 + size) % size, isCardFlipped = false)
        }
    }

    fun toggleMastered(id: String) {
        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.id == id) {
                        val nextLevel = if (item.isMastered) VocabularyMasteryLevel.LEARNING.level
                        else VocabularyMasteryLevel.MASTERED.level
                        item.copy(masteryLevel = nextLevel)
                    } else item
                }
            )
        }
    }

    fun deleteItem(id: String) {
        _uiState.update { state ->
            val remaining = state.items.filterNot { it.id == id }
            state.copy(
                items = remaining,
                currentCardIndex = if (remaining.isEmpty()) 0 else state.currentCardIndex.coerceIn(0, remaining.lastIndex),
                isCardFlipped = false
            )
        }
    }

    fun setStatusMessage(message: String?) {
        _uiState.update { it.copy(statusMessage = message) }
    }
}
