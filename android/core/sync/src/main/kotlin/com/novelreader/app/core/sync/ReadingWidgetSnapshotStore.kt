package com.novelreader.app.core.sync

import android.content.Context
import kotlinx.serialization.Serializable
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Shared widget snapshot mirroring `SharedWidgetKit/ReadingWidgetShared.swift` for
 * Jetpack Glance Home Screen widgets (`DailyQuoteGlanceWidget`, `RecentReadingGlanceWidget`)
 * and Quick Settings tiles.
 */
@Serializable
data class ReadingWidgetSnapshot(
    val recentBookId: String? = null,
    val recentBookTitle: String = "",
    val recentBookAuthor: String = "",
    val recentBookChapterTitle: String = "",
    val recentBookProgress: Double = 0.0,
    val dailyQuoteText: String = "读书如遇故人，字里行间皆有光。",
    val dailyQuoteSource: String = "观页书房",
    val todayReadingMinutes: Int = 0,
    val dailyGoalMinutes: Int = 30,
    val streakDays: Int = 0,
    val paletteCanvasHex: String = "#FFFFFF",
    val paletteCardHex: String = "#FFFFFF",
    val paletteInkHex: String = "#121214",
    val paletteAccentHex: String = "#007AFF",
    val updatedAtEpochMs: Long = 0L,
    /** Optional 28-day chronological reading minutes for large heatmap widgets. */
    val recent28DayMinutes: List<Int> = emptyList(),
    /** Optional deep-link anchor for the daily quote card. */
    val dailyQuoteBookId: String? = null,
    val dailyQuoteChapterIndex: Int = 0,
    val dailyQuoteParagraphIndex: Int = 0
) {
    val goalProgress: Double
        get() = if (dailyGoalMinutes <= 0) {
            if (todayReadingMinutes > 0) 1.0 else 0.0
        } else {
            (todayReadingMinutes.toDouble() / dailyGoalMinutes.toDouble()).coerceIn(0.0, 1.0)
        }

    val clampedBookProgress: Double
        get() = recentBookProgress.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0

    val resumeDeepLinkUri: String
        get() = recentBookId?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { "guanye://open?bookId=$it" }
            ?: "guanye://resume"

    val quoteDeepLinkUri: String
        get() = dailyQuoteBookId?.trim()?.takeIf { it.isNotEmpty() }
            ?.let {
                "guanye://open?bookId=$it&chapter=${dailyQuoteChapterIndex.coerceAtLeast(0)}&paragraph=${dailyQuoteParagraphIndex.coerceAtLeast(0)}"
            }
            ?: resumeDeepLinkUri

    companion object {
        val DEFAULT = ReadingWidgetSnapshot()
    }
}

/**
 * Atomic JSON file persistence for [ReadingWidgetSnapshot], safe to share between `:app`
 * and Jetpack Glance AppWidget processes with automatic fallback on missing or corrupted files.
 */
class ReadingWidgetSnapshotStore(
    private val file: File
) {
    private val lock = Any()

    fun save(snapshot: ReadingWidgetSnapshot) {
        synchronized(lock) {
            val parent = file.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val payload = WebDAVBackupJson.encodeToString(ReadingWidgetSnapshot.serializer(), snapshot)
            val tmpFile = File(parent ?: File("."), "${file.name}.tmp")
            tmpFile.writeText(payload, Charsets.UTF_8)
            try {
                Files.move(
                    tmpFile.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Throwable) {
                Files.move(
                    tmpFile.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        }
    }

    fun load(): ReadingWidgetSnapshot {
        synchronized(lock) {
            if (!file.isFile) return ReadingWidgetSnapshot.DEFAULT
            return runCatching {
                val raw = file.readText(Charsets.UTF_8)
                if (raw.isBlank()) ReadingWidgetSnapshot.DEFAULT
                else WebDAVBackupJson.decodeFromString(ReadingWidgetSnapshot.serializer(), raw)
            }.getOrDefault(ReadingWidgetSnapshot.DEFAULT)
        }
    }

    fun clear() {
        synchronized(lock) {
            if (file.exists()) {
                file.delete()
            }
        }
    }

    companion object {
        const val DEFAULT_FILENAME = "reading_widget_snapshot.json"

        fun defaultFile(context: Context): File =
            File(context.applicationContext.filesDir, DEFAULT_FILENAME)

        fun forContext(context: Context): ReadingWidgetSnapshotStore =
            ReadingWidgetSnapshotStore(defaultFile(context))
    }
}
