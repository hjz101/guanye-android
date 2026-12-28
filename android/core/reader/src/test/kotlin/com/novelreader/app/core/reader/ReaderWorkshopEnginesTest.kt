package com.novelreader.app.core.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderWorkshopEnginesTest {

    @Test
    fun `RsvpTokenizer splits CJK and Latin tokens with valid ORP and clamped WPM delay`() {
        val chunks = RsvpTokenizer.tokenize("灰雾之上，Hello world！星辰闪烁。")
        assertTrue(chunks.size >= 4)
        chunks.forEach { chunk ->
            assertTrue(chunk.orpIndex in 0 until chunk.text.length)
        }
        val fastDelay = RsvpTokenizer.delayMillisForChunk(chunks.first(), wpm = 900)
        val slowDelay = RsvpTokenizer.delayMillisForChunk(chunks.first(), wpm = 150)
        assertTrue(fastDelay < slowDelay)
        // Clamping beyond 900 matches 900
        assertEquals(
            RsvpTokenizer.delayMillisForChunk(chunks.first(), wpm = 900),
            RsvpTokenizer.delayMillisForChunk(chunks.first(), wpm = 5000)
        )
    }

    @Test
    fun `StoryPacingAnalyzer distinguishes high-tension dialogue battle from calm prose`() {
        val calm = "清晨的薄雾缓缓散开，河畔的垂柳轻轻摇曳，老渔夫慢悠悠地整理着竹篓，远处传来几声清脆的鸟鸣。"
        val battle = "“杀！剑气破空！”他怒喝一声，血光暴涨！“逃不掉了！”轰的一声惊雷炸响，危机瞬间降临！"
        val points = StoryPacingAnalyzer.analyze(
            listOf(
                Triple(0, "第一章 平静清晨", calm),
                Triple(1, "第二章 剑拔弩张", battle)
            )
        )
        assertEquals(2, points.size)
        assertTrue(points[1].tensionScore > points[0].tensionScore)
        assertTrue(points[1].dialogueRatio > points[0].dialogueRatio)
        assertTrue(points[0].wordCount > 20)
    }

    @Test
    fun `ChapterDiffEngine computes deterministic LCS additions, removals, and equal lines`() {
        val oldText = "第一行不变\n旧的第二行\n第三行不变"
        val newText = "第一行不变\n新的第二行\n新增的第四行\n第三行不变"
        val summary = ChapterDiffEngine.diffLines(oldText, newText)
        assertEquals(2, summary.equalCount)
        assertEquals(1, summary.removedCount)
        assertEquals(2, summary.addedCount)
        assertTrue(summary.lines.any { it.kind == DiffLineKind.REMOVED && it.text == "旧的第二行" })
        assertTrue(summary.lines.any { it.kind == DiffLineKind.ADDED && it.text == "新增的第四行" })
    }

    @Test
    fun `Sm2ReviewScheduler advances intervals on GOOD and EASY and resets on AGAIN`() {
        val now = 1_700_000_000_000L
        val firstGood = Sm2ReviewScheduler.schedule(Sm2CardState(), ReviewQuality.GOOD, nowMs = now)
        assertEquals(1, firstGood.repetitions)
        assertEquals(1, firstGood.intervalDays)

        val secondGood = Sm2ReviewScheduler.schedule(firstGood, ReviewQuality.GOOD, nowMs = now)
        assertEquals(2, secondGood.repetitions)
        assertEquals(6, secondGood.intervalDays)

        val thirdEasy = Sm2ReviewScheduler.schedule(secondGood, ReviewQuality.EASY, nowMs = now)
        assertEquals(3, thirdEasy.repetitions)
        assertTrue(thirdEasy.intervalDays > 15)
        assertTrue(thirdEasy.nextDueAtMs > now)

        val reset = Sm2ReviewScheduler.schedule(thirdEasy, ReviewQuality.AGAIN, nowMs = now)
        assertEquals(0, reset.repetitions)
        assertEquals(1, reset.intervalDays)
    }

    @Test
    fun `ContextualTypesettingEngine classifies system panels, letters, poems, dialogues, and prose`() {
        val sample = listOf(
            "【系统提示】恭喜宿主突破至筑基期！",
            "林兄亲启：见字如晤，近日山中安好，此致敬礼。",
            "长风破浪会有时，直挂云帆济沧海。",
            "“今夜月色真美。”",
            "他推开木门，静静望向远处的灯火。"
        ).joinToString("\n")
        val blocks = ContextualTypesettingEngine.classifyParagraphs(sample)
        assertEquals(5, blocks.size)
        assertEquals(ContextualBlockKind.SYSTEM_PANEL, blocks[0].kind)
        assertEquals(ContextualBlockKind.LETTER, blocks[1].kind)
        assertEquals(ContextualBlockKind.POEM, blocks[2].kind)
        assertEquals(ContextualBlockKind.DIALOGUE, blocks[3].kind)
        assertEquals(ContextualBlockKind.PROSE, blocks[4].kind)
    }
}
