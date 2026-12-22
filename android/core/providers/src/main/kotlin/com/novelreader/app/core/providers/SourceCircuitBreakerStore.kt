package com.novelreader.app.core.providers

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/**
 * Automatic circuit breaker and deprioritization store for book sources,
 * matching iOS `SourceCircuitBreakerStore.swift` 1:1.
 * Prevents dead or chronically slow sources from stalling aggregate search & discovery
 * while immediately restoring any source on its next successful response.
 */
class SourceCircuitBreakerStore(
    val failureThreshold: Int = DEFAULT_FAILURE_THRESHOLD,
    val cooldownMillis: Long = DEFAULT_COOLDOWN_MILLIS
) {
    @Serializable
    data class Entry(
        val consecutiveFailures: Int,
        val cooldownUntilEpochMs: Long? = null,
        val lastError: String? = null,
        val lastUpdatedAtEpochMs: Long
    )

    data class PartitionResult(
        val active: List<LegadoBookSource>,
        val skippedCount: Int
    )

    private val lock = Any()
    private val entries = LinkedHashMap<String, Entry>()

    val entriesByUrl: Map<String, Entry>
        get() = synchronized(lock) { entries.toMap() }

    fun recordSuccess(sourceUrl: String) {
        if (sourceUrl.isBlank()) return
        synchronized(lock) { entries.remove(sourceUrl) }
    }

    fun recordFailure(sourceUrl: String, reason: String? = null, nowEpochMs: Long = System.currentTimeMillis()) {
        if (sourceUrl.isBlank()) return
        synchronized(lock) {
            val existing = entries[sourceUrl]
            val failures = (existing?.consecutiveFailures ?: 0) + 1
            val cooldownUntil = if (failures >= failureThreshold.coerceAtLeast(1)) {
                nowEpochMs + cooldownMillis.coerceAtLeast(10_000L)
            } else {
                existing?.cooldownUntilEpochMs
            }
            entries[sourceUrl] = Entry(
                consecutiveFailures = failures,
                cooldownUntilEpochMs = cooldownUntil,
                lastError = reason,
                lastUpdatedAtEpochMs = nowEpochMs
            )
            trimIfNeededLocked()
        }
    }

    fun isCircuitOpen(sourceUrl: String, nowEpochMs: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        val until = entries[sourceUrl]?.cooldownUntilEpochMs ?: return false
        until > nowEpochMs
    }

    fun failureCount(sourceUrl: String): Int = synchronized(lock) {
        entries[sourceUrl]?.consecutiveFailures ?: 0
    }

    fun cooledDownCount(nowEpochMs: Long = System.currentTimeMillis()): Int = synchronized(lock) {
        entries.values.count { (it.cooldownUntilEpochMs ?: 0L) > nowEpochMs }
    }

    /**
     * Filters out sources currently in cooldown and sorts healthier sources ahead of flaky ones.
     * If *every* source is in cooldown, falls back to keeping all sources so search never returns empty blindly.
     */
    fun partitionForAggregate(
        sources: List<LegadoBookSource>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): PartitionResult {
        if (sources.isEmpty()) return PartitionResult(emptyList(), 0)
        val active = mutableListOf<LegadoBookSource>()
        var skipped = 0
        for (source in sources) {
            if (isCircuitOpen(source.bookSourceUrl, nowEpochMs)) skipped++
            else active.add(source)
        }
        if (active.isEmpty()) return PartitionResult(sources, 0)
        active.sortBy { failureCount(it.bookSourceUrl) }
        return PartitionResult(active, skipped)
    }

    fun reset(sourceUrl: String) {
        synchronized(lock) { entries.remove(sourceUrl) }
    }

    fun resetAll() {
        synchronized(lock) { entries.clear() }
    }

    fun exportJson(): String = synchronized(lock) {
        LegadoBookSource.legadoJson.encodeToString(
            MapSerializer(String.serializer(), Entry.serializer()),
            entries.toMap()
        )
    }

    fun importJson(json: String) {
        val decoded = runCatching {
            LegadoBookSource.legadoJson.decodeFromString(
                MapSerializer(String.serializer(), Entry.serializer()),
                json
            )
        }.getOrNull() ?: return
        synchronized(lock) {
            entries.clear()
            entries.putAll(decoded)
            trimIfNeededLocked()
        }
    }

    private fun trimIfNeededLocked() {
        if (entries.size > 256) {
            val keep = entries.entries.sortedByDescending { it.value.lastUpdatedAtEpochMs }.take(200)
            entries.clear()
            keep.forEach { entries[it.key] = it.value }
        }
    }

    companion object {
        const val DEFAULT_FAILURE_THRESHOLD = 3
        const val DEFAULT_COOLDOWN_MILLIS = 10L * 60L * 1000L // 10 minutes
    }
}
