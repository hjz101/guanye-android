package com.novelreader.app.core.reader

import com.novelreader.app.core.reader.media.CbzParseException
import com.novelreader.app.core.reader.media.LocalCbzParser
import com.novelreader.app.core.reader.media.MangaPanelDetector
import com.novelreader.app.core.reader.media.NormalizedPanelRect
import com.novelreader.app.core.reader.media.PdfSmartReflowEngine
import com.novelreader.app.core.reader.media.PdfTwoColumnQuadrant
import com.novelreader.app.core.reader.media.ShortDramaEpisode
import com.novelreader.app.core.reader.media.ShortDramaPlaybackController
import com.novelreader.app.core.reader.media.VideoSubtitleParser
import com.novelreader.app.core.reader.tts.AmbientSoundTrackKind
import com.novelreader.app.core.reader.tts.AudioSmartSpeedConfig
import com.novelreader.app.core.reader.tts.EdgeTtsDrm
import com.novelreader.app.core.reader.tts.SleepTimerController
import com.novelreader.app.core.reader.tts.TtsDialogueRole
import com.novelreader.app.core.reader.tts.TtsDialogueSplitter
import com.novelreader.app.core.reader.tts.TtsEngineConfig
import com.novelreader.app.core.reader.tts.TtsPlaybackController
import com.novelreader.app.core.reader.tts.TtsPlaybackStatus
import com.novelreader.app.core.reader.tts.TtsSpeechDriver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Phase3TtsAndMediaTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `EdgeTtsDrm matches all iOS and contracts v2 Sec-MS-GEC golden vectors byte-for-byte`() {
        assertEquals(
            "A1B558EC66B2E7BB-49FF0BF2E1DC73A1DE1A751F11568F30BB398216768FED227AC295A041950427",
            EdgeTtsDrm.generateSecMsGecV2(1_764_840_000.0)
        )
        assertEquals(
            "2CD23A2CA0B2595A-F3C846C370E05F9CC83ACC5F995C5F5D87A4D0F14CE8936A0F902E64099E38A2",
            EdgeTtsDrm.generateSecMsGecV2(1_700_000_000.0)
        )
        assertEquals(
            "FD647B89CB4589B2-60103B750EC7109A7C9A581C817578D476C2367DB5B457E5F4F5FD9394F14507",
            EdgeTtsDrm.generateSecMsGecV2(1_766_400_000.0)
        )
        assertEquals(
            "FD647B89CB4589B2-60103B750EC7109A7C9A581C817578D476C2367DB5B457E5F4F5FD9394F14507",
            EdgeTtsDrm.generateSecMsGecV2(1_766_400_123.45)
        )
        assertEquals(
            "C3C0749BD4E6FB77-D8D7F30DE4AF9290CCADF2A23B1889E98E8461BBD4E84C96F3FB39CD4838F05D",
            EdgeTtsDrm.generateSecMsGecV2(1_766_400_300.0)
        )
        assertEquals(32, EdgeTtsDrm.generateMuid().length)
    }

    @Test
    fun `TtsDialogueSplitter splits narration and dialogue with speaker attribution`() {
        assertNull(TtsDialogueSplitter.segments("纯旁白段落不需要双音色拆分。"))

        val line = "克莱恩轻声道：“灰雾之上并非凡人可至。”奥黛丽答道：“我明白了。”"
        val attributed = TtsDialogueSplitter.attributedSegments(line, knownCharacters = listOf("克莱恩", "奥黛丽"))
        assertNotNull(attributed)
        assertEquals(4, attributed!!.size)
        assertEquals(TtsDialogueRole.NARRATION, attributed[0].role)
        assertEquals(TtsDialogueRole.DIALOGUE, attributed[1].role)
        assertEquals("克莱恩", attributed[1].speakerName)
        assertEquals(TtsDialogueRole.DIALOGUE, attributed[3].role)
        assertEquals("奥黛丽", attributed[3].speakerName)
    }

    @Test
    fun `SleepTimerController and TtsPlaybackController handle countdown, end-of-chapter, and ambient mix`() {
        var expiredCount = 0
        val timer = SleepTimerController(onExpired = { expiredCount++ })
        timer.startMinutes(1)
        assertEquals(60, timer.state.value.remainingSeconds)
        assertFalse(timer.tickSeconds(30))
        assertEquals(30, timer.state.value.remainingSeconds)
        assertTrue(timer.tickSeconds(30))
        assertEquals(1, expiredCount)
        assertFalse(timer.state.value.isActive)

        timer.startEndOfChapter()
        assertTrue(timer.onChapterCompleted())
        assertEquals(2, expiredCount)

        val spoken = mutableListOf<String>()
        val fakeDriver = object : TtsSpeechDriver {
            override fun speak(
                text: String,
                role: TtsDialogueRole,
                rate: Float,
                pitch: Float,
                config: TtsEngineConfig,
                onComplete: () -> Unit,
                onError: (String) -> Unit
            ) {
                spoken.add(text)
            }

            override fun stop() = Unit
        }
        val controller = TtsPlaybackController(driver = fakeDriver)
        controller.loadChapter("b1", "诡秘之主", 0, "第一章", "第一段正文。\n第二段正文。", autoPlay = true)
        assertEquals(TtsPlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(listOf("第一段正文。"), spoken)

        controller.toggleAmbientTrack(AmbientSoundTrackKind.NIGHT_RAIN)
        assertEquals(1, controller.state.value.ambientMixer.activeTrackCount)

        val smart = AudioSmartSpeedConfig(enabled = true, minSilenceMs = 200, compressedSilenceMs = 80)
        assertEquals(9_280, smart.estimateTrimmedDurationMs(listOf(500, 150, 380), totalDurationMs = 10_000))
    }

    @Test
    fun `LocalCbzParser sorts pages naturally and rejects zip-slip paths`() {
        val sorted = LocalCbzParser.naturalSortedImageEntries(
            listOf("page10.jpg", "page2.jpg", "page1.jpg", "page20.png", "page3.webp")
        )
        assertEquals(listOf("page1.jpg", "page2.jpg", "page3.webp", "page10.jpg", "page20.png"), sorted)

        val cbz = tempFolder.newFile("comic.cbz")
        ZipOutputStream(FileOutputStream(cbz)).use { zos ->
            listOf("ch1/10.jpg", "ch1/2.jpg", "ch1/1.jpg", "__MACOSX/._1.jpg").forEach { name ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))
                zos.closeEntry()
            }
        }
        val outDir = File(tempFolder.root, "cbz-out")
        val parsed = LocalCbzParser.extractAndParse(cbz, outDir)
        assertEquals(listOf("ch1/1.jpg", "ch1/2.jpg", "ch1/10.jpg"), parsed.pageRelativePaths)
        assertEquals("cbz/ch1/1.jpg", parsed.coverRelativePath)

        val malicious = tempFolder.newFile("evil.cbz")
        ZipOutputStream(FileOutputStream(malicious)).use { zos ->
            zos.putNextEntry(ZipEntry("../../escape.jpg"))
            zos.write(byteArrayOf(1, 2, 3))
            zos.closeEntry()
        }
        try {
            LocalCbzParser.extractAndParse(malicious, File(tempFolder.root, "cbz-evil"))
            fail("Expected CbzParseException for zip-slip entry")
        } catch (expected: CbzParseException) {
            assertTrue(expected.message.orEmpty().contains("超出"))
        }
    }

    @Test
    fun `MangaPanelDetector detects 2x2 panels in RTL and LTR order`() {
        // Synthetic 100x100 white page with 4 dark ink panels separated by white gutters
        val panelsRtl = MangaPanelDetector.detectPanels(
            width = 100,
            height = 100,
            luminanceAt = { x, y ->
                val inTop = y in 6..44
                val inBottom = y in 56..94
                val inLeft = x in 6..44
                val inRight = x in 56..94
                if ((inTop || inBottom) && (inLeft || inRight)) 30 else 255
            },
            rightToLeft = true
        )
        assertEquals(4, panelsRtl.size)
        // RTL puts top-right panel before top-left panel
        assertTrue(panelsRtl[0].left > panelsRtl[1].left)

        val panelsLtr = MangaPanelDetector.detectPanels(
            width = 100,
            height = 100,
            luminanceAt = { x, y ->
                val inTop = y in 6..44
                val inBottom = y in 56..94
                val inLeft = x in 6..44
                val inRight = x in 56..94
                if ((inTop || inBottom) && (inLeft || inRight)) 30 else 255
            },
            rightToLeft = false
        )
        assertEquals(4, panelsLtr.size)
        assertTrue(panelsLtr[0].left < panelsLtr[1].left)
    }

    @Test
    fun `PdfSmartReflowEngine computes crop box, quadrants, and reflows hard-wrapped text`() {
        val box = PdfSmartReflowEngine.computeContentBoundingBox(100, 100) { x, y ->
            if (x in 15..84 && y in 20..79) 40 else 255
        }
        assertTrue(box.left < 0.16f && box.top < 0.21f)
        assertTrue(box.width > 0.65f && box.height > 0.55f)

        val tl = PdfSmartReflowEngine.quadrantRect(NormalizedPanelRect(0f, 0f, 1f, 1f), PdfTwoColumnQuadrant.TOP_LEFT)
        val br = PdfSmartReflowEngine.quadrantRect(NormalizedPanelRect(0f, 0f, 1f, 1f), PdfTwoColumnQuadrant.BOTTOM_RIGHT)
        assertTrue(tl.left < br.left && tl.top < br.top)

        val raw = """
            第一章 引言
            This is a hard-
            wrapped English line
            that continues cleanly.

            中文段落第一行没有结束
            接着第二行继续讲述故事。
        """.trimIndent()
        val reflowed = PdfSmartReflowEngine.reflowExtractedText(raw)
        assertEquals(3, reflowed.size)
        assertEquals("第一章 引言", reflowed[0])
        assertEquals("This is a hardwrapped English line that continues cleanly.", reflowed[1])
        assertEquals("中文段落第一行没有结束接着第二行继续讲述故事。", reflowed[2])
    }

    @Test
    fun `VideoSubtitleParser parses SRT and WebVTT and resolves active cue`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:04,500
            <i>欢迎来到灰雾之上</i>

            2
            00:00:05,000 --> 00:00:08,000
            第二句台词
        """.trimIndent()
        val cues = VideoSubtitleParser.parse(srt)
        assertEquals(2, cues.size)
        assertEquals("欢迎来到灰雾之上", cues[0].text)
        assertEquals("欢迎来到灰雾之上", VideoSubtitleParser.activeCue(cues, 2.5)?.text)
        assertNull(VideoSubtitleParser.activeCue(cues, 4.7))
        assertEquals("第二句台词", VideoSubtitleParser.activeCue(cues, 6.0)?.text)

        val vtt = """
            WEBVTT

            00:02.000 --> 00:05.000 align:center
            VTT 字幕测试
        """.trimIndent()
        val vttCues = VideoSubtitleParser.parse(vtt)
        assertEquals(1, vttCues.size)
        assertEquals("VTT 字幕测试", vttCues[0].text)

        val drama = ShortDramaPlaybackController(
            bookId = "d1",
            seriesTitle = "短剧测试",
            episodes = listOf(ShortDramaEpisode(0, "第1集", "https://ex/1.m3u8", srt, 90.0))
        )
        drama.updatePosition(2.0)
        assertEquals("欢迎来到灰雾之上", drama.state.value.activeSubtitleText)
    }

    @Test
    fun `InBookSearchEngine and InlineTextCorrectionHelper find hits and create scoped replace rules`() {
        val chapters = listOf(
            SearchableChapter(0, "第一章", "克莱恩在灰雾之上睁开了双眼，灰雾翻涌。"),
            SearchableChapter(1, "第二章", "廷根市的夜晚很安静。")
        )
        val hits = InBookSearchEngine.search(chapters, "灰雾")
        assertEquals(2, hits.size)
        assertEquals(0, hits[0].chapterIndex)
        assertEquals(4, hits[0].charOffset)
        assertTrue(hits[0].snippet.contains("灰雾"))

        val rule = InlineTextCorrectionHelper.createScopedRule("诡秘之主", "克来恩", "克莱恩")
        assertNotNull(rule)
        assertEquals("诡秘之主", rule!!.scope)
        assertEquals("克来恩", rule.pattern)
        assertEquals("克莱恩", rule.replacement)
        assertNull(InlineTextCorrectionHelper.createScopedRule("诡秘之主", "相同", "相同"))
    }
}
