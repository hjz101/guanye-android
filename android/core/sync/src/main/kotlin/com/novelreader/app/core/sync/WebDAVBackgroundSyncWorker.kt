package com.novelreader.app.core.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.util.concurrent.TimeUnit

sealed class WebDAVBackgroundSyncStatus {
    data object Idle : WebDAVBackgroundSyncStatus()
    data class Running(val trigger: String) : WebDAVBackgroundSyncStatus()
    data class Succeeded(
        val trigger: String,
        val completedAtMs: Long,
        val summary: WebDAVRestoreSummary?,
        val scopeUsed: WebDAVBackupScope
    ) : WebDAVBackgroundSyncStatus()

    data class Skipped(val reason: String) : WebDAVBackgroundSyncStatus()
    data class Failed(val trigger: String, val message: String) : WebDAVBackgroundSyncStatus()
}

/**
 * Host bridge registered by `:app` (`GuanyeApp`) so WorkManager's [WebDAVBackgroundSyncWorker]
 * can snapshot Room state, persist merged changes, and read WebDAV credentials without circular module deps.
 */
interface WebDAVBackgroundSyncHost {
    suspend fun isAutoSyncEnabled(): Boolean
    suspend fun loadConfig(): WebDAVConfigSnapshot?
    suspend fun loadBackupScope(): WebDAVBackupScope
    suspend fun snapshotLocalState(): LocalSyncSnapshot
    suspend fun persistMergedState(state: LocalSyncSnapshot)
    fun createClient(config: WebDAVConfigSnapshot): WebDAVClient = WebDAVClient(config)
}

/**
 * Pure silent JSON-only WebDAV merge sync engine enforcing iOS background task constraints:
 * - Always disables heavy binary uploads (`scope.forSilentAutoSync` -> `localBooks = false`,
 *   `syncThemeAssets = false`, `syncLocalBooks = false`).
 * - Enforces 30s background cooldown and 60s foreground-resume cooldown.
 * - Serializes via [WebDAVOperationGate].
 */
class WebDAVSilentSyncRunner(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val _status = MutableStateFlow<WebDAVBackgroundSyncStatus>(WebDAVBackgroundSyncStatus.Idle)
    val status: StateFlow<WebDAVBackgroundSyncStatus> = _status.asStateFlow()

    @Volatile
    private var lastAttemptMs: Long = 0L

    @Volatile
    private var lastForegroundResumeMs: Long = 0L

    suspend fun runSilentMergeSync(
        host: WebDAVBackgroundSyncHost,
        trigger: String,
        isForegroundResume: Boolean = false,
        force: Boolean = false
    ): WebDAVBackgroundSyncStatus {
        if (!host.isAutoSyncEnabled()) {
            return WebDAVBackgroundSyncStatus.Skipped("自动同步未开启").also { _status.value = it }
        }
        val config = host.loadConfig()
        if (config == null || config.serverURL.isBlank() || config.username.isBlank() || config.password.isEmpty()) {
            return WebDAVBackgroundSyncStatus.Skipped("WebDAV 凭证未配置").also { _status.value = it }
        }

        // Enforce lightweight JSON-only scope: never upload heavy local books or bulk theme assets in background
        val silentScope = host.loadBackupScope().forSilentAutoSync
        if (silentScope.isEmpty) {
            return WebDAVBackgroundSyncStatus.Skipped("未启用任何轻量备份内容").also { _status.value = it }
        }

        val now = clockMs()
        if (!force) {
            if (isForegroundResume && lastForegroundResumeMs > 0L && (now - lastForegroundResumeMs) < FOREGROUND_RESUME_COOLDOWN_MS) {
                return WebDAVBackgroundSyncStatus.Skipped("前台同步冷却中").also { _status.value = it }
            }
            if (lastAttemptMs > 0L && (now - lastAttemptMs) < MIN_COOLDOWN_MS) {
                return WebDAVBackgroundSyncStatus.Skipped("后台同步冷却中").also { _status.value = it }
            }
        }
        lastAttemptMs = now
        if (isForegroundResume) lastForegroundResumeMs = now

        _status.value = WebDAVBackgroundSyncStatus.Running(trigger)
        val client = host.createClient(config)

        return try {
            val summary = WebDAVOperationGate.withGate(client.operationKey) {
                val localBefore = host.snapshotLocalState()

                // 1. Download remote JSON if present and merge non-destructively
                val downloaded = try {
                    client.downloadBackup()
                } catch (e: WebDAVException.NetworkError) {
                    if (e.message?.contains("404") == true) null else throw e
                }

                val stateToUpload: LocalSyncSnapshot
                val restoreSummary: WebDAVRestoreSummary?
                if (downloaded != null) {
                    val merged = WebDAVSyncMerger.mergeRestore(
                        localState = localBefore,
                        remote = downloaded.payload,
                        scope = silentScope
                    )
                    host.persistMergedState(merged.state)
                    client.acceptRestoredBase(downloaded.remoteVersion)
                    stateToUpload = merged.state
                    restoreSummary = merged.summary
                } else {
                    stateToUpload = localBefore
                    restoreSummary = null
                }

                // 2. Upload lightweight JSON snapshot only (no ThemeAssets/, no LocalBooks/)
                val uploadPayload = WebDAVSyncMerger.buildPayload(
                    localState = stateToUpload,
                    scope = silentScope,
                    exportedAtIso8601 = Instant.ofEpochMilli(clockMs()).toString()
                )
                client.uploadBackup(uploadPayload)
                restoreSummary
            }

            WebDAVBackgroundSyncStatus.Succeeded(
                trigger = trigger,
                completedAtMs = clockMs(),
                summary = summary,
                scopeUsed = silentScope
            ).also { _status.value = it }
        } catch (e: Throwable) {
            WebDAVBackgroundSyncStatus.Failed(
                trigger = trigger,
                message = e.message ?: "静默同步失败"
            ).also { _status.value = it }
        }
    }

    companion object {
        const val MIN_COOLDOWN_MS: Long = 30_000L
        const val FOREGROUND_RESUME_COOLDOWN_MS: Long = 60_000L
    }
}

/**
 * WorkManager [CoroutineWorker] executing lightweight JSON-only WebDAV merge sync in the background.
 */
class WebDAVBackgroundSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val host = registeredHost ?: return Result.success()
        val trigger = inputData.getString(KEY_TRIGGER) ?: "WorkManager 后台同步"
        val force = inputData.getBoolean(KEY_FORCE, false)
        return when (val outcome = sharedRunner.runSilentMergeSync(host = host, trigger = trigger, force = force)) {
            is WebDAVBackgroundSyncStatus.Succeeded,
            is WebDAVBackgroundSyncStatus.Skipped,
            WebDAVBackgroundSyncStatus.Idle,
            is WebDAVBackgroundSyncStatus.Running -> Result.success()
            is WebDAVBackgroundSyncStatus.Failed -> {
                if (runAttemptCount < 2) Result.retry() else Result.failure(
                    Data.Builder().putString(KEY_ERROR, outcome.message).build()
                )
            }
        }
    }

    companion object {
        const val KEY_TRIGGER = "trigger"
        const val KEY_FORCE = "force"
        const val KEY_ERROR = "error"
        const val UNIQUE_ONE_TIME_WORK = "guanye_webdav_silent_sync_once"
        const val UNIQUE_PERIODIC_WORK = "guanye_webdav_silent_sync_periodic"

        val sharedRunner = WebDAVSilentSyncRunner()

        @Volatile
        var registeredHost: WebDAVBackgroundSyncHost? = null
    }
}

/**
 * Convenience scheduler for one-shot (reader exit / app background) and periodic WorkManager WebDAV sync.
 */
object WebDAVSyncScheduler {
    fun enqueueOneTimeSilentSync(
        context: Context,
        trigger: String = "退出阅读自动同步",
        force: Boolean = false
    ) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<WebDAVBackgroundSyncWorker>()
            .setConstraints(constraints)
            .setInputData(
                Data.Builder()
                    .putString(WebDAVBackgroundSyncWorker.KEY_TRIGGER, trigger)
                    .putBoolean(WebDAVBackgroundSyncWorker.KEY_FORCE, force)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            WebDAVBackgroundSyncWorker.UNIQUE_ONE_TIME_WORK,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun schedulePeriodicSilentSync(
        context: Context,
        repeatIntervalHours: Long = 6L
    ) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<WebDAVBackgroundSyncWorker>(
            repeatIntervalHours.coerceAtLeast(1L),
            TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .setInputData(
                Data.Builder()
                    .putString(WebDAVBackgroundSyncWorker.KEY_TRIGGER, "定时后台静默同步")
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            WebDAVBackgroundSyncWorker.UNIQUE_PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancelAllScheduledSync(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        wm.cancelUniqueWork(WebDAVBackgroundSyncWorker.UNIQUE_ONE_TIME_WORK)
        wm.cancelUniqueWork(WebDAVBackgroundSyncWorker.UNIQUE_PERIODIC_WORK)
    }
}
