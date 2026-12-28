package com.novelreader.app.core.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

enum class BackgroundBackupChannel(val displayName: String) {
    WEBDAV("WebDAV"),
    LOCAL_TIME_MACHINE("本地时光机"),
    CLOUD_SPACE("观页云空间")
}

enum class BackgroundBackupPhase {
    IDLE,
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELLED
}

data class BackgroundBackupResult(
    val channel: BackgroundBackupChannel,
    val actionLabel: String,
    val succeeded: Boolean,
    val cancelled: Boolean = false,
    val message: String,
    val completedAtEpochMs: Long = System.currentTimeMillis()
)

data class BackgroundBackupBannerState(
    val channel: BackgroundBackupChannel,
    val title: String,
    val detail: String,
    val fraction: Double?,
    val canCancel: Boolean
)

data class BackgroundBackupState(
    val activeChannels: Set<BackgroundBackupChannel> = emptySet(),
    val primaryChannel: BackgroundBackupChannel? = null,
    val phase: BackgroundBackupPhase = BackgroundBackupPhase.IDLE,
    val actionLabel: String = "",
    val progressFraction: Double? = null,
    val statusDetail: String = "",
    val canCancel: Boolean = true,
    val isPillDismissedForCurrentRun: Boolean = false,
    val visibleChannels: Set<BackgroundBackupChannel> = emptySet(),
    val lastResult: BackgroundBackupResult? = null
) {
    val isAnyBackupRunning: Boolean get() = activeChannels.isNotEmpty()

    /**
     * Returns the floating Liquid Glass status banner when a backup is running on a channel
     * whose own Settings page is NOT currently visible and the user has not dismissed the pill.
     */
    val activeFloatingBanner: BackgroundBackupBannerState?
        get() {
            if (isPillDismissedForCurrentRun || activeChannels.isEmpty()) return null
            val ch = primaryChannel?.takeIf { it in activeChannels && it !in visibleChannels }
                ?: activeChannels.firstOrNull { it !in visibleChannels }
                ?: return null
            val title = actionLabel.ifBlank { "${ch.displayName}后台同步中" }
            val detail = statusDetail.ifBlank { "正在后台处理…" }
            return BackgroundBackupBannerState(
                channel = ch,
                title = title,
                detail = detail,
                fraction = progressFraction?.coerceIn(0.0, 1.0),
                canCancel = canCancel
            )
        }
}

/**
 * App-scoped coroutine coordinator mirroring iOS `BackgroundBackupCoordinator.swift` (`d9d99f6`),
 * decoupling WebDAV, Local Time Machine, and Guanye Cloud Space backup/restore tasks from
 * Settings screen lifecycles so backups keep running cleanly when the user navigates away.
 */
class BackgroundBackupCoordinator(
    private val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val _state = MutableStateFlow(BackgroundBackupState())
    val state: StateFlow<BackgroundBackupState> = _state.asStateFlow()

    private val runningJobs = ConcurrentHashMap<BackgroundBackupChannel, Job>()
    private val launchLock = Any()

    fun setChannelVisible(channel: BackgroundBackupChannel, visible: Boolean) {
        _state.update { cur ->
            val updated = if (visible) cur.visibleChannels + channel else cur.visibleChannels - channel
            cur.copy(visibleChannels = updated)
        }
    }

    fun dismissFloatingPill() {
        _state.update { it.copy(isPillDismissedForCurrentRun = true) }
    }

    fun clearLastResult() {
        _state.update { it.copy(lastResult = null) }
    }

    fun isChannelRunning(channel: BackgroundBackupChannel): Boolean =
        runningJobs[channel]?.isActive == true

    /**
     * Launches a backup/restore task on [appScope] for [channel]. Returns `false` if [channel]
     * already has an active job running.
     */
    fun launchBackup(
        channel: BackgroundBackupChannel,
        actionLabel: String,
        initialDetail: String = "正在后台准备…",
        canCancel: Boolean = true,
        task: suspend (reportProgress: (fraction: Double?, detail: String) -> Unit) -> String
    ): Boolean {
        val finalized = AtomicBoolean(false)
        lateinit var job: Job

        synchronized(launchLock) {
            if (runningJobs[channel]?.isActive == true) return false

            _state.update { cur ->
                cur.copy(
                    activeChannels = cur.activeChannels + channel,
                    primaryChannel = channel,
                    phase = BackgroundBackupPhase.RUNNING,
                    actionLabel = actionLabel,
                    progressFraction = null,
                    statusDetail = initialDetail,
                    canCancel = canCancel,
                    isPillDismissedForCurrentRun = false
                )
            }

            job = appScope.launch(start = CoroutineStart.LAZY) {
                try {
                    val successMessage = task { fraction, detail ->
                        _state.update { cur ->
                            if (channel !in cur.activeChannels) cur
                            else cur.copy(
                                primaryChannel = cur.primaryChannel ?: channel,
                                progressFraction = fraction?.coerceIn(0.0, 1.0),
                                statusDetail = detail
                            )
                        }
                    }
                    if (finalized.compareAndSet(false, true)) {
                        val result = BackgroundBackupResult(
                            channel = channel,
                            actionLabel = actionLabel,
                            succeeded = true,
                            cancelled = false,
                            message = successMessage,
                            completedAtEpochMs = clockMs()
                        )
                        finishChannel(channel, job, BackgroundBackupPhase.SUCCEEDED, result)
                    }
                } catch (ce: CancellationException) {
                    if (finalized.compareAndSet(false, true)) {
                        val result = BackgroundBackupResult(
                            channel = channel,
                            actionLabel = actionLabel,
                            succeeded = false,
                            cancelled = true,
                            message = "${channel.displayName}任务已取消",
                            completedAtEpochMs = clockMs()
                        )
                        finishChannel(channel, job, BackgroundBackupPhase.CANCELLED, result)
                    }
                    throw ce
                } catch (t: Throwable) {
                    if (finalized.compareAndSet(false, true)) {
                        val result = BackgroundBackupResult(
                            channel = channel,
                            actionLabel = actionLabel,
                            succeeded = false,
                            cancelled = false,
                            message = t.message ?: "${channel.displayName}同步失败",
                            completedAtEpochMs = clockMs()
                        )
                        finishChannel(channel, job, BackgroundBackupPhase.FAILED, result)
                    }
                }
            }

            // Guarantee state cleanup even if `cancelActive` cancels `job` before the dispatcher starts executing it.
            job.invokeOnCompletion { cause ->
                if (finalized.compareAndSet(false, true)) {
                    val isCancelled = cause == null || cause is CancellationException
                    val phase = if (isCancelled) BackgroundBackupPhase.CANCELLED else BackgroundBackupPhase.FAILED
                    val result = BackgroundBackupResult(
                        channel = channel,
                        actionLabel = actionLabel,
                        succeeded = false,
                        cancelled = isCancelled,
                        message = if (isCancelled) {
                            "${channel.displayName}任务已取消"
                        } else {
                            cause.message ?: "${channel.displayName}同步失败"
                        },
                        completedAtEpochMs = clockMs()
                    )
                    finishChannel(channel, job, phase, result)
                }
            }

            runningJobs[channel] = job
        }

        job.start()
        return true
    }

    /**
     * Cancels the specified [channel]'s active backup job, or all active backup jobs when `channel == null`.
     */
    fun cancelActive(channel: BackgroundBackupChannel? = null) {
        if (channel != null) {
            runningJobs[channel]?.cancel()
        } else {
            runningJobs.values.forEach { it.cancel() }
        }
    }

    /** Suspends until all currently active backup jobs finish (primarily for deterministic testing). */
    suspend fun awaitAll() {
        runningJobs.values.toList().forEach { job ->
            runCatching { job.join() }
        }
    }

    private fun finishChannel(
        channel: BackgroundBackupChannel,
        job: Job,
        terminalPhase: BackgroundBackupPhase,
        result: BackgroundBackupResult
    ) {
        runningJobs.remove(channel, job)
        _state.update { cur ->
            val remaining = cur.activeChannels - channel
            cur.copy(
                activeChannels = remaining,
                primaryChannel = if (cur.primaryChannel == channel) remaining.firstOrNull() else cur.primaryChannel,
                phase = if (remaining.isEmpty()) terminalPhase else BackgroundBackupPhase.RUNNING,
                progressFraction = if (remaining.isEmpty()) null else cur.progressFraction,
                statusDetail = if (remaining.isEmpty()) result.message else cur.statusDetail,
                lastResult = result
            )
        }
    }
}
