package com.novelreader.app.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsV21ParityTest {

    @Test
    fun settingsSearchCatalogScoresMultiTokenQueriesAndFindsRoutes() {
        assertTrue(SettingsSearchCatalog.allItems.size >= 20)
        assertTrue(SettingsSearchCatalog.search("   ").isEmpty())

        val cloudHits = SettingsSearchCatalog.search("云空间")
        assertTrue(cloudHits.isNotEmpty())
        assertEquals(
            SettingsSearchTarget.Route(SettingsRoute.CLOUD_SPACE),
            cloudHits.first().target
        )

        val storeHits = SettingsSearchCatalog.search("huaiju 广场")
        assertTrue(storeHits.isNotEmpty())
        assertEquals(
            SettingsSearchTarget.Route(SettingsRoute.THEME_ONLINE_STORE),
            storeHits.first().target
        )

        val ttsHits = SettingsSearchCatalog.search("tts 发音")
        assertTrue(ttsHits.isNotEmpty())
        assertEquals(
            SettingsSearchTarget.Route(SettingsRoute.TTS_VOICE),
            ttsHits.first().target
        )
    }

    @Test
    fun themeOnlineStoreFiltersCategoriesSortsLikesAndDetectsUpdates() {
        val items = listOf(
            ThemeStoreItemUi(
                id = "pack-1",
                name = "青荷书房",
                author = "怀橘",
                category = ThemeStoreCategoryFilter.THEME,
                version = 3,
                downloads = 500,
                likesCount = 120,
                updatedAtEpochMs = 1000L,
                tags = listOf("清朗", "青绿")
            ),
            ThemeStoreItemUi(
                id = "pack-2",
                name = "琉璃气泡",
                author = "墨客",
                category = ThemeStoreCategoryFilter.BUBBLE,
                version = 1,
                downloads = 900,
                likesCount = 45,
                updatedAtEpochMs = 2000L,
                tags = listOf("气泡")
            )
        )
        val holder = ThemeOnlineStoreStateHolder(
            initialItems = items,
            installedVersions = mapOf("pack-1" to 2)
        )

        assertEquals(listOf("pack-1"), holder.uiState.value.availableUpdates.map { it.id })
        assertEquals(listOf("pack-2", "pack-1"), holder.uiState.value.filteredItems.map { it.id })

        holder.selectSort(ThemeStoreSortMode.LIKES)
        assertEquals(listOf("pack-1", "pack-2"), holder.uiState.value.filteredItems.map { it.id })

        holder.selectCategory(ThemeStoreCategoryFilter.BUBBLE)
        assertEquals(listOf("pack-2"), holder.uiState.value.filteredItems.map { it.id })

        holder.selectCategory(ThemeStoreCategoryFilter.ALL)
        holder.toggleLikeLocal("pack-2")
        holder.toggleLikedOnly()
        assertEquals(listOf("pack-2"), holder.uiState.value.filteredItems.map { it.id })
        assertTrue(holder.uiState.value.filteredItems.first().likedByMe)

        holder.markInstalledLocal(items[0])
        assertTrue(holder.uiState.value.availableUpdates.isEmpty())
    }

    @Test
    fun cloudSpaceStateHolderTracksSyncModeInviteCodeAndBackupBanner() {
        val holder = GuanyeCloudSpaceStateHolder()
        assertEquals(CloudSpaceSyncMode.INCREMENTAL_LOCAL_WINS, holder.uiState.value.syncMode)

        holder.selectSyncMode(CloudSpaceSyncMode.MERGE_RESTORE)
        assertEquals(CloudSpaceSyncMode.MERGE_RESTORE, holder.uiState.value.syncMode)

        holder.updateInviteCode("GUANYE-2026")
        assertEquals("GUANYE-2026", holder.uiState.value.inviteCode)

        holder.syncState(
            hubUser = ThemeStoreHubUserUi("reader@example.com", "观页书友"),
            snapshot = CloudSnapshotSummaryUi(hasSnapshot = true, booksCount = 12, notesCount = 45),
            backupBanner = BackgroundBackupBannerUi(isRunning = true, progress = 0.6f, statusText = "上传快照中")
        )
        assertTrue(holder.uiState.value.snapshot.hasSnapshot)
        assertTrue(holder.uiState.value.backupBanner.isRunning)

        holder.markCopiedWorkspaceLink()
        assertFalse(holder.uiState.value.statusBanner.isNullOrBlank())
    }
}
