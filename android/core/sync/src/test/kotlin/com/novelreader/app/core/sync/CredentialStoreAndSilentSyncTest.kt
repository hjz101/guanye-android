package com.novelreader.app.core.sync

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookSourceType
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CredentialStoreAndSilentSyncTest {

    @Test
    fun `AesGcmCredentialCipher encrypts with fresh IVs and binds AAD to account key`() {
        val cipher = AesGcmCredentialCipher.forJvmTesting()
        val secret = "jianguoyun-app-secret-2026"

        val enc1 = cipher.encrypt(secret, associatedData = CredentialAccount.WEBDAV_PASSWORD.key)
        val enc2 = cipher.encrypt(secret, associatedData = CredentialAccount.WEBDAV_PASSWORD.key)
        assertNotEquals("Each encryption must use a fresh random GCM IV", enc1, enc2)
        assertEquals(secret, cipher.decrypt(enc1, associatedData = CredentialAccount.WEBDAV_PASSWORD.key))
        assertEquals(secret, cipher.decrypt(enc2, associatedData = CredentialAccount.WEBDAV_PASSWORD.key))

        // Swapping ciphertext across accounts MUST fail AAD authentication
        try {
            cipher.decrypt(enc1, associatedData = CredentialAccount.CUSTOM_API_TOKEN.key)
            fail("Expected AAD verification failure when decrypting under wrong account key")
        } catch (_: Throwable) {
            // expected AEADBadTagException
        }
    }

    @Test
    fun `InMemoryCredentialStore round-trips all standard accounts cleanly`() {
        val store: CredentialStore = InMemoryCredentialStore()
        assertFalse(store.contains(CredentialAccount.WEBDAV_PASSWORD))
        assertNull(store.get(CredentialAccount.WEBDAV_PASSWORD))

        store.set(CredentialAccount.WEBDAV_PASSWORD, "dav-pass-123")
        store.set(CredentialAccount.CUSTOM_API_TOKEN, "bearer-xyz")
        store.set(CredentialAccount.OPDS_PASSWORD, "opds-pw")

        assertTrue(store.contains(CredentialAccount.WEBDAV_PASSWORD))
        assertEquals("dav-pass-123", store.get(CredentialAccount.WEBDAV_PASSWORD))
        assertEquals("bearer-xyz", store.get(CredentialAccount.CUSTOM_API_TOKEN))
        assertEquals("opds-pw", store.get(CredentialAccount.OPDS_PASSWORD))

        store.remove(CredentialAccount.CUSTOM_API_TOKEN)
        assertNull(store.get(CredentialAccount.CUSTOM_API_TOKEN))

        store.clearAll()
        assertFalse(store.contains(CredentialAccount.WEBDAV_PASSWORD))
    }

    @Test
    fun `WebDAVSilentSyncRunner enforces JSON-only scope and cooldowns`() = runTest {
        var nowMs = 1_766_400_000_000L
        val recordedRequests = mutableListOf<Request>()

        val remotePayloadJson = """
            {
              "schemaVersion": 4,
              "exportedAt": "2026-12-22T11:55:00Z",
              "books": [
                {
                  "id": "REMOTE-BOOK-1",
                  "title": "云端同步书",
                  "author": "测试作者",
                  "sourceTypeRaw": "legadoSource",
                  "currentChapterIndex": 4,
                  "currentCharOffset": 90,
                  "totalChapters": 20,
                  "lastReadAt": "2026-12-22T11:50:00Z"
                }
              ],
              "bookSources": [],
              "replaceRules": []
            }
        """.trimIndent()

        val replies = ArrayDeque(
            listOf(
                // 1. Download GET -> 200 ETag "v1"
                Triple(200, mapOf("ETag" to "\"v1\""), remotePayloadJson),
                // 2. Upload probe GET -> 200 ETag "v1"
                Triple(200, mapOf("ETag" to "\"v1\""), remotePayloadJson),
                // 3. Upload PUT -> 204 ETag "v2"
                Triple(204, mapOf("ETag" to "\"v2\""), "")
            )
        )

        val mockOkHttp = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                recordedRequests.add(req)
                val (code, headers, body) = replies.removeFirst()
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("Mock")
                    .apply { headers.forEach { (k, v) -> header(k, v) } }
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        var persistedState: LocalSyncSnapshot? = null
        val host = object : WebDAVBackgroundSyncHost {
            override suspend fun isAutoSyncEnabled(): Boolean = true
            override suspend fun loadConfig(): WebDAVConfigSnapshot = WebDAVConfigSnapshot(
                serverURL = "https://dav.example.com/dav/",
                username = "alice",
                password = "secret"
            )

            // Even if user enabled ALL (including localBooks = true), silent sync MUST strip localBooks
            override suspend fun loadBackupScope(): WebDAVBackupScope = WebDAVBackupScope.ALL
            override suspend fun snapshotLocalState(): LocalSyncSnapshot = LocalSyncSnapshot(
                books = listOf(
                    BookEntity(
                        id = "LOCAL-BOOK-1",
                        title = "本地书",
                        sourceTypeRaw = BookSourceType.LEGADO_SOURCE.rawValue
                    )
                )
            )

            override suspend fun persistMergedState(state: LocalSyncSnapshot) {
                persistedState = state
            }

            override fun createClient(config: WebDAVConfigSnapshot): WebDAVClient =
                WebDAVClient(config = config, httpClient = mockOkHttp)
        }

        val runner = WebDAVSilentSyncRunner(clockMs = { nowMs })
        val first = runner.runSilentMergeSync(host = host, trigger = "退出阅读")
        assertTrue("Expected Succeeded, got $first", first is WebDAVBackgroundSyncStatus.Succeeded)
        val succeeded = first as WebDAVBackgroundSyncStatus.Succeeded
        assertFalse("Silent background sync must never upload localBooks", succeeded.scopeUsed.localBooks)
        assertEquals(2, persistedState?.books?.size)
        // Only novelreader_backup.json was touched — never ThemeAssets/ or LocalBooks/
        assertTrue(recordedRequests.all { it.url.encodedPath.endsWith("/novelreader_backup.json") })

        // Immediate second attempt within 30s cooldown MUST be skipped without network calls
        nowMs += 10_000L
        val second = runner.runSilentMergeSync(host = host, trigger = "重复触发")
        assertTrue("Expected Skipped within cooldown, got $second", second is WebDAVBackgroundSyncStatus.Skipped)
        assertEquals(3, recordedRequests.size)
    }
}
