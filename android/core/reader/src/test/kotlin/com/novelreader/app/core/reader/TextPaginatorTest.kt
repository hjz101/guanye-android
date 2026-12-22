package com.novelreader.app.core.reader

import com.novelreader.app.core.model.ChapterCommentsBundle
import com.novelreader.app.core.model.CommentAnchor
import com.novelreader.app.core.model.CommentAnchorKind
import com.novelreader.app.core.model.HighlightRule
import com.novelreader.app.core.model.HighlightRuleStyle
import com.novelreader.app.core.model.ReplaceRuleSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextPaginatorTest {

    @Test
    fun `stripDuplicateLeadingTitle strips repeated heading and remaps comment paragraph indices`() {
        val raw = "第十二章：灰雾之上\n\n克莱恩睁开双眼。\n周围是一片灰白的迷雾。"
        val comments = ChapterCommentsBundle(
            anchors = listOf(
                CommentAnchor(id = "c1", paragraphIndex = 1, kind = CommentAnchorKind.PARAGRAPH, count = 5),
                CommentAnchor(id = "c2", paragraphIndex = 2, kind = CommentAnchorKind.GOD_COMMENT, count = 12),
                CommentAnchor(id = "c-ch", paragraphIndex = -1, kind = CommentAnchorKind.CHAPTER, count = 99)
            )
        )

        val result = TextPaginator.stripDuplicateLeadingTitle(
            chapterTitle = "第十二章 灰雾之上",
            content = raw,
            comments = comments
        )

        assertFalse(result.text.contains("第十二章"))
        assertTrue(result.text.contains("克莱恩睁开双眼。"))
        val remapped = result.comments!!.anchors.associateBy { it.id }
        assertEquals(0, remapped["c1"]?.paragraphIndex)
        assertEquals(1, remapped["c2"]?.paragraphIndex)
        assertEquals(-1, remapped["c-ch"]?.paragraphIndex)
    }

    @Test
    fun `isDualColumnActive and columnRects activate only on wide landscape viewports`() {
        val config = ReaderTypographyConfig(leftMargin = 20f, rightMargin = 20f, dualColumnInLandscape = true)

        assertFalse(TextPaginator.isDualColumnActive(390f, 844f, config))
        assertEquals(1, TextPaginator.columnRects(390f, 844f, config).size)

        assertTrue(TextPaginator.isDualColumnActive(844f, 390f, config))
        val cols = TextPaginator.columnRects(844f, 390f, config)
        assertEquals(2, cols.size)
        assertEquals(cols[0].width, cols[1].width, 0.01f)
        assertTrue(cols[1].left > cols[0].right)

        val disabled = config.copy(dualColumnInLandscape = false)
        assertFalse(TextPaginator.isDualColumnActive(844f, 390f, disabled))
    }

    @Test
    fun `paginate produces lossless contiguous pages and recovers charOffset across font size change`() {
        val paragraph = "灰雾之上是一座巍峨古老的宫殿，青铜长桌两侧摆放着二十二张高背椅，每一张椅背上都雕刻着神秘而晦涩的星辰纹路。"
        val chapterText = (1..24).joinToString("\n") { "第${it}段：$paragraph" }

        val smallConfig = ReaderTypographyConfig(fontSize = 18f, lineSpacing = 6f, paragraphSpacing = 10f)
        val largeConfig = smallConfig.copy(fontSize = 26f, lineSpacing = 10f)

        val smallPages = TextPaginator.paginate(chapterText, 390f, 700f, smallConfig)
        val largePages = TextPaginator.paginate(chapterText, 390f, 700f, largeConfig)

        assertTrue("Small font should produce multiple pages", smallPages.size >= 2)
        assertTrue("Larger font should produce more pages", largePages.size > smallPages.size)

        // Verify contiguous coverage [0, chapterText.length) with zero gaps or overlaps
        assertEquals(0, smallPages.first().startOffset)
        assertEquals(chapterText.length, smallPages.last().endOffset)
        for (i in 1 until smallPages.size) {
            assertEquals(smallPages[i - 1].endOffset, smallPages[i].startOffset)
        }

        // Anchor a character offset from the middle of smallPages and recover it in largePages
        val anchorOffset = smallPages[smallPages.size / 2].startOffset + 15
        val recoveredIdx = TextPaginator.pageIndex(anchorOffset, largePages)
        val recoveredSlice = largePages[recoveredIdx]
        assertTrue(anchorOffset in recoveredSlice.startOffset until recoveredSlice.endOffset)

        // Out-of-bounds offsets clamp cleanly to first/last page
        assertEquals(0, TextPaginator.pageIndex(-10, largePages))
        assertEquals(largePages.lastIndex, TextPaginator.pageIndex(chapterText.length + 500, largePages))
    }

    @Test
    fun `prepareChapterContent applies duplicate title strip, replace rules, and highlight rules`() {
        val raw = "第一章 绯红\n[水印]“好痛……”周明瑞揉了揉太阳穴。"
        val prepared = TextPaginator.prepareChapterContent(
            chapterTitle = "第一章 绯红",
            rawContent = raw,
            bookTitle = "诡秘之主",
            replaceRules = listOf(ReplaceRuleSnapshot(name = "去水印", pattern = "\\[水印\\]", replacement = "")),
            highlightRules = listOf(
                HighlightRule(name = "主角", pattern = "周明瑞", isRegex = false, style = HighlightRuleStyle.LIQUID_GLASS_PILL)
            )
        )

        assertEquals("“好痛……”周明瑞揉了揉太阳穴。", prepared.text)
        assertEquals(1, prepared.dialogueRanges.size)
        assertEquals("“好痛……”", prepared.text.substring(prepared.dialogueRanges[0]))
        assertEquals(1, prepared.highlightSpans.size)
        assertEquals("周明瑞", prepared.text.substring(prepared.highlightSpans[0].start, prepared.highlightSpans[0].end))
    }

    @Test
    fun `standaloneDialogueText distinguishes pure dialogue from mixed prose`() {
        assertEquals("你好，灰雾之上。", TextPaginator.standaloneDialogueText("“你好，灰雾之上。”", stripQuotes = true))
        assertEquals("“你好，灰雾之上。”", TextPaginator.standaloneDialogueText("“你好，灰雾之上。”", stripQuotes = false))
        assertNull(TextPaginator.standaloneDialogueText("“你好，”他说，“再见。”", stripQuotes = true))
        assertNotNull(TextPaginator.standaloneDialogueText("「正是如此。」", stripQuotes = true))
    }
}
