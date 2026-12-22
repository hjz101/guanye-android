package com.novelreader.app.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Phase4WidgetAndSyncTest {

    @Test
    fun `ReadingWidgetSnapshotStore saves atomically, loads accurately, and falls back on missing or corrupt files`() {
        val tempDir = Files.createTempDirectory("guanye_widget_test").toFile()
        try {
            val file = File(tempDir, ReadingWidgetSnapshotStore.DEFAULT_FILENAME)
            val store = ReadingWidgetSnapshotStore(file)

            // Missing file -> safe DEFAULT fallback
            val initial = store.load()
            assertEquals(ReadingWidgetSnapshot.DEFAULT, initial)
            assertEquals("guanye://resume", initial.resumeDeepLinkUri)

            val snapshot = ReadingWidgetSnapshot(
                recentBookId = "BOOK-42",
                recentBookTitle = "诡秘之主",
                recentBookAuthor = "爱潜水的乌贼",
                recentBookChapterTitle = "第十三章 占卜俱乐部",
                recentBookProgress = 0.65,
                dailyQuoteText = "绯红的月光照在斑驳的窗台上。",
                dailyQuoteSource = "《诡秘之主》",
                todayReadingMinutes = 15,
                dailyGoalMinutes = 30,
                streakDays = 9,
                paletteCanvasHex = "#EFF6F2",
                paletteCardHex = "#FFFFFF",
                paletteInkHex = "#182822",
                paletteAccentHex = "#0D9488",
                updatedAtEpochMs = 1_766_404_800_000L,
                recent28DayMinutes = listOf(10, 20, 30, 15),
                dailyQuoteBookId = "BOOK-42",
                dailyQuoteChapterIndex = 12,
                dailyQuoteParagraphIndex = 3
            )
            store.save(snapshot)
            val reloaded = store.load()
            assertEquals(snapshot, reloaded)
            assertEquals(0.5, reloaded.goalProgress, 0.0001)
            assertEquals("guanye://open?bookId=BOOK-42", reloaded.resumeDeepLinkUri)
            assertEquals("guanye://open?bookId=BOOK-42&chapter=12&paragraph=3", reloaded.quoteDeepLinkUri)

            // Corrupted JSON -> safe DEFAULT fallback (never crashes Glance widget)
            file.writeText("{corrupted-json!!!", Charsets.UTF_8)
            assertEquals(ReadingWidgetSnapshot.DEFAULT, store.load())

            store.clear()
            assertEquals(ReadingWidgetSnapshot.DEFAULT, store.load())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `WebDAV v4 Phase 4 extendedData merges characters, foreshadowing, worldbuilding, collections, and fattenGoals`() {
        val localState = LocalSyncSnapshot(
            characters = listOf(
                CharacterBackupDto(
                    id = "CH-1",
                    bookId = "B1",
                    name = "克莱恩",
                    aliases = "周明瑞,愚者",
                    role = "主角",
                    firstChapterIndex = 0,
                    lastMentionChapterIndex = 100
                )
            ),
            foreshadowing = listOf(
                ForeshadowingBackupDto(
                    id = "FS-1",
                    bookId = "B1",
                    title = "灰雾来历",
                    plantedChapterIndex = 2,
                    clueExcerpt = "源堡之门",
                    statusRaw = "OPEN"
                )
            ),
            worldbuilding = listOf(
                WorldbuildingBackupDto(
                    id = "WB-1",
                    bookId = "B1",
                    categoryRaw = "REALM",
                    name = "序列九·占卜家",
                    summary = "占卜途径起点"
                )
            ),
            collections = listOf(
                BookCollectionBackupDto(
                    id = "COL-1",
                    name = "封神榜",
                    bookIds = listOf("B1")
                )
            ),
            fattenGoals = mapOf("B1" to 40)
        )

        val exported = WebDAVSyncMerger.buildPayload(localState, exportedAtIso8601 = "2026-12-22T12:00:00Z")
        assertEquals(4, exported.schemaVersion)
        val encoded = WebDAVBackupJson.encodeToString(NovelReaderBackupPayload.serializer(), exported)
        val decoded = NovelReaderBackupPayload.decodeFromJson(encoded)
        assertEquals(1, decoded.extendedData?.characters?.size)
        assertEquals(1, decoded.extendedData?.foreshadowing?.size)
        assertEquals(1, decoded.extendedData?.worldbuilding?.size)
        assertEquals(1, decoded.extendedData?.collections?.size)
        assertEquals(40, decoded.extendedData?.fattenGoals?.get("B1"))

        val remote = decoded.copy(
            extendedData = decoded.extendedData?.copy(
                characters = listOf(
                    CharacterBackupDto(id = "CH-1", bookId = "B1", name = "克莱恩"),
                    CharacterBackupDto(id = "CH-2", bookId = "B1", name = "奥黛丽", role = "正义")
                ),
                foreshadowing = listOf(
                    ForeshadowingBackupDto(
                        id = "FS-1",
                        bookId = "B1",
                        title = "灰雾来历",
                        plantedChapterIndex = 2,
                        resolvedChapterIndex = 1150,
                        resolutionNote = "源堡真实身份揭晓",
                        statusRaw = "RESOLVED"
                    ),
                    ForeshadowingBackupDto(
                        id = "FS-2",
                        bookId = "B1",
                        title = "黑夜女神的真实立场",
                        plantedChapterIndex = 50,
                        statusRaw = "OPEN"
                    )
                ),
                worldbuilding = listOf(
                    WorldbuildingBackupDto(
                        id = "WB-2",
                        bookId = "B1",
                        categoryRaw = "FACTION",
                        name = "塔罗会",
                        summary = "灰雾之上的隐秘组织"
                    )
                ),
                collections = listOf(
                    BookCollectionBackupDto(id = "COL-1", name = "封神榜", bookIds = listOf("B2")),
                    BookCollectionBackupDto(id = "COL-2", name = "待读", bookIds = listOf("B3"))
                ),
                fattenGoals = mapOf("B1" to 80, "B2" to 60)
            )
        )

        val merged = WebDAVSyncMerger.mergeRestore(localState, remote)
        assertEquals(2, merged.state.characters.size)
        assertEquals(2, merged.state.foreshadowing.size)
        val fs1 = merged.state.foreshadowing.first { it.id == "FS-1" }
        assertEquals("RESOLVED", fs1.statusRaw)
        assertEquals(1150, fs1.resolvedChapterIndex)
        assertEquals("源堡真实身份揭晓", fs1.resolutionNote)
        assertEquals(2, merged.state.worldbuilding.size)
        assertEquals(2, merged.state.collections.size)
        assertEquals(listOf("B1", "B2"), merged.state.collections.first { it.id == "COL-1" }.bookIds)
        // Local fatten goal preserved for B1 (40), remote-only B2 (60) added
        assertEquals(40, merged.state.fattenGoals["B1"])
        assertEquals(60, merged.state.fattenGoals["B2"])

        // Older v4 payload without Phase 4 fields still decodes and merges cleanly
        val repoRoot = generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
            .first { File(it, "contracts/README.md").isFile }
        val legacyV4 = NovelReaderBackupPayload.decodeFromJson(
            File(repoRoot, "contracts/fixtures/webdav-v4-sample.json").readText(Charsets.UTF_8)
        )
        assertTrue(legacyV4.extendedData?.characters == null)
        val mergedLegacy = WebDAVSyncMerger.mergeRestore(localState, legacyV4)
        assertEquals(1, mergedLegacy.state.characters.size)
    }
}
