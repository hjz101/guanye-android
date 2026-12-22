package com.novelreader.app.core.providers

import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.model.ChapterMeta
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

class CustomAPIAndOPDSTest {

    @Test
    fun customApiDecodeListHandlesRawArrayItemsAndDataEnvelopes() {
        val rawArray = """[{"id":"1","title":"诡秘之主","author":"乌贼"}]"""
        val itemsWrap = """{"items":[{"id":"2","title":"凡人修仙传"}]}"""
        val dataWrap = """{"data":[{"id":"3","title":"剑来","author":"烽火戏诸侯"}]}"""

        val r1 = CustomAPIProvider.decodeList(APIBookDto.serializer(), rawArray)
        val r2 = CustomAPIProvider.decodeList(APIBookDto.serializer(), itemsWrap)
        val r3 = CustomAPIProvider.decodeList(APIBookDto.serializer(), dataWrap)

        assertEquals(1, r1.size)
        assertEquals("诡秘之主", r1[0].title)
        assertEquals("凡人修仙传", r2[0].title)
        assertEquals("剑来", r3[0].title)
    }

    @Test
    fun customApiProviderSendsBearerTokenAndFetchesSearchChaptersAndContent() = runTest {
        val capturedAuthHeaders = CopyOnWriteArrayList<String?>()
        val running = AtomicBoolean(true)
        val server = ServerSocket(0)
        val port = server.localPort

        val serverThread = Thread {
            while (running.get() && !server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { client ->
                    val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))
                    val reqLine = reader.readLine() ?: return@use
                    val path = reqLine.split(' ').getOrNull(1).orEmpty()
                    var auth: String? = null
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.lowercase().startsWith("authorization:")) {
                            auth = line.substringAfter(':').trim()
                        }
                    }
                    capturedAuthHeaders.add(auth)

                    val body = when {
                        path.startsWith("/api/v1/books/search") ->
                            """{"items":[{"id":"b42","title":"雪中悍刀行","author":"烽火","latestChapter":"大结局"}]}"""
                        path == "/api/v1/books/b42/chapters" ->
                            """{"data":[{"id":"c1","index":0,"title":"第一章 小二上酒"}]}"""
                        path == "/api/v1/chapters/c1/content" ->
                            """{"content":"江湖是一张珠帘。"}"""
                        else -> """{}"""
                    }
                    val bytes = body.toByteArray(StandardCharsets.UTF_8)
                    val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                    client.getOutputStream().write(resp.toByteArray(StandardCharsets.UTF_8))
                    client.getOutputStream().write(bytes)
                    client.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val provider = CustomAPIProvider(CustomAPIConfig("http://127.0.0.1:$port", bearerToken = "secret-token"))
            val results = provider.search("雪中")
            assertEquals(1, results.size)
            assertEquals("雪中悍刀行", results[0].title)
            assertEquals(BookSourceType.CUSTOM_API, results[0].sourceType)

            val book = BookDescriptor(id = "local-1", title = "雪中悍刀行", sourceType = BookSourceType.CUSTOM_API, sourceIdentifier = "b42")
            val chapters = provider.fetchChapters(book)
            assertEquals(1, chapters.size)
            assertEquals("第一章 小二上酒", chapters[0].title)

            val content = provider.fetchContent(book, ChapterMeta(0, "第一章 小二上酒", url = "c1"))
            assertEquals("江湖是一张珠帘。", content)

            assertEquals(3, capturedAuthHeaders.size)
            assertTrue(capturedAuthHeaders.all { it == "Bearer secret-token" })
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }
    }

    @Test
    fun opdsFeedParserExtractsEntriesNavigationAcquisitionAndOpenSearch() {
        val atomXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>观页私有书库</title>
              <link rel="search" type="application/opensearchdescription+xml" href="/opds/opensearch.xml"/>
              <link rel="next" href="/opds/catalog?page=2"/>
              <entry>
                <id>urn:book:101</id>
                <title>三体</title>
                <author><name>刘慈欣</name></author>
                <summary>地球往事三部曲</summary>
                <updated>2026-12-20T10:00:00Z</updated>
                <link rel="http://opds-spec.org/image/thumbnail" type="image/jpeg" href="/covers/101.jpg"/>
                <link rel="http://opds-spec.org/acquisition" type="application/epub+zip" href="/download/101.epub" title="下载 EPUB"/>
                <link rel="subsection" type="application/atom+xml;profile=opds-catalog" href="/opds/series/101"/>
              </entry>
            </feed>
        """.trimIndent()

        val feed = OPDSFeedParser.parse(atomXml)
        assertNotNull(feed)
        assertEquals("观页私有书库", feed!!.title)
        assertEquals("/opds/opensearch.xml", feed.searchDescription)
        assertEquals("/opds/catalog?page=2", feed.nextPage)
        assertEquals(1, feed.entries.size)

        val entry = feed.entries[0]
        assertEquals("urn:book:101", entry.id)
        assertEquals("三体", entry.title)
        assertEquals("刘慈欣", entry.author)
        assertEquals("地球往事三部曲", entry.subtitle)
        assertEquals(1, entry.acquisitionLinks.size)
        assertEquals("https://books.example.com/download/101.epub", entry.acquisitionLinks[0].absoluteUrl("https://books.example.com/opds/root"))
        assertEquals(1, entry.navigationLinks.size)
        assertEquals("/covers/101.jpg", entry.thumbnail?.href)

        val openSearchXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/">
              <Url type="application/atom+xml;profile=opds-catalog;kind=acquisition" template="/opds/search?q={searchTerms}"/>
            </OpenSearchDescription>
        """.trimIndent()
        val tpl = OPDSOpenSearchParser.template(openSearchXml.toByteArray(StandardCharsets.UTF_8), "https://books.example.com/opds/opensearch.xml")
        assertEquals("https://books.example.com/opds/search?q={searchTerms}", tpl)

        // Credentials over plain remote HTTP must be blocked; HTTPS allowed
        assertFalse(OPDSClient.isSafeForCredentials("http://remote.example.com/opds".toHttpUrl(), hasCredentials = true))
        assertTrue(OPDSClient.isSafeForCredentials("https://remote.example.com/opds".toHttpUrl(), hasCredentials = true))
    }
}
