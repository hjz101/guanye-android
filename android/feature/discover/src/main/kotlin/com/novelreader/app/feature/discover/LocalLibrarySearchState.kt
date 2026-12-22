package com.novelreader.app.feature.discover

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class SearchOverlayMode(val displayName: String) {
    ONLINE_AGGREGATE("全网聚合搜书"),
    LOCAL_LIBRARY("本地全库检索")
}

data class LocalLibraryHitUi(
    val id: String,
    val bookId: String,
    val bookTitle: String,
    val matchKindLabel: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val charOffset: Int,
    val snippet: String
)

data class LocalLibrarySearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val hits: List<LocalLibraryHitUi> = emptyList(),
    val selectedMatchKind: String? = null,
    val errorMessage: String? = null
) {
    val availableMatchKinds: List<String>
        get() = hits.map { it.matchKindLabel }.distinct()

    val filteredHits: List<LocalLibraryHitUi>
        get() = if (selectedMatchKind == null) hits
        else hits.filter { it.matchKindLabel == selectedMatchKind }
}

/**
 * Pure, unit-testable state holder for Local Full-Library Search inside `SearchOverlayScreen`.
 */
class LocalLibrarySearchStateHolder {
    private val _uiState = MutableStateFlow(LocalLibrarySearchUiState())
    val uiState: StateFlow<LocalLibrarySearchUiState> = _uiState.asStateFlow()

    fun updateQuery(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    fun startSearch(rawQuery: String): String? {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(query = "", isSearching = false, hits = emptyList(), errorMessage = null) }
            return null
        }
        _uiState.update {
            it.copy(
                query = trimmed,
                isSearching = true,
                selectedMatchKind = null,
                errorMessage = null
            )
        }
        return trimmed
    }

    fun setResults(hits: List<LocalLibraryHitUi>, errorMessage: String? = null) {
        _uiState.update {
            it.copy(
                isSearching = false,
                hits = hits,
                errorMessage = errorMessage
            )
        }
    }

    fun selectMatchKind(kind: String?) {
        _uiState.update { it.copy(selectedMatchKind = kind) }
    }

    fun clear() {
        _uiState.update { LocalLibrarySearchUiState() }
    }
}
