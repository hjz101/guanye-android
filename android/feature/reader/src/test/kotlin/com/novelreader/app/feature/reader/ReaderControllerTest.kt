package com.novelreader.app.feature.reader

import com.novelreader.app.core.model.ChapterCommentsBundle
import com.novelreader.app.core.model.CommentAnchor
import com.novelreader.app.core.model.CommentAnchorKind
import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.model.HighlightRuleEntity
import com.novelreader.app.core.model.HighlightRuleStyle
import com.novelreader.app.core.model.ReplaceRuleEntity
import com.novelreader.app.core.model.VocabularyEntity
import com.novelreader.app.core.reader.PageTurnMode
import com.novelreader.app.core.reader.ReaderTextAlignment
import com.novelreader.app.core.reader.ReaderTheme
import com.novelreader.app.core.reader.TapZonePreset
import com.novelreader.app.core.theme.ReaderMarginLayoutMode
import com.novelreader.app.core.theme.ReaderMarginSlot
import com.novelreader.app.core.theme.ReaderPaperTexture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderControllerTest {

    private fun sampleChapters(): List<ReaderChapterItem> {
        val para = "灰雾之上是一座古老巍峨的宫殿，青铜长桌两侧摆放着二十二张高背椅，斑驳的石柱高耸入云。"
        val ch0Body = "第一章 绯红\n" + (1..26).joinToString("\n") { "第${it}段：$para" }
        val ch1Body = "第二章 占卜\n" + (1..12).joinToString("\n") { "第二章第${it}段：$para" }
        return listOf(
            ReaderChapterItem(index = 0, title = "第一章 绯红", content = ch0Body),
            ReaderChapterItem(index = 1, title = "第二章 占卜", content = ch1Body)
        )
    }

    private fun onlineEmptyChapters(count: Int): List<ReaderChapterItem> =
        (0 until count).map { idx ->
            ReaderChapterItem(
                index = idx,
                title = "第${idx + 1}章 篇章${idx + 1}",
                content = "",
                isCached = false,
                url = "https://example.test/ch/$idx"
            )
        }

    @Test
    fun `charOffset is preserved across font size and viewport orientation changes`() {
        val controller = ReaderController(
            bookId = "b1",
            bookTitle = "诡秘之主",
            chapters = sampleChapters()
        )
        assertTrue(controller.state.value.pages.size >= 3)
        controller.nextPage()
        controller.nextPage()
        val anchorOffset = controller.state.value.currentCharOffset
        assertTrue(anchorOffset > 0)

        controller.adjustFontSize(+6f)
        val afterFont = controller.state.value
        val activeSlice = afterFont.currentPageSlice!!
        assertEquals(anchorOffset, afterFont.currentCharOffset)
        assertTrue(anchorOffset in activeSlice.startOffset until activeSlice.endOffset)

        controller.updateViewport(widthDp = 844f, heightDp = 390f)
        val afterRotate = controller.state.value
        val rotatedSlice = afterRotate.currentPageSlice!!
        assertTrue(afterRotate.currentCharOffset in rotatedSlice.startOffset until rotatedSlice.endOffset)
        controller.close()
    }

    @Test
    fun `tap zone dispatches center to HUD, right to nextPage, and left to previousPage`() {
        val controller = ReaderController(
            bookId = "b1",
            bookTitle = "诡秘之主",
            chapters = sampleChapters(),
            initialTapZoneConfig = TapZonePreset.CLASSIC.configuration
        )
        assertFalse(controller.state.value.isHudVisible)

        controller.handleTap(xPx = 195f, yPx = 400f, widthPx = 390f, heightPx = 800f)
        assertTrue(controller.state.value.isHudVisible)

        controller.handleTap(xPx = 340f, yPx = 400f, widthPx = 390f, heightPx = 800f)
        assertEquals(1, controller.state.value.currentPageIndex)
        assertFalse(controller.state.value.isHudVisible)

        controller.handleTap(xPx = 40f, yPx = 400f, widthPx = 390f, heightPx = 800f)
        assertEquals(0, controller.state.value.currentPageIndex)
        controller.close()
    }

    @Test
    fun `volume keys navigate pages and cross chapter boundaries while marking finished chapter`() {
        val finished = mutableListOf<Int>()
        val controller = ReaderController(
            bookId = "b1",
            bookTitle = "诡秘之主",
            chapters = sampleChapters(),
            onChapterFinished = { finished.add(it) }
        )

        val ch0Pages = controller.state.value.pages.size
        repeat(ch0Pages) {
            assertTrue(controller.onVolumeKey(isVolumeUp = false))
        }
        assertEquals(1, controller.state.value.currentChapterIndex)
        assertEquals(0, controller.state.value.currentPageIndex)
        assertEquals(listOf(0), finished)

        assertTrue(controller.onVolumeKey(isVolumeUp = true))
        assertEquals(0, controller.state.value.currentChapterIndex)
        assertEquals(ch0Pages - 1, controller.state.value.currentPageIndex)
        controller.close()
    }

    @Test
    fun `bookmarks, day-night toggle, page-turn modes, and scroll bottom read marker work`() {
        val finished = mutableListOf<Int>()
        val controller = ReaderController(
            bookId = "b1",
            bookTitle = "诡秘之主",
            chapters = sampleChapters(),
            onChapterFinished = { finished.add(it) }
        )

        controller.nextPage()
        assertFalse(controller.state.value.isCurrentPositionBookmarked)
        controller.toggleBookmark()
        assertTrue(controller.state.value.isCurrentPositionBookmarked)
        assertEquals(1, controller.state.value.bookmarks.size)

        val savedBookmark = controller.state.value.bookmarks.first()
        controller.jumpToChapter(1)
        assertEquals(1, controller.state.value.currentChapterIndex)
        controller.jumpToBookmark(savedBookmark)
        assertEquals(0, controller.state.value.currentChapterIndex)
        assertEquals(savedBookmark.charOffset, controller.state.value.currentCharOffset)

        controller.toggleDayNightTheme()
        assertEquals(ReaderTheme.DARK, controller.state.value.typography.theme)
        controller.toggleDayNightTheme()
        assertEquals(ReaderTheme.PAPER, controller.state.value.typography.theme)

        controller.setPageTurnMode(PageTurnMode.INK_SPREAD)
        assertEquals(PageTurnMode.INK_SPREAD, controller.state.value.pageTurnMode)

        controller.setPageTurnMode(PageTurnMode.SCROLL)
        controller.onScrollChapterReachedBottom(1)
        assertEquals(listOf(1), finished)
        controller.close()
    }

    // MARK: - Phase 2 Online Loading, Preload, Stale Guard, Failover, Rules & Source Switch Tests

    @Test
    fun `async online chapter loader fetches current chapter and preloads clamped 1 to 5 window`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val requestedIndices = mutableListOf<Int>()
        val cachedCallbacks = mutableListOf<Int>()

        val controller = ReaderController(
            bookId = "online-1",
            bookTitle = "宿命之环",
            chapters = onlineEmptyChapters(10),
            chapterPreloadCount = 99, // must clamp to 5
            chapterContentLoader = { meta ->
                requestedIndices.add(meta.index)
                Result.success("正文内容第${meta.index + 1}章。")
            },
            onChapterContentCached = { idx, _ -> cachedCallbacks.add(idx) },
            dispatcher = dispatcher,
            externalScope = TestScope(dispatcher)
        )

        assertEquals(5, controller.state.value.chapterPreloadCount)
        assertEquals(ChapterLoadStatus.Loading, controller.state.value.chapterLoadStatus)

        advanceUntilIdle()

        assertEquals(ChapterLoadStatus.Idle, controller.state.value.chapterLoadStatus)
        assertEquals("正文内容第1章。", controller.state.value.currentChapterText)
        // Chapter 0 loaded + chapters 1..5 preloaded (window clamped to 5)
        assertEquals(listOf(0, 1, 2, 3, 4, 5), requestedIndices)
        assertTrue(controller.isChapterCachedInMemory(5))
        assertFalse(controller.isChapterCachedInMemory(6))
        assertEquals(listOf(0, 1, 2, 3, 4, 5), cachedCallbacks)
    }

    @Test
    fun `stale async load completion is discarded when user jumps rapidly to another chapter`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val ch0Gate = CompletableDeferred<Result<String>>()
        val ch3Gate = CompletableDeferred<Result<String>>()

        val controller = ReaderController(
            bookId = "online-2",
            bookTitle = "快速切章测试",
            chapters = onlineEmptyChapters(5),
            chapterPreloadCount = 1,
            chapterContentLoader = { meta ->
                when (meta.index) {
                    0 -> ch0Gate.await()
                    3 -> ch3Gate.await()
                    else -> Result.success("章节${meta.index}")
                }
            },
            dispatcher = dispatcher,
            externalScope = TestScope(dispatcher)
        )

        // User jumps to chapter 3 before chapter 0 finishes
        controller.jumpToChapter(3)
        assertEquals(3, controller.state.value.currentChapterIndex)

        // Complete chapter 3 first, then let stale chapter 0 complete afterwards
        ch3Gate.complete(Result.success("第三章真实正文"))
        advanceUntilIdle()
        assertEquals(3, controller.state.value.currentChapterIndex)
        assertEquals("第三章真实正文", controller.state.value.currentChapterText)

        ch0Gate.complete(Result.success("迟到的第零章正文"))
        advanceUntilIdle()
        // Current chapter and text must NOT be clobbered by stale completion
        assertEquals(3, controller.state.value.currentChapterIndex)
        assertEquals("第三章真实正文", controller.state.value.currentChapterText)
    }

    @Test
    fun `chapter load error supports retry and silent failover with banner notification`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var attempts = 0

        // Part A: Error + Retry succeeds on second attempt
        val retryController = ReaderController(
            bookId = "online-err",
            bookTitle = "重试测试",
            chapters = onlineEmptyChapters(2),
            chapterPreloadCount = 1,
            chapterContentLoader = { meta ->
                if (meta.index == 0) {
                    attempts++
                    if (attempts == 1) Result.failure(IllegalStateException("网络超时"))
                    else Result.success("重试成功正文")
                } else {
                    Result.success("第二章正文")
                }
            },
            dispatcher = dispatcher,
            externalScope = TestScope(dispatcher)
        )

        advanceUntilIdle()
        assertTrue(retryController.state.value.chapterLoadStatus is ChapterLoadStatus.Error)
        assertEquals("网络超时", (retryController.state.value.chapterLoadStatus as ChapterLoadStatus.Error).message)

        retryController.retryCurrentChapterLoad()
        advanceUntilIdle()
        assertEquals(ChapterLoadStatus.Idle, retryController.state.value.chapterLoadStatus)
        assertEquals("重试成功正文", retryController.state.value.currentChapterText)

        // Part B: Primary fails -> silent failover recovers with alternate source + banner
        val failoverController = ReaderController(
            bookId = "online-failover",
            bookTitle = "静默换源测试",
            chapters = onlineEmptyChapters(2),
            chapterPreloadCount = 1,
            chapterContentLoader = { Result.failure(RuntimeException("源站 503")) },
            onChapterLoadFailedFallback = { Result.success("备用书源B" to "备用书源正文内容") },
            dispatcher = dispatcher,
            externalScope = TestScope(dispatcher)
        )

        advanceUntilIdle()
        assertEquals(ChapterLoadStatus.Idle, failoverController.state.value.chapterLoadStatus)
        assertEquals("备用书源正文内容", failoverController.state.value.currentChapterText)
        assertEquals("备用书源B", failoverController.state.value.activeSourceName)
        assertTrue(failoverController.state.value.statusBannerMessage.orEmpty().contains("备用书源B"))
    }

    @Test
    fun `live replace and highlight rule toggles re-paginate while preserving charOffset`() {
        val rawBody = (1..20).joinToString("\n") { "第${it}段：[广告]克莱恩在灰雾之上凝视着绯红星辰。" }
        val replaceRule = ReplaceRuleEntity(
            id = "rep-1",
            name = "去广告",
            pattern = "\\[广告\\]",
            replacement = "",
            isRegex = true,
            isEnabled = false
        )
        val highlightRule = HighlightRuleEntity(
            id = "hl-1",
            name = "主角高亮",
            pattern = "克莱恩",
            isRegex = false,
            styleRaw = HighlightRuleStyle.LIQUID_GLASS_PILL.rawValue,
            isEnabled = false
        )

        val controller = ReaderController(
            bookId = "rules-1",
            bookTitle = "诡秘之主",
            chapters = listOf(ReaderChapterItem(index = 0, title = "第一章", content = rawBody)),
            initialReplaceRuleEntities = listOf(replaceRule),
            initialHighlightRuleEntities = listOf(highlightRule)
        )

        controller.nextPage()
        val beforeOffset = controller.state.value.currentCharOffset
        assertTrue(controller.state.value.currentChapterText.contains("[广告]"))
        assertTrue(controller.state.value.activeHighlightSpans.isEmpty())

        // Enable replace rule live -> text purified & charOffset stays inside active slice
        controller.toggleReplaceRule("rep-1")
        assertFalse(controller.state.value.currentChapterText.contains("[广告]"))
        val sliceAfterReplace = controller.state.value.currentPageSlice!!
        assertTrue(controller.state.value.currentCharOffset in sliceAfterReplace.startOffset until sliceAfterReplace.endOffset)
        assertTrue(beforeOffset > 0)

        // Enable highlight rule live -> spans populated without losing reading position
        controller.toggleHighlightRule("hl-1")
        assertEquals(20, controller.state.value.activeHighlightSpans.size)
        val sliceAfterHighlight = controller.state.value.currentPageSlice!!
        assertTrue(controller.state.value.currentCharOffset in sliceAfterHighlight.startOffset until sliceAfterHighlight.endOffset)
        controller.close()
    }

    @Test
    fun `source switch matches chapter by title and preserves charOffset`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val newSourceChapters = listOf(
            ReaderChapterItem(index = 0, title = "上架感言", content = "感言正文"),
            ReaderChapterItem(index = 1, title = "第一章 绯红", content = "第一章新源正文"),
            ReaderChapterItem(index = 2, title = "第二章：占卜", content = "第二章新源正文，这是一段足够长的正文内容用于保留字符偏移量定位。")
        )

        val controller = ReaderController(
            bookId = "switch-1",
            bookTitle = "诡秘之主",
            chapters = sampleChapters(),
            initialChapterIndex = 1,
            initialCharOffset = 18,
            initialSourceName = "书源A",
            initialAlternateSources = listOf(
                AlternateSourceOption(sourceId = "sA", sourceName = "书源A", isCurrent = true),
                AlternateSourceOption(sourceId = "sB", sourceName = "书源B", latestChapter = "第二章：占卜")
            ),
            onSwitchSource = { Result.success(newSourceChapters) },
            dispatcher = dispatcher,
            externalScope = TestScope(dispatcher)
        )

        controller.switchSource(AlternateSourceOption(sourceId = "sB", sourceName = "书源B"))
        advanceUntilIdle()

        // Matched "第二章 占卜" -> index 2 ("第二章：占卜") in new source, preserving charOffset = 18
        assertEquals(2, controller.state.value.currentChapterIndex)
        assertEquals("第二章：占卜", controller.state.value.currentChapterTitle)
        assertEquals(18, controller.state.value.currentCharOffset)
        assertEquals("书源B", controller.state.value.activeSourceName)
        assertTrue(controller.state.value.alternateSources.first { it.sourceId == "sB" }.isCurrent)
    }

    @Test
    fun `Phase 3 comments, notes, in-book search, inline correction, bilingual translation, and vocabulary work`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val savedVocab = mutableListOf<VocabularyEntity>()
        val removedGodIds = mutableListOf<String>()

        val bundle = ChapterCommentsBundle(
            anchors = listOf(
                CommentAnchor(id = "g1", paragraphIndex = 0, kind = CommentAnchorKind.GOD_COMMENT, count = 50, previewText = "神评一"),
                CommentAnchor(id = "g2", paragraphIndex = 0, kind = CommentAnchorKind.GOD_COMMENT, count = 40, previewText = "神评二"),
                CommentAnchor(id = "ch", paragraphIndex = -1, kind = CommentAnchorKind.CHAPTER, count = 100, previewText = "本章讨论热评")
            )
        )

        val controller = ReaderController(
            bookId = "p3-book",
            bookTitle = "诡秘之主",
            chapters = sampleChapters(),
            initialCommentsByChapter = mapOf(0 to bundle),
            onRemoveGodComment = { _, id -> removedGodIds.add(id) },
            onSaveVocabulary = { savedVocab.add(it) },
            onTranslateChapter = { _, _ -> Result.success(listOf(BilingualPair("原文", "Translated"))) },
            dispatcher = dispatcher,
            externalScope = TestScope(dispatcher)
        )

        // God comment removal
        assertEquals(3, controller.state.value.chapterComments.anchors.size)
        controller.removeGodComment("g1")
        assertEquals(listOf("g1"), removedGodIds)
        assertEquals(2, controller.state.value.chapterComments.anchors.size)

        // Annotations / Notes
        val addedNote = controller.addNote("精彩段落", highlightColorHex = HighlightInkColor.CELADON.hex)
        assertEquals(1, controller.state.value.notes.size)
        controller.deleteNote(addedNote!!.id)
        assertTrue(controller.state.value.notes.isEmpty())

        // In-book search + jump directly to hit
        controller.searchInBook("第二章第5段")
        assertEquals(1, controller.state.value.inBookSearchHits.size)
        val hit = controller.state.value.inBookSearchHits.first()
        assertEquals(1, hit.chapterIndex)
        controller.jumpToSearchHit(hit)
        assertEquals(1, controller.state.value.currentChapterIndex)
        assertEquals(hit.charOffset, controller.state.value.currentCharOffset)

        // Inline correction creates scoped rule and purifies prose immediately
        val rule = controller.applyInlineCorrection("斑驳", "古朴")
        assertEquals("诡秘之主", rule!!.scope)
        assertTrue(controller.state.value.currentChapterText.contains("古朴"))
        assertFalse(controller.state.value.currentChapterText.contains("斑驳"))

        // Bilingual translation
        controller.openSheet(ReaderSheetMode.BILINGUAL_TRANSLATION)
        advanceUntilIdle()
        assertEquals(1, controller.state.value.bilingualPairs.size)
        assertEquals("Translated", controller.state.value.bilingualPairs.first().translated)

        // Vocabulary quick-add
        val vocab = controller.addVocabularyEntry("arcane", "神秘的", phonetic = "/ɑːrˈkeɪn/")
        assertEquals("arcane", vocab!!.word)
        assertEquals(1, savedVocab.size)
    }

    @Test
    fun `jumpToPage moves within chapter and updates charOffset`() {
        val reportedPositions = mutableListOf<Pair<Int, Int>>()
        val controller = ReaderController(
            bookId = "page-slider-1",
            bookTitle = "诡秘之主",
            chapters = sampleChapters(),
            onPositionChanged = { ch, off -> reportedPositions.add(ch to off) }
        )

        val totalPages = controller.state.value.totalPagesInChapter
        assertTrue(totalPages >= 3)

        controller.jumpToPage(2)
        assertEquals(2, controller.state.value.currentPageIndex)
        assertEquals(controller.state.value.pages[2].startOffset, controller.state.value.currentCharOffset)
        assertEquals(0 to controller.state.value.pages[2].startOffset, reportedPositions.last())

        // Out-of-bounds index is ignored safely
        controller.jumpToPage(999)
        assertEquals(2, controller.state.value.currentPageIndex)
        controller.close()
    }

    @Test
    fun `openSheet auto-hides HUD and dismisses paragraph dock, and paragraph highlight toggles cleanly`() {
        val savedNotes = mutableListOf<String>()
        val controller = ReaderController(
            bookId = "ux-parity-1",
            bookTitle = "诡秘之主",
            chapters = sampleChapters(),
            onSaveNote = { savedNotes.add(it.highlightColorHex) }
        )

        // Open HUD first, then open TOC sheet -> HUD must auto-hide while sheet stays active
        controller.setHudVisible(true)
        assertTrue(controller.state.value.isHudVisible)
        controller.openSheet(ReaderSheetMode.TOC)
        assertFalse(controller.state.value.isHudVisible)
        assertEquals(ReaderSheetMode.TOC, controller.state.value.activeSheet)

        // Closing sheet leaves HUD hidden
        controller.closeSheet()
        assertEquals(ReaderSheetMode.NONE, controller.state.value.activeSheet)
        assertFalse(controller.state.value.isHudVisible)

        // Long-press paragraph selection extracts prose excerpt & opens paragraph dock
        val excerpt = controller.extractFocusedParagraphExcerpt()
        assertTrue(excerpt.isNotBlank())
        controller.selectParagraph(excerpt)
        assertEquals(excerpt, controller.state.value.selectedParagraphExcerpt)
        assertFalse(controller.state.value.isHudVisible)

        // Apply highlight color, then toggle same color off
        controller.toggleParagraphHighlight(HighlightInkColor.CINNABAR)
        assertEquals(HighlightInkColor.CINNABAR.hex, controller.state.value.selectedParagraphHighlightHex)
        assertEquals(listOf(HighlightInkColor.CINNABAR.hex), savedNotes)

        controller.toggleParagraphHighlight(HighlightInkColor.CINNABAR)
        assertEquals(null, controller.state.value.selectedParagraphHighlightHex)

        // Opening a sheet from paragraph dock auto-dismisses paragraph dock and keeps HUD hidden
        controller.openSheet(ReaderSheetMode.NOTES)
        assertEquals(null, controller.state.value.selectedParagraphExcerpt)
        assertEquals(ReaderSheetMode.NOTES, controller.state.value.activeSheet)
        assertFalse(controller.state.value.isHudVisible)

        // Dismiss paragraph dock directly
        controller.closeSheet()
        controller.selectParagraph(excerpt)
        controller.dismissParagraphDock()
        assertEquals(null, controller.state.value.selectedParagraphExcerpt)
        controller.close()
    }

    @Test
    fun `v0321 jumpHistoryStack records non-sequential jumps, returns to origin, and swipeUpToExit toggles`() {
        val fiveChapters = (0..4).map { idx ->
            ReaderChapterItem(
                index = idx,
                title = "第${idx + 1}章 篇章${idx + 1}",
                content = (1..10).joinToString("\n") { "第${idx + 1}章第${it}段：灰雾之上星辰静谧闪烁，古老的青铜长桌巍然矗立。" }
            )
        }
        val controller = ReaderController(
            bookId = "v21-jump-1",
            bookTitle = "诡秘之主",
            chapters = fiveChapters
        )

        controller.nextPage()
        val originalOffset = controller.state.value.currentCharOffset
        assertEquals(0, controller.state.value.currentChapterIndex)

        // Sequential adjacent jump (0 -> 1) does NOT clutter jump-back history
        controller.jumpToChapter(1)
        assertEquals(0, controller.state.value.jumpHistoryDepth)

        // Non-sequential jump (1 -> 4) records origin on stack
        controller.jumpToChapter(4)
        assertEquals(4, controller.state.value.currentChapterIndex)
        assertEquals(1, controller.state.value.jumpHistoryDepth)
        assertEquals(1, controller.state.value.jumpHistoryOrigin?.chapterIndex)

        // Jump back pops history and restores chapter 1
        assertTrue(controller.jumpBackToPreviousOrigin())
        assertEquals(1, controller.state.value.currentChapterIndex)
        assertEquals(0, controller.state.value.jumpHistoryDepth)

        // Swipe-up-to-exit toggle & fingerprint source alignment
        assertFalse(controller.state.value.swipeUpToExitEnabled)
        controller.setSwipeUpToExitEnabled(true)
        assertTrue(controller.state.value.swipeUpToExitEnabled)

        val aligned = controller.alignOffsetInNewSourceText("【新源】\n" + fiveChapters[1].content)
        assertTrue(aligned >= 0 && originalOffset >= 0)
        controller.close()
    }

    @Test
    fun `Wave 1 3-tab typography, refreshChapter, split companion, eyeCare, and TextSelectionFloatingDock work`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var ch0Loads = 0
        val controller = ReaderController(
            bookId = "wave1-1",
            bookTitle = "诡秘之主",
            chapters = onlineEmptyChapters(2),
            chapterContentLoader = { meta ->
                if (meta.index == 0) ch0Loads++
                Result.success("第${meta.index + 1}章正文第${ch0Loads}次加载：克莱恩望向灰雾之上，青铜长桌巍峨静立。")
            },
            dispatcher = dispatcher,
            externalScope = TestScope(dispatcher)
        )
        advanceUntilIdle()
        assertEquals(1, ch0Loads)
        assertTrue(controller.state.value.currentChapterText.contains("第1次加载"))

        // Refresh chapter evicts cache and reloads chapter 0
        controller.refreshCurrentChapter()
        advanceUntilIdle()
        assertEquals(2, ch0Loads)
        assertTrue(controller.state.value.currentChapterText.contains("第2次加载"))

        // 3-tab typography updates: alignment, margins, CJK kerning, paper texture, header/footer slots
        controller.updateTypography {
            it.copy(
                paragraphSpacing = 18f,
                letterSpacing = 1.5f,
                leftMargin = 28f,
                rightMargin = 28f,
                textAlignment = ReaderTextAlignment.CENTER,
                cjkEditorialKerningEnabled = false,
                paperTexture = ReaderPaperTexture.XUAN_PAPER
            )
        }
        controller.updateHeaderFooter {
            it.copy(
                headerLeft = ReaderMarginSlot.BOOK_TITLE,
                footerRight = ReaderMarginSlot.PAGE_NUMBER,
                layoutMode = ReaderMarginLayoutMode.FREE_CANVAS
            )
        }
        assertEquals(ReaderTextAlignment.CENTER, controller.state.value.typography.textAlignment)
        assertEquals(ReaderPaperTexture.XUAN_PAPER, controller.state.value.typography.paperTexture)
        assertEquals(ReaderMarginLayoutMode.FREE_CANVAS, controller.state.value.typography.headerFooterStyle.layoutMode)
        assertTrue(controller.state.value.estimatedMinutesRemainingInChapter >= 1)

        // Split companion toggle hides HUD & opens pane
        controller.setHudVisible(true)
        controller.toggleSplitCompanion()
        assertTrue(controller.state.value.isSplitCompanionOpen)
        assertFalse(controller.state.value.isHudVisible)

        // Eye-care & volume key turn toggle
        controller.setEyeCare(enabled = true, warmth = 0.6f, dimAlpha = 0.2f)
        assertTrue(controller.state.value.eyeCareEnabled)
        assertEquals(0.6f, controller.state.value.eyeCareWarmth, 0.001f)
        controller.setVolumeKeyTurnEnabled(false)
        assertFalse(controller.onVolumeKey(isVolumeUp = false))

        // Double-tap TextSelectionFloatingDock + quick highlight rule
        controller.selectWordForDock("克莱恩")
        assertEquals("克莱恩", controller.state.value.selectedWordText)
        val rule = controller.addQuickHighlightRule("克莱恩")
        assertEquals("克莱恩", rule!!.pattern)
        assertEquals(null, controller.state.value.selectedWordText)
        assertTrue(controller.state.value.activeHighlightSpans.isNotEmpty())

        // QuoteCard & EPUB Illustrations sheets open cleanly
        controller.setChapterIllustrations(listOf("https://example.test/ch1_fig1.png"))
        assertEquals(1, controller.state.value.chapterIllustrations.size)
        controller.openSheet(ReaderSheetMode.QUOTE_CARD)
        assertEquals(ReaderSheetMode.QUOTE_CARD, controller.state.value.activeSheet)
        controller.openSheet(ReaderSheetMode.EPUB_ILLUSTRATIONS)
        assertEquals(ReaderSheetMode.EPUB_ILLUSTRATIONS, controller.state.value.activeSheet)
    }

    @Test
    fun `Wave 2 Workshop sheets, Reading Ruler, PanicScreen, ContextualTypesetting, and vocabulary state work`() {
        val controller = ReaderController(
            bookId = "wave2-workshop",
            bookTitle = "诡秘之主",
            chapters = sampleChapters()
        )

        val workshopModes = listOf(
            ReaderSheetMode.RSVP_SPEED_READER,
            ReaderSheetMode.FOCUS_RITUAL,
            ReaderSheetMode.STORY_PACING,
            ReaderSheetMode.CHAPTER_DIFF,
            ReaderSheetMode.SPACED_REPETITION,
            ReaderSheetMode.BOOK_COMPLETION_CARD,
            ReaderSheetMode.CONTEXTUAL_TYPESETTING,
            ReaderSheetMode.PHYSICAL_BOOK_BRIDGE
        )
        for (mode in workshopModes) {
            controller.openSheet(mode)
            assertEquals(mode, controller.state.value.activeSheet)
            assertFalse(controller.state.value.isHudVisible)
        }

        // Reading Ruler & Contextual Typesetting toggles
        assertFalse(controller.state.value.isReadingRulerEnabled)
        controller.toggleReadingRuler()
        assertTrue(controller.state.value.isReadingRulerEnabled)

        assertTrue(controller.state.value.contextualTypesettingEnabled)
        controller.setContextualTypesettingEnabled(false)
        assertFalse(controller.state.value.contextualTypesettingEnabled)

        // Panic Screen dismisses active sheet & hides HUD
        controller.togglePanicScreen()
        assertTrue(controller.state.value.isPanicScreenVisible)
        assertEquals(ReaderSheetMode.NONE, controller.state.value.activeSheet)
        assertFalse(controller.state.value.isHudVisible)
        controller.setPanicScreenVisible(false)
        assertFalse(controller.state.value.isPanicScreenVisible)

        // Vocabulary list sync for SM-2 review
        controller.setVocabularyEntries(listOf(VocabularyEntity(word = "arcane", definition = "神秘的")))
        assertEquals(1, controller.state.value.vocabularyEntries.size)
        controller.close()
    }
}
