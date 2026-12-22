package com.novelreader.app.feature.journal

import com.novelreader.app.core.model.ReadingSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReportStudioStateTest {

    @Test
    fun heatmapCalculatorComputesIntensityTiersStreaksAndReports() {
        assertEquals(0, JournalHeatmapCalculator.intensityTier(0))
        assertEquals(1, JournalHeatmapCalculator.intensityTier(10))
        assertEquals(2, JournalHeatmapCalculator.intensityTier(25))
        assertEquals(3, JournalHeatmapCalculator.intensityTier(45))
        assertEquals(4, JournalHeatmapCalculator.intensityTier(90))

        val anchor = LocalDate.of(2026, 12, 22)
        val sessions = listOf(
            ReadingSessionEntity(bookId = "b1", bookTitle = "诡秘之主", dayKey = "2026-12-22", durationSeconds = 3600),
            ReadingSessionEntity(bookId = "b1", bookTitle = "诡秘之主", dayKey = "2026-12-21", durationSeconds = 1800),
            ReadingSessionEntity(bookId = "b2", bookTitle = "剑来", dayKey = "2026-12-20", durationSeconds = 1200),
            ReadingSessionEntity(bookId = "b2", bookTitle = "剑来", dayKey = "2026-06-10", durationSeconds = 2400)
        )

        val grid = JournalHeatmapCalculator.buildTwelveWeekGrid(sessions, anchorDate = anchor)
        assertEquals(84, grid.size)
        assertEquals(4, grid.last().intensityTier)

        val (currentStreak, longestStreak) = JournalHeatmapCalculator.calculateStreaks(sessions, today = anchor)
        assertEquals(3, currentStreak)
        assertEquals(3, longestStreak)

        val holder = ReportStudioStateHolder(sessions = sessions, anchorDate = anchor)
        assertEquals(110, holder.uiState.value.monthlyReport.totalMinutes)
        assertEquals(150, holder.uiState.value.annualReport.totalMinutes)
        assertEquals("诡秘之主", holder.uiState.value.monthlyReport.topBooks.first().bookTitle)

        holder.selectPeriodMode(ReportPeriodMode.ANNUAL)
        assertEquals(150, holder.uiState.value.activeReport.totalMinutes)

        holder.selectPaper(QuotePaperPreset.CELADON)
        assertEquals(QuotePaperPreset.CELADON, holder.uiState.value.selectedPaper)
    }
}
