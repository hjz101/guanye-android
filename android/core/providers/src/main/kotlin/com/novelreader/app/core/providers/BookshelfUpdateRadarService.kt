package com.novelreader.app.core.providers

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookMediaCategory
import com.novelreader.app.core.model.BookProgressLogic
import com.novelreader.app.core.model.BookmarkEntity
import com.novelreader.app.core.model.ChapterEntity
import com.novelreader.app.core.model.ChapterMeta
import com.novelreader.app.core.model.DirectoryMergeResult
import com.novelreader.app.core.model.ReaderNoteEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

sealed interface RadarEntryState {
    data object Checking : RadarEntryState
    data class CachingLatest(val addedCount: Int) : RadarEntryState
    data class Succeeded(val addedCount: Int, val cachedLatest: Boolean = false) : RadarEntryState
    data class Failed(val reason: String) : RadarEntryState
    data object Cancelled : RadarEntryState

    val isPending: Boolean get() = this is Checking || this is CachingLatest
}

data class RadarBookEntry(
    val bookId: String,
    val title: String,
    val state: RadarEntryState = RadarEntryState.Checking
)

data class RadarBatchState(
    val isRunning: Boolean = false,
    val autoPrecacheLatestChapter: Boolean = false,
    val entries: List<RadarBookEntry> = emptyList()
) {
    val activeCount: Int get() = entries.count { it.state.isPending }
    val succeededCount: Int get() = entries.count { it.state is RadarEntryState.Succeeded }
    val failedCount: Int get() = entries.count { it.state is RadarEntryState.Failed }
    val cancelledCount: Int get() = entries.count { it.state is RadarEntryState.Cancelled }
    val totalNewChapters: Int get() = entries.sumOf { (it.state as? RadarEntryState.Succeeded)?.addedCount ?: 0 }
}

data class RadarBookJob(
    val book: BookEntity,
    val existingChapters: List<ChapterEntity>,
    val provider: BookContentProvider,
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val notes: List<ReaderNoteEntity> = emptyList()
) {
    val descriptor: BookDescriptor
        get() = BookDescriptor(
            id = book.id,
            title = book.title,
            sourceType = book.sourceType,
            sourceIdentifier = book.sourceIdentifier,
            bookUrl = book.bookURL,
            tocUrl = book.tocURL
        )
}

/**
 * Bookshelf Update Radar coordinator matching iOS `BookshelfUpdateCoordinator`:
 * - Uses shared [LegadoExecutionPool] (4 workers, 3-way radar concurrency, 30s per-book timeout covering queue + fetch + optional precache)
 * - Supports cancellation & privacy-lock immediate abort (`setPrivacyLocked(true)`)
 * - Drops late-finishing results after cancellation/privacy-lock (never writes stale state back)
 * - Uses [BookProgressLogic.mergeOnlineDirectory] to update `unreadChapterCount`, `lastUnreadCheckAt`, and `lastNewChapterAt`
 * - Supports optional `autoPrecacheLatestChapter` toggle to pre-download the newly discovered latest chapter inside the same 30s budget
 */
class BookshelfUpdateRadarService(
    private val pool: LegadoExecutionPool = LegadoExecutionPool(),
    private val clockMs: () -> Long = System::currentTimeMillis
) {
    private val lock = Any()
    private val generation = AtomicLong(0L)
    private val privacyLocked = AtomicBoolean(false)

    private val _state = MutableStateFlow(RadarBatchState())
    val state: StateFlow<RadarBatchState> = _state.asStateFlow()

    val isPrivacyLocked: Boolean get() = privacyLocked.get()

    fun setAutoPrecacheLatestChapter(enabled: Boolean) {
        synchronized(lock) {
            _state.value = _state.value.copy(autoPrecacheLatestChapter = enabled)
        }
    }

    fun setPrivacyLocked(locked: Boolean) {
        privacyLocked.set(locked)
        if (locked) cancel()
    }

    fun cancel() {
        generation.incrementAndGet()
        pool.cancelActiveRadarSession()
        synchronized(lock) {
            val cur = _state.value
            if (!cur.isRunning && cur.entries.none { it.state.isPending }) return
            _state.value = cur.copy(
                isRunning = false,
                entries = cur.entries.map { entry ->
                    if (entry.state.isPending) entry.copy(state = RadarEntryState.Cancelled) else entry
                }
            )
        }
    }

    fun dismiss() {
        cancel()
        synchronized(lock) {
            _state.value = _state.value.copy(isRunning = false, entries = emptyList())
        }
    }

    /**
     * Runs a full Update Radar pass across [jobs].
     * [onCommitMerge] is called ONLY when the batch generation is still active (never after cancel/privacy lock).
     */
    suspend fun runCheck(
        jobs: List<RadarBookJob>,
        autoPrecacheLatestChapter: Boolean = _state.value.autoPrecacheLatestChapter,
        perBookTimeoutMs: Long = pool.radarPerBookTimeoutMs,
        onCommitMerge: suspend (DirectoryMergeResult) -> Unit = {}
    ): RadarBatchState {
        if (privacyLocked.get() || jobs.isEmpty()) {
            return _state.value
        }
        val filtered = jobs.filter { it.book.sourceType.mediaCategory == BookMediaCategory.NOVEL && !it.book.autoUpdateDisabled }
        if (filtered.isEmpty()) return _state.value

        val batchGen = generation.incrementAndGet()
        val jobMap = filtered.associateBy { it.book.id }

        synchronized(lock) {
            _state.value = RadarBatchState(
                isRunning = true,
                autoPrecacheLatestChapter = autoPrecacheLatestChapter,
                entries = filtered.map { RadarBookEntry(it.book.id, it.book.title, RadarEntryState.Checking) }
            )
        }

        val outcomes = pool.runUpdateRadar(
            bookIds = filtered.map { it.book.id },
            perBookTimeoutMs = perBookTimeoutMs,
            onCommit = { bookId, mergeAndCached ->
                if (generation.get() != batchGen || privacyLocked.get()) return@runUpdateRadar
                val (mergeResult, cachedLatest) = mergeAndCached
                onCommitMerge(mergeResult)
                updateEntry(batchGen, bookId, RadarEntryState.Succeeded(mergeResult.addedCount, cachedLatest))
            }
        ) { bookId, budget ->
            val job = jobMap.getValue(bookId)
            budget.check()
            if (generation.get() != batchGen || privacyLocked.get()) throw CancellationException("追更雷达已中断")

            val fetched: List<ChapterMeta> = job.provider.fetchChapters(job.descriptor)
            budget.check()
            if (generation.get() != batchGen || privacyLocked.get()) throw CancellationException("追更雷达已中断")

            var mergeResult = BookProgressLogic.mergeOnlineDirectory(
                book = job.book,
                existingChapters = job.existingChapters,
                fetched = fetched,
                discoveredAt = clockMs(),
                bookmarks = job.bookmarks,
                notes = job.notes
            )

            var cachedLatest = false
            if (autoPrecacheLatestChapter && mergeResult.addedCount > 0 && mergeResult.chapters.isNotEmpty()) {
                val latest = mergeResult.chapters.maxByOrNull { it.index }
                if (latest != null && latest.cachedContent.isNullOrEmpty()) {
                    updateEntry(batchGen, bookId, RadarEntryState.CachingLatest(mergeResult.addedCount))
                    budget.check()
                    val latestMeta = ChapterMeta(latest.index, latest.title, latest.url)
                    val content = runCatching { job.provider.fetchContent(job.descriptor, latestMeta) }.getOrNull()
                    if (!content.isNullOrBlank()) {
                        cachedLatest = true
                        val updatedChapters = mergeResult.chapters.map { ch ->
                            if (ch.id == latest.id) ch.copy(cachedContent = content) else ch
                        }
                        mergeResult = mergeResult.copy(chapters = updatedChapters)
                    }
                }
            }
            mergeResult to cachedLatest
        }

        for (outcome in outcomes) {
            when (outcome) {
                is RadarBookOutcome.TimedOut ->
                    updateEntry(batchGen, outcome.bookId, RadarEntryState.Failed("检查超时"))
                is RadarBookOutcome.Cancelled ->
                    updateEntry(batchGen, outcome.bookId, RadarEntryState.Cancelled)
                is RadarBookOutcome.Failed ->
                    updateEntry(batchGen, outcome.bookId, RadarEntryState.Failed(outcome.error.message ?: "检查失败"))
                is RadarBookOutcome.Success -> Unit
            }
        }

        synchronized(lock) {
            if (generation.get() == batchGen) {
                _state.value = _state.value.copy(isRunning = false)
            }
            return _state.value
        }
    }

    private fun updateEntry(batchGen: Long, bookId: String, newState: RadarEntryState) {
        synchronized(lock) {
            if (generation.get() != batchGen) return
            val cur = _state.value
            _state.value = cur.copy(
                entries = cur.entries.map { if (it.bookId == bookId) it.copy(state = newState) else it }
            )
        }
    }
}
