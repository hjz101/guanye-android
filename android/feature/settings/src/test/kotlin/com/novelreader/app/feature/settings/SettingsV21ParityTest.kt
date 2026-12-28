package com.novelreader.app.feature.settings

import com.novelreader.app.core.theme.ChapterTitleAlignment
import com.novelreader.app.core.theme.ChapterTitleDecoration
import com.novelreader.app.core.theme.CommentBubbleStyle
import com.novelreader.app.core.theme.EyeCareSettingsConfig
import com.novelreader.app.core.theme.GlassMaterialStyle
import com.novelreader.app.core.theme.ReaderPaperTexture
import com.novelreader.app.core.theme.SceneAutomationConfig
import com.novelreader.app.core.theme.SceneScheduleMode
import com.novelreader.app.core.theme.ThemeIconSlot
import com.novelreader.app.core.theme.ThemeListDensity
import com.novelreader.app.core.theme.ThemePack
import com.novelreader.app.core.theme.ThemeTitleFontStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun wave1BentoRoutesAndSearchFindEyeCareAndSceneAutomation() {
        val eyeHits = SettingsSearchCatalog.search("护眼 色温")
        assertTrue(eyeHits.isNotEmpty())
        assertEquals(SettingsSearchTarget.Route(SettingsRoute.EYE_CARE), eyeHits.first().target)

        val sceneHits = SettingsSearchCatalog.search("自动换肤 日出")
        assertTrue(sceneHits.isNotEmpty())
        assertEquals(SettingsSearchTarget.Route(SettingsRoute.SCENE_AUTOMATION), sceneHits.first().target)

        // All 5 Bento Hub routes exist and are distinct
        val hubs = listOf(
            SettingsRoute.HUB_READING_LAYOUT,
            SettingsRoute.HUB_SOURCES,
            SettingsRoute.HUB_AUDIO_COMPANION,
            SettingsRoute.HUB_RULES_CLEANUP,
            SettingsRoute.HUB_CLOUD_STORAGE
        )
        assertEquals(5, hubs.toSet().size)
    }

    @Test
    fun sixThemeStudioSubpageMutationsUpdatePackImmutablyAndPersistInStateHolder() {
        val holder = ThemeStudioStateHolder()
        var pack: ThemePack = holder.uiState.value.activePack

        // 1. Page wallpaper & glass
        pack = ThemeStudioSubpageEditorLogic.updateWallpaper(
            pack = pack,
            blur = 14.0,
            overlayOpacity = 0.55,
            glassStyle = GlassMaterialStyle.FROSTED,
            glassTintOpacity = 0.25
        )
        assertEquals(14.0, pack.chrome.backgroundBlur, 1e-5)
        assertEquals(GlassMaterialStyle.FROSTED, pack.chrome.glassStyle)

        // 2. Card appearance & nine-slice
        pack = ThemeStudioSubpageEditorLogic.updateCard(
            pack = pack,
            cornerRadius = 24.0,
            cardOpacity = 0.85,
            borderWidth = 1.2,
            specularHighlightEnabled = false,
            nineSliceEnabled = true
        )
        assertEquals(24.0, pack.chrome.cardCornerRadius, 1e-5)
        assertFalse(pack.resolvedSurfaceTokens.specularHighlightEnabled)
        assertTrue(pack.chrome.settingsCard.nineSlice?.isEnabled == true)

        // 3. Reader style center
        pack = ThemeStudioSubpageEditorLogic.updateReaderStyle(
            pack = pack,
            texture = ReaderPaperTexture.XUAN_PAPER,
            titleAlignment = ChapterTitleAlignment.CENTER,
            titleDecoration = ChapterTitleDecoration.CINNABAR_STAMP,
            titleSizeDelta = 8.0,
            bubbleStyle = CommentBubbleStyle.CAPSULE,
            godCommentMaxCount = 4,
            chapterTitleCSS = "letter-spacing: 2px;"
        )
        assertEquals(ReaderPaperTexture.XUAN_PAPER, pack.readerPaper.texture)
        assertEquals(ChapterTitleAlignment.CENTER, pack.chapterTitle.alignment)
        assertEquals(4, pack.commentStyle.godCommentMaxCount)

        // 4. 100-slot icon override + reset
        assertEquals(100, ThemeIconSlot.entries.size)
        pack = ThemeStudioSubpageEditorLogic.applyIconSymbolOverride(pack, ThemeIconSlot.TAB_AI_COMPANION, "spark_custom")
        assertEquals("spark_custom", pack.iconOverrides[ThemeIconSlot.TAB_AI_COMPANION.rawValue]?.symbolName)
        pack = ThemeStudioSubpageEditorLogic.resetIconOverride(pack, ThemeIconSlot.TAB_AI_COMPANION)
        assertNull(pack.iconOverrides[ThemeIconSlot.TAB_AI_COMPANION.rawValue])

        // 5. Bookshelf & cover style
        pack = ThemeStudioSubpageEditorLogic.updateBookshelfCover(
            pack = pack,
            titleFontStyle = ThemeTitleFontStyle.BOOK_SERIF,
            listDensity = ThemeListDensity.AIRY,
            forceDefaultCover = true
        )
        assertEquals(ThemeTitleFontStyle.BOOK_SERIF, pack.chrome.titleFontStyle)
        assertTrue(pack.chrome.forceDefaultCover)

        // 6. State holder live update
        holder.updatePack(pack)
        assertEquals(GlassMaterialStyle.FROSTED, holder.uiState.value.activePack.chrome.glassStyle)
        assertEquals(ThemeListDensity.AIRY, holder.uiState.value.activePack.chrome.listDensity)
    }

    @Test
    fun eyeCareAndSceneAutomationConfigsClampAndResolveTargets() {
        val eye = EyeCareSettingsConfig(
            isEnabled = true,
            warmthIntensity = 0.5f,
            blueLightFilterEnabled = true,
            dimOverlayAlpha = 0.2f,
            focusBreakReminderMinutes = 45
        ).normalized()
        assertEquals(0.21f, eye.effectiveWarmthOverlayAlpha, 1e-5f)
        assertEquals(0.2f, eye.effectiveDimOverlayAlpha, 1e-5f)

        val scene = SceneAutomationConfig(
            isEnabled = true,
            mode = SceneScheduleMode.FIXED_SCHEDULE,
            dayStartMinute = 7 * 60,
            nightStartMinute = 19 * 60,
            dayPackId = "day-pack",
            nightPackId = "night-pack"
        ).normalized()
        assertEquals("day-pack", scene.resolveTargetPackId(nowMinute = 12 * 60, isNightSolar = false))
        assertEquals("night-pack", scene.resolveTargetPackId(nowMinute = 21 * 60, isNightSolar = false))
    }
}
