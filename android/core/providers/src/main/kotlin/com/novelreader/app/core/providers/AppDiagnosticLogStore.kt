package com.novelreader.app.core.providers

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

enum class DiagnosticLogCategory(val displayName: String) {
    SYNC("同步"),
    PROVIDER("书源"),
    READER("阅读"),
    THEME("主题"),
    AI("AI"),
    SYSTEM("系统")
}

enum class DiagnosticLogLevel(val shortLabel: String, val displayName: String) {
    INFO("INF", "信息"),
    WARN("WRN", "警告"),
    ERROR("ERR", "错误")
}

data class DiagnosticLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long,
    val category: DiagnosticLogCategory,
    val level: DiagnosticLogLevel,
    val message: String,
    val detail: String = ""
)

/**
 * Thread-safe diagnostic ring buffer (`maxEntries = 500`) with strict secret redaction on export
 * (matching iOS `AppDiagnosticLog.swift`).
 */
class AppDiagnosticLogStore(
    val maxEntries: Int = 500,
    private val clockMs: () -> Long = System::currentTimeMillis
) {
    private val lock = Any()
    private val ring = ArrayDeque<DiagnosticLogEntry>(maxEntries.coerceAtLeast(16))
    private val _entries = MutableStateFlow<List<DiagnosticLogEntry>>(emptyList())
    val entries: StateFlow<List<DiagnosticLogEntry>> = _entries.asStateFlow()

    fun log(
        category: DiagnosticLogCategory,
        level: DiagnosticLogLevel,
        message: String,
        detail: String = ""
    ) {
        val entry = DiagnosticLogEntry(
            timestampMs = clockMs(),
            category = category,
            level = level,
            message = message.trim(),
            detail = detail.trim()
        )
        synchronized(lock) {
            val cap = maxEntries.coerceAtLeast(1)
            while (ring.size >= cap) {
                ring.removeFirst()
            }
            ring.addLast(entry)
            _entries.value = ring.toList()
        }
    }

    fun info(category: DiagnosticLogCategory, message: String, detail: String = "") =
        log(category, DiagnosticLogLevel.INFO, message, detail)

    fun warn(category: DiagnosticLogCategory, message: String, detail: String = "") =
        log(category, DiagnosticLogLevel.WARN, message, detail)

    fun error(category: DiagnosticLogCategory, message: String, detail: String = "") =
        log(category, DiagnosticLogLevel.ERROR, message, detail)

    fun filtered(
        category: DiagnosticLogCategory? = null,
        level: DiagnosticLogLevel? = null,
        query: String = ""
    ): List<DiagnosticLogEntry> {
        val q = query.trim()
        return entries.value.filter { entry ->
            (category == null || entry.category == category) &&
                (level == null || entry.level == level) &&
                (q.isEmpty() ||
                    entry.message.contains(q, ignoreCase = true) ||
                    entry.detail.contains(q, ignoreCase = true))
        }
    }

    fun clear() {
        synchronized(lock) {
            ring.clear()
            _entries.value = emptyList()
        }
    }

    /**
     * Exports a human-readable diagnostic report with all credentials (`Bearer`, `Basic`,
     * `Authorization`, `apiKey`, `password`, `token`, `secret`, `sk-...`) strictly redacted.
     */
    fun exportRedactedReport(headerMetadata: Map<String, String> = emptyMap()): String {
        val snapshot = entries.value
        val sb = StringBuilder()
        sb.append("=== Guanye Android Diagnostic Report ===\n")
        sb.append("GeneratedAt: ").append(formatIsoUtc(clockMs())).append('\n')
        sb.append("EntryCount: ").append(snapshot.size).append('\n')
        for ((k, v) in headerMetadata.toSortedMap()) {
            sb.append(k).append(": ").append(redactSecrets(v)).append('\n')
        }
        sb.append("---\n")
        for (entry in snapshot) {
            sb.append(formatIsoUtc(entry.timestampMs))
                .append(" [").append(entry.level.name).append("] ")
                .append("[").append(entry.category.name).append("] ")
                .append(redactSecrets(entry.message))
            if (entry.detail.isNotEmpty()) {
                sb.append(" | ").append(redactSecrets(entry.detail))
            }
            sb.append('\n')
        }
        return sb.toString()
    }

    companion object {
        private val isoFormatter = DateTimeFormatter.ISO_INSTANT

        private val bearerRegex = Regex("(?i)(Bearer\\s+)[A-Za-z0-9._\\-+/=]{4,}")
        private val basicAuthRegex = Regex("(?i)(Basic\\s+)[A-Za-z0-9._\\-+/=]{4,}")
        private val authHeaderRegex = Regex("(?i)(\"?Authorization\"?\\s*[:=]\\s*\"?)[^\\r\\n\",;]+")
        private val jsonSecretRegex = Regex(
            "(?i)(\"(?:api[_-]?key|password|passwd|pwd|access[_-]?token|refresh[_-]?token|auth[_-]?token|token|secret)\"\\s*:\\s*\")[^\"]+\""
        )
        private val kvSecretRegex = Regex(
            "(?i)((?:api[_-]?key|password|passwd|pwd|access[_-]?token|refresh[_-]?token|token|secret)\\s*[:=]\\s*)[^\\s,&;\"'\\]}]+"
        )
        private val openAiKeyRegex = Regex("\\bsk-[A-Za-z0-9_-]{8,}\\b")

        fun redactSecrets(raw: String): String {
            var out = raw
            out = bearerRegex.replace(out) { "${it.groupValues[1]}[REDACTED]" }
            out = basicAuthRegex.replace(out) { "${it.groupValues[1]}[REDACTED]" }
            out = authHeaderRegex.replace(out) { "${it.groupValues[1]}[REDACTED]" }
            out = jsonSecretRegex.replace(out) { "${it.groupValues[1]}[REDACTED]\"" }
            out = kvSecretRegex.replace(out) { "${it.groupValues[1]}[REDACTED]" }
            out = openAiKeyRegex.replace(out, "sk-[REDACTED]")
            return out
        }

        private fun formatIsoUtc(epochMs: Long): String =
            isoFormatter.format(Instant.ofEpochMilli(epochMs).atOffset(ZoneOffset.UTC))
    }
}
