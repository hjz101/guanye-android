package com.novelreader.app.feature.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverV21ParityTest {

    @Test
    fun useHtmlParserExtractsClickableButtonsAndCleansIntro() {
        val raw = """
            <usehtml>
            第一行简介&amp;设定<br/>第二行剧情&nbsp;展开<br>收藏
            <button>加入收藏@onclick:source.addFav('123')</button>
            <button>查看书评@onclick:openComments('123')</button>
            </usehtml>
        """.trimIndent()

        assertTrue(BookDetailUseHtmlParser.isUseHtml(raw))
        val parsed = BookDetailUseHtmlParser.parse(raw)
        assertTrue(parsed.isUseHtml)
        assertEquals("第一行简介&设定\n第二行剧情 展开", parsed.bodyText)
        assertEquals(2, parsed.buttons.size)
        assertEquals("加入收藏", parsed.buttons[0].title)
        assertEquals("source.addFav('123')", parsed.buttons[0].script)
        assertEquals("查看书评", parsed.buttons[1].title)
        assertEquals("openComments('123')", parsed.buttons[1].script)
    }

    @Test
    fun aiCompanionHubFiltersArchivesAndEnforcesSpoilerSafeMindMapCap() {
        val holder = AiCompanionHubStateHolder()
        holder.syncData(
            todayReadingMinutes = 35,
            weeklyMinutes = 240,
            weeklyActiveDays = 5,
            dailyEcho = null,
            catchupBriefs = listOf(
                ButlerCatchupBriefUi("b1", "诡秘之主", "新更 3 章", "上情：克莱恩晋升魔术师")
            ),
            archivedBooks = listOf(
                ArchivedBookAiCardUi("b1", "诡秘之主", "爱潜水的乌贼", characterCount = 12, clueCount = 4, currentChapterIndex = 20),
                ArchivedBookAiCardUi("b2", "剑来", "烽火戏诸侯", characterCount = 8, clueCount = 3, currentChapterIndex = 10)
            ),
            unarchivedBookCount = 2,
            mindMapNodes = listOf(
                PlotMindMapNodeUi("n1", "b1", "廷根市开篇", "周明瑞穿越", chapterIndex = 1, chapterRangeLabel = "第1-10章"),
                PlotMindMapNodeUi("n2", "b1", "小丑魔药", "加入值夜者", chapterIndex = 20, chapterRangeLabel = "第11-20章"),
                PlotMindMapNodeUi("n3", "b1", "贝克兰德篇", "后续剧透", chapterIndex = 210, chapterRangeLabel = "第210章")
            ),
            brainHits = listOf(
                GlobalKnowledgeBrainHitUi("h1", "b1", "诡秘之主", "第1章", "灰雾之上", "词典", 4.2),
                GlobalKnowledgeBrainHitUi("h2", "b2", "剑来", "第5章", "骊珠洞天", "笔记", 3.1)
            )
        )

        assertEquals(27, holder.uiState.value.totalArchiveItems)
        holder.updateSearchQuery("乌贼")
        assertEquals(listOf("b1"), holder.uiState.value.filteredArchivedBooks.map { it.bookId })

        holder.openPlotMindMap("b1", spoilerChapterCap = 20)
        assertEquals(AiHubOverlayRoute.PLOT_MIND_MAP, holder.uiState.value.activeOverlay)
        assertEquals(listOf("n1", "n2"), holder.uiState.value.visibleMindMapNodes.map { it.id })

        holder.updateMindMapSpoilerCap(220)
        assertEquals(3, holder.uiState.value.visibleMindMapNodes.size)

        holder.openKnowledgeBrain()
        holder.selectBrainCategory("词典")
        assertEquals(listOf("h1"), holder.uiState.value.filteredBrainHits.map { it.id })

        holder.closeOverlay()
        assertEquals(AiHubOverlayRoute.ROOT, holder.uiState.value.activeOverlay)
    }

    @Test
    fun booklistPlazaSortsFiltersLikesAndRecordsImports() {
        val holder = BooklistPlazaStateHolder(
            initialBooklists = listOf(
                CommunityBooklistUi(
                    id = "l1",
                    title = "仙侠必看神作",
                    authorName = "青衫",
                    books = listOf(CommunityBooklistBookUi("凡人修仙传")),
                    likesCount = 12,
                    importsCount = 30,
                    updatedAtEpochMs = 1000L
                ),
                CommunityBooklistUi(
                    id = "l2",
                    title = "硬核科幻书单",
                    authorName = "星尘",
                    books = listOf(CommunityBooklistBookUi("三体")),
                    likesCount = 48,
                    importsCount = 10,
                    updatedAtEpochMs = 2000L
                )
            )
        )

        assertEquals(listOf("l2", "l1"), holder.uiState.value.displayedBooklists.map { it.id })
        holder.selectSort(BooklistPlazaSort.IMPORTS)
        assertEquals(listOf("l1", "l2"), holder.uiState.value.displayedBooklists.map { it.id })

        holder.updateQuery("三体")
        assertEquals(listOf("l2"), holder.uiState.value.displayedBooklists.map { it.id })

        holder.updateQuery("")
        holder.toggleLikeLocal("l1")
        assertTrue(holder.uiState.value.booklists.first { it.id == "l1" }.likedByMe)
        assertEquals(13, holder.uiState.value.booklists.first { it.id == "l1" }.likesCount)

        holder.toggleLikeLocal("l1")
        assertFalse(holder.uiState.value.booklists.first { it.id == "l1" }.likedByMe)
        assertEquals(12, holder.uiState.value.booklists.first { it.id == "l1" }.likesCount)

        holder.recordImportLocal("l2")
        assertEquals(11, holder.uiState.value.booklists.first { it.id == "l2" }.importsCount)
    }
}
