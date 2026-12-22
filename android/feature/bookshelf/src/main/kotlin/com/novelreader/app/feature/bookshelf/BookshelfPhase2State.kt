package com.novelreader.app.feature.bookshelf

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * UI state for the Bookshelf Update Radar floating Liquid Glass progress capsule.
 * Mirrors iOS `BookshelfUpdateRadar` counters (active / succeeded / failed / cancelled + auto-precache).
 */
data class BookshelfRadarUiState(
    val isRunning: Boolean = false,
    val totalCount: Int = 0,
    val activeCount: Int = 0,
    val succeededCount: Int = 0,
    val failedCount: Int = 0,
    val cancelledCount: Int = 0,
    val newlyUpdatedBookCount: Int = 0,
    val autoPrecacheLatestChapter: Boolean = true,
    val isCollapsed: Boolean = false,
    val lastMessage: String? = null
) {
    val completedCount: Int
        get() = (succeededCount + failedCount + cancelledCount).coerceAtMost(totalCount)

    val progressFraction: Float
        get() = if (totalCount <= 0) 0f else (completedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)

    val isVisible: Boolean
        get() = isRunning || lastMessage != null
}

class BookshelfRadarStateHolder(
    initialAutoPrecache: Boolean = true
) {
    private val _uiState = MutableStateFlow(
        BookshelfRadarUiState(autoPrecacheLatestChapter = initialAutoPrecache)
    )
    val uiState: StateFlow<BookshelfRadarUiState> = _uiState.asStateFlow()

    fun startRadar(totalBooks: Int) {
        if (totalBooks <= 0) {
            _uiState.update {
                it.copy(
                    isRunning = false,
                    totalCount = 0,
                    activeCount = 0,
                    succeededCount = 0,
                    failedCount = 0,
                    cancelledCount = 0,
                    newlyUpdatedBookCount = 0,
                    lastMessage = "当前书架没有可检查更新的在线书籍"
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isRunning = true,
                totalCount = totalBooks,
                activeCount = 0,
                succeededCount = 0,
                failedCount = 0,
                cancelledCount = 0,
                newlyUpdatedBookCount = 0,
                isCollapsed = false,
                lastMessage = "追更雷达扫描中（3 路并发 · 单书限时 30s）"
            )
        }
    }

    fun updateProgress(
        activeCount: Int,
        succeededCount: Int,
        failedCount: Int,
        cancelledCount: Int,
        newlyUpdatedBookCount: Int
    ) {
        _uiState.update {
            it.copy(
                activeCount = activeCount.coerceAtLeast(0),
                succeededCount = succeededCount.coerceAtLeast(0),
                failedCount = failedCount.coerceAtLeast(0),
                cancelledCount = cancelledCount.coerceAtLeast(0),
                newlyUpdatedBookCount = newlyUpdatedBookCount.coerceAtLeast(0)
            )
        }
    }

    fun cancelRadar() {
        _uiState.update { state ->
            if (!state.isRunning) return@update state
            val remaining = (state.totalCount - state.succeededCount - state.failedCount).coerceAtLeast(0)
            state.copy(
                isRunning = false,
                activeCount = 0,
                cancelledCount = maxOf(state.cancelledCount, remaining),
                lastMessage = "已取消追更扫描"
            )
        }
    }

    fun finishRadar(summaryMessage: String? = null) {
        _uiState.update { state ->
            val msg = summaryMessage ?: if (state.newlyUpdatedBookCount > 0) {
                "追更完成：发现 ${state.newlyUpdatedBookCount} 本更新"
            } else {
                "追更完成：暂无新章节"
            }
            state.copy(
                isRunning = false,
                activeCount = 0,
                lastMessage = msg
            )
        }
    }

    fun toggleAutoPrecache() {
        _uiState.update { it.copy(autoPrecacheLatestChapter = !it.autoPrecacheLatestChapter) }
    }

    fun toggleCollapsed() {
        _uiState.update { it.copy(isCollapsed = !it.isCollapsed) }
    }

    fun dismissBanner() {
        _uiState.update { state ->
            if (state.isRunning) state.copy(isCollapsed = true)
            else state.copy(lastMessage = null)
        }
    }
}

enum class OfflineDownloadTaskStatus(val displayName: String) {
    QUEUED("排队中"),
    RUNNING("缓存中"),
    PAUSED("已暂停"),
    COMPLETED("已完成"),
    FAILED("失败"),
    CANCELLED("已取消")
}

data class OfflineDownloadTaskUi(
    val id: String,
    val bookId: String,
    val bookTitle: String,
    val completedChapters: Int,
    val totalChapters: Int,
    val status: OfflineDownloadTaskStatus,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalChapters <= 0) 0f
        else (completedChapters.toFloat() / totalChapters.toFloat()).coerceIn(0f, 1f)
}

data class OfflineDownloadCenterUiState(
    val tasks: List<OfflineDownloadTaskUi> = emptyList()
) {
    val activeTasks: List<OfflineDownloadTaskUi>
        get() = tasks.filter {
            it.status == OfflineDownloadTaskStatus.RUNNING ||
                it.status == OfflineDownloadTaskStatus.QUEUED ||
                it.status == OfflineDownloadTaskStatus.PAUSED
        }

    val finishedTasks: List<OfflineDownloadTaskUi>
        get() = tasks.filter {
            it.status == OfflineDownloadTaskStatus.COMPLETED ||
                it.status == OfflineDownloadTaskStatus.FAILED ||
                it.status == OfflineDownloadTaskStatus.CANCELLED
        }
}

class OfflineDownloadCenterStateHolder(
    initialTasks: List<OfflineDownloadTaskUi> = emptyList()
) {
    private val _uiState = MutableStateFlow(OfflineDownloadCenterUiState(tasks = initialTasks))
    val uiState: StateFlow<OfflineDownloadCenterUiState> = _uiState.asStateFlow()

    fun setTasks(tasks: List<OfflineDownloadTaskUi>) {
        _uiState.update { it.copy(tasks = tasks) }
    }

    fun pauseTask(taskId: String) {
        updateTaskStatus(taskId, OfflineDownloadTaskStatus.PAUSED)
    }

    fun resumeTask(taskId: String) {
        updateTaskStatus(taskId, OfflineDownloadTaskStatus.RUNNING)
    }

    fun cancelTask(taskId: String) {
        updateTaskStatus(taskId, OfflineDownloadTaskStatus.CANCELLED)
    }

    fun clearFinished() {
        _uiState.update { state ->
            state.copy(
                tasks = state.tasks.filterNot {
                    it.status == OfflineDownloadTaskStatus.COMPLETED ||
                        it.status == OfflineDownloadTaskStatus.FAILED ||
                        it.status == OfflineDownloadTaskStatus.CANCELLED
                }
            )
        }
    }

    private fun updateTaskStatus(taskId: String, status: OfflineDownloadTaskStatus) {
        _uiState.update { state ->
            state.copy(
                tasks = state.tasks.map { task ->
                    if (task.id == taskId) task.copy(status = status) else task
                }
            )
        }
    }
}

data class WiFiReceivedFileUi(
    val id: String,
    val fileName: String,
    val byteCount: Long,
    val statusText: String
)

data class WiFiTransferUiState(
    val isRunning: Boolean = false,
    val lanUrl: String? = null,
    val accessToken: String? = null,
    val receivedFiles: List<WiFiReceivedFileUi> = emptyList(),
    val statusMessage: String? = null
)

class WiFiTransferStateHolder {
    private val _uiState = MutableStateFlow(WiFiTransferUiState())
    val uiState: StateFlow<WiFiTransferUiState> = _uiState.asStateFlow()

    fun setRunning(lanUrl: String, token: String) {
        _uiState.update {
            it.copy(
                isRunning = true,
                lanUrl = lanUrl,
                accessToken = token,
                statusMessage = "请在电脑或 iOS 浏览器访问下方地址传书"
            )
        }
    }

    fun setStopped() {
        _uiState.update {
            it.copy(
                isRunning = false,
                lanUrl = null,
                accessToken = null,
                statusMessage = "局域网 Wi-Fi 传书已关闭"
            )
        }
    }

    fun recordReceivedFile(file: WiFiReceivedFileUi) {
        _uiState.update { state ->
            state.copy(
                receivedFiles = listOf(file) + state.receivedFiles.take(49),
                statusMessage = "已接收：${file.fileName}"
            )
        }
    }

    fun clearLog() {
        _uiState.update { it.copy(receivedFiles = emptyList()) }
    }
}
