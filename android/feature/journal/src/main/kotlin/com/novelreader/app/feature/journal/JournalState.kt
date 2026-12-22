package com.novelreader.app.feature.journal

import com.novelreader.app.core.model.ReadingSessionEntity
import com.novelreader.app.core.theme.AppSkinPalette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

enum class QuotePaperPreset(val rawValue: String, val displayName: String) {
    WARM_LINEN("warmLinen", "暖白"),
    PARCHMENT("parchment", "宣纸"),
    CELADON("celadon", "青瓷"),
    WALNUT_NIGHT("walnutNight", "胡桃夜");

    fun resolveColors(): AppSkinPalette.QuotePaperColors = when (this) {
        WARM_LINEN -> AppSkinPalette.QuotePaperColors.WarmLinen
        PARCHMENT -> AppSkinPalette.QuotePaperColors.Parchment
        CELADON -> AppSkinPalette.QuotePaperColors.Celadon
        WALNUT_NIGHT -> AppSkinPalette.QuotePaperColors.WalnutNight
    }
}

data class DailyQuote(
    val text: String,
    val source: String
) {
    companion object {
        val DEFAULT = DailyQuote(
            text = "读书如行远路，缓步亦可至千里。",
            source = "观页 · 每日金句"
        )
    }
}

data class JournalStatsSummary(
    val todayMinutes: Int,
    val dailyGoalMinutes: Int,
    val totalMinutes: Int,
    val activeDays: Int,
    val sessionCount: Int
) {
    val goalProgress: Float
        get() = if (dailyGoalMinutes <= 0) 0f else (todayMinutes.toFloat() / dailyGoalMinutes.toFloat()).coerceIn(0f, 1f)

    val isDailyGoalReached: Boolean
        get() = dailyGoalMinutes > 0 && todayMinutes >= dailyGoalMinutes
}

object JournalStatsCalculator {
    private val dayFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun todayKey(date: LocalDate = LocalDate.now()): String = date.format(dayFormatter)

    fun summarize(
        sessions: List<ReadingSessionEntity>,
        todayDayKey: String,
        dailyGoalMinutes: Int = 30
    ): JournalStatsSummary {
        val validSessions = sessions.filter { it.durationSeconds > 0 }
        val todaySeconds = validSessions
            .filter { it.dayKey == todayDayKey }
            .sumOf { it.durationSeconds }
        val totalSeconds = validSessions.sumOf { it.durationSeconds }
        val activeDays = validSessions.mapTo(HashSet()) { it.dayKey }.size

        return JournalStatsSummary(
            todayMinutes = (todaySeconds / 60.0).roundToInt(),
            dailyGoalMinutes = dailyGoalMinutes.coerceAtLeast(1),
            totalMinutes = (totalSeconds / 60.0).roundToInt(),
            activeDays = activeDays,
            sessionCount = validSessions.size
        )
    }
}
