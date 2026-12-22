package com.novelreader.app.core.providers

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.ReadingActivityKind
import com.novelreader.app.core.model.ReadingSessionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

data class TopReadBookStat(
    val bookId: String,
    val title: String,
    val totalSeconds: Int,
    val totalMinutes: Int,
    val sessionCount: Int,
    val shareOfTotal: Double
)

data class MonthlyReportSummary(
    val monthKey: String,
    val year: Int,
    val month: Int,
    val totalSeconds: Int,
    val totalMinutes: Int,
    val totalHours: Double,
    val readingSeconds: Int,
    val listeningSeconds: Int,
    val sessionCount: Int,
    val activeDays: Int,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val peakReadingHour: Int?,
    val dailyHeatmapMinutes: Map<String, Int>,
    val topBooks: List<TopReadBookStat>,
    val distinctBooksCount: Int
)

data class AnnualReportSummary(
    val year: Int,
    val totalSeconds: Int,
    val totalMinutes: Int,
    val totalHours: Double,
    val sessionCount: Int,
    val activeDays: Int,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val peakReadingHour: Int?,
    val peakMonthKey: String?,
    val monthlyMinutes: Map<String, Int>,
    val dailyHeatmapMinutes: Map<String, Int>,
    val topBooks: List<TopReadBookStat>,
    val distinctBooksCount: Int
)

/**
 * Pure reading calendar heatmap, streak, peak hour, monthly report, and annual report calculator
 * (matching iOS `MonthlyReportCalculator.swift`).
 */
object MonthlyReportCalculator {

    private val archiveSuffixRegex = Regex("\\s*[(\uff08][0-9_\\-—+全续完结第章回卷\\s]{3,}[)\uff09].*$")

    fun cleanDisplayTitle(rawTitle: String): String {
        val trimmed = rawTitle.trim()
        if (trimmed.isEmpty()) return "未命名书籍"
        var candidate = trimmed
        val pipeIdx = candidate.indexOfFirst { it == '|' || it == '｜' }
        if (pipeIdx > 0) {
            val prefix = candidate.substring(0, pipeIdx).trim()
            if (prefix.isNotEmpty()) candidate = prefix
        }
        candidate = candidate.replace(archiveSuffixRegex, "").trim()
        return candidate.ifEmpty { trimmed }
    }

    /** Computes `dayKey` (`yyyy-MM-dd`) -> total minutes map for calendar heatmap rendering. */
    fun computeHeatmap(sessions: List<ReadingSessionEntity>): Map<String, Int> {
        val secondsByDay = LinkedHashMap<String, Int>()
        for (session in sessions) {
            if (session.durationSeconds <= 0 || session.dayKey.isBlank()) continue
            secondsByDay[session.dayKey] = (secondsByDay[session.dayKey] ?: 0) + session.durationSeconds
        }
        return secondsByDay.mapValues { (_, sec) ->
            maxOf(1, (sec / 60.0).roundToInt())
        }
    }

    /**
     * Computes current consecutive active reading streak ending on [referenceDayKey]
     * (or yesterday if today has no session yet).
     */
    fun computeCurrentStreakDays(
        activeDayKeys: Set<String>,
        referenceDayKey: String = LocalDate.now().toString()
    ): Int {
        if (activeDayKeys.isEmpty()) return 0
        val refDate = runCatching { LocalDate.parse(referenceDayKey) }.getOrNull() ?: return 0
        var cursor = when {
            refDate.toString() in activeDayKeys -> refDate
            refDate.minusDays(1).toString() in activeDayKeys -> refDate.minusDays(1)
            else -> return 0
        }
        var streak = 0
        while (cursor.toString() in activeDayKeys) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    /** Computes longest consecutive active day streak across all supplied [activeDayKeys]. */
    fun computeLongestStreakDays(activeDayKeys: Set<String>): Int {
        val sortedDates = activeDayKeys.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .distinct()
            .sorted()
        if (sortedDates.isEmpty()) return 0
        var longest = 1
        var current = 1
        for (i in 1 until sortedDates.size) {
            if (sortedDates[i] == sortedDates[i - 1].plusDays(1)) {
                current++
                if (current > longest) longest = current
            } else {
                current = 1
            }
        }
        return longest
    }

    fun computePeakReadingHour(
        sessions: List<ReadingSessionEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Int? {
        val secondsByHour = IntArray(24)
        var anyPositive = false
        for (session in sessions) {
            if (session.durationSeconds <= 0) continue
            val ts = session.startedAt ?: session.recordedAt
            val hour = Instant.ofEpochMilli(ts).atZone(zoneId).hour
            secondsByHour[hour] += session.durationSeconds
            anyPositive = true
        }
        if (!anyPositive) return null
        var bestHour = 0
        var bestSec = secondsByHour[0]
        for (h in 1 until 24) {
            if (secondsByHour[h] > bestSec) {
                bestSec = secondsByHour[h]
                bestHour = h
            }
        }
        return bestHour
    }

    fun calculateMonthlyReport(
        year: Int,
        month: Int,
        sessions: List<ReadingSessionEntity>,
        books: List<BookEntity>,
        referenceDayKey: String? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): MonthlyReportSummary {
        val safeMonth = month.coerceIn(1, 12)
        val monthKey = "%04d-%02d".format(year, safeMonth)
        val monthSessions = sessions.filter { it.durationSeconds > 0 && it.dayKey.startsWith(monthKey) }
        val booksById = books.associateBy { it.id }

        var totalSeconds = 0
        var readingSeconds = 0
        var listeningSeconds = 0
        for (s in monthSessions) {
            totalSeconds += s.durationSeconds
            if (s.activityKind == ReadingActivityKind.LISTENING) {
                listeningSeconds += s.durationSeconds
            } else {
                readingSeconds += s.durationSeconds
            }
        }

        val heatmap = computeHeatmap(monthSessions)
        val allActiveDays = sessions.filter { it.durationSeconds > 0 }.map { it.dayKey }.toSet()
        val refDay = referenceDayKey ?: monthSessions.maxOfOrNull { it.dayKey } ?: LocalDate.of(year, safeMonth, 1).toString()
        val topBooks = buildTopBooks(monthSessions, booksById, totalSeconds)

        return MonthlyReportSummary(
            monthKey = monthKey,
            year = year,
            month = safeMonth,
            totalSeconds = totalSeconds,
            totalMinutes = totalSeconds / 60,
            totalHours = (totalSeconds / 3600.0 * 10.0).roundToInt() / 10.0,
            readingSeconds = readingSeconds,
            listeningSeconds = listeningSeconds,
            sessionCount = monthSessions.size,
            activeDays = heatmap.size,
            currentStreakDays = computeCurrentStreakDays(allActiveDays, refDay),
            longestStreakDays = computeLongestStreakDays(heatmap.keys),
            peakReadingHour = computePeakReadingHour(monthSessions, zoneId),
            dailyHeatmapMinutes = heatmap,
            topBooks = topBooks,
            distinctBooksCount = monthSessions.map { it.bookId }.toSet().size
        )
    }

    fun calculateAnnualReport(
        year: Int,
        sessions: List<ReadingSessionEntity>,
        books: List<BookEntity>,
        referenceDayKey: String? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): AnnualReportSummary {
        val yearPrefix = "%04d-".format(year)
        val yearSessions = sessions.filter { it.durationSeconds > 0 && it.dayKey.startsWith(yearPrefix) }
        val booksById = books.associateBy { it.id }
        val totalSeconds = yearSessions.sumOf { it.durationSeconds }
        val heatmap = computeHeatmap(yearSessions)

        val monthlySec = LinkedHashMap<String, Int>()
        for (m in 1..12) {
            monthlySec["%04d-%02d".format(year, m)] = 0
        }
        for (s in yearSessions) {
            if (s.dayKey.length >= 7) {
                val mk = s.dayKey.substring(0, 7)
                monthlySec[mk] = (monthlySec[mk] ?: 0) + s.durationSeconds
            }
        }
        val monthlyMinutes = monthlySec.mapValues { (_, sec) -> sec / 60 }
        val peakMonthKey = monthlySec.entries
            .filter { it.value > 0 }
            .maxByOrNull { it.value }
            ?.key

        val allActiveDays = sessions.filter { it.durationSeconds > 0 }.map { it.dayKey }.toSet()
        val refDay = referenceDayKey ?: yearSessions.maxOfOrNull { it.dayKey } ?: LocalDate.of(year, 12, 31).toString()

        return AnnualReportSummary(
            year = year,
            totalSeconds = totalSeconds,
            totalMinutes = totalSeconds / 60,
            totalHours = (totalSeconds / 3600.0 * 10.0).roundToInt() / 10.0,
            sessionCount = yearSessions.size,
            activeDays = heatmap.size,
            currentStreakDays = computeCurrentStreakDays(allActiveDays, refDay),
            longestStreakDays = computeLongestStreakDays(heatmap.keys),
            peakReadingHour = computePeakReadingHour(yearSessions, zoneId),
            peakMonthKey = peakMonthKey,
            monthlyMinutes = monthlyMinutes,
            dailyHeatmapMinutes = heatmap,
            topBooks = buildTopBooks(yearSessions, booksById, totalSeconds),
            distinctBooksCount = yearSessions.map { it.bookId }.toSet().size
        )
    }

    private fun buildTopBooks(
        sessions: List<ReadingSessionEntity>,
        booksById: Map<String, BookEntity>,
        totalSeconds: Int
    ): List<TopReadBookStat> {
        if (sessions.isEmpty()) return emptyList()
        val grouped = sessions.groupBy { it.bookId }
        return grouped.entries.map { (bookId, list) ->
            val sec = list.sumOf { it.durationSeconds }
            val rawTitle = booksById[bookId]?.title ?: list.first().bookTitle
            val share = if (totalSeconds > 0) sec.toDouble() / totalSeconds.toDouble() else 0.0
            TopReadBookStat(
                bookId = bookId,
                title = cleanDisplayTitle(rawTitle),
                totalSeconds = sec,
                totalMinutes = maxOf(1, sec / 60),
                sessionCount = list.size,
                shareOfTotal = share
            )
        }.sortedByDescending { it.totalSeconds }
    }
}
