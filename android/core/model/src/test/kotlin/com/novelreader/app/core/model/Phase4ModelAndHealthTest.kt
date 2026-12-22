package com.novelreader.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase4ModelAndHealthTest {

    @Test
    fun `Phase 4 entities parse aliases, appearance chapters, bookIds, and lenient enums`() {
        val char = CharacterEntity(
            bookId = "b1",
            name = "克莱恩·莫雷蒂",
            aliases = "愚者、周明瑞，夏洛克",
            role = "主角",
            relationshipNotes = "与奥黛丽结成塔罗会",
            firstChapterIndex = 0,
            lastMentionChapterIndex = 42,
            appearanceChaptersJson = "[0, 1, 15, 42]"
        )
        assertEquals(listOf("愚者", "周明瑞", "夏洛克"), char.aliasList)
        assertEquals(listOf(0, 1, 15, 42), char.appearanceChapters)

        assertEquals(ForeshadowingStatus.OPEN, ForeshadowingStatus.fromRaw("pending"))
        assertEquals(ForeshadowingStatus.RESOLVED, ForeshadowingStatus.fromRaw("resolved"))
        assertEquals(ForeshadowingStatus.RED_HERRING, ForeshadowingStatus.fromRaw("abandoned"))

        assertEquals(WorldbuildingCategory.ITEM, WorldbuildingCategory.fromRaw("artifact"))
        assertEquals(WorldbuildingCategory.REALM, WorldbuildingCategory.fromRaw("realm"))

        val encoded = BookCollectionEntity.encodeBookIds(listOf("b1", "b2", "b1"))
        val collection = BookCollectionEntity(name = "诡秘宇宙", bookIdsJson = encoded)
        assertEquals(listOf("b1", "b2"), collection.bookIds)

        // Verify migration metadata is properly registered for Room v2 -> v3
        assertEquals(2, GuanyeDatabase.MIGRATION_2_3.startVersion)
        assertEquals(3, GuanyeDatabase.MIGRATION_2_3.endVersion)
    }

    @Test
    fun `FattenGoalEvaluator flags ready serials and sorts by readiness then progress`() {
        val readyBook = BookEntity(
            id = "ready",
            title = "养肥完成书",
            sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue,
            readingStatusRaw = BookReadingStatus.FATTENING.rawValue,
            unreadChapterCount = 35,
            fattenTargetChapters = 30
        )
        val inProgressBook = BookEntity(
            id = "waiting",
            title = "养肥进行中",
            sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue,
            readingStatusRaw = BookReadingStatus.FATTENING.rawValue,
            unreadChapterCount = 12,
            fattenTargetChapters = 30
        )
        val normalReading = BookEntity(
            id = "reading",
            title = "普通在读",
            sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue,
            readingStatusRaw = BookReadingStatus.READING.rawValue,
            unreadChapterCount = 80
        )

        val alerts = FattenGoalEvaluator.evaluate(listOf(inProgressBook, normalReading, readyBook))
        assertEquals(2, alerts.size)
        assertEquals("ready", alerts[0].bookId)
        assertTrue(alerts[0].isReady)
        assertEquals("waiting", alerts[1].bookId)
        assertFalse(alerts[1].isReady)
    }

    @Test
    fun `BookshelfHealthChecker detects missing files, duplicates, empty chapters, and unhealthy sources`() {
        val books = listOf(
            BookEntity(id = "b1", title = "诡秘之主", author = "乌贼", sourceTypeRaw = BookSourceType.LOCAL_TXT.rawValue, totalChapters = 10),
            BookEntity(id = "b2", title = "诡秘之主", author = "乌贼", sourceTypeRaw = BookSourceType.LOCAL_TXT.rawValue, totalChapters = 0),
            BookEntity(
                id = "b3",
                title = "追更小说",
                author = "作者B",
                sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue,
                sourceIdentifier = "https://disabled.src",
                totalChapters = 25
            )
        )
        val sources = mapOf(
            "https://disabled.src" to BookSourceEntity(
                sourceURL = "https://disabled.src",
                name = "已禁用源",
                enabled = false,
                rawJSON = "{}"
            )
        )

        val report = BookshelfHealthChecker.audit(
            books = books,
            chapterCountsByBookId = mapOf("b1" to 10, "b2" to 0, "b3" to 25),
            sourcesByUrl = sources,
            localFileExists = { it.id != "b1" }
        )

        assertEquals(3, report.totalBooksChecked)
        assertTrue(report.hasIssues)
        assertTrue(report.issues.any { it.kind == BookshelfHealthIssueKind.MISSING_LOCAL_FILE && it.bookId == "b1" })
        assertTrue(report.issues.any { it.kind == BookshelfHealthIssueKind.DUPLICATE_BOOK && it.bookId == "b2" })
        assertTrue(report.issues.any { it.kind == BookshelfHealthIssueKind.EMPTY_CHAPTERS && it.bookId == "b2" })
        assertTrue(report.issues.any { it.kind == BookshelfHealthIssueKind.UNHEALTHY_SOURCE && it.bookId == "b3" })
    }
}
