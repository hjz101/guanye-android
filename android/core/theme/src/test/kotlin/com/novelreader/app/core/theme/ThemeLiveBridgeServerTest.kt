package com.novelreader.app.core.theme

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Base64

class ThemeLiveBridgeServerTest {

    private fun httpRequest(
        port: Int,
        method: String,
        path: String,
        token: String? = null,
        body: String? = null
    ): Pair<Int, String> {
        val conn = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 3000
        conn.readTimeout = 3000
        if (token != null) {
            conn.setRequestProperty("Authorization", "Bearer $token")
        }
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
        }
        val code = conn.responseCode
        val stream = if (code >= 400) conn.errorStream else conn.inputStream
        val respBody = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()
        return code to respBody
    }

    @Test
    fun endToEndLiveBridgeAuthPatchAssetSaveAndAliases() {
        val tempDir = Files.createTempDirectory("live_bridge_test_").toFile()
        val store = InMemoryThemeLiveBridgeStore(ThemeAssetStore(tempDir))
        val coordinator = ThemeLiveBridgeCoordinator(store)
        val started = coordinator.start(preferredPort = 0, fixedToken = "654321")

        try {
            val port = started.port
            val token = started.token
            assertTrue(port > 0)
            assertEquals("654321", token)

            // 1. Missing token -> 401
            val (unauthCode, _) = httpRequest(port, "GET", "/api/ping", token = null)
            assertEquals(401, unauthCode)

            // 2. Disallowed Host header (DNS rebinding guard) -> 403
            Socket("127.0.0.1", port).use { sock ->
                val raw = "GET /api/ping HTTP/1.1\r\nHost: evil.attacker.com\r\nAuthorization: Bearer $token\r\n\r\n"
                sock.getOutputStream().write(raw.toByteArray(StandardCharsets.UTF_8))
                sock.getOutputStream().flush()
                val statusLine = BufferedReader(InputStreamReader(sock.getInputStream())).readLine()
                assertTrue("Expected 403 Forbidden, got: $statusLine", statusLine.contains("403"))
            }

            // 3. Health & ping routes with Bearer and query token
            val (pingCode, pingBody) = httpRequest(port, "GET", "/api/ping", token = token)
            assertEquals(200, pingCode)
            assertTrue(pingBody.contains("\"ok\":true"))

            val (healthCode, healthBody) = httpRequest(port, "GET", "/health?token=$token", token = null)
            assertEquals(200, healthCode)
            assertTrue(healthBody.contains("\"platform\":\"android\""))

            // 4. Get current theme (/api/theme/current and /theme)
            val (curCode, curBody) = httpRequest(port, "GET", "/theme", token = token)
            assertEquals(200, curCode)
            assertTrue(curBody.contains("builtin.pureGlass"))

            // 5. Patch built-in theme -> auto-forks editable draft & applies accent
            val patchJson = """{"name":"青瓷联调","patch":{"chrome":{"accentHex":"#0F766E","cardCornerRadius":24}}}"""
            val (patchCode, patchBody) = httpRequest(port, "POST", "/theme/patch", token = token, body = patchJson)
            assertEquals(200, patchCode)
            assertTrue(patchBody.contains("青瓷联调"))
            assertFalse(store.activePack.isBuiltIn)
            assertEquals("#0F766E", store.activePack.chrome.accentHex)
            assertEquals(24.0, store.activePack.chrome.cardCornerRadius, 0.001)

            // 6. Switch appearance mode
            val (appCode, _) = httpRequest(port, "POST", "/api/theme/appearance", token = token, body = """{"mode":"dark"}""")
            assertEquals(200, appCode)
            assertEquals(AppAppearanceMode.DARK, store.appearanceMode)

            // 7. Upload PNG asset & fetch it back
            val pngBytes = byteArrayOf(
                0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
            )
            val b64 = Base64.getEncoder().encodeToString(pngBytes)
            val uploadBody = """{"slot":"chrome_bg","filename":"wall.png","dataBase64":"$b64"}"""
            val (upCode, upResp) = httpRequest(port, "POST", "/api/theme/asset", token = token, body = uploadBody)
            assertEquals(200, upCode)
            val savedName = ThemePackJson.parseToJsonElement(upResp).jsonObject["filename"]!!.jsonPrimitive.content
            assertEquals(savedName, store.activePack.chrome.backgroundImageFilename)

            val (getAssetCode, _) = httpRequest(port, "GET", "/api/theme/asset?name=$savedName", token = token)
            assertEquals(200, getAssetCode)

            // 8. Save finalized theme
            val (saveCode, _) = httpRequest(port, "POST", "/theme/save", token = token, body = """{"name":"定稿青瓷","author":"观页设计"}""")
            assertEquals(200, saveCode)
            assertEquals("定稿青瓷", store.activePack.name)
            assertEquals("观页设计", store.activePack.tagline)
        } finally {
            coordinator.stop()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun deepMergeMergesNestedObjectsAndDeletesNullKeys() {
        val base = buildJsonObject {
            put("name", "Base")
            put("chrome", buildJsonObject {
                put("accentHex", "#111111")
                put("canvasTintHex", "#EEEEEE")
            })
        }
        val patch = buildJsonObject {
            put("chrome", buildJsonObject {
                put("accentHex", "#222222")
                put("canvasTintHex", JsonNull)
            })
        }

        val merged = ThemeLiveBridgeCoordinator.deepMerge(base, patch)
        assertEquals("Base", merged["name"]?.jsonPrimitive?.content)
        val chrome = merged["chrome"]!!.jsonObject
        assertEquals("#222222", chrome["accentHex"]?.jsonPrimitive?.content)
        assertFalse("JsonNull should delete key", chrome.containsKey("canvasTintHex"))
    }
}
