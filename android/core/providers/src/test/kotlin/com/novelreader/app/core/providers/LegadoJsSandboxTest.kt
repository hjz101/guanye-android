package com.novelreader.app.core.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.nio.charset.StandardCharsets

class LegadoJsSandboxTest {

    @Test
    fun evaluatesAtJsTagJsTemplateExpressionsAndJavaBindings() {
        val sandbox = LegadoJsSandbox()
        val source = LegadoBookSource(
            bookSourceUrl = "https://demo.example.com",
            bookSourceName = "JS 书源",
            jsLib = "function cleanTitle(s){ return String(s || '').replace(/^【.*?】/, '').trim(); }"
        )
        val engine = LegadoRuleEngine(
            baseUrl = source.bookSourceUrl,
            keyword = "诡秘",
            page = 2,
            jsEvaluator = sandbox,
            source = source
        )

        val html = "<div class='card'><a href='/b/1'>【热推】诡秘之主</a><span class='code'>4775616e7965</span></div>"

        // 1. `@js:` pipeline calling source.jsLib function
        val title = engine.evaluateString("a@text@js:cleanTitle(result)", html)
        assertEquals("诡秘之主", title)

        // 2. `<js>...</js>` with java.base64Encode / base64Decode / md5Encode / hexDecodeToString
        val encoded = engine.evaluateString("<js>java.base64Encode('观页')</js>", html)
        assertEquals("观页", engine.evaluateString("<js>java.base64Decode('$encoded')</js>", html))
        assertEquals(32, engine.evaluateString("<js>java.md5Encode('guanye')</js>", html).length)
        assertEquals(16, engine.evaluateString("<js>java.md5Encode16('guanye')</js>", html).length)
        assertEquals("Guanye", engine.evaluateString(".code@text<js>java.hexDecodeToString(result)</js>", html))

        // 3. `java.put` / `java.get` + `java.getString` + `source.getKey()`
        val combined = engine.evaluateString(
            "<js>java.put('k', java.getString('a@href')); source.getKey() + java.get('k');</js>",
            html
        )
        assertEquals("https://demo.example.com/b/1", combined)

        // 4. JS expression inside `{{...}}` template
        val tpl = engine.evaluateString("https://demo.example.com/p/{{page + 1}}?q={{java.base64Encode(key)}}", html)
        assertTrue(tpl.startsWith("https://demo.example.com/p/3?q="))

        // 5. Verify zero Java reflection escape inside QuickJS VM
        val noReflection = engine.evaluateString(
            "<js>(typeof Packages === 'undefined' && typeof java.lang === 'undefined') ? 'safe' : 'unsafe'</js>",
            html
        )
        assertEquals("safe", noReflection)
    }

    @Test
    fun javaAjaxFetchesLoopbackEndpointAndTimeoutInterruptsInfiniteLoop() {
        val server = ServerSocket(0)
        val port = server.localPort
        val thread = Thread {
            runCatching {
                server.accept().use { sock ->
                    val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val body = "AJAX_OK_PAYLOAD".toByteArray(StandardCharsets.UTF_8)
                    val head = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                    sock.getOutputStream().write(head.toByteArray(StandardCharsets.UTF_8))
                    sock.getOutputStream().write(body)
                    sock.getOutputStream().flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val sandbox = LegadoJsSandbox(defaultTimeoutMs = 300L)
            val engine = LegadoRuleEngine(
                baseUrl = "http://127.0.0.1:$port",
                jsEvaluator = sandbox,
                networkClient = LegadoNetworkClient(allowLoopbackForTesting = true)
            )
            val ajaxResp = engine.evaluateString("<js>java.ajax('/ping')</js>", "")
            assertEquals("AJAX_OK_PAYLOAD", ajaxResp)

            // Infinite loop must be interrupted cleanly by QuickJS timeout
            try {
                engine.evaluateString("<js>while(true){}</js>", "")
                fail("Expected BookProviderException.Timeout for infinite loop")
            } catch (_: BookProviderException.Timeout) {
                // expected
            }
        } finally {
            runCatching { server.close() }
            thread.join(1000)
        }
    }
}
