package com.novelreader.app.core.sync

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookSourceEntity
import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.model.ReplaceRuleEntity
import com.novelreader.app.core.theme.AppSkinKind
import com.novelreader.app.core.theme.ThemePack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncConflictCenterTest {

    @Test
    fun `detectConflicts respects iOS offset and audio tolerances and detects all 4 conflict kinds`() {
        val localState = LocalSyncSnapshot(
            books = listOf(
                // Within tolerance (same chapter, offset diff 12 < 20, audio diff 3 < 5) -> synced, NOT conflict
                BookEntity(
                    id = "BOOK-SYNCED",
                    title = "已同步书籍",
                    author = "作者A",
                    sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue,
                    currentChapterIndex = 5,
                    currentCharOffset = 100,
                    audioResumeSeconds = 30,
                    totalChapters = 100,
                    lastReadAt = 1_766_400_000_000L
                ),
                // Diverged progress -> conflict (remote newer -> recommends KEEP_REMOTE)
                BookEntity(
                    id = "BOOK-DIVERGED",
                    title = "诡秘之主",
                    author = "乌贼",
                    sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue,
                    currentChapterIndex = 10,
                    currentCharOffset = 50,
                    totalChapters = 1400,
                    lastReadAt = 1_766_300_000_000L
                ),
                // Local-only book
                BookEntity(
                    id = "BOOK-LOCAL-ONLY",
                    title = "仅本地书",
                    author = "本地",
                    sourceTypeRaw = BookSourceType.LOCAL_TXT.rawValue
                )
            ),
            bookSources = listOf(
                BookSourceEntity(
                    sourceURL = "https://src.example.com",
                    name = "测试源",
                    groupName = "本地分组",
                    enabled = false,
                    rawJSON = """{"local":true}""",
                    updatedAt = 1_766_200_000_000L
                )
            ),
            replaceRules = listOf(
                ReplaceRuleEntity(
                    id = "RULE-1",
                    name = "去广告",
                    pattern = "AD",
                    replacement = "LOCAL",
                    isRegex = false,
                    isEnabled = true,
                    scope = "",
                    createdAt = 1_766_200_000_000L
                )
            ),
            customThemes = listOf(
                ThemePack(
                    id = "custom.theme.1",
                    version = 4,
                    name = "青墨自制",
                    isBuiltIn = false,
                    baseSkin = AppSkinKind.PURE_GLASS
                )
            )
        )

        val remotePayload = NovelReaderBackupPayload(
            schemaVersion = 4,
            exportedAt = "2026-12-22T12:00:00Z", // ~1_797_940_800_000 ms (newer than local)
            books = listOf(
                BookBackupDto(
                    id = "BOOK-SYNCED",
                    title = "已同步书籍",
                    author = "作者A",
                    sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue,
                    currentChapterIndex = 5,
                    currentCharOffset = 112,
                    audioResumeSeconds = 33,
                    totalChapters = 100,
                    lastReadAt = "2026-12-22T11:00:00Z"
                ),
                BookBackupDto(
                    id = "BOOK-DIVERGED",
                    title = "诡秘之主",
                    author = "乌贼",
                    sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue,
                    currentChapterIndex = 18,
                    currentCharOffset = 320,
                    totalChapters = 1432,
                    lastReadAt = "2026-12-22T11:30:00Z"
                ),
                BookBackupDto(
                    id = "BOOK-REMOTE-ONLY",
                    title = "仅云端书",
                    author = "云端",
                    sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue,
                    lastReadAt = "2026-12-22T10:00:00Z"
                )
            ),
            bookSources = listOf(
                BookSourceBackupDto(
                    sourceURL = "https://src.example.com",
                    name = "测试源",
                    groupName = "云端分组",
                    enabled = true,
                    rawJSON = """{"remote":true}"""
                )
            ),
            replaceRules = listOf(
                ReplaceRuleBackupDto(
                    name = "去广告",
                    pattern = "AD",
                    replacement = "REMOTE",
                    isRegex = false,
                    isEnabled = true,
                    scope = ""
                )
            ),
            themes = ThemeBackupDto(
                customPacks = listOf(
                    ThemePack(
                        id = "custom.theme.1",
                        version = 5,
                        name = "青墨自制",
                        isBuiltIn = false,
                        baseSkin = AppSkinKind.MIST_CELADON
                    )
                )
            ),
            notes = listOf(
                ReaderNoteBackupDto(
                    id = "NOTE-REMOTE-1",
                    bookID = "BOOK-DIVERGED",
                    chapterIndex = 18,
                    paragraphIndex = 2,
                    content = "云端批注",
                    createdAt = "2026-12-22T11:30:00Z"
                )
            )
        )

        val report = SyncConflictCenter.detectConflicts(localState, remotePayload)
        assertTrue(report.hasConflicts)
        assertEquals(1, report.syncedBooksCount)
        assertEquals(1, report.localOnlyBooksCount)
        assertEquals(1, report.remoteOnlyBooksCount)
        assertEquals(1, report.bookConflicts.size)
        assertEquals(1, report.sourceConflicts.size)
        assertEquals(1, report.ruleConflicts.size)
        assertEquals(1, report.themeConflicts.size)
        assertEquals(SyncConflictResolution.KEEP_REMOTE, report.bookConflicts.single().recommended)
        assertEquals(SyncConflictResolution.KEEP_REMOTE, report.themeConflicts.single().recommended)

        // Test KEEP_LOCAL strategy preserves every local item while still importing missing notes
        val keepLocalResult = SyncConflictCenter.applyResolutions(
            localState = localState,
            remotePayload = remotePayload,
            report = report,
            defaultResolution = SyncConflictResolution.KEEP_LOCAL
        )
        assertEquals(4, keepLocalResult.keptLocalCount)
        assertEquals(0, keepLocalResult.appliedRemoteCount)
        assertEquals(1, keepLocalResult.importedNotesCount)
        assertEquals(10, keepLocalResult.mergedState.books.first { it.id == "BOOK-DIVERGED" }.currentChapterIndex)
        assertFalse(keepLocalResult.mergedState.bookSources.single().enabled)
        assertEquals("LOCAL", keepLocalResult.mergedState.replaceRules.single().replacement)
        assertEquals(AppSkinKind.PURE_GLASS, keepLocalResult.mergedState.customThemes.single().baseSkin)

        // Test KEEP_REMOTE strategy applies all remote values
        val keepRemoteResult = SyncConflictCenter.applyResolutions(
            localState = localState,
            remotePayload = remotePayload,
            report = report,
            defaultResolution = SyncConflictResolution.KEEP_REMOTE
        )
        assertEquals(4, keepRemoteResult.appliedRemoteCount)
        val updatedBook = keepRemoteResult.mergedState.books.first { it.id == "BOOK-DIVERGED" }
        assertEquals(18, updatedBook.currentChapterIndex)
        assertEquals(320, updatedBook.currentCharOffset)
        assertTrue(keepRemoteResult.mergedState.bookSources.single().enabled)
        assertEquals("REMOTE", keepRemoteResult.mergedState.replaceRules.single().replacement)
        assertEquals(5, keepRemoteResult.mergedState.customThemes.single().version)
        assertEquals(AppSkinKind.MIST_CELADON, keepRemoteResult.mergedState.customThemes.single().baseSkin)

        // Test MERGE_NEWEST strategy with explicit per-item override
        val mixedResolutions = mapOf(
            report.sourceConflicts.single().id to SyncConflictResolution.KEEP_LOCAL
        )
        val mergeNewestResult = SyncConflictCenter.applyResolutions(
            localState = localState,
            remotePayload = remotePayload,
            report = report,
            resolutions = mixedResolutions,
            defaultResolution = SyncConflictResolution.MERGE_NEWEST
        )
        assertEquals(1, mergeNewestResult.keptLocalCount)
        assertEquals(3, mergeNewestResult.mergedNewestCount)
        assertEquals(18, mergeNewestResult.mergedState.books.first { it.id == "BOOK-DIVERGED" }.currentChapterIndex)
        assertFalse(mergeNewestResult.mergedState.bookSources.single().enabled) // overridden to KEEP_LOCAL
        assertEquals(AppSkinKind.MIST_CELADON, mergeNewestResult.mergedState.customThemes.single().baseSkin)
    }
}
