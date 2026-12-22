package com.novelreader.app.core.providers

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Cooperative budget & cancellation handle for a Legado rule execution or Update Radar book check.
 */
class LegadoExecutionBudget(
    val timeoutMs: Long,
    private val clockMs: () -> Long = System::currentTimeMillis
) {
    private val deadlineMs: Long = clockMs() + timeoutMs.coerceAtLeast(0L)
    private val cancelled = AtomicBoolean(false)

    val isCancelled: Boolean get() = cancelled.get()
    val remainingMs: Long get() = (deadlineMs - clockMs()).coerceAtLeast(0L)

    fun cancel() {
        cancelled.set(true)
    }

    fun check() {
        if (cancelled.get()) throw CancellationException("书源执行已取消")
        if (remainingMs <= 0L) throw BookProviderException.Timeout("书源执行超过时间预算")
    }
}

sealed interface RadarBookOutcome<out T> {
    data class Success<T>(val bookId: String, val value: T) : RadarBookOutcome<T>
    data class TimedOut(val bookId: String) : RadarBookOutcome<Nothing>
    data class Cancelled(val bookId: String) : RadarBookOutcome<Nothing>
    data class Failed(val bookId: String, val error: Throwable) : RadarBookOutcome<Nothing>
}

/**
 * Shared execution pool enforcing the exact iOS Legado & Update Radar concurrency contract:
 * - Shared **4 execution workers** (`WORKER_LIMIT = 4`) across all Legado operations.
 * - Update Radar defaults to **3-way concurrency** (`DEFAULT_RADAR_CONCURRENCY = 3`).
 * - Per-book Update Radar timeout is **30 seconds** (`RADAR_PER_BOOK_TIMEOUT_MS = 30_000L`),
 *   covering both worker queuing and optional latest-chapter prefetch.
 * - Late-result writeback prevention: once a radar session is cancelled (e.g. privacy lock
 *   triggered or user cancelled), stale completions NEVER invoke `onCommit`.
 */
class LegadoExecutionPool(
    val workerLimit: Int = WORKER_LIMIT,
    val radarConcurrency: Int = DEFAULT_RADAR_CONCURRENCY,
    val radarPerBookTimeoutMs: Long = RADAR_PER_BOOK_TIMEOUT_MS
) {
    private val workerSemaphore = Semaphore(workerLimit.coerceAtLeast(1))
    private val radarSemaphore = Semaphore(radarConcurrency.coerceAtLeast(1))
    private val activeRadarGeneration = AtomicLong(0L)

    /**
     * Runs a single Legado task under the shared 4-worker pool and a hard timeout budget.
     */
    suspend fun <T> runWithWorker(
        timeoutMs: Long = radarPerBookTimeoutMs,
        block: suspend (LegadoExecutionBudget) -> T
    ): T {
        val budget = LegadoExecutionBudget(timeoutMs)
        return try {
            withTimeout(timeoutMs) {
                workerSemaphore.withPermit {
                    budget.check()
                    val result = block(budget)
                    budget.check()
                    result
                }
            }
        } catch (e: TimeoutCancellationException) {
            budget.cancel()
            throw BookProviderException.Timeout("书源执行超过时间预算 (${timeoutMs}ms)")
        } catch (e: CancellationException) {
            budget.cancel()
            throw e
        }
    }

    /**
     * Cancels any active Update Radar generation (for example when Biometric Privacy Lock engages),
     * preventing late in-flight results from writing back to Room/bookshelf state.
     */
    fun cancelActiveRadarSession(): Long = activeRadarGeneration.incrementAndGet()

    /**
     * Runs an Update Radar batch across [bookIds] with:
     * - At most [radarConcurrency] (default 3) books concurrently
     * - Shared [workerLimit] (default 4) worker slots
     * - Per-book total budget [perBookTimeoutMs] (default 30s) covering queue wait + execution
     * - Generation-guarded [onCommit] preventing stale writeback after [cancelActiveRadarSession]
     */
    suspend fun <T> runUpdateRadar(
        bookIds: List<String>,
        perBookTimeoutMs: Long = radarPerBookTimeoutMs,
        onCommit: suspend (bookId: String, value: T) -> Unit = { _, _ -> },
        checkBook: suspend (bookId: String, budget: LegadoExecutionBudget) -> T
    ): List<RadarBookOutcome<T>> {
        val generation = activeRadarGeneration.incrementAndGet()
        return coroutineScope {
            bookIds.map { bookId ->
                async {
                    val budget = LegadoExecutionBudget(perBookTimeoutMs)
                    try {
                        // Budget starts BEFORE queuing so 30s covers queuing + execution + prefetch
                        val value = withTimeout(perBookTimeoutMs) {
                            radarSemaphore.withPermit {
                                if (activeRadarGeneration.get() != generation) {
                                    throw CancellationException("追更雷达已被中断")
                                }
                                workerSemaphore.withPermit {
                                    if (activeRadarGeneration.get() != generation) {
                                        throw CancellationException("追更雷达已被中断")
                                    }
                                    budget.check()
                                    checkBook(bookId, budget)
                                }
                            }
                        }
                        // Late-result writeback guard: never commit if session was superseded/cancelled
                        if (activeRadarGeneration.get() != generation) {
                            RadarBookOutcome.Cancelled(bookId)
                        } else {
                            onCommit(bookId, value)
                            RadarBookOutcome.Success(bookId, value)
                        }
                    } catch (_: TimeoutCancellationException) {
                        budget.cancel()
                        RadarBookOutcome.TimedOut(bookId)
                    } catch (_: CancellationException) {
                        budget.cancel()
                        RadarBookOutcome.Cancelled(bookId)
                    } catch (e: BookProviderException.Timeout) {
                        budget.cancel()
                        RadarBookOutcome.TimedOut(bookId)
                    } catch (t: Throwable) {
                        RadarBookOutcome.Failed(bookId, t)
                    }
                }
            }.awaitAll()
        }
    }

    companion object {
        const val WORKER_LIMIT = 4
        const val DEFAULT_RADAR_CONCURRENCY = 3
        const val RADAR_PER_BOOK_TIMEOUT_MS = 30_000L
    }
}
