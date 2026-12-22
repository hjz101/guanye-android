package com.novelreader.app.feature.reader

import com.novelreader.app.core.model.CharacterEntity
import com.novelreader.app.core.model.ForeshadowingStatus
import com.novelreader.app.core.model.WorldbuildingCategory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class Phase4ReaderAiAndCodexTest {

    private fun chapters(): List<ReaderChapterItem> = listOf(
        ReaderChapterItem(index = 0, title = "第一章 绯红", content = "周明瑞睁开眼睛，发现自己身处廷根市。"),
        ReaderChapterItem(index = 1, title = "第二章 占卜", content = "克莱恩在灰雾之上召集了奥黛丽与阿尔杰。")
    )

    @Test
    fun `AI companion streams tokens, supports cancellation, and clears history`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val pauseGate = CompletableDeferred<Unit>()

        val controller = ReaderController(
            bookId = "b-ai",
            bookTitle = "诡秘之主",
            chapters = chapters(),
            onStreamAiCompanion = { _, _, chapterIdx, _ ->
                flow {
                    emit(AiCompanionStreamDelta.Reasoning("仅参考第 ${chapterIdx + 1} 章"))
                    emit(AiCompanionStreamDelta.Text("无剧透回顾："))
                    pauseGate.await()
                    emit(AiCompanionStreamDelta.Text("克莱恩初入廷根。"))
                    emit(AiCompanionStreamDelta.Completed)
                }
            },
            dispatcher = dispatcher,
            externalScope = TestScope(dispatcher)
        )

        controller.sendAiCompanionPrompt("无剧透回顾")
        testScheduler.runCurrent()
        assertTrue(controller.state.value.isAiStreaming)
        assertEquals(2, controller.state.value.aiMessages.size)
        assertEquals("无剧透回顾：", controller.state.value.aiMessages.last().content)

        // Cancel mid-stream
        controller.cancelAiCompanionStream()
        assertFalse(controller.state.value.isAiStreaming)
        assertFalse(controller.state.value.aiMessages.last().isStreaming)

        // Stream again to completion
        pauseGate.complete(Unit)
        controller.sendAiCompanionPrompt("解析本段")
        advanceUntilIdle()
        assertFalse(controller.state.value.isAiStreaming)
        assertEquals("无剧透回顾：克莱恩初入廷根。", controller.state.value.aiMessages.last().content)

        controller.clearAiCompanionMessages()
        assertTrue(controller.state.value.aiMessages.isEmpty())
    }

    @Test
    fun `CharacterGraphLayout positions nodes inside normalized canvas and infers relationship edges`() {
        val chars = listOf(
            CharacterEntity(id = "c1", bookId = "b1", name = "克莱恩", role = "愚者", relationshipNotes = "与奥黛丽、阿尔杰结成塔罗会"),
            CharacterEntity(id = "c2", bookId = "b1", name = "奥黛丽", role = "正义", relationshipNotes = "崇敬愚者"),
            CharacterEntity(id = "c3", bookId = "b1", name = "阿尔杰", role = "倒吊人", relationshipNotes = "风暴教会成员")
        )
        val (nodes, edges) = CharacterGraphLayout.computeLayout(chars)
        assertEquals(3, nodes.size)
        assertEquals(0.5f, nodes[0].xRatio, 0.001f)
        assertEquals(0.5f, nodes[0].yRatio, 0.001f)
        nodes.forEach { n ->
            assertTrue(n.xRatio in 0.1f..0.9f)
            assertTrue(n.yRatio in 0.1f..0.9f)
        }
        assertEquals(2, edges.size)
        assertTrue(edges.any { it.fromId == "c1" && it.toId == "c2" })
        assertTrue(edges.any { it.fromId == "c1" && it.toId == "c3" })
    }

    @Test
    fun `Foreshadowing tracker and Worldbuilding codex manage CRUD, resolution, and categories`() {
        val controller = ReaderController(
            bookId = "b-codex",
            bookTitle = "诡秘之主",
            chapters = chapters()
        )

        val clue = controller.addForeshadowing("安提哥努斯笔记", "笔记下落不明")!!
        assertEquals(ForeshadowingStatus.OPEN, clue.status)
        assertEquals(0, clue.plantedChapterIndex)

        controller.jumpToChapter(1)
        controller.resolveForeshadowing(clue.id, "在第二章发现线索")
        val resolved = controller.state.value.foreshadowings.single()
        assertEquals(ForeshadowingStatus.RESOLVED, resolved.status)
        assertEquals(1, resolved.resolvedChapterIndex)

        val realm = controller.addWorldbuildingEntry(WorldbuildingCategory.REALM, "序列9 占卜家", "擅长占卜与灵视")!!
        val faction = controller.addWorldbuildingEntry(WorldbuildingCategory.FACTION, "塔罗会", "灰雾之上的隐秘组织")!!
        assertEquals(2, controller.state.value.worldbuildingEntries.size)
        assertEquals(WorldbuildingCategory.REALM, realm.category)
        assertEquals(WorldbuildingCategory.FACTION, faction.category)

        controller.deleteWorldbuildingEntry(realm.id)
        assertEquals(1, controller.state.value.worldbuildingEntries.size)
        controller.close()
    }
}
