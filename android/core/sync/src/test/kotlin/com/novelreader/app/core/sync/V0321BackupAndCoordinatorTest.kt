package com.novelreader.app.core.sync

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.theme.AppSkinKind
import com.novelreader.app.core.theme.CardNineSliceConfig
import com.novelreader.app.core.theme.ChromeThemeConfig
import com.novelreader.app.core.theme.ReaderPaperThemeConfig
import com.novelreader.app.core.theme.SettingsCardThemeConfig
import com.novelreader.app.core.theme.TabWallpaperOverride
import com.novelreader.app.core.theme.ThemeIconOverride
import com.novelreader.app.core.theme.ThemePack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class V0321BackupAndCoordinatorTest {

    @Test
    fun `incremental local-wins upload preserves unselected remote categories and skips unchanged snapshots`() {
        val existingRemote = NovelReaderBackupPayload(
            schemaVersion = 4,
            exportedAt = "2026-12-25T10:00:00Z",
            books = listOf(
                BookBackupDto(
                    id = "REMOTE-BOOK-1",
                    title = "云端旧书",
                    sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue,
                    currentChapterIndex = 5,
                    lastReadAt = "2026-12-25T09:00:00Z"
                )
            ),
            bookSources = listOf(
                BookSourceBackupDto(
                    sourceURL = "https://remote-source.example.com",
                    name = "云端保留源",
                    rawJSON = """{"remote":1}"""
                )
            ),
            notes = listOf(
                ReaderNoteBackupDto(
                    id = "REMOTE-NOTE-1",
                    bookID = "REMOTE-BOOK-1",
                    chapterIndex = 2,
                    paragraphIndex = 0,
                    content = "云端保留批注",
                    createdAt = "2026-12-25T09:30:00Z"
                )
            ),
            themes = ThemeBackupDto(
                activePackID = "builtin.midnightPrism"
            ),
            preferences = AppPreferencesBackupDto(
                chapterPreloadCount = 4,
                tabBarFourPlusOneEnabled = true
            ),
            extendedData = ExtendedUserBackupDto(
                ambientSoundPreset = "rain_night",
                themeHubSources = listOf(
                    ThemeHubSourceBackupDto(
                        id = "hub-remote",
                        name = "远端主题市场",
                        baseUrl = "https://themes.huaiju.xyz"
                    )
                )
            )
        )

        val localState = LocalSyncSnapshot(
            books = listOf(
                BookEntity(
                    id = "LOCAL-BOOK-1",
                    title = "本地新进度书",
                    sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue,
                    currentChapterIndex = 20,
                    lastReadAt = 1_766_700_000_000L
                )
            )
        )

        // Narrow scope: ONLY booksAndProgress selected; sources, notes, themes, preferences unchecked!
        val narrowedScope = WebDAVBackupScope(
            booksAndProgress = true,
            sourcesAndRules = false,
            notesAndStudy = false,
            readerPreferences = false,
            customTemplates = false,
            themes = false,
            localBooks = false
        )
        assertFalse(narrowedScope.isFullSnapshot)

        val prepared = WebDAVSyncMerger.prepareUploadPayload(
            localState = localState,
            existingRemote = existingRemote,
            scope = narrowedScope,
            mode = BackupSyncMode.INCREMENTAL_LOCAL_WINS,
            exportedAtIso8601 = "2026-12-28T12:00:00Z"
        )
        assertTrue(prepared.isChanged)
        assertEquals(BackupSyncMode.INCREMENTAL_LOCAL_WINS, prepared.mode)
        // Selected category overwritten by local (not forced merge with REMOTE-BOOK-1)
        assertEquals(listOf("LOCAL-BOOK-1"), prepared.payload.books.map { it.id })
        // Unchecked remote categories preserved untouched!
        assertEquals(1, prepared.payload.bookSources.size)
        assertEquals("https://remote-source.example.com", prepared.payload.bookSources.single().sourceURL)
        assertEquals(1, prepared.payload.notes.size)
        assertEquals("REMOTE-NOTE-1", prepared.payload.notes.single().id)
        assertEquals("builtin.midnightPrism", prepared.payload.themes?.activePackID)
        assertEquals(4, prepared.payload.preferences?.chapterPreloadCount)
        assertEquals("rain_night", prepared.payload.extendedData?.ambientSoundPreset)
        assertEquals(1, prepared.payload.extendedData?.themeHubSources?.size)

        // Re-preparing with a different timestamp and same data detects unchanged contentHash
        val secondPass = WebDAVSyncMerger.prepareUploadPayload(
            localState = localState,
            existingRemote = existingRemote,
            scope = narrowedScope,
            mode = BackupSyncMode.INCREMENTAL_LOCAL_WINS,
            lastUploadedHash = prepared.contentHash,
            exportedAtIso8601 = "2026-12-28T12:05:00Z"
        )
        assertFalse("Unchanged snapshot with different exportedAt should be skipped", secondPass.isChanged)
        assertEquals(prepared.contentHash, secondPass.contentHash)
    }

    @Test
    fun `v0321 extendedData round-trips ttsPronunciationRules, ambientSoundPreset, and themeHubSources`() {
        val localState = LocalSyncSnapshot(
            ttsPronunciationRules = listOf(
                TtsPronunciationRuleBackupDto(
                    id = "TTS-R1",
                    pattern = "重瞳",
                    replacement = "崇瞳",
                    isRegex = false,
                    isEnabled = true,
                    note = "玄幻多音字"
                )
            ),
            ambientSoundPreset = "bamboo_rain",
            themeHubSources = listOf(
                ThemeHubSourceBackupDto(
                    id = "HUB-1",
                    name = "官方主题市场",
                    baseUrl = "https://themes.huaiju.xyz",
                    isEnabled = true
                )
            )
        )

        val payload = WebDAVSyncMerger.buildPayload(localState, exportedAtIso8601 = "2026-12-28T12:00:00Z")
        assertEquals(4, payload.schemaVersion)
        val raw = WebDAVBackupJson.encodeToString(NovelReaderBackupPayload.serializer(), payload)
        val decoded = NovelReaderBackupPayload.decodeFromJson(raw)

        assertEquals(1, decoded.extendedData?.ttsPronunciationRules?.size)
        assertEquals("重瞳", decoded.extendedData?.ttsPronunciationRules?.single()?.pattern)
        assertEquals("bamboo_rain", decoded.extendedData?.ambientSoundPreset)
        assertEquals("https://themes.huaiju.xyz", decoded.extendedData?.themeHubSources?.single()?.baseUrl)

        // Merge into empty local state restores all three fields and deduplicates on repeat
        val merged = WebDAVSyncMerger.mergeRestore(LocalSyncSnapshot(), decoded)
        assertEquals(1, merged.state.ttsPronunciationRules.size)
        assertEquals("bamboo_rain", merged.state.ambientSoundPreset)
        assertEquals(1, merged.state.themeHubSources.size)

        val mergedTwice = WebDAVSyncMerger.mergeRestore(merged.state, decoded)
        assertEquals(1, mergedTwice.state.ttsPronunciationRules.size)
        assertEquals(1, mergedTwice.state.themeHubSources.size)

        // Legacy v4 golden fixture without v0.3.21 fields still decodes cleanly
        val repoRoot = generateSequence(File(System.getProperty("user.dir") ?: ".").absoluteFile) { it.parentFile }
            .first { File(it, "contracts/README.md").isFile }
        val legacy = NovelReaderBackupPayload.decodeFromJson(
            File(repoRoot, "contracts/fixtures/webdav-v4-sample.json").readText(Charsets.UTF_8)
        )
        assertNull(legacy.extendedData?.ttsPronunciationRules)
    }

    @Test
    fun `mergeRestore remaps all ThemePack asset slots via remappingAssetFilenames`() {
        val remotePack = ThemePack(
            id = "custom.full-assets",
            name = "全槽位自定义主题",
            isBuiltIn = false,
            baseSkin = AppSkinKind.MIST_CELADON,
            chrome = ChromeThemeConfig(
                backgroundImageFilename = "bg_light.jpg",
                darkBackgroundImageFilename = "bg_dark.jpg",
                landscapeBackgroundImageFilename = "land_light.jpg",
                darkLandscapeBackgroundImageFilename = "land_dark.jpg",
                themeBadgeImageFilename = "badge.png",
                tabWallpaperOverrides = mapOf(
                    "bookshelf" to TabWallpaperOverride(
                        lightImageFilename = "tab_light.jpg",
                        darkImageFilename = "tab_dark.jpg"
                    )
                ),
                settingsCard = SettingsCardThemeConfig(
                    backgroundImageFilename = "card_tex.png",
                    nineSlice = CardNineSliceConfig(
                        isEnabled = true,
                        lightImageFilename = "nine_light.png",
                        darkImageFilename = "nine_dark.png"
                    )
                ),
                defaultCoverLightFilenames = listOf("cov_l1.jpg"),
                defaultCoverDarkFilenames = listOf("cov_d1.jpg")
            ),
            readerPaper = ReaderPaperThemeConfig(
                backgroundImageFilename = "paper_l.jpg",
                darkBackgroundImageFilename = "paper_d.jpg"
            ),
            iconOverrides = mapOf(
                "tabBookshelf" to ThemeIconOverride(
                    imageFilename = "ic_l.png",
                    selectedImageFilename = "ic_ls.png",
                    darkImageFilename = "ic_d.png",
                    darkSelectedImageFilename = "ic_ds.png"
                )
            )
        )

        val remotePayload = NovelReaderBackupPayload(
            schemaVersion = 4,
            exportedAt = "2026-12-28T12:00:00Z",
            themes = ThemeBackupDto(customPacks = listOf(remotePack))
        )

        val remappedSlots = mutableListOf<ThemePack.AssetSlot>()
        val merged = WebDAVSyncMerger.mergeRestore(
            localState = LocalSyncSnapshot(),
            remote = remotePayload,
            resolveRestoredThemeAsset = { filename, slot ->
                remappedSlots.add(slot)
                "restored_$filename"
            }
        )

        val restored = merged.state.customThemes.single()
        assertEquals("restored_bg_light.jpg", restored.chrome.backgroundImageFilename)
        assertEquals("restored_bg_dark.jpg", restored.chrome.darkBackgroundImageFilename)
        assertEquals("restored_land_light.jpg", restored.chrome.landscapeBackgroundImageFilename)
        assertEquals("restored_land_dark.jpg", restored.chrome.darkLandscapeBackgroundImageFilename)
        assertEquals("restored_badge.png", restored.chrome.themeBadgeImageFilename)
        assertEquals("restored_tab_light.jpg", restored.chrome.tabWallpaperOverrides["bookshelf"]?.lightImageFilename)
        assertEquals("restored_tab_dark.jpg", restored.chrome.tabWallpaperOverrides["bookshelf"]?.darkImageFilename)
        assertEquals("restored_card_tex.png", restored.chrome.settingsCard.backgroundImageFilename)
        assertEquals("restored_nine_light.png", restored.chrome.settingsCard.nineSlice?.lightImageFilename)
        assertEquals("restored_nine_dark.png", restored.chrome.settingsCard.nineSlice?.darkImageFilename)
        assertEquals(listOf("restored_cov_l1.jpg"), restored.chrome.defaultCoverLightFilenames)
        assertEquals(listOf("restored_cov_d1.jpg"), restored.chrome.defaultCoverDarkFilenames)
        assertEquals("restored_paper_l.jpg", restored.readerPaper.backgroundImageFilename)
        assertEquals("restored_paper_d.jpg", restored.readerPaper.darkBackgroundImageFilename)
        val icon = restored.iconOverrides.getValue("tabBookshelf")
        assertEquals("restored_ic_l.png", icon.imageFilename)
        assertEquals("restored_ic_ls.png", icon.selectedImageFilename)
        assertEquals("restored_ic_d.png", icon.darkImageFilename)
        assertEquals("restored_ic_ds.png", icon.darkSelectedImageFilename)
        assertTrue("All 18 distinct asset fields must be remapped", remappedSlots.size == 18)
    }

    @Test
    fun `BackgroundBackupCoordinator tracks progress, suppresses banner on own page, and cancels cleanly`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val coordinator = BackgroundBackupCoordinator(appScope = scope)

            val progressReported = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val started = coordinator.launchBackup(
                channel = BackgroundBackupChannel.WEBDAV,
                actionLabel = "WebDAV 后台备份中",
                initialDetail = "打包快照…"
            ) { report ->
                report(0.45, "上传核心快照…")
                progressReported.complete(Unit)
                gate.await()
                report(1.0, "完成")
                "WebDAV 备份成功"
            }
            assertTrue(started)
            // Duplicate launch on same channel is rejected while active
            assertFalse(
                coordinator.launchBackup(BackgroundBackupChannel.WEBDAV, "重复") { "ignored" }
            )

            progressReported.await()
            assertTrue(coordinator.state.value.isAnyBackupRunning)
            val banner = coordinator.state.value.activeFloatingBanner
            assertNotNull(banner)
            assertEquals(0.45, banner!!.fraction!!, 0.001)

            // Viewing the WebDAV page itself suppresses redundant floating banner
            coordinator.setChannelVisible(BackgroundBackupChannel.WEBDAV, true)
            assertNull(coordinator.state.value.activeFloatingBanner)
            // Navigating away restores floating banner while job stays alive
            coordinator.setChannelVisible(BackgroundBackupChannel.WEBDAV, false)
            assertNotNull(coordinator.state.value.activeFloatingBanner)

            gate.complete(Unit)
            coordinator.awaitAll()
            assertFalse(coordinator.state.value.isAnyBackupRunning)
            assertEquals(BackgroundBackupPhase.SUCCEEDED, coordinator.state.value.phase)
            assertEquals("WebDAV 备份成功", coordinator.state.value.lastResult?.message)

            // Test cooperative cancellation on Cloud Space channel
            val cancelGate = CompletableDeferred<Unit>()
            assertTrue(
                coordinator.launchBackup(BackgroundBackupChannel.CLOUD_SPACE, "云空间同步中") {
                    cancelGate.await()
                    "never"
                }
            )
            coordinator.cancelActive(BackgroundBackupChannel.CLOUD_SPACE)
            coordinator.awaitAll()
            assertEquals(BackgroundBackupPhase.CANCELLED, coordinator.state.value.phase)
            assertTrue(coordinator.state.value.lastResult?.cancelled == true)
            assertFalse(coordinator.isChannelRunning(BackgroundBackupChannel.CLOUD_SPACE))
            assertFalse(coordinator.state.value.isAnyBackupRunning)

            // Stress-test immediate cancel-before-dispatch race 20 times in a row
            repeat(20) {
                val neverComplete = CompletableDeferred<Unit>()
                assertTrue(
                    coordinator.launchBackup(BackgroundBackupChannel.LOCAL_TIME_MACHINE, "时光机备份") {
                        neverComplete.await()
                        "never"
                    }
                )
                coordinator.cancelActive(BackgroundBackupChannel.LOCAL_TIME_MACHINE)
                coordinator.awaitAll()
                assertEquals(BackgroundBackupPhase.CANCELLED, coordinator.state.value.phase)
                assertFalse(coordinator.isChannelRunning(BackgroundBackupChannel.LOCAL_TIME_MACHINE))
                assertFalse(coordinator.state.value.isAnyBackupRunning)
            }
        } finally {
            scope.cancel()
        }
    }
}
