package com.novelreader.app.feature.settings

import com.novelreader.app.core.model.BookSourceEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase2SettingsStatesTest {

    @Test
    fun bookSourceManagerImportsExportsFiltersTogglesAndDeletes() {
        val holder = BookSourceManagerStateHolder()
        val json = """
            [
              {
                "bookSourceUrl": "https://a.example.com",
                "bookSourceName": "青云书源",
                "bookSourceGroup": "玄幻",
                "enabled": true
              },
              {
                "bookSourceUrl": "https://b.example.com",
                "bookSourceName": "漫游站",
                "bookSourceGroup": "漫画",
                "enabled": true
              }
            ]
        """.trimIndent()

        val result = holder.importFromJson(json)
        assertTrue(result.isSuccess)
        assertEquals(2, holder.uiState.value.sources.size)

        holder.selectGroup("漫画")
        assertEquals(listOf("https://b.example.com"), holder.uiState.value.filteredSources.map { it.sourceURL })

        holder.selectGroup(null)
        holder.updateSearchQuery("青云")
        assertEquals(listOf("https://a.example.com"), holder.uiState.value.filteredSources.map { it.sourceURL })

        holder.toggleEnabled("https://a.example.com")
        assertEquals(1, holder.uiState.value.enabledCount)

        val exported = holder.exportJson(onlyFiltered = false)
        assertTrue(exported.contains("青云书源"))
        assertTrue(exported.contains("漫游站"))

        holder.deleteSource("https://a.example.com")
        assertEquals(1, holder.uiState.value.sources.size)
    }

    @Test
    fun bookSourceDebuggerRecordsTraceStagesCleanly() {
        val src = BookSourceEntity(
            sourceURL = "https://dbg.example.com",
            name = "调试测试源",
            rawJSON = "{}"
        )
        val holder = BookSourceDebuggerStateHolder(src)
        holder.startDebug()
        assertTrue(holder.uiState.value.isRunning)

        holder.recordStep(
            RuleDebugStepUi(
                stage = RuleDebugStage.SEARCH,
                status = RuleDebugStepStatus.SUCCESS,
                durationMs = 120L,
                summary = "命中 3 本书"
            )
        )
        holder.recordStep(
            RuleDebugStepUi(
                stage = RuleDebugStage.BOOK_INFO,
                status = RuleDebugStepStatus.FAILURE,
                durationMs = 45L,
                summary = "解析简介为空"
            )
        )
        holder.finishDebug()
        assertFalse(holder.uiState.value.isRunning)
        assertTrue(holder.uiState.value.summaryMessage!!.contains("1 步通过"))
        assertTrue(holder.uiState.value.summaryMessage!!.contains("1 步失败"))
    }

    @Test
    fun webdavSettingsEnforcesHttpsAndTracksConflictResolution() {
        val holder = WebDAVSettingsStateHolder()
        holder.updateServerUrl("http://insecure.example.com/dav")
        assertFalse(holder.uiState.value.isValidHttpsUrl)
        assertNotNull(holder.uiState.value.validationError)

        holder.updateServerUrl("https://dav.example.com/guanye/")
        assertTrue(holder.uiState.value.isValidHttpsUrl)
        assertNull(holder.uiState.value.validationError)

        holder.setConflicts(
            listOf(
                SyncConflictUiItem(
                    id = "c1",
                    category = "进度",
                    title = "诡秘之主",
                    localSummary = "第 50 章",
                    remoteSummary = "第 58 章"
                )
            )
        )
        assertTrue(holder.uiState.value.showConflictCenter)
        assertEquals(1, holder.uiState.value.unresolvedConflictCount)

        holder.resolveConflict("c1", SyncConflictResolutionChoice.MERGE_NEWEST)
        assertEquals(0, holder.uiState.value.unresolvedConflictCount)
    }

    @Test
    fun customApiAndOpdsStateManagesCatalogsCleanly() {
        val holder = CustomApiAndOpdsStateHolder()
        holder.updateCustomApiBaseUrl("https://api.example.com")
        holder.updateCustomApiToken("secret-token")
        holder.addOpdsCatalog("Calibre", "https://calibre.example.com/opds")
        assertEquals(1, holder.uiState.value.opdsCatalogs.size)

        val id = holder.uiState.value.opdsCatalogs.first().id
        holder.removeOpdsCatalog(id)
        assertTrue(holder.uiState.value.opdsCatalogs.isEmpty())
    }
}
