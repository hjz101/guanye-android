package com.novelreader.app.core.providers

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuditSecurityHardeningTest {

    @Test
    fun `WebView and SSRF URL guard blocks file, content, javascript, loopback, and link-local URLs`() {
        assertFalse(AndroidBackstageWebViewFetcher.isAllowedWebViewUrl("file:///data/data/com.novelreader.app/shared_prefs/a.xml"))
        assertFalse(AndroidBackstageWebViewFetcher.isAllowedWebViewUrl("content://com.android.providers.downloads.documents/document/1"))
        assertFalse(AndroidBackstageWebViewFetcher.isAllowedWebViewUrl("javascript:alert(1)"))
        assertFalse(AndroidBackstageWebViewFetcher.isAllowedWebViewUrl("http://127.0.0.1:8765/theme"))
        assertFalse(AndroidBackstageWebViewFetcher.isAllowedWebViewUrl("http://localhost:8080/upload"))
        assertFalse(AndroidBackstageWebViewFetcher.isAllowedWebViewUrl("http://[::1]:8765/theme"))
        assertFalse(AndroidBackstageWebViewFetcher.isAllowedWebViewUrl("http://169.254.169.254/latest/meta-data/"))

        assertTrue(AndroidBackstageWebViewFetcher.isAllowedWebViewUrl("https://book.example.com/chapter/1"))
        assertTrue(AndroidBackstageWebViewFetcher.isAllowedWebViewUrl("http://legacy-source.example.org/search"))
    }

    @Test
    fun `LegadoNetworkClient blocks loopback SSRF by default`() {
        val client = LegadoNetworkClient()
        val fetchFailed = runCatching {
            runBlocking { client.fetch("http://127.0.0.1:8765/state", baseUrl = "http://127.0.0.1:8765") }
        }.isFailure
        assertTrue("Expected LegadoNetworkClient.fetch to reject 127.0.0.1 by default", fetchFailed)

        val directFailed = runCatching {
            LegadoNetworkClient.fetchDirectHttp("GET", "http://127.0.0.1:8765/state")
        }.isFailure
        assertTrue("Expected fetchDirectHttp to reject 127.0.0.1 by default", directFailed)
    }

    @Test
    fun `readBodyUpTo enforces streaming byte cap`() {
        val small = ByteArray(128) { 0x41 }.toResponseBody("text/plain".toMediaType())
        val read = LegadoNetworkClient.readBodyUpTo(small, maxBytes = 256)
        assertEquals(128, read.size)

        val oversized = ByteArray(1024) { 0x42 }.toResponseBody("text/plain".toMediaType())
        val failed = runCatching {
            LegadoNetworkClient.readBodyUpTo(oversized, maxBytes = 512)
        }.isFailure
        assertTrue("Expected oversized response body to throw", failed)
    }
}
