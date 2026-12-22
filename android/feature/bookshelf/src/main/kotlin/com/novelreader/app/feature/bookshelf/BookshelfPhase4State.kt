package com.novelreader.app.feature.bookshelf

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookReadingStatus
import com.novelreader.app.core.theme.AppSkinPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

// MARK: - Bookshelf Health Check State

enum class BookshelfHealthSeverity(val displayName: String) {
    ERROR("异常"),
    WARNING("警告"),
    INFO("提示")
}

data class BookshelfHealthIssueUi(
    val id: String,
    val bookId: String?,
    val bookTitle: String,
    val severity: BookshelfHealthSeverity,
    val category: String,
    val description: String,
    val fixLabel: String = "修复"
)

data class BookshelfHealthUiState(
    val issues: List<BookshelfHealthIssueUi> = emptyList(),
    val isScanning: Boolean = false,
    val statusMessage: String? = null
) {
    val errorCount: Int get() = issues.count { it.severity == BookshelfHealthSeverity.ERROR }
    val warningCount: Int get() = issues.count { it.severity == BookshelfHealthSeverity.WARNING }
}

class BookshelfHealthStateHolder(
    initialIssues: List<BookshelfHealthIssueUi> = emptyList()
) {
    private val _uiState = MutableStateFlow(BookshelfHealthUiState(issues = initialIssues))
    val uiState: StateFlow<BookshelfHealthUiState> = _uiState.asStateFlow()

    fun setScanning(scanning: Boolean) {
        _uiState.update { it.copy(isScanning = scanning) }
    }

    fun setIssues(issues: List<BookshelfHealthIssueUi>, message: String? = null) {
        _uiState.update {
            it.copy(
                issues = issues,
                isScanning = false,
                statusMessage = message ?: if (issues.isEmpty()) "书架健康，未发现异常" else "发现 ${issues.size} 项可优化问题"
            )
        }
    }

    fun markIssueFixed(issueId: String) {
        _uiState.update { state ->
            state.copy(
                issues = state.issues.filterNot { it.id == issueId },
                statusMessage = "已处理该项问题"
            )
        }
    }

    fun clearAllIssues() {
        _uiState.update { it.copy(issues = emptyList(), statusMessage = "已清理全部可自动修复问题") }
    }
}

// MARK: - Fatten Goal Manager State

data class FattenGoalBookUi(
    val bookId: String,
    val bookTitle: String,
    val unreadChapters: Int,
    val targetChapters: Int
) {
    val isReady: Boolean get() = unreadChapters >= targetChapters
    val progressFraction: Float
        get() = if (targetChapters <= 0) 1f else (unreadChapters.toFloat() / targetChapters.toFloat()).coerceIn(0f, 1f)
}

data class FattenGoalUiState(
    val books: List<FattenGoalBookUi> = emptyList()
) {
    val readyCount: Int get() = books.count { it.isReady }
}

class FattenGoalStateHolder(
    initialBooks: List<FattenGoalBookUi> = emptyList()
) {
    private val _uiState = MutableStateFlow(FattenGoalUiState(books = initialBooks))
    val uiState: StateFlow<FattenGoalUiState> = _uiState.asStateFlow()

    fun syncFromBooks(allBooks: List<BookEntity>) {
        val fattening = allBooks
            .filter { it.isInBookshelf && it.readingStatus == BookReadingStatus.FATTENING }
            .map { book ->
                FattenGoalBookUi(
                    bookId = book.id,
                    bookTitle = book.title,
                    unreadChapters = book.unreadChapterCount,
                    targetChapters = book.resolvedFattenTarget
                )
            }
            .sortedByDescending { it.isReady }
        _uiState.update { it.copy(books = fattening) }
    }

    fun setTargetChapters(bookId: String, target: Int) {
        val clamped = target.coerceIn(5, 500)
        _uiState.update { state ->
            state.copy(
                books = state.books.map { item ->
                    if (item.bookId == bookId) item.copy(targetChapters = clamped) else item
                }
            )
        }
    }
}

// MARK: - Book Collections State

data class BookCollectionUi(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val bookIds: Set<String> = emptySet()
)

data class BookCollectionUiState(
    val collections: List<BookCollectionUi> = emptyList(),
    val activeCollectionId: String? = null
) {
    val activeCollection: BookCollectionUi?
        get() = collections.firstOrNull { it.id == activeCollectionId }
}

class BookCollectionStateHolder(
    initialCollections: List<BookCollectionUi> = emptyList()
) {
    private val _uiState = MutableStateFlow(BookCollectionUiState(collections = initialCollections))
    val uiState: StateFlow<BookCollectionUiState> = _uiState.asStateFlow()

    fun setCollections(collections: List<BookCollectionUi>) {
        _uiState.update { state ->
            val validActive = state.activeCollectionId?.takeIf { id -> collections.any { it.id == id } }
            state.copy(collections = collections, activeCollectionId = validActive)
        }
    }

    fun createCollection(name: String): BookCollectionUi? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val created = BookCollectionUi(name = clean)
        _uiState.update { it.copy(collections = it.collections + created) }
        return created
    }

    fun toggleBookInCollection(collectionId: String, bookId: String) {
        _uiState.update { state ->
            state.copy(
                collections = state.collections.map { col ->
                    if (col.id == collectionId) {
                        val next = if (bookId in col.bookIds) col.bookIds - bookId else col.bookIds + bookId
                        col.copy(bookIds = next)
                    } else col
                }
            )
        }
    }

    fun deleteCollection(collectionId: String) {
        _uiState.update { state ->
            state.copy(
                collections = state.collections.filterNot { it.id == collectionId },
                activeCollectionId = if (state.activeCollectionId == collectionId) null else state.activeCollectionId
            )
        }
    }

    fun selectActiveCollection(collectionId: String?) {
        _uiState.update { it.copy(activeCollectionId = collectionId) }
    }
}

// MARK: - Booklist Poster Studio

enum class BooklistPosterPaper(val displayName: String) {
    WARM_LINEN("暖白"),
    PARCHMENT("宣纸"),
    CELADON("青瓷"),
    WALNUT_NIGHT("胡桃夜");

    fun resolveColors(): AppSkinPalette.QuotePaperColors = when (this) {
        WARM_LINEN -> AppSkinPalette.QuotePaperColors.WarmLinen
        PARCHMENT -> AppSkinPalette.QuotePaperColors.Parchment
        CELADON -> AppSkinPalette.QuotePaperColors.Celadon
        WALNUT_NIGHT -> AppSkinPalette.QuotePaperColors.WalnutNight
    }
}
