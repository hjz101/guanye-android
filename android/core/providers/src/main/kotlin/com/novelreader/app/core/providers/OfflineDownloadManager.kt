package com.novelreader.app.core.providers

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

enum class OfflineDownloadKind(val rawValue: String) {
    CHAPTER("chapter"),
    MANGA_PAGE("mangaPage"),
    AUDIO_EPISODE("audioEpisode")
}

sealed interface OfflineDownloadState {
    data object Queued : OfflineDownloadState
    data class Running(val progress: Double = 0.0) : OfflineDownloadState
    data object Paused : OfflineDownloadState
    data object Succeeded : OfflineDownloadState
    data class Failed(val reason: String) : OfflineDownloadState

    val isTerminal: Boolean get() = this is Succeeded || this is Failed
    val isRunning: Boolean get() = this is Running
}

data class OfflineDownloadTask(
    val id: String,
    val kind: OfflineDownloadKind,
    val bookId: String,
    val bookTitle: String,
    val title: String,
    val chapterIndex: Int = 0,
    val chapterUrl: String = "",
    val state: OfflineDownloadState = OfflineDownloadState.Queued,
    val bytesDownloaded: Long = 0L
) {
    companion object {
        fun create(
            kind: OfflineDownloadKind,
            bookId: String,
            bookTitle: String,
            title: String,
            chapterIndex: Int = 0,
            chapterUrl: String = ""
        ): OfflineDownloadTask = OfflineDownloadTask(
            id = "${kind.rawValue}-$bookId-$chapterIndex-$title",
            kind = kind,
            bookId = bookId,
            bookTitle = bookTitle,
            title = title,
            chapterIndex = chapterIndex,
            chapterUrl = chapterUrl
        )
    }
}

data class OfflineDownloadSnapshot(
    val tasks: List<OfflineDownloadTask> = emptyList(),
    val isPaused: Boolean = false,
    val wifiOnly: Boolean = true,
    val isPrivacyLocked: Boolean = false
) {
    val activeCount: Int get() = tasks.count { it.state.isRunning }
    val queuedCount: Int get() = tasks.count { it.state is OfflineDownloadState.Queued }
    val completedCount: Int get() = tasks.count { it.state is OfflineDownloadState.Succeeded }
    val failedCount: Int get() = tasks.count { it.state is OfflineDownloadState.Failed }
}

object OfflineDownloadPolicy {
    fun mayStart(wifiOnly: Boolean, isOnWifi: Boolean, hasWifiInterface: Boolean): Boolean =
        if (!wifiOnly) true else hasWifiInterface && isOnWifi

    fun clampedProgress(value: Double): Double =
        if (value.isFinite()) value.coerceIn(0.0, 1.0) else 0.0

    fun groupedBytes(tasks: List<OfflineDownloadTask>): List<Triple<String, String, Long>> {
        val groups = LinkedHashMap<String, Pair<String, Long>>()
        for (task in tasks) {
            if (task.state is OfflineDownloadState.Succeeded) {
                val prev = groups[task.bookId] ?: (task.bookTitle to 0L)
                groups[task.bookId] = prev.first to (prev.second + task.bytesDownloaded)
            }
        }
        return groups.entries
            .map { Triple(it.key, it.value.first, it.value.second) }
            .sortedByDescending { it.third }
    }

    fun isPlaying(bookId: String, activePlaybackBookId: String?): Boolean =
        activePlaybackBookId != null && activePlaybackBookId == bookId
}

/**
 * Bounded, pausable offline download queue matching iOS `OfflineDownloadManager` (`OfflineDownloadQueue.swift`).
 * Execution is injected via [configureRunner] so unit tests and UI remain completely decoupled from transport.
 */
class OfflineDownloadManager(
    maxConcurrent: Int = 3,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val isOnWifiProvider: () -> Boolean = { true },
    private val hasWifiInterfaceProvider: () -> Boolean = { true }
) {
    val maxConcurrent: Int = maxConcurrent.coerceIn(1, 4)

    private val lock = Any()
    private val tasksList = mutableListOf<OfflineDownloadTask>()
    private val activeJobs = mutableMapOf<String, Pair<String, Job>>()
    private var isPaused = false
    private var wifiOnly = true
    private var isPrivacyLocked = false
    private var privacyGeneration = 0L
    private var runner: (suspend (OfflineDownloadTask) -> Long)? = null

    @Volatile
    var activePlaybackBookId: String? = null

    private val _snapshot = MutableStateFlow(OfflineDownloadSnapshot())
    val snapshot: StateFlow<OfflineDownloadSnapshot> = _snapshot.asStateFlow()

    fun configureRunner(taskRunner: suspend (OfflineDownloadTask) -> Long) {
        synchronized(lock) {
            runner = taskRunner
            pumpLocked()
            publishLocked()
        }
    }

    fun enqueue(newTasks: List<OfflineDownloadTask>) {
        synchronized(lock) {
            val existingIds = tasksList.mapTo(mutableSetOf()) { it.id }
            val additions = newTasks.filter { !it.state.isTerminal && existingIds.add(it.id) }
            if (additions.isEmpty()) return
            tasksList.addAll(additions)
            pumpLocked()
            publishLocked()
        }
    }

    fun pause() {
        synchronized(lock) {
            isPaused = true
            stopExecutionLocked()
            for (i in tasksList.indices) {
                if (tasksList[i].state.isRunning) {
                    tasksList[i] = tasksList[i].copy(state = OfflineDownloadState.Paused)
                }
            }
            publishLocked()
        }
    }

    fun resume() {
        synchronized(lock) {
            isPaused = false
            for (i in tasksList.indices) {
                if (tasksList[i].state is OfflineDownloadState.Paused) {
                    tasksList[i] = tasksList[i].copy(state = OfflineDownloadState.Queued)
                }
            }
            pumpLocked()
            publishLocked()
        }
    }

    fun cancel(taskId: String) {
        synchronized(lock) {
            activeJobs.remove(taskId)?.second?.cancel()
            tasksList.removeAll { it.id == taskId }
            pumpLocked()
            publishLocked()
        }
    }

    fun cancelDownloadsForBook(bookId: String) {
        synchronized(lock) {
            val doomed = tasksList.filter { it.bookId == bookId && !it.state.isTerminal }.map { it.id }.toSet()
            doomed.forEach { activeJobs.remove(it)?.second?.cancel() }
            tasksList.removeAll { it.bookId == bookId && !it.state.isTerminal }
            pumpLocked()
            publishLocked()
        }
    }

    fun retry(taskId: String) {
        synchronized(lock) {
            val idx = tasksList.indexOfFirst { it.id == taskId }
            if (idx >= 0 && tasksList[idx].state is OfflineDownloadState.Failed) {
                tasksList[idx] = tasksList[idx].copy(state = OfflineDownloadState.Queued, bytesDownloaded = 0L)
                pumpLocked()
                publishLocked()
            }
        }
    }

    fun retryAllFailed(): Int = synchronized(lock) {
        var count = 0
        for (i in tasksList.indices) {
            if (tasksList[i].state is OfflineDownloadState.Failed) {
                tasksList[i] = tasksList[i].copy(state = OfflineDownloadState.Queued, bytesDownloaded = 0L)
                count++
            }
        }
        if (count > 0) {
            pumpLocked()
            publishLocked()
        }
        count
    }

    fun setWifiOnly(enabled: Boolean) {
        synchronized(lock) {
            wifiOnly = enabled
            if (!OfflineDownloadPolicy.mayStart(wifiOnly, isOnWifiProvider(), hasWifiInterfaceProvider())) {
                requeueActiveLocked()
            } else {
                pumpLocked()
            }
            publishLocked()
        }
    }

    fun setPrivacyLocked(locked: Boolean) {
        synchronized(lock) {
            if (locked == isPrivacyLocked) return
            isPrivacyLocked = locked
            privacyGeneration++
            if (locked) requeueActiveLocked() else pumpLocked()
            publishLocked()
        }
    }

    fun clearCompleted() {
        synchronized(lock) {
            tasksList.removeAll { it.state.isTerminal }
            publishLocked()
        }
    }

    fun clearCacheForBook(bookId: String, onDeleteFiles: (String) -> Unit): Boolean {
        if (OfflineDownloadPolicy.isPlaying(bookId, activePlaybackBookId)) return false
        cancelDownloadsForBook(bookId)
        onDeleteFiles(bookId)
        synchronized(lock) {
            tasksList.removeAll { it.bookId == bookId && it.state is OfflineDownloadState.Succeeded }
            publishLocked()
        }
        return true
    }

    private fun stopExecutionLocked() {
        activeJobs.values.forEach { it.second.cancel() }
        activeJobs.clear()
    }

    private fun requeueActiveLocked() {
        stopExecutionLocked()
        for (i in tasksList.indices) {
            if (tasksList[i].state.isRunning) {
                tasksList[i] = tasksList[i].copy(state = OfflineDownloadState.Queued)
            }
        }
    }

    private fun pumpLocked() {
        if (isPaused || isPrivacyLocked) return
        if (!OfflineDownloadPolicy.mayStart(wifiOnly, isOnWifiProvider(), hasWifiInterfaceProvider())) return
        val activeRunner = runner ?: return

        while (activeJobs.size < maxConcurrent) {
            val nextIdx = tasksList.indexOfFirst { it.state is OfflineDownloadState.Queued && it.id !in activeJobs }
            if (nextIdx < 0) break

            val task = tasksList[nextIdx]
            val token = UUID.randomUUID().toString()
            val gen = privacyGeneration
            tasksList[nextIdx] = task.copy(state = OfflineDownloadState.Running(0.0))

            val job = scope.launch {
                val outcome = runCatching { activeRunner(task) }
                synchronized(lock) {
                    if (activeJobs[task.id]?.first != token) return@synchronized
                    activeJobs.remove(task.id)
                    val idx = tasksList.indexOfFirst { it.id == task.id }
                    if (idx >= 0 && gen == privacyGeneration && !isPrivacyLocked) {
                        outcome.fold(
                            onSuccess = { bytes ->
                                tasksList[idx] = tasksList[idx].copy(
                                    state = OfflineDownloadState.Succeeded,
                                    bytesDownloaded = bytes.coerceAtLeast(0L)
                                )
                            },
                            onFailure = { err ->
                                if (err !is CancellationException) {
                                    tasksList[idx] = tasksList[idx].copy(
                                        state = OfflineDownloadState.Failed(err.message ?: "下载失败")
                                    )
                                }
                            }
                        )
                    }
                    pumpLocked()
                    publishLocked()
                }
            }
            activeJobs[task.id] = token to job
        }
    }

    private fun publishLocked() {
        _snapshot.value = OfflineDownloadSnapshot(
            tasks = tasksList.toList(),
            isPaused = isPaused,
            wifiOnly = wifiOnly,
            isPrivacyLocked = isPrivacyLocked
        )
    }
}
