package com.novelreader.app.feature.bookshelf

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookMediaCategory
import com.novelreader.app.core.model.BookProgressLogic
import com.novelreader.app.core.model.BookReadingStatus
import com.novelreader.app.core.model.BookSourceType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Returns the compact media-type badge pill label (`MOBI` / `AZW3` / `漫画` / `听书` / `PDF` / `短剧`)
 * for specialized formats, or `null` for standard TXT/EPUB/online novels so covers remain spotless.
 */
fun bookMediaBadgeLabel(book: BookEntity): String? {
    val lowerUrl = book.bookURL.lowercase()
    return when {
        book.sourceType == BookSourceType.LOCAL_PDF -> "PDF"
        lowerUrl.endsWith(".azw3") -> "AZW3"
        book.sourceTypeRaw.equals("localMOBI", ignoreCase = true) ||
            lowerUrl.endsWith(".mobi") ||
            lowerUrl.endsWith(".prc") -> "MOBI"
        book.isMangaBook -> "漫画"
        book.isAudioBook -> "听书"
        book.isVideoBook -> "短剧"
        else -> null
    }
}

enum class BookshelfLayoutMode(val rawValue: String, val displayName: String) {
    GRID("grid", "网格"),
    LIST("list", "列表"),
    WOODEN_PLANK("woodenPlank", "木板"),
    SPINE_3D("spine3d", "3D 书脊"),
    CURVED_SPINE_3D("curvedSpine3d", "弧形书脊");

    fun next(): BookshelfLayoutMode = when (this) {
        GRID -> LIST
        LIST -> WOODEN_PLANK
        WOODEN_PLANK -> SPINE_3D
        SPINE_3D -> CURVED_SPINE_3D
        CURVED_SPINE_3D -> GRID
    }
}

enum class BookshelfSortMode(val rawValue: String, val displayName: String) {
    RECENTLY_READ("recentlyRead", "最近阅读"),
    RECENTLY_UPDATED("recentlyUpdated", "最近更新"),
    RECENTLY_ADDED("recentlyAdded", "最近加入"),
    TITLE("title", "书名");

    fun next(): BookshelfSortMode = when (this) {
        RECENTLY_READ -> RECENTLY_UPDATED
        RECENTLY_UPDATED -> RECENTLY_ADDED
        RECENTLY_ADDED -> TITLE
        TITLE -> RECENTLY_READ
    }
}

data class BookshelfUiState(
    val allBooks: List<BookEntity> = emptyList(),
    val privateBookIds: Set<String> = emptySet(),
    val selectedCategory: BookMediaCategory? = null,
    val selectedCollectionId: String? = null,
    val selectedCollectionBookIds: Set<String>? = null,
    val searchQuery: String = "",
    val isSearchBarVisible: Boolean = false,
    val isBatchEditing: Boolean = false,
    val selectedBatchBookIds: Set<String> = emptySet(),
    val layoutMode: BookshelfLayoutMode = BookshelfLayoutMode.GRID,
    val sortMode: BookshelfSortMode = BookshelfSortMode.RECENTLY_READ,
    val isCategoryPopoutExpanded: Boolean = false,
    val actionSheetBookId: String? = null
) {
    fun isHiddenInPrivateVault(book: BookEntity): Boolean =
        book.isPrivate || book.id in privateBookIds

    val privateBooks: List<BookEntity>
        get() = allBooks.filter { it.isInBookshelf && isHiddenInPrivateVault(it) }

    val inShelfBooks: List<BookEntity>
        get() = allBooks.filter { it.isInBookshelf && !isHiddenInPrivateVault(it) }

    val displayedBooks: List<BookEntity>
        get() = BookshelfFilterLogic.filterAndSort(
            books = inShelfBooks,
            selectedCategory = selectedCategory,
            sortMode = sortMode,
            allowedBookIds = selectedCollectionBookIds,
            searchQuery = searchQuery
        )

    fun mediaCount(category: BookMediaCategory): Int =
        inShelfBooks.count { it.resolvedMediaCategory == category }

    fun scopeLabel(activeCollectionName: String? = null): String = when {
        !activeCollectionName.isNullOrBlank() && selectedCategory != null ->
            "$activeCollectionName · ${selectedCategory.label}"
        selectedCategory != null -> selectedCategory.label
        !activeCollectionName.isNullOrBlank() -> activeCollectionName
        else -> "${displayedBooks.size} 册"
    }

    val popoutChoices: List<BookMediaCategory?>
        get() = BookMediaCategory.popoutChoices(selectedCategory)

    val actionSheetBook: BookEntity?
        get() = actionSheetBookId?.let { id -> allBooks.firstOrNull { it.id == id } }

    val selectedCategoryLabel: String
        get() = selectedCategory?.label ?: "全部"
}

/**
 * Pure filtering and sorting rules matching iOS Bookshelf behavior:
 * - Excludes preview-only books (`!isInBookshelf`).
 * - Applies optional media category filter (`null` = 全部).
 * - Always keeps pinned books (`isPinned == true`) ahead of unpinned books.
 * - Uses [BookProgressLogic.recentlyUpdatedComparator] for [BookshelfSortMode.RECENTLY_UPDATED].
 */
object BookshelfFilterLogic {
    fun filterAndSort(
        books: List<BookEntity>,
        selectedCategory: BookMediaCategory?,
        sortMode: BookshelfSortMode,
        allowedBookIds: Set<String>? = null,
        searchQuery: String = ""
    ): List<BookEntity> {
        val cleanQuery = searchQuery.trim().lowercase()
        val filtered = books.filter { book ->
            book.isInBookshelf &&
                (selectedCategory == null || book.resolvedMediaCategory == selectedCategory) &&
                (allowedBookIds == null || book.id in allowedBookIds) &&
                (cleanQuery.isEmpty() ||
                    book.title.lowercase().contains(cleanQuery) ||
                    book.author.lowercase().contains(cleanQuery))
        }
        val secondaryComparator: Comparator<BookEntity> = when (sortMode) {
            BookshelfSortMode.RECENTLY_READ -> compareByDescending<BookEntity> { it.lastReadAt }
                .thenByDescending { it.addedAt }
                .thenBy { it.id }

            BookshelfSortMode.RECENTLY_UPDATED -> BookProgressLogic.recentlyUpdatedComparator

            BookshelfSortMode.RECENTLY_ADDED -> compareByDescending<BookEntity> { it.addedAt }
                .thenBy { it.id }

            BookshelfSortMode.TITLE -> compareBy<BookEntity> { it.title.lowercase() }
                .thenBy { it.id }
        }
        return filtered.sortedWith(
            compareByDescending<BookEntity> { it.isPinned }.then(secondaryComparator)
        )
    }
}

/**
 * Pure, unit-testable state holder for [BookshelfScreen].
 */
class BookshelfStateHolder(
    initialBooks: List<BookEntity> = emptyList()
) {
    private val _uiState = MutableStateFlow(BookshelfUiState(allBooks = initialBooks))
    val uiState: StateFlow<BookshelfUiState> = _uiState.asStateFlow()

    fun setBooks(books: List<BookEntity>, externalPrivateIds: Set<String>? = null) {
        _uiState.update { state ->
            val validIds = books.mapTo(mutableSetOf()) { it.id }
            val validSheetId = state.actionSheetBookId?.takeIf { it in validIds }
            val nextPrivate = externalPrivateIds ?: state.privateBookIds.filterTo(mutableSetOf()) { it in validIds }
            val nextSelected = state.selectedBatchBookIds.filterTo(mutableSetOf()) { it in validIds }
            state.copy(
                allBooks = books,
                privateBookIds = nextPrivate,
                selectedBatchBookIds = nextSelected,
                actionSheetBookId = validSheetId
            )
        }
    }

    fun toggleBatchEditing() {
        _uiState.update { state ->
            val next = !state.isBatchEditing
            state.copy(
                isBatchEditing = next,
                selectedBatchBookIds = if (next) state.selectedBatchBookIds else emptySet(),
                actionSheetBookId = null
            )
        }
    }

    fun exitBatchEditing() {
        _uiState.update { it.copy(isBatchEditing = false, selectedBatchBookIds = emptySet()) }
    }

    fun toggleBatchBookSelection(bookId: String) {
        _uiState.update { state ->
            val next = if (bookId in state.selectedBatchBookIds) {
                state.selectedBatchBookIds - bookId
            } else {
                state.selectedBatchBookIds + bookId
            }
            state.copy(selectedBatchBookIds = next)
        }
    }

    fun toggleSelectAllDisplayed() {
        _uiState.update { state ->
            val displayedIds = state.displayedBooks.mapTo(mutableSetOf()) { it.id }
            val allSelected = displayedIds.isNotEmpty() && displayedIds.all { it in state.selectedBatchBookIds }
            state.copy(selectedBatchBookIds = if (allSelected) emptySet() else displayedIds)
        }
    }

    fun setBooksPrivate(bookIds: Set<String>, isPrivate: Boolean) {
        _uiState.update { state ->
            val nextPrivate = if (isPrivate) {
                state.privateBookIds + bookIds
            } else {
                state.privateBookIds - bookIds
            }
            state.copy(
                allBooks = state.allBooks.map { book ->
                    if (book.id in bookIds) book.copy(isPrivate = isPrivate) else book
                },
                privateBookIds = nextPrivate,
                selectedBatchBookIds = state.selectedBatchBookIds - bookIds,
                actionSheetBookId = if (state.actionSheetBookId in bookIds) null else state.actionSheetBookId
            )
        }
    }

    fun batchTogglePin(bookIds: Set<String>) {
        if (bookIds.isEmpty()) return
        _uiState.update { state ->
            val allPinned = state.allBooks.filter { it.id in bookIds }.all { it.isPinned }
            val targetPin = !allPinned
            state.copy(
                allBooks = state.allBooks.map { book ->
                    if (book.id in bookIds) book.copy(isPinned = targetPin) else book
                },
                selectedBatchBookIds = emptySet()
            )
        }
    }

    fun batchUpdateReadingStatus(bookIds: Set<String>, status: BookReadingStatus) {
        if (bookIds.isEmpty()) return
        _uiState.update { state ->
            state.copy(
                allBooks = state.allBooks.map { book ->
                    if (book.id in bookIds) book.copy(readingStatusRaw = status.rawValue) else book
                },
                selectedBatchBookIds = emptySet()
            )
        }
    }

    fun batchDeleteBooks(bookIds: Set<String>) {
        if (bookIds.isEmpty()) return
        _uiState.update { state ->
            state.copy(
                allBooks = state.allBooks.filterNot { it.id in bookIds },
                privateBookIds = state.privateBookIds - bookIds,
                selectedBatchBookIds = state.selectedBatchBookIds - bookIds,
                actionSheetBookId = if (state.actionSheetBookId in bookIds) null else state.actionSheetBookId
            )
        }
    }

    fun selectCategory(category: BookMediaCategory?) {
        _uiState.update {
            it.copy(selectedCategory = category, isCategoryPopoutExpanded = false)
        }
    }

    fun selectCollectionFilter(collectionId: String?, bookIds: Set<String>?) {
        _uiState.update {
            it.copy(selectedCollectionId = collectionId, selectedCollectionBookIds = bookIds)
        }
    }

    fun toggleSearchBar() {
        _uiState.update { state ->
            val nextVisible = !state.isSearchBarVisible
            state.copy(
                isSearchBarVisible = nextVisible,
                searchQuery = if (nextVisible) state.searchQuery else ""
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun dismissSearchBar() {
        _uiState.update { it.copy(isSearchBarVisible = false, searchQuery = "") }
    }

    fun toggleCategoryPopout() {
        _uiState.update { it.copy(isCategoryPopoutExpanded = !it.isCategoryPopoutExpanded) }
    }

    fun setLayoutMode(mode: BookshelfLayoutMode) {
        _uiState.update { it.copy(layoutMode = mode) }
    }

    fun cycleLayoutMode() {
        _uiState.update { it.copy(layoutMode = it.layoutMode.next()) }
    }

    fun setSortMode(mode: BookshelfSortMode) {
        _uiState.update { it.copy(sortMode = mode) }
    }

    fun cycleSortMode() {
        _uiState.update { it.copy(sortMode = it.sortMode.next()) }
    }

    fun openActionSheet(book: BookEntity) {
        _uiState.update { it.copy(actionSheetBookId = book.id) }
    }

    fun dismissActionSheet() {
        _uiState.update { it.copy(actionSheetBookId = null) }
    }

    fun togglePin(bookId: String) {
        _uiState.update { state ->
            state.copy(
                allBooks = state.allBooks.map { book ->
                    if (book.id == bookId) book.copy(isPinned = !book.isPinned) else book
                },
                actionSheetBookId = null
            )
        }
    }

    fun updateReadingStatus(bookId: String, status: BookReadingStatus) {
        _uiState.update { state ->
            state.copy(
                allBooks = state.allBooks.map { book ->
                    if (book.id == bookId) book.copy(readingStatusRaw = status.rawValue) else book
                },
                actionSheetBookId = null
            )
        }
    }

    fun deleteBook(bookId: String) {
        _uiState.update { state ->
            state.copy(
                allBooks = state.allBooks.filterNot { it.id == bookId },
                actionSheetBookId = if (state.actionSheetBookId == bookId) null else state.actionSheetBookId
            )
        }
    }
}
