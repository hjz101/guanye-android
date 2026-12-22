package com.novelreader.app.core.reader

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

class TxtScannerAndSnifferTest {

    @Serializable
    private data class GoldenExpectedChapter(
        val index: Int,
        val title: String,
        val byteOffset: Long,
        val byteLength: Int
    )

    @Serializable
    private data class GoldenExpectedFixture(
        val totalUtf8Bytes: Int,
        val chapters: List<GoldenExpectedChapter>
    )

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `TxtEncodingSniffer detects UTF-8, UTF-8 BOM, UTF-16LE, UTF-16BE, GB18030, and Big5`() {
        val simplified = "第一章 绯红\n痛！好痛！头好痛！这就是穿越的滋味吗？"
        val traditional = "第一章 緋紅\n這是一個關於神秘與歷史的長篇小說，我們在霧氣中前行。"

        // UTF-8 plain
        val utf8Res = TxtEncodingSniffer.sniffAndDecode(simplified.toByteArray(StandardCharsets.UTF_8))
        assertEquals("UTF-8", utf8Res.charsetName)
        assertEquals(simplified, utf8Res.text)

        // UTF-8 BOM
        val bomUtf8 = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            simplified.toByteArray(StandardCharsets.UTF_8)
        assertEquals(simplified, TxtEncodingSniffer.sniffAndDecode(bomUtf8).text)

        // UTF-16LE BOM
        val utf16Le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            simplified.toByteArray(StandardCharsets.UTF_16LE)
        val leRes = TxtEncodingSniffer.sniffAndDecode(utf16Le)
        assertEquals("UTF-16LE", leRes.charsetName)
        assertEquals(simplified, leRes.text)

        // UTF-16BE BOM
        val utf16Be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) +
            simplified.toByteArray(StandardCharsets.UTF_16BE)
        val beRes = TxtEncodingSniffer.sniffAndDecode(utf16Be)
        assertEquals("UTF-16BE", beRes.charsetName)
        assertEquals(simplified, beRes.text)

        // GB18030
        val gbBytes = simplified.toByteArray(Charset.forName("GB18030"))
        val gbRes = TxtEncodingSniffer.sniffAndDecode(gbBytes)
        assertEquals("GB18030", gbRes.charsetName)
        assertEquals(simplified, gbRes.text)

        // Big5
        val big5Bytes = traditional.toByteArray(Charset.forName("Big5"))
        val big5Res = TxtEncodingSniffer.sniffAndDecode(big5Bytes)
        assertEquals("Big5", big5Res.charsetName)
        assertEquals(traditional, big5Res.text)
    }

    @Test
    fun `TxtChapterScanner splits Chinese headings with exact UTF-8 byte offsets and strips empty TOC blocks`() {
        val text = buildString {
            appendLine("书名：测试小说")
            appendLine("第一章 起点")
            appendLine("第二章 相遇")
            appendLine("第三章 冒险")
            appendLine()
            appendLine("第一章 起点")
            appendLine("这是第一章的正文内容，包含多字节中文字符。")
            appendLine("“第一章不是标题行，因为这是对话。”")
            appendLine("第二章 相遇")
            appendLine("这是第二章的正文内容。")
            appendLine("第三章 冒险")
            appendLine("这是第三章的结局。")
        }

        val chapters = TxtChapterScanner.scanAutomatic(text)
        // Pasted empty-body TOC lines (3 consecutive empty headings) must be stripped, keeping Preamble + 3 real chapters
        assertEquals(
            listOf("序言", "第一章 起点", "第二章 相遇", "第三章 冒险"),
            chapters.map { it.title }
        )

        // Write normalized UTF-8 file and verify O(1) byte-offset random access reads exact body
        val file = tempFolder.newFile("book.txt")
        file.writeBytes(text.toByteArray(StandardCharsets.UTF_8))

        val ch1Body = TxtChapterScanner.readChapterContent(file, chapters[1])
        assertTrue(ch1Body.contains("这是第一章的正文内容"))
        assertTrue(ch1Body.contains("“第一章不是标题行，因为这是对话。”"))
        assertEquals("这是第二章的正文内容。", TxtChapterScanner.readChapterContent(file, chapters[2]))
    }

    @Test
    fun `TxtChapterScanner falls back to chunk splitting when no chapter headings exist`() {
        val prose = (1..40).joinToString("\n") { "这是一段没有章节标题的纯散文正文内容第${it}行。" }
        val chunks = TxtChapterScanner.scanAutomatic(prose, fallbackChunkBytes = 256)
        assertTrue(chunks.size >= 3)
        assertEquals(prose.toByteArray(StandardCharsets.UTF_8).size, chunks.sumOf { it.byteLength })
    }

    @Test
    fun `TxtChapterScanner matches contracts golden txt-chapters-sample byte-for-byte`() {
        val fixturesDir = listOf(
            File("../../../contracts/fixtures"),
            File("../../contracts/fixtures"),
            File("../contracts/fixtures"),
            File("contracts/fixtures")
        ).firstOrNull { File(it, "txt-chapters-sample.txt").isFile }
        assertTrue("Expected contracts/fixtures/txt-chapters-sample.txt to exist", fixturesDir != null)

        val sampleFile = File(fixturesDir!!, "txt-chapters-sample.txt")
        val expectedFile = File(fixturesDir, "txt-chapters-expected.json")
        val rawBytes = sampleFile.readBytes()
        val decoded = TxtEncodingSniffer.decodeNormalized(rawBytes)
        val json = Json { ignoreUnknownKeys = true }
        val expected = json.decodeFromString<GoldenExpectedFixture>(expectedFile.readText(StandardCharsets.UTF_8))

        assertEquals(expected.totalUtf8Bytes, decoded.text.toByteArray(StandardCharsets.UTF_8).size)
        val actual = TxtChapterScanner.scanAutomatic(decoded.text)
        assertEquals(expected.chapters.size, actual.size)
        expected.chapters.zip(actual).forEach { (exp, act) ->
            assertEquals(exp.index, act.index)
            assertEquals(exp.title, act.title)
            assertEquals(exp.byteOffset, act.byteOffset)
            assertEquals(exp.byteLength, act.byteLength)
        }
    }
}
