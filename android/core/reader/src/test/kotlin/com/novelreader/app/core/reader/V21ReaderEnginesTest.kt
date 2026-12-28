package com.novelreader.app.core.reader

import com.novelreader.app.core.model.ReplaceRuleSnapshot
import com.novelreader.app.core.reader.media.LocalMobiParser
import com.novelreader.app.core.reader.media.MangaBubbleOverlay
import com.novelreader.app.core.reader.media.MangaJmUnscrambler
import com.novelreader.app.core.reader.media.MangaMotionDramaEngine
import com.novelreader.app.core.reader.media.MobiParseException
import com.novelreader.app.core.reader.media.NormalizedPanelRect
import com.novelreader.app.core.reader.tts.AiAudioDramaScriptEngine
import com.novelreader.app.core.reader.tts.AiDualHostPodcastEngine
import com.novelreader.app.core.reader.tts.AudioDramaAmbientScene
import com.novelreader.app.core.reader.tts.PodcastHostSlot
import com.novelreader.app.core.reader.tts.TtsPromoSkipFilter
import com.novelreader.app.core.reader.tts.TtsPronunciationStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class V21ReaderEnginesTest {

    @Test
    fun `LocalMobiParser decompresses PalmDOC LZ77 and parses synthetic MOBI with EXTH metadata`() {
        // Test PalmDOC LZ77 decompression: literal "Hello", space+char (0xC0|'W'->0xD7 -> ' ' + 'W'), literal "orld"
        val lz77 = byteArrayOf(
            'H'.code.toByte(), 'e'.code.toByte(), 'l'.code.toByte(), 'l'.code.toByte(), 'o'.code.toByte(),
            (0x80 or 'W'.code).toByte(),
            'o'.code.toByte(), 'r'.code.toByte(), 'l'.code.toByte(), 'd'.code.toByte()
        )
        assertEquals("Hello World", String(LocalMobiParser.decompressPalmDoc(lz77), Charsets.UTF_8))

        // Build synthetic uncompressed MOBI with EXTH title/author and two pagebreak chapters
        val html = "<html><body><h1>第一章 启程</h1><p>灰雾之上星辰闪耀。</p><mbp:pagebreak/><h1>第二章 重逢</h1><p>长风破浪会有时。</p></body></html>"
        val mobiBytes = buildSyntheticMobi(
            title = "观页测试卷",
            author = "林晓",
            htmlBytes = html.toByteArray(Charsets.UTF_8)
        )
        val parsed = LocalMobiParser.parse(mobiBytes, fallbackTitle = "fallback")
        assertEquals("观页测试卷", parsed.title)
        assertEquals("林晓", parsed.author)
        assertEquals(2, parsed.chapters.size)
        assertEquals("第一章 启程", parsed.chapters[0].title)
        assertTrue(parsed.chapters[0].content.contains("灰雾之上"))
        assertEquals("第二章 重逢", parsed.chapters[1].title)
        assertEquals(64, parsed.sha256Hash.length)

        // DRM-protected MOBI throws DrmProtected
        val drmBytes = buildSyntheticMobi("加密书", "作者", html.toByteArray(Charsets.UTF_8), encryptionType = 2)
        var threwDrm = false
        try {
            LocalMobiParser.parse(drmBytes)
        } catch (_: MobiParseException.DrmProtected) {
            threwDrm = true
        }
        assertTrue(threwDrm)
    }

    @Test
    fun `CjkTypographyKernEngine computes pangu and punctuation compression with zero offset drift`() {
        val text = "他说：「这是iOS26版本！」，真棒。"
        val spans = CjkTypographyKernEngine.computeEditorialKerns(
            text = text,
            baseLetterSpacingSp = 0.5f,
            fontSizeSp = 20f,
            panguSpacing = true,
            punctuationCompression = true
        )
        assertTrue(spans.isNotEmpty())
        // Every span targets exact single code unit in original text
        for (span in spans) {
            assertTrue(span.utf16Start in 0 until text.length)
            assertTrue(span.utf16EndExclusive in (span.utf16Start + 1)..text.length)
        }
        // Consecutive punctuation `：「` and `！」` and `」，` get negative squeeze
        assertTrue(spans.any { it.deltaSp < 0f && text[it.utf16Start] == '：' })
        assertTrue(spans.any { it.deltaSp < 0f && text[it.utf16Start] == '！' })
        assertTrue(spans.any { it.deltaSp < 0f && text[it.utf16Start] == '」' })
        // CJK-Latin boundaries `是i` and `6版` get positive pangu spacing
        assertTrue(spans.any { it.deltaSp > 0f && text[it.utf16Start] == '是' })
        assertTrue(spans.any { it.deltaSp > 0f && text[it.utf16Start] == '6' })
    }

    @Test
    fun `MangaJmUnscrambler strip count, reverse strip layout, and MotionDrama spread offset work`() {
        assertNull(MangaJmUnscrambler.computeSliceCount("https://cdn.example/media/photos/100000/00001.webp"))
        assertNull(MangaJmUnscrambler.computeSliceCount("https://cdn.example/media/photos/300000/00001.gif"))
        assertEquals(10, MangaJmUnscrambler.computeSliceCount("https://cdn.example/media/photos/230000/00001.webp"))

        val modernCount = MangaJmUnscrambler.computeSliceCount("https://cdn.example/media/photos/500000/00001.webp")
        assertNotNull(modernCount)
        assertTrue(modernCount!! in listOf(2, 4, 6, 8, 10, 12, 14, 16))

        // Reverse-strip layout covers full height 1003px with remainder on first strip
        val layout = MangaJmUnscrambler.computeStripLayout(imageHeight = 1003, stripCount = 10)
        assertEquals(10, layout.size)
        assertEquals(103, layout[0].height)
        assertEquals(0, layout[0].dstTopY)
        assertEquals(900, layout[0].srcTopY)
        assertEquals(1003, layout.sumOf { it.height })

        // Double-page +1 spread offset keeps cover page 0 solo
        assertEquals(listOf(0 to 1, 2 to 3, 4 to null), MangaMotionDramaEngine.computeSpreadPairs(5, spreadOffset = false))
        assertEquals(listOf(0 to null, 1 to 2, 3 to 4), MangaMotionDramaEngine.computeSpreadPairs(5, spreadOffset = true))

        // Bubble matching respects RTL order
        val panel = NormalizedPanelRect(0f, 0f, 1f, 0.5f)
        val bubbles = listOf(
            MangaBubbleOverlay("left", 0.1f, 0.1f, 0.2f, 0.1f, "L", "左对白"),
            MangaBubbleOverlay("right", 0.7f, 0.1f, 0.2f, 0.1f, "R", "右对白")
        )
        val matchedRtl = MangaMotionDramaEngine.matchBubblesInPanel(panel, bubbles, rightToLeft = true)
        assertEquals(listOf("right", "left"), matchedRtl.map { it.id })
    }

    @Test
    fun `TTS pronunciation store, promo skip filter, Dual-Host podcast, and AudioDrama director work`() {
        val store = TtsPronunciationStore()
        val added = store.installClassicPresets()
        assertEquals(20, added)
        assertEquals(0, store.installClassicPresets()) // idempotent
        store.upsertRule("单于", "单玉", bookId = "book-special")

        assertEquals("蝉于率军渡河，前往秋慈。", store.apply("单于率军渡河，前往龟兹。", bookId = null))
        assertEquals("单玉率军渡河，前往秋慈。", store.apply("单于率军渡河，前往龟兹。", bookId = "book-special"))

        val chapterBody = listOf(
            "第一段正文内容。",
            "第二段正文内容。",
            "第三段正文内容。",
            "（本章完）",
            "PS：求月票，明天加更两章！",
            "谢谢大家支持！"
        ).joinToString("\n")
        val speakable = TtsPromoSkipFilter.splitSpeakableChunks("第一章", chapterBody, skipAuthorNotes = true)
        assertEquals(listOf("第一章", "第一段正文内容。", "第二段正文内容。", "第三段正文内容。"), speakable)

        val parsedTurns = AiDualHostPodcastEngine.parsePodcastTurns(
            """
            A|欢迎收听观页电台，今天聊第一章！（微笑）
            B|这一章的悬念埋得非常巧妙。
            林晓：我们来看看主角的决定。
            陈墨：这里呼应了开篇伏笔。
            """.trimIndent()
        )
        assertEquals(4, parsedTurns.size)
        assertEquals(PodcastHostSlot.HOST_A, parsedTurns[0].host)
        assertEquals("欢迎收听观页电台，今天聊第一章！", parsedTurns[0].text)
        assertEquals(PodcastHostSlot.HOST_B, parsedTurns[1].host)
        assertEquals(PodcastHostSlot.HOST_B, parsedTurns[3].host)

        val drama = AiAudioDramaScriptEngine.directChapterLocally(
            bookId = "b1",
            chapterIndex = 0,
            chapterTitle = "夜雨客栈",
            chapterText = "外面下起了暴雨，雷鸣阵阵。\n林墨沉声道：“今夜务必小心！”"
        )
        assertEquals(AudioDramaAmbientScene.NIGHT_RAIN, drama.dominantAmbient)
        assertTrue(drama.castNames.contains("林墨"))
        assertTrue(drama.lines.any { it.role == "dialogue" && it.speaker == "林墨" && it.emotion == "intense" })
    }

    @Test
    fun `JumpHistoryStack, ParagraphFingerprintMatcher, TxtToEpubConverter, TxtManualChapterEditor, and Danmaku work`() {
        // Jump history stack
        val stack = ReaderJumpHistoryStack(maxDepth = 3)
        stack.push(ReaderJumpOrigin(0, 120, "第一章", "目录跳转"))
        stack.push(ReaderJumpOrigin(0, 125, "第一章", "重复忽略"))
        assertEquals(1, stack.depth)
        stack.push(ReaderJumpOrigin(5, 300, "第六章", "搜索跳转"))
        assertEquals(5, stack.pop()!!.chapterIndex)
        assertEquals(0, stack.pop()!!.chapterIndex)
        assertTrue(stack.isEmpty)

        // Paragraph fingerprint alignment across source switch
        val oldChapter = "第一段开篇。\n克莱恩抬起头望向灰雾之上的青铜长桌，绯红星辰静静悬浮。\n第三段结尾。"
        val newSourceChapter = "【新源】\n开篇。\n克莱恩抬起头望向灰雾之上那张古老的青铜长桌，绯红星辰静静悬浮着。\n收尾。"
        val anchor = ParagraphFingerprintMatcher.extractAnchorSnippet(oldChapter, aroundCharOffset = 10)
        val matchedOffset = ParagraphFingerprintMatcher.bestCharOffset(anchor, newSourceChapter)
        assertNotNull(matchedOffset)
        assertTrue(newSourceChapter.substring(matchedOffset!!).startsWith("克莱恩"))

        // 1-tap purified TXT-to-EPUB round-trips through LocalEpubParser
        val tmpFile = Files.createTempFile("guanye_test_", ".epub").toFile()
        val extractDir = Files.createTempDirectory("guanye_epub_out_").toFile()
        try {
            TxtToEpubConverter.convertToFile(
                outputFile = tmpFile,
                title = "净化转EPUB测试",
                author = "观页",
                chapters = listOf(
                    EpubExportChapter(0, "第一章", "[广告]灰雾之上星辰闪耀。"),
                    EpubExportChapter(1, "第二章", "占卜家序列九。")
                ),
                replaceRules = listOf(
                    ReplaceRuleSnapshot(name = "去广告", pattern = "[广告]", replacement = "", isRegex = false, isEnabled = true)
                )
            )
            val reparsed = LocalEpubParser.extractAndParse(tmpFile, extractDir)
            assertEquals("净化转EPUB测试", reparsed.title)
            assertEquals(2, reparsed.chapters.size)
            val ch0Text = LocalEpubParser.readChapterPlainText(extractDir, reparsed.chapters[0].url)
            assertTrue(ch0Text.contains("灰雾之上"))
            assertTrue(!ch0Text.contains("[广告]"))
        } finally {
            tmpFile.delete()
            extractDir.deleteRecursively()
        }

        // TXT encoding preview + manual split/merge
        val preview = TxtManualChapterEditor.previewEncoding("第一章 测试正文".toByteArray(Charsets.UTF_8), "UTF-8")
        assertEquals(0, preview.replacementCharCount)
        assertTrue(preview.previewText.contains("第一章"))

        val split = TxtManualChapterEditor.splitChapterAtOffset(
            listOf(EditableTxtChapter(0, "第一章", "上半段正文内容。下半段正文内容。")),
            targetIndex = 0,
            splitCharOffset = 8,
            newChapterTitle = "第二章"
        )
        assertEquals(2, split.size)
        assertEquals("第二章", split[1].title)
        val merged = TxtManualChapterEditor.mergeWithPrevious(split, targetIndex = 1)
        assertEquals(1, merged.size)
        assertTrue(merged[0].content.contains("下半段正文内容"))

        // Timed Danmaku active track window & deterministic lane
        val danmaku = listOf(
            DramaDanmakuItem(id = "dm-1", seriesKey = "test", episodeIndex = 0, timeSec = 10.0, text = "高能预警！"),
            DramaDanmakuItem(id = "dm-2", seriesKey = "test", episodeIndex = 0, timeSec = 12.0, text = "名场面来了"),
            DramaDanmakuItem(id = "dm-3", seriesKey = "test", episodeIndex = 0, timeSec = 25.0, text = "后面才出现")
        )
        val tracks = VideoAudioOnlyAndDanmaku.activeDanmakuTracks(danmaku, currentTimeSeconds = 13.0, windowDurationSeconds = 6.5, laneCount = 4)
        assertEquals(2, tracks.size)
        assertEquals(0, tracks[0].lane)
        assertEquals(1, tracks[1].lane)
        assertTrue(tracks[0].progress in 0.4..0.5)
    }

    private fun buildSyntheticMobi(
        title: String,
        author: String,
        htmlBytes: ByteArray,
        encryptionType: Int = 0
    ): ByteArray {
        val titleBytes = title.toByteArray(Charsets.UTF_8)
        val authorBytes = author.toByteArray(Charsets.UTF_8)

        // Build EXTH section
        val exthOut = ByteArrayOutputStream()
        fun writeU32(out: ByteArrayOutputStream, v: Int) {
            out.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(v).array())
        }
        val exthBody = ByteArrayOutputStream()
        writeU32(exthBody, 100)
        writeU32(exthBody, 8 + authorBytes.size)
        exthBody.write(authorBytes)
        writeU32(exthBody, 503)
        writeU32(exthBody, 8 + titleBytes.size)
        exthBody.write(titleBytes)
        val exthBodyBytes = exthBody.toByteArray()
        exthOut.write("EXTH".toByteArray(Charsets.US_ASCII))
        writeU32(exthOut, 12 + exthBodyBytes.size)
        writeU32(exthOut, 2)
        exthOut.write(exthBodyBytes)
        val exthBytes = exthOut.toByteArray()

        val mobiHeaderLen = 232
        val record0Size = 16 + mobiHeaderLen + exthBytes.size
        val rec0 = ByteBuffer.allocate(record0Size).order(ByteOrder.BIG_ENDIAN)
        // PalmDOC header
        rec0.putShort(0, 1) // compression = uncompressed
        rec0.putInt(4, htmlBytes.size)
        rec0.putShort(8, 1) // textRecordCount = 1
        rec0.putShort(10, 4096)
        rec0.putShort(12, encryptionType.toShort())
        // MOBI header
        rec0.position(16)
        rec0.put("MOBI".toByteArray(Charsets.US_ASCII))
        rec0.putInt(20, mobiHeaderLen)
        rec0.putInt(28, 65001) // UTF-8
        rec0.putInt(108, -1) // no images
        rec0.putInt(128, 0x40) // EXTH flag
        rec0.position(16 + mobiHeaderLen)
        rec0.put(exthBytes)
        val record0Bytes = rec0.array()

        // PalmDB container with 2 records: record0 + htmlBytes
        val rec0Offset = 78 + 2 * 8
        val rec1Offset = rec0Offset + record0Bytes.size
        val total = ByteBuffer.allocate(rec1Offset + htmlBytes.size).order(ByteOrder.BIG_ENDIAN)
        val nameBytes = "TestMobi".toByteArray(Charsets.US_ASCII)
        total.position(0)
        total.put(nameBytes)
        total.position(60)
        total.put("BOOKMOBI".toByteArray(Charsets.US_ASCII))
        total.putShort(76, 2) // recordCount = 2
        total.putInt(78, rec0Offset)
        total.putInt(86, rec1Offset)
        total.position(rec0Offset)
        total.put(record0Bytes)
        total.position(rec1Offset)
        total.put(htmlBytes)
        return total.array()
    }
}
