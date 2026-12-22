package com.novelreader.app.feature.bookshelf

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfPhase2StateTest {

    @Test
    fun bookMediaBadgeLabelMatchesMultimodalFormats() {
        assertNull(bookMediaBadgeLabel(BookEntity(title = "普通小说", sourceTypeRaw = BookSourceType.LOCAL_TXT.rawValue)))
        assertEquals("PDF", bookMediaBadgeLabel(BookEntity(title = "论文", sourceTypeRaw = BookSourceType.LOCAL_PDF.rawValue)))
        assertEquals("漫画", bookMediaBadgeLabel(BookEntity(title = "海贼王", sourceTypeRaw = BookSourceType.LOCAL_CBZ.rawValue)))
        assertEquals("听书", bookMediaBadgeLabel(BookEntity(title = "三体广播剧", sourceTypeRaw = BookSourceType.LOCAL_AUDIO.rawValue)))
        assertEquals("短剧", bookMediaBadgeLabel(BookEntity(title = "短剧", sourceTypeRaw = BookSourceType.LEGADO_VIDEO.rawValue)))
    }

    @Test
    fun radarStateTracksProgressCancelCollapseAndAutoPrecache() {
        val holder = BookshelfRadarStateHolder(initialAutoPrecache = true)
        assertFalse(holder.uiState.value.isVisible)

        holder.startRadar(totalBooks = 5)
        assertTrue(holder.uiState.value.isRunning)
        assertTrue(holder.uiState.value.isVisible)
        assertEquals(5, holder.uiState.value.totalCount)

        holder.updateProgress(
            activeCount = 3,
            succeededCount = 2,
            failedCount = 1,
            cancelledCount = 0,
            newlyUpdatedBookCount = 1
        )
        assertEquals(3, holder.uiState.value.completedCount)
        assertEquals(0.6f, holder.uiState.value.progressFraction, 1e-5f)

        holder.toggleAutoPrecache()
        assertFalse(holder.uiState.value.autoPrecacheLatestChapter)

        holder.toggleCollapsed()
        assertTrue(holder.uiState.value.isCollapsed)

        holder.cancelRadar()
        assertFalse(holder.uiState.value.isRunning)
        assertEquals(0, holder.uiState.value.activeCount)
        assertEquals(2, holder.uiState.value.cancelledCount)

        holder.dismissBanner()
        assertFalse(holder.uiState.value.isVisible)
    }

    @Test
    fun offlineDownloadCenterManagesPauseResumeCancelAndCleanup() {
        val holder = OfflineDownloadCenterStateHolder(
            initialTasks = listOf(
                OfflineDownloadTaskUi("t1", "b1", "诡秘之主", 20, 100, OfflineDownloadTaskStatus.RUNNING),
                OfflineDownloadTaskUi("t2", "b2", "剑来", 50, 50, OfflineDownloadTaskStatus.COMPLETED)
            )
        )
        assertEquals(1, holder.uiState.value.activeTasks.size)
        assertEquals(1, holder.uiState.value.finishedTasks.size)

        holder.pauseTask("t1")
        assertEquals(OfflineDownloadTaskStatus.PAUSED, holder.uiState.value.tasks.first { it.id == "t1" }.status)

        holder.resumeTask("t1")
        assertEquals(OfflineDownloadTaskStatus.RUNNING, holder.uiState.value.tasks.first { it.id == "t1" }.status)

        holder.cancelTask("t1")
        assertEquals(OfflineDownloadTaskStatus.CANCELLED, holder.uiState.value.tasks.first { it.id == "t1" }.status)

        holder.clearFinished()
        assertTrue(holder.uiState.value.tasks.isEmpty())
    }

    @Test
    fun wifiTransferStateRecordsFilesAndStopsCleanly() {
        val holder = WiFiTransferStateHolder()
        holder.setRunning("http://192.168.1.5:8080/?t=abc", "abc")
        assertTrue(holder.uiState.value.isRunning)
        assertEquals("abc", holder.uiState.value.accessToken)

        holder.recordReceivedFile(WiFiReceivedFileUi("f1", "demo.epub", 4096L, "已加入书架"))
        assertEquals(1, holder.uiState.value.receivedFiles.size)

        holder.clearLog()
        assertTrue(holder.uiState.value.receivedFiles.isEmpty())

        holder.setStopped()
        assertFalse(holder.uiState.value.isRunning)
        assertNull(holder.uiState.value.lanUrl)
    }
}
