package com.novelreader.app.core.sync

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookmarkEntity
import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.model.ReaderNoteEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class NotesAndVocabularyExporterTest {

    private val fixedTsMs = 1_766_404_800_000L // 2025-12-22T12:00:00Z

    @Test
    fun `renderMarkdown exports notes and bookmarks in chapter reading order`() {
        val book = BookEntity(id = "B1", title = "诡秘之主", author = "爱潜水的乌贼")
        val notes = listOf(
            ReaderNoteEntity(
                id = "N2",
                bookId = "B1",
                chapterIndex = 2,
                paragraphIndex = 5,
                paragraphExcerpt = "非凡特性守恒定律。",
                content = "核心设定",
                highlightColorHex = HighlightInkColor.CINNABAR.hex,
                bookTitle = "诡秘之主",
                chapterTitle = "第三章 占卜家",
                createdAt = fixedTsMs
            ),
            ReaderNoteEntity(
                id = "N1",
                bookId = "B1",
                chapterIndex = 0,
                paragraphIndex = 1,
                paragraphExcerpt = "痛！好痛！",
                content = "开篇第一句",
                highlightColorHex = HighlightInkColor.INDIGO.hex,
                bookTitle = "诡秘之主",
                chapterTitle = "第一章 绯红",
                createdAt = fixedTsMs
            )
        )
        val bookmarks = listOf(
            BookmarkEntity(
                id = "BM1",
                bookId = "B1",
                chapterIndex = 1,
                chapterTitle = "第二章 情况",
                charOffset = 42,
                excerpt = "镜中倒影",
                note = "待复查",
                createdAt = fixedTsMs
            )
        )

        val entries = NotesAndVocabularyExporter.makeEntries(notes, mapOf("B1" to book), bookmarks)
        val md = NotesAndVocabularyExporter.renderMarkdown(entries, generatedAtMs = fixedTsMs)

        assertTrue(md.contains("# 《诡秘之主》读书笔记"))
        assertTrue(md.contains("作者：爱潜水的乌贼"))
        assertTrue(md.contains("【书签】"))
        assertTrue(md.contains("【朱砂】"))
        val idxCh1 = md.indexOf("### 第一章 绯红")
        val idxCh2 = md.indexOf("### 第二章 情况")
        val idxCh3 = md.indexOf("### 第三章 占卜家")
        assertTrue("Chapters must be sorted in reading order", idxCh1 in 0 until idxCh2 && idxCh2 < idxCh3)
    }

    @Test
    fun `renderObsidianMarkdown escapes YAML frontmatter and formats multi-line callouts and vault zip`() {
        val trickyEntry = NotesExportEntry(
            id = "N-TRICKY",
            bookId = "B-TRICKY",
            bookTitle = "书名:\"引号\"\\斜杠\n换行",
            author = "作者 \"A\"\\B",
            chapterIndex = 0,
            chapterTitle = "第一章：起风了",
            paragraphIndex = 0,
            excerpt = "第一行摘录\n第二行摘录",
            note = "第一行批注\n第二行批注",
            highlightColorHex = HighlightInkColor.CELADON.hex,
            createdAtMs = fixedTsMs
        )

        val obsidian = NotesAndVocabularyExporter.renderObsidianMarkdown(
            entries = listOf(trickyEntry),
            options = ObsidianExportOptions(
                includeYamlFrontmatter = true,
                useCalloutBlocks = true,
                tagPrefix = "#reading/guanye",
                extraTags = listOf("fantasy"),
                statusLabel = "在读",
                progressPercent = 42
            ),
            generatedAtMs = fixedTsMs
        )

        assertTrue(obsidian.startsWith("---\n"))
        assertTrue(obsidian.contains("""title: "书名:\"引号\"\\斜杠 换行 · 读书笔记""""))
        assertTrue(obsidian.contains("""author: "作者 \"A\"\\B""""))
        assertTrue(obsidian.contains("""progress: 42%"""))
        assertTrue(obsidian.contains("""updated: "2025-12-22""""))
        assertTrue(obsidian.contains("""  - "reading/guanye""""))
        assertTrue(obsidian.contains("""  - "fantasy""""))
        assertTrue(obsidian.contains("> [!quote] "))
        assertTrue(obsidian.contains("> 第一行摘录\n> 第二行摘录"))
        assertTrue(obsidian.contains("> [!note] 批注"))
        assertTrue(obsidian.contains("> 第一行批注\n> 第二行批注"))

        assertEquals(
            "a-b-c-d",
            NotesAndVocabularyExporter.sanitizeFilename("a/b:c\\d")
        )
        assertEquals("观页读书笔记", NotesAndVocabularyExporter.sanitizeFilename("   ...  "))

        val zipBytes = NotesAndVocabularyExporter.buildObsidianVaultZip(listOf(trickyEntry), generatedAtMs = fixedTsMs)
        val entryNames = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                entryNames += e.name
                zis.closeEntry()
            }
        }
        assertEquals(1, entryNames.size)
        assertTrue(entryNames.single().startsWith("GuanyeNotes/"))
        assertTrue(entryNames.single().endsWith(".md"))
        assertFalse(entryNames.single().contains(":"))
    }

    @Test
    fun `vocabulary JSON, RFC-4180 CSV, and Markdown export round-trip with commas quotes and newlines`() {
        val items = listOf(
            VocabularyExportItem(
                id = "V1",
                word = "serendipity",
                phonetic = "ˌser.ənˈdɪp.ə.ti",
                definition = "意外发现珍奇事物的运气, 机缘巧合",
                translation = "意外发现珍奇事物的运气, 机缘巧合",
                contextSentence = "She said, \"It was pure\nserendipity!\"",
                bookTitle = "The Midnight Library",
                chapterTitle = "Chapter 1",
                masteryLevel = 2,
                isMastered = true,
                createdAt = "2026-12-22T12:00:00Z"
            ),
            VocabularyExportItem(
                id = "V2",
                word = "ephemeral",
                phonetic = "ɪˈfem.ər.əl",
                definition = "短暂的",
                translation = "短暂的",
                contextSentence = "Fame is ephemeral.",
                bookTitle = "The Midnight Library",
                chapterTitle = "Chapter 2",
                masteryLevel = 0,
                isMastered = false,
                createdAt = "2026-12-22T12:05:00Z"
            )
        )

        val json = NotesAndVocabularyExporter.exportVocabularyJson(items)
        val decodedJson = NotesAndVocabularyExporter.importVocabularyJson(json)
        assertEquals(items, decodedJson)

        val csv = NotesAndVocabularyExporter.exportVocabularyCsv(items)
        assertTrue(csv.contains("\"She said, \"\"It was pure\nserendipity!\"\"\""))
        val decodedCsv = NotesAndVocabularyExporter.importVocabularyCsv(csv)
        assertEquals(2, decodedCsv.size)
        assertEquals("serendipity", decodedCsv[0].word)
        assertEquals("意外发现珍奇事物的运气, 机缘巧合", decodedCsv[0].definition)
        assertEquals("She said, \"It was pure\nserendipity!\"", decodedCsv[0].contextSentence)
        assertTrue(decodedCsv[0].resolvedMastered)
        assertFalse(decodedCsv[1].resolvedMastered)

        val md = NotesAndVocabularyExporter.exportVocabularyMarkdown(items)
        assertTrue(md.contains("# 观页生词本"))
        assertTrue(md.contains("- [x] **serendipity** `/ˌser.ənˈdɪp.ə.ti/`"))
        assertTrue(md.contains("- [ ] **ephemeral**"))
        assertTrue(md.contains("*来源：《The Midnight Library》 · Chapter 1*"))
    }

    @Test
    fun `WebDAV v4 extendedData round-trips vocabularyEntries and chapterStudyNotesData`() {
        val localState = LocalSyncSnapshot(
            vocabularyEntries = listOf(
                VocabularyEntryBackupDto(
                    id = "V1",
                    word = "Serendipity",
                    translation = "机缘巧合",
                    isMastered = false,
                    masteryLevel = 1,
                    createdAt = "2026-12-22T10:00:00Z"
                )
            ),
            chapterStudyNotesJson = """{"book1":{"0":"第一章精读总结"}}"""
        )

        val exported = WebDAVSyncMerger.buildPayload(localState, exportedAtIso8601 = "2026-12-22T12:00:00Z")
        assertEquals(4, exported.schemaVersion)
        val encoded = WebDAVBackupJson.encodeToString(NovelReaderBackupPayload.serializer(), exported)
        val decoded = NovelReaderBackupPayload.decodeFromJson(encoded)

        assertEquals(1, decoded.extendedData?.vocabularyEntries?.size)
        assertEquals("Serendipity", decoded.extendedData?.vocabularyEntries?.single()?.word)
        assertFalse(decoded.extendedData?.chapterStudyNotesData.isNullOrBlank())

        // Simulate remote promoting mastery & adding a second vocabulary word
        val remoteWithPromotion = decoded.copy(
            extendedData = decoded.extendedData?.copy(
                vocabularyEntries = listOf(
                    VocabularyEntryBackupDto(
                        id = "V1-OTHER-UUID",
                        word = "serendipity",
                        translation = "机缘巧合",
                        isMastered = true,
                        masteryLevel = 3,
                        createdAt = "2026-12-22T11:00:00Z"
                    ),
                    VocabularyEntryBackupDto(
                        id = "V2",
                        word = "luminous",
                        translation = "发光的",
                        isMastered = false,
                        createdAt = "2026-12-22T11:30:00Z"
                    )
                )
            )
        )

        val merged = WebDAVSyncMerger.mergeRestore(
            localState = localState.copy(chapterStudyNotesJson = null),
            remote = remoteWithPromotion
        )
        assertEquals(2, merged.state.vocabularyEntries.size)
        val serendipity = merged.state.vocabularyEntries.first { it.word.equals("serendipity", ignoreCase = true) }
        assertTrue("Mastery promotion must merge case-insensitively", serendipity.isMastered)
        assertEquals(3, serendipity.masteryLevel)
        assertEquals("""{"book1":{"0":"第一章精读总结"}}""", merged.state.chapterStudyNotesJson)
    }
}
