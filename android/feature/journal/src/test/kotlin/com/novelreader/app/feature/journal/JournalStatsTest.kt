package com.novelreader.app.feature.journal

import com.novelreader.app.core.model.ReadingSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalStatsTest {

    @Test
    fun summarizesDailyGoalTotalMinutesAndActiveDays() {
        val sessions = listOf(
            ReadingSessionEntity(
                bookId = "b1",
                bookTitle = "Book A",
                dayKey = "2026-12-22",
                durationSeconds = 1200
            ),
            ReadingSessionEntity(
                bookId = "b2",
                bookTitle = "Book B",
                dayKey = "2026-12-22",
                durationSeconds = 900
            ),
            ReadingSessionEntity(
                bookId = "b1",
                bookTitle = "Book A",
                dayKey = "2026-12-21",
                durationSeconds = 1800
            ),
            ReadingSessionEntity(
                bookId = "b1",
                bookTitle = "Book A",
                dayKey = "2026-12-20",
                durationSeconds = 0
            )
        )

        val summary = JournalStatsCalculator.summarize(
            sessions = sessions,
            todayDayKey = "2026-12-22",
            dailyGoalMinutes = 30
        )

        assertEquals(35, summary.todayMinutes)
        assertEquals(65, summary.totalMinutes)
        assertEquals(2, summary.activeDays)
        assertEquals(3, summary.sessionCount)
        assertTrue(summary.isDailyGoalReached)
        assertEquals(1.0f, summary.goalProgress, 1e-5f)
    }

    @Test
    fun quotePaperPresetsResolveDistinctPalettePapers() {
        val papers = QuotePaperPreset.entries.map { it.resolveColors().paper }.toSet()
        assertEquals(4, papers.size)
    }
}
