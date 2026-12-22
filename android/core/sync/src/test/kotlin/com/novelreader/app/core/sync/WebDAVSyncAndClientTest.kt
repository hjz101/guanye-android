package com.novelreader.app.core.sync

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookSourceEntity
import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.model.ChapterMeta
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class WebDAVSyncAndClientTest {

    @Serializable
    private data class ExpectedTxtFixture(
        val totalUtf8Bytes: Int,
        val chapters: List<ChapterMeta>
    )

    private fun repoRoot(): File {
        val start = File(System.getProperty("user.dir") ?: ".")
        return generateSequence(start.absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "contracts/README.md").isFile }
            ?: error("Could not locate repository root from ${start.absolutePath}")
    }

    @Test
    fun `decodes golden webdav-v4-sample fixture and verifies schema fields`() {
        val sampleFile = File(repoRoot(), "contracts/fixtures/webdav-v4-sample.json")
        assertTrue("Missing golden fixture: ${sampleFile.absolutePath}", sampleFile.isFile)

        val payload = NovelReaderBackupPayload.decodeFromJson(sampleFile.readText(Charsets.UTF_8))
        assertEquals(4, payload.schemaVersion)
        assertEquals("2026-12-22T12:00:00Z", payload.exportedAt)
        assertEquals(2, payload.books.size)
        assertEquals("legadoSource", payload.books[0].sourceTypeRaw)
        assertEquals(1, payload.books[0].bookmarks.size)
        assertEquals("localTXT", payload.books[1].sourceTypeRaw)
        assertEquals(TxtChapterRuleDto.Automatic, payload.books[1].txtChapterConfiguration?.rule)
        assertEquals(TxtChapterRuleDto.Automatic, payload.books[1].txtDirectoryIdentity?.rule)
        assertEquals(1, payload.bookSources.size)
        assertEquals(1, payload.replaceRules.size)
        assertEquals("builtin.mistCeladon", payload.themes?.activePackID)
        assertEquals(1, payload.notes.size)
        assertEquals(1, payload.readingSessions.size)
        assertEquals(2, payload.preferences?.chapterPreloadCount)
        assertEquals(true, payload.preferences?.tabBarFourPlusOneEnabled)
        assertEquals("mistCeladon", payload.extendedData?.readerSettings?.appSkinRaw)
    }

    @Test
    fun `leniently parses legacy tabBarFourPlusOneEnabled false, ignores on restore, emits true on export`() {
        val legacyJson = """
            {
              "schemaVersion": 4,
              "exportedAt": "2026-12-22T12:00:00Z",
              "books": [],
              "bookSources": [],
              "replaceRules": [],
              "preferences": {
                "chapterPreloadCount": 3,
                "tabBarFourPlusOneEnabled": false
              }
            }
        """.trimIndent()

        val decoded = NovelReaderBackupPayload.decodeFromJson(legacyJson)
        assertEquals(false, decoded.preferences?.tabBarFourPlusOneEnabled)

        val merged = WebDAVSyncMerger.mergeRestore(LocalSyncSnapshot(), decoded)
        assertTrue("Android Dock must remain fixed 4+1", merged.effectiveDockFourPlusOne)
        assertEquals(3, merged.restoredChapterPreloadCount)

        val exported = WebDAVSyncMerger.buildPayload(merged.state)
        assertEquals(4, exported.schemaVersion)
        assertEquals(true, exported.preferences?.tabBarFourPlusOneEnabled)
    }

    @Test
    fun `mergeRestore preserves local source edits and quarantines mismatched localTXT into pendingTXTRecoveries`() {
        val sampleFile = File(repoRoot(), "contracts/fixtures/webdav-v4-sample.json")
        val remote = NovelReaderBackupPayload.decodeFromJson(sampleFile.readText(Charsets.UTF_8))

        val localState = LocalSyncSnapshot(
            bookSources = listOf(
                BookSourceEntity(
                    sourceURL = "https://demo.example.com",
                    name = "本地魔改源",
                    groupName = "自用",
                    enabled = false,
                    rawJSON = """{"localEdit":true}"""
                )
            )
        )

        val merged = WebDAVSyncMerger.mergeRestore(localState, remote)
        // Online book added; local TXT book with missing local file quarantined into pendingTXTRecoveries
        assertEquals(1, merged.summary.booksAdded)
        assertEquals(1, merged.summary.bookmarksAdded)
        assertEquals(1, merged.summary.pendingTXTRecoveries)
        assertEquals(listOf("本地样例小说"), merged.summary.localBooksRequiringImport)
        assertEquals(1, merged.state.pendingTxtRecoveries.size)

        // Local source edits preserved (0 merged, 1 skipped)
        assertEquals(0, merged.summary.sourcesMerged)
        assertEquals(1, merged.summary.sourcesSkipped)
        assertEquals("本地魔改源", merged.state.bookSources.single().name)
        assertEquals("""{"localEdit":true}""", merged.state.bookSources.single().rawJSON)

        // Replace rule, note, and reading session merged
        assertEquals(1, merged.summary.rulesMerged)
        assertEquals(1, merged.summary.notesAdded)
        assertEquals(1, merged.summary.sessionsAdded)
    }

    @Test
    fun `mergeRestore restores localTXT progress when TXTDirectoryIdentity SHA256 matches exactly`() {
        val txtFile = File(repoRoot(), "contracts/fixtures/txt-chapters-sample.txt")
        val expectedFile = File(repoRoot(), "contracts/fixtures/txt-chapters-expected.json")
        val expected = WebDAVBackupJson
            .decodeFromString(ExpectedTxtFixture.serializer(), expectedFile.readText(Charsets.UTF_8))

        val identity = TxtDirectoryIdentityDto.compute(
            normalizedTxtBytes = txtFile.readBytes(),
            chapters = expected.chapters,
            rule = TxtChapterRuleDto.Automatic
        )

        val localBook = BookEntity(
            id = "LOCAL-TXT-BOOK-1",
            title = "本地样例小说",
            author = "本地导入",
            sourceTypeRaw = BookSourceType.LOCAL_TXT.rawValue,
            currentChapterIndex = 0,
            currentCharOffset = 0,
            totalChapters = expected.chapters.size,
            lastReadAt = 1_700_000_000_000L
        )
        val remote = NovelReaderBackupPayload(
            schemaVersion = 4,
            exportedAt = "2026-12-22T12:00:00Z",
            books = listOf(
                BookBackupDto(
                    id = "REMOTE-UUID-DIFF",
                    title = "本地样例小说",
                    author = "本地导入",
                    sourceTypeRaw = BookSourceType.LOCAL_TXT.rawValue,
                    currentChapterIndex = 3,
                    currentCharOffset = 42,
                    totalChapters = expected.chapters.size,
                    lastReadAt = "2026-12-22T11:50:00Z",
                    txtChapterConfiguration = TxtChapterConfigurationDto(TxtChapterRuleDto.Automatic),
                    txtDirectoryIdentity = identity
                )
            )
        )

        val merged = WebDAVSyncMerger.mergeRestore(
            localState = LocalSyncSnapshot(books = listOf(localBook)),
            remote = remote,
            localTxtIdentities = mapOf(localBook.id to identity)
        )
        assertEquals(1, merged.summary.booksUpdated)
        assertEquals(0, merged.summary.pendingTXTRecoveries)
        assertEquals(3, merged.state.books.single().currentChapterIndex)
        assertEquals(42, merged.state.books.single().currentCharOffset)
    }

    @Test
    fun `rejects unsupported backup schemaVersion`() {
        val futureJson = """{"schemaVersion":99,"exportedAt":"2026-12-22T12:00:00Z"}"""
        try {
            NovelReaderBackupPayload.decodeFromJson(futureJson)
            fail("Expected IllegalArgumentException for schemaVersion 99")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun `WebDAVClient rejects cleartext http and enforces conditional ETag locking`() = runTest {
        val httpClient = WebDAVClient(
            config = WebDAVConfigSnapshot(
                serverURL = "http://insecure.example.com/dav/",
                username = "alice",
                password = "secret"
            )
        )
        try {
            httpClient.folderUrl()
            fail("Expected NotConfigured for cleartext HTTP")
        } catch (_: WebDAVException.NotConfigured) {
            // expected
        }

        val recorded = mutableListOf<Request>()
        val responses = ArrayDeque(
            listOf(
                // Upload 1: brand-new remote (GET 404 -> PUT 201 ETag "v1")
                MockReply(404),
                MockReply(201, mapOf("ETag" to "\"v1\"")),
                // Upload 2: known base "v1" matches remote (GET 200 "v1" -> PUT 204 "v2")
                MockReply(200, mapOf("ETag" to "\"v1\"")),
                MockReply(204, mapOf("ETag" to "\"v2\"")),
                // Upload 3: remote diverged to "v3" -> MUST fail without issuing PUT
                MockReply(200, mapOf("ETag" to "\"v3\"")),
                // Upload 4: weak ETag -> MUST fail without issuing PUT
                MockReply(200, mapOf("ETag" to "W/\"weak\""))
            )
        )

        val mockOkHttp = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                recorded.add(req)
                val next = responses.removeFirst()
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(next.code)
                    .message("Mock")
                    .apply {
                        next.headers.forEach { (k, v) -> header(k, v) }
                    }
                    .body(next.body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val client = WebDAVClient(
            config = WebDAVConfigSnapshot(
                serverURL = "https://dav.example.com/dav/",
                username = "alice",
                password = "app-password",
                remoteFolder = "NovelReader"
            ),
            httpClient = mockOkHttp
        )
        val payload = NovelReaderBackupPayload(schemaVersion = 4, exportedAt = "2026-12-22T12:00:00Z")

        val v1 = client.uploadBackup(payload)
        assertEquals(WebDAVRemoteVersion.ETag("\"v1\""), v1)
        val firstPut = recorded.last { it.method == "PUT" }
        assertEquals("*", firstPut.header("If-None-Match"))
        assertNull(firstPut.header("If-Match"))
        assertTrue(firstPut.header("Authorization")!!.startsWith("Basic "))

        val v2 = client.uploadBackup(payload)
        assertEquals(WebDAVRemoteVersion.ETag("\"v2\""), v2)
        val secondPut = recorded.last { it.method == "PUT" }
        assertEquals("\"v1\"", secondPut.header("If-Match"))

        val putCountBeforeConflicts = recorded.count { it.method == "PUT" }
        try {
            client.uploadBackup(payload)
            fail("Expected ConflictError on diverged remote ETag")
        } catch (_: WebDAVException.ConflictError) {
            // expected
        }
        try {
            client.uploadBackup(payload)
            fail("Expected ConflictError on weak ETag")
        } catch (_: WebDAVException.ConflictError) {
            // expected
        }
        assertEquals(putCountBeforeConflicts, recorded.count { it.method == "PUT" })
    }

    private data class MockReply(
        val code: Int,
        val headers: Map<String, String> = emptyMap(),
        val body: String = ""
    )
}
