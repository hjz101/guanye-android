package com.novelreader.app.core.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class ProvidersWave1Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun qingYueTtsRuntimeBridgeIsolatesCredentialsCookiesAndBuildsRequests() {
        val cookieJar = LegadoCookieJar()
        val credStore = InMemoryQingYueCredentialStore()
        val bridge = QingYueTtsRuntimeBridge(cookieJar = cookieJar, credentialStore = credStore)

        val p1 = QingYueTtsConfig(
            id = "voice-a",
            name = "青衫男声",
            endpointUrl = "https://tts-a.example.com/synth",
            voiceId = "zh-CN-YunxiNeural",
            speechRate = 1.1,
            customHeaders = mapOf("X-Client" to "Guanye")
        )
        val p2 = QingYueTtsConfig(
            id = "voice-b",
            name = "温婉女声",
            endpointUrl = "https://tts-b.example.com/synth",
            voiceId = "zh-CN-XiaoxiaoNeural"
        )
        bridge.registerProfile(p1)
        bridge.registerProfile(p2)
        bridge.activeReadBook = QingYueReadBookSnapshot(name = "雪中悍刀行", durChapterIndex = 12, chapterTitle = "第十三章")

        bridge.saveProfileCredentials("voice-a", mapOf("apiKey" to "secret-key-a"))
        bridge.setProfileCookie("voice-a", "tts_sid=cookie_a")
        bridge.saveProfileCredentials("voice-b", mapOf("apiKey" to "secret-key-b"))

        val reqA = bridge.buildSynthesisRequest("voice-a", "小二，上酒！")
        assertEquals("https://tts-a.example.com/synth", reqA.url)
        assertEquals("Bearer secret-key-a", reqA.headers["Authorization"])
        assertEquals("tts_sid=cookie_a", reqA.headers["Cookie"])
        assertEquals("Guanye", reqA.headers["X-Client"])
        assertTrue(reqA.bodyJson.contains("雪中悍刀行"))

        // Profile B must never see Profile A's cookies or credentials
        val reqB = bridge.buildSynthesisRequest("voice-b", "测试隔离")
        assertEquals("Bearer secret-key-b", reqB.headers["Authorization"])
        assertNull(reqB.headers["Cookie"])

        // Removing profile purges credentials and cookies
        assertTrue(bridge.removeProfile("voice-a"))
        assertTrue(credStore.readCredentials(p1.effectiveSourceKey).isEmpty())
        assertEquals("", cookieJar.getCookieHeader(p1.effectiveSourceKey, p1.endpointUrl))
    }

    @Test
    fun audioExcerptClipStoreSniffsFormatSavesPersistsAndDeletes() {
        val dir = File(tempFolder.root, "audio-clips")
        val store = AudioExcerptClipStore(dir)

        val wavBytes = byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x00, 0x01, 0x02, 0x03)
        val m4aBytes = byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70)
        assertEquals("wav", AudioExcerptClipStore.sniffFileExtension(wavBytes))
        assertEquals("m4a", AudioExcerptClipStore.sniffFileExtension(m4aBytes))
        assertEquals("mp3", AudioExcerptClipStore.sniffFileExtension(byteArrayOf(0x49, 0x44, 0x33, 0x04)))

        val saved = store.saveClip(
            audioBytes = wavBytes,
            noteId = "note-1",
            voiceLabel = "云希",
            bookId = "book-1",
            bookTitle = "剑来",
            chapterIndex = 3,
            chapterTitle = "第四章",
            excerptText = "遇事不决，可问春风。",
            durationHintSeconds = 65.0
        )
        assertEquals("note-1.wav", saved.fileName)
        assertEquals("1:05", saved.formattedDuration)
        assertNotNull(store.clipFile("note-1"))

        // Reload from disk verifies JSON index persistence
        val reloaded = AudioExcerptClipStore(dir)
        assertEquals(1, reloaded.listForBook("book-1").size)
        assertEquals("遇事不决，可问春风。", reloaded.getClip("note-1")?.excerptText)

        assertTrue(reloaded.deleteClip("note-1"))
        assertNull(reloaded.getClip("note-1"))
        assertFalse(File(dir, "note-1.wav").exists())
    }

    @Test
    fun ttsAudiobookExporterBuildsChapterMarkedBundleAndFfmetadata() {
        val segDir = File(tempFolder.root, "segs").apply { mkdirs() }
        val seg1 = File(segDir, "s1.mp3").apply { writeBytes(ByteArray(2048) { 0x11 }) }
        val seg2 = File(segDir, "s2.mp3").apply { writeBytes(ByteArray(2048) { 0x22 }) }
        val seg3 = File(segDir, "s3.mp3").apply { writeBytes(ByteArray(2048) { 0x33 }) }

        val result = TtsAudiobookExporter.exportAudiobookBundle(
            bookTitle = "雪中:悍刀行/测试",
            author = "烽火戏诸侯",
            chapters = listOf(
                TtsAudiobookChapterInput(0, "第一章 小二上酒", listOf(seg1, seg2), listOf(12.5, 17.5)),
                TtsAudiobookChapterInput(1, "第二章 北凉世子", listOf(seg3), listOf(20.0))
            ),
            outputDirectory = File(tempFolder.root, "out"),
            coverImageBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        )

        assertTrue(result.bundleFile.exists())
        assertEquals(3, result.includedSegments)
        assertEquals(50.0, result.totalDurationSeconds, 0.001)
        assertEquals(2, result.chapterMarkers.size)
        assertEquals(0.0, result.chapterMarkers[0].startSeconds, 0.001)
        assertEquals(30.0, result.chapterMarkers[1].startSeconds, 0.001)

        val ffmeta = result.manifest.toFfmetadataChapters()
        assertTrue(ffmeta.contains(";FFMETADATA1"))
        assertTrue(ffmeta.contains("START=30000"))
        assertTrue(ffmeta.contains("END=50000"))
        assertTrue(ffmeta.contains("title=第二章 北凉世子"))

        ZipFile(result.bundleFile).use { zip ->
            assertNotNull(zip.getEntry("manifest.json"))
            assertNotNull(zip.getEntry("chapters.ffmetadata"))
            assertNotNull(zip.getEntry("playlist.m3u8"))
            assertNotNull(zip.getEntry("cover.jpg"))
            assertNotNull(zip.getEntry("segments/ch_0000_seg_0000.mp3"))
            assertNotNull(zip.getEntry("segments/ch_0001_seg_0000.mp3"))
        }
    }
}
