package com.novelreader.app.feature.journal

import com.novelreader.app.core.model.ReadingSessionEntity
import com.novelreader.app.core.theme.JournalWidgetDefinition
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

enum class ReportPeriodMode(val displayName: String) {
    MONTHLY("阅读月报"),
    ANNUAL("年度报告")
}

data class HeatmapDayCell(
    val dayKey: String,
    val minutes: Int,
    val intensityTier: Int // 0..4 mapped strictly to palette.accent alpha tiers
)

data class ReportTopBookUi(
    val bookTitle: String,
    val minutes: Int
)

data class ReadingReportUiSummary(
    val periodTitle: String,
    val totalMinutes: Int,
    val activeDays: Int,
    val sessionCount: Int,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val topBooks: List<ReportTopBookUi>
)

data class ReportStudioUiState(
    val periodMode: ReportPeriodMode = ReportPeriodMode.MONTHLY,
    val selectedPaper: QuotePaperPreset = QuotePaperPreset.PARCHMENT,
    val monthlyReport: ReadingReportUiSummary = ReadingReportUiSummary(
        periodTitle = "本月阅读报告",
        totalMinutes = 0,
        activeDays = 0,
        sessionCount = 0,
        currentStreakDays = 0,
        longestStreakDays = 0,
        topBooks = emptyList()
    ),
    val annualReport: ReadingReportUiSummary = ReadingReportUiSummary(
        periodTitle = "年度阅读报告",
        totalMinutes = 0,
        activeDays = 0,
        sessionCount = 0,
        currentStreakDays = 0,
        longestStreakDays = 0,
        topBooks = emptyList()
    ),
    val statusMessage: String? = null
) {
    val activeReport: ReadingReportUiSummary
        get() = if (periodMode == ReportPeriodMode.MONTHLY) monthlyReport else annualReport
}

/**
 * Pure heatmap tiering, 12-week calendar builder, streak calculator, and report aggregator.
 */
object JournalHeatmapCalculator {
    private val formatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun intensityTier(minutes: Int): Int = when {
        minutes <= 0 -> 0
        minutes < 15 -> 1
        minutes < 35 -> 2
        minutes < 60 -> 3
        else -> 4
    }

    fun buildTwelveWeekGrid(
        sessions: List<ReadingSessionEntity>,
        anchorDate: LocalDate = LocalDate.now()
    ): List<HeatmapDayCell> {
        val minutesByDay = sessions
            .filter { it.durationSeconds > 0 }
            .groupBy { it.dayKey }
            .mapValues { (_, list) -> (list.sumOf { it.durationSeconds } / 60.0).roundToInt() }

        val totalDays = 12 * 7
        val startDate = anchorDate.minusDays((totalDays - 1).toLong())
        return (0 until totalDays).map { offset ->
            val key = startDate.plusDays(offset.toLong()).format(formatter)
            val mins = minutesByDay[key] ?: 0
            HeatmapDayCell(
                dayKey = key,
                minutes = mins,
                intensityTier = intensityTier(mins)
            )
        }
    }

    fun calculateStreaks(
        sessions: List<ReadingSessionEntity>,
        today: LocalDate = LocalDate.now()
    ): Pair<Int, Int> {
        val activeDates = sessions
            .filter { it.durationSeconds > 0 }
            .mapNotNull { runCatching { LocalDate.parse(it.dayKey, formatter) }.getOrNull() }
            .toSortedSet()
        if (activeDates.isEmpty()) return 0 to 0

        // Current streak (counting backwards from today or yesterday)
        var current = 0
        var cursor = if (today in activeDates) today else today.minusDays(1)
        while (cursor in activeDates) {
            current += 1
            cursor = cursor.minusDays(1)
        }

        // Longest streak across all active dates
        var longest = 0
        var run = 0
        var prev: LocalDate? = null
        for (date in activeDates) {
            run = if (prev != null && prev.plusDays(1) == date) run + 1 else 1
            if (run > longest) longest = run
            prev = date
        }
        return current to longest
    }

    fun buildReport(
        sessions: List<ReadingSessionEntity>,
        mode: ReportPeriodMode,
        anchorDate: LocalDate = LocalDate.now()
    ): ReadingReportUiSummary {
        val prefix = when (mode) {
            ReportPeriodMode.MONTHLY -> anchorDate.format(DateTimeFormatter.ofPattern("yyyy-MM"))
            ReportPeriodMode.ANNUAL -> anchorDate.year.toString()
        }
        val filtered = sessions.filter { it.durationSeconds > 0 && it.dayKey.startsWith(prefix) }
        val totalMinutes = (filtered.sumOf { it.durationSeconds } / 60.0).roundToInt()
        val activeDays = filtered.mapTo(HashSet()) { it.dayKey }.size
        val (currentStreak, longestStreak) = calculateStreaks(sessions, anchorDate)
        val topBooks = filtered
            .groupBy { it.bookTitle.ifBlank { "未命名书籍" } }
            .map { (title, list) ->
                ReportTopBookUi(title, (list.sumOf { it.durationSeconds } / 60.0).roundToInt())
            }
            .sortedByDescending { it.minutes }
            .take(5)

        val title = when (mode) {
            ReportPeriodMode.MONTHLY -> "${anchorDate.year}年${anchorDate.monthValue}月 · 阅读月报"
            ReportPeriodMode.ANNUAL -> "${anchorDate.year}年 · 年度阅读报告"
        }

        return ReadingReportUiSummary(
            periodTitle = title,
            totalMinutes = totalMinutes,
            activeDays = activeDays,
            sessionCount = filtered.size,
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            topBooks = topBooks
        )
    }
}

class ReportStudioStateHolder(
    sessions: List<ReadingSessionEntity> = emptyList(),
    anchorDate: LocalDate = LocalDate.now()
) {
    private val _uiState = MutableStateFlow(
        ReportStudioUiState(
            monthlyReport = JournalHeatmapCalculator.buildReport(sessions, ReportPeriodMode.MONTHLY, anchorDate),
            annualReport = JournalHeatmapCalculator.buildReport(sessions, ReportPeriodMode.ANNUAL, anchorDate)
        )
    )
    val uiState: StateFlow<ReportStudioUiState> = _uiState.asStateFlow()

    fun updateSessions(sessions: List<ReadingSessionEntity>, anchorDate: LocalDate = LocalDate.now()) {
        _uiState.update { state ->
            state.copy(
                monthlyReport = JournalHeatmapCalculator.buildReport(sessions, ReportPeriodMode.MONTHLY, anchorDate),
                annualReport = JournalHeatmapCalculator.buildReport(sessions, ReportPeriodMode.ANNUAL, anchorDate)
            )
        }
    }

    fun selectPeriodMode(mode: ReportPeriodMode) {
        _uiState.update { it.copy(periodMode = mode, statusMessage = null) }
    }

    fun selectPaper(preset: QuotePaperPreset) {
        _uiState.update { it.copy(selectedPaper = preset) }
    }

    fun setStatusMessage(message: String?) {
        _uiState.update { it.copy(statusMessage = message) }
    }
}

data class WidgetStudioUiState(
    val widgets: List<JournalWidgetDefinition> = emptyList(),
    val statusMessage: String? = null
)
