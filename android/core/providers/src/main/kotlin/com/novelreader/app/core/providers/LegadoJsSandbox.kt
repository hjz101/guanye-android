package com.novelreader.app.core.providers

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.QuickJsInterruptedException
import com.dokar.quickjs.binding.define
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Native QuickJS-backed sandboxed JS evaluator for Legado 3.0 rules (`@js:`, `<js>...</js>`, `{{...}}`).
 *
 * Security & isolation guarantees:
 * - Runs inside a fresh, memory-capped (`16 MiB` heap, `512 KiB` stack) QuickJS native C VM per evaluation.
 * - Zero Java reflection exposure (no `java.lang.Runtime`, `Packages`, or classloader bridge).
 * - Hard native execution timeout (`evaluationTimeoutMillis`) interrupts infinite loops (`while(true){}`).
 * - Exposes only explicit Legado bindings: `java.*`, `source`, `book`, `cookie`, `result`, `baseUrl`, `key`, `page`.
 */
class LegadoJsSandbox(
    private val defaultTimeoutMs: Long = LegadoJsContext.DEFAULT_JS_TIMEOUT_MS,
    private val memoryLimitBytes: Long = DEFAULT_MEMORY_LIMIT_BYTES,
    private val maxStackBytes: Long = DEFAULT_MAX_STACK_BYTES
) : LegadoJsEvaluator {

    private val sourceVariables = ConcurrentHashMap<String, String>()
    private val sourceKvStore = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()

    fun purgeSourceStorage(sourceKey: String) {
        val key = sourceKey.trim()
        if (key.isEmpty()) return
        sourceVariables.remove(key)
        sourceKvStore.remove(key)
    }

    fun putSourceKv(sourceKey: String, key: String, value: String) {
        val sk = sourceKey.trim()
        if (sk.isEmpty() || key.isEmpty()) return
        sourceKvStore.computeIfAbsent(sk) { ConcurrentHashMap() }[key] = value
    }

    fun getSourceKv(sourceKey: String, key: String): String {
        val sk = sourceKey.trim()
        if (sk.isEmpty() || key.isEmpty()) return ""
        return sourceKvStore[sk]?.get(key).orEmpty()
    }

    override fun evaluate(script: String, context: LegadoJsContext): String {
        val trimmed = script.trim()
        if (trimmed.isEmpty()) return context.result
        val effectiveTimeout = context.timeoutMs.coerceAtLeast(100L).let {
            if (it == LegadoJsContext.DEFAULT_JS_TIMEOUT_MS) defaultTimeoutMs else it
        }

        return runBlocking {
            QuickJs.create(Dispatchers.Default).use { qjs ->
                qjs.memoryLimit = memoryLimitBytes
                qjs.maxStackSize = maxStackBytes
                qjs.evaluationTimeoutMillis = effectiveTimeout

                var currentRuleContent = context.rawContent
                val sourceKey = context.source?.bookSourceUrl.orEmpty()
                val cookieJar = context.networkClient?.cookieJar

                // Bind `java` helper object (pure Kotlin functions only, zero Java reflection)
                qjs.define("java") {
                    function("ajax") { args ->
                        val urlSpec = args.firstOrNull()?.toString()?.trim().orEmpty()
                        if (urlSpec.isEmpty()) return@function ""
                        val net = context.networkClient ?: return@function ""
                        net.fetchSync(
                            urlSpec = urlSpec,
                            baseUrl = context.baseUrl,
                            sourceHeaderJson = context.source?.header,
                            keyword = context.keyword,
                            page = context.page,
                            sourceKey = sourceKey.ifEmpty { context.baseUrl },
                            enabledCookieJar = context.source?.enabledCookieJar == true
                        ).body
                    }

                    function("get") { args ->
                        val first = args.firstOrNull()?.toString().orEmpty()
                        if (args.size == 1 && !first.startsWith("http://", true) && !first.startsWith("https://", true)) {
                            return@function context.variables[first] ?: ""
                        }
                        val net = context.networkClient ?: return@function ""
                        val headerJson = args.getOrNull(1)?.toString()?.takeIf { it.trimStart().startsWith("{") }
                        val spec = if (headerJson != null) "$first,{\"headers\":$headerJson}" else first
                        net.fetchSync(
                            urlSpec = spec,
                            baseUrl = context.baseUrl,
                            sourceHeaderJson = context.source?.header,
                            keyword = context.keyword,
                            page = context.page,
                            sourceKey = sourceKey.ifEmpty { context.baseUrl },
                            enabledCookieJar = context.source?.enabledCookieJar == true
                        ).body
                    }

                    function("post") { args ->
                        val url = args.firstOrNull()?.toString().orEmpty()
                        val body = args.getOrNull(1)?.toString().orEmpty()
                        val headers = args.getOrNull(2)?.toString()?.takeIf { it.trimStart().startsWith("{") }
                        val net = context.networkClient ?: return@function ""
                        val escapedBody = LegadoBookSource.legadoJson.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(body))
                        val opt = buildString {
                            append("{\"method\":\"POST\",\"body\":")
                            append(escapedBody)
                            if (headers != null) {
                                append(",\"headers\":")
                                append(headers)
                            }
                            append("}")
                        }
                        net.fetchSync(
                            urlSpec = "$url,$opt",
                            baseUrl = context.baseUrl,
                            sourceHeaderJson = context.source?.header,
                            keyword = context.keyword,
                            page = context.page,
                            sourceKey = sourceKey.ifEmpty { context.baseUrl },
                            enabledCookieJar = context.source?.enabledCookieJar == true
                        ).body
                    }

                    function("put") { args ->
                        val k = args.firstOrNull()?.toString().orEmpty()
                        val v = args.getOrNull(1)?.toString().orEmpty()
                        if (k.isNotEmpty()) context.variables[k] = v
                        v
                    }

                    function("getString") { args ->
                        val rule = args.firstOrNull()?.toString().orEmpty()
                        val isUrl = args.getOrNull(1) as? Boolean ?: false
                        val engine = context.ruleEngine ?: LegadoRuleEngine(
                            baseUrl = context.baseUrl,
                            keyword = context.keyword,
                            page = context.page,
                            variables = context.variables,
                            jsEvaluator = this@LegadoJsSandbox,
                            source = context.source,
                            networkClient = context.networkClient
                        )
                        engine.evaluateString(rule, currentRuleContent, isUrl = isUrl)
                    }

                    function("setContent") { args ->
                        currentRuleContent = args.firstOrNull()?.toString().orEmpty()
                        currentRuleContent
                    }

                    function("base64Encode") { args ->
                        val raw = args.firstOrNull()?.toString().orEmpty()
                        Base64.getEncoder().encodeToString(raw.toByteArray(StandardCharsets.UTF_8))
                    }

                    function("base64Decode") { args ->
                        val raw = args.firstOrNull()?.toString().orEmpty().replace(Regex("\\s+"), "")
                        runCatching {
                            String(Base64.getDecoder().decode(raw), StandardCharsets.UTF_8)
                        }.getOrDefault("")
                    }

                    function("md5Encode") { args ->
                        md5Hex(args.firstOrNull()?.toString().orEmpty())
                    }

                    function("md5Encode16") { args ->
                        md5Hex(args.firstOrNull()?.toString().orEmpty()).substring(8, 24)
                    }

                    function("hexDecodeToString") { args ->
                        hexDecode(args.firstOrNull()?.toString().orEmpty())
                    }

                    function("hexEncodeToString") { args ->
                        args.firstOrNull()?.toString().orEmpty()
                            .toByteArray(StandardCharsets.UTF_8)
                            .joinToString("") { "%02x".format(it) }
                    }

                    function("aesDecodeToString") { args ->
                        val data = args.getOrNull(0)?.toString().orEmpty()
                        val key = args.getOrNull(1)?.toString().orEmpty()
                        val trans = args.getOrNull(2)?.toString().orEmpty()
                        val iv = args.getOrNull(3)?.toString().orEmpty()
                        aesDecodeToString(data, key, trans, iv, inputIsBase64 = false)
                    }

                    function("aesBase64DecodeToString") { args ->
                        val b64 = args.getOrNull(0)?.toString().orEmpty()
                        val key = args.getOrNull(1)?.toString().orEmpty()
                        val trans = args.getOrNull(2)?.toString().orEmpty()
                        val iv = args.getOrNull(3)?.toString().orEmpty()
                        aesDecodeToString(b64, key, trans, iv, inputIsBase64 = true)
                    }

                    function("aesEncodeToString") { args ->
                        val plain = args.getOrNull(0)?.toString().orEmpty()
                        val key = args.getOrNull(1)?.toString().orEmpty()
                        val trans = args.getOrNull(2)?.toString().orEmpty()
                        val iv = args.getOrNull(3)?.toString().orEmpty()
                        aesEncodeToString(plain, key, trans, iv, outputBase64 = false)
                    }

                    function("aesBase64EncodeToString") { args ->
                        val plain = args.getOrNull(0)?.toString().orEmpty()
                        val key = args.getOrNull(1)?.toString().orEmpty()
                        val trans = args.getOrNull(2)?.toString().orEmpty()
                        val iv = args.getOrNull(3)?.toString().orEmpty()
                        aesEncodeToString(plain, key, trans, iv, outputBase64 = true)
                    }

                    function("timeFormat") { args ->
                        val ms = args.firstOrNull()?.toString()?.toLongOrNull() ?: System.currentTimeMillis()
                        Instant.ofEpochMilli(ms).toString()
                    }

                    function("log") { args ->
                        args.firstOrNull()?.toString().orEmpty()
                    }
                }

                // Native bridge for safe `URL.openConnection()` shim (zero Java reflection, commit d20b640)
                qjs.define("__legadoNet") {
                    function("directHttp") { args ->
                        val method = args.getOrNull(0)?.toString()?.ifBlank { "GET" } ?: "GET"
                        val url = args.getOrNull(1)?.toString().orEmpty()
                        val headersJson = args.getOrNull(2)?.toString().orEmpty()
                        val timeoutMs = args.getOrNull(3)?.toString()?.toDoubleOrNull()?.toLong() ?: 15_000L
                        val followRedirects = args.getOrNull(4) as? Boolean ?: true
                        if (url.isBlank()) {
                            return@function """{"statusCode":0,"body":"","contentType":"","contentLength":-1,"headers":{}}"""
                        }
                        val headerMap = linkedMapOf<String, String>()
                        if (headersJson.trimStart().startsWith("{")) {
                            val obj = runCatching {
                                LegadoBookSource.legadoJson.parseToJsonElement(headersJson) as? JsonObject
                            }.getOrNull()
                            obj?.forEach { (k, v) ->
                                (v as? JsonPrimitive)?.contentOrNull?.let { headerMap[k] = it }
                            }
                        }
                        val resp = runCatching {
                            LegadoNetworkClient.fetchDirectHttp(
                                method = method,
                                url = url,
                                headers = headerMap,
                                timeoutMs = timeoutMs,
                                followRedirects = followRedirects,
                                allowLoopback = context.networkClient?.allowLoopbackForTesting == true
                            )
                        }.getOrNull()
                        if (resp == null) {
                            """{"statusCode":0,"body":"","contentType":"","contentLength":-1,"headers":{}}"""
                        } else {
                            val headersEncoded = LegadoBookSource.legadoJson.encodeToString(resp.headers)
                            val ct = resp.headers["content-type"].orEmpty()
                            val cl = resp.headers["content-length"]?.toLongOrNull() ?: resp.body.toByteArray(StandardCharsets.UTF_8).size.toLong()
                            """{"statusCode":${resp.statusCode},"body":${jsStringLiteral(resp.body)},"contentType":${jsStringLiteral(ct)},"contentLength":$cl,"headers":$headersEncoded}"""
                        }
                    }
                }

                // Bind `source` metadata, variable & persistent KV object (`d20b640`, `87601ec`, `13b5ef6`)
                qjs.define("source") {
                    property("bookSourceUrl") { getter { sourceKey } }
                    property("bookSourceName") { getter { context.source?.bookSourceName.orEmpty() } }
                    property("bookSourceGroup") { getter { context.source?.bookSourceGroup.orEmpty() } }
                    function("getKey") { sourceKey }
                    function("getVariable") { sourceVariables[sourceKey].orEmpty() }
                    function("setVariable") { args ->
                        val v = args.firstOrNull()?.toString().orEmpty()
                        if (sourceKey.isNotEmpty()) sourceVariables[sourceKey] = v
                        v
                    }
                    function("putVariable") { args ->
                        val v = args.firstOrNull()?.toString().orEmpty()
                        if (sourceKey.isNotEmpty()) sourceVariables[sourceKey] = v
                        v
                    }
                    function("put") { args ->
                        val k = args.getOrNull(0)?.toString().orEmpty()
                        val v = args.getOrNull(1)?.toString().orEmpty()
                        if (sourceKey.isNotEmpty() && k.isNotEmpty()) {
                            putSourceKv(sourceKey, k, v)
                        }
                        v
                    }
                    function("get") { args ->
                        val k = args.getOrNull(0)?.toString().orEmpty()
                        if (sourceKey.isNotEmpty() && k.isNotEmpty()) getSourceKv(sourceKey, k) else ""
                    }
                    function("getLoginHeader") {
                        cookieJar?.getLoginHeader(sourceKey).orEmpty()
                    }
                    function("putLoginHeader") { args ->
                        val h = args.firstOrNull()?.toString().orEmpty()
                        if (sourceKey.isNotEmpty()) cookieJar?.setLoginHeader(sourceKey, h)
                        h
                    }
                    function("removeLoginHeader") {
                        if (sourceKey.isNotEmpty()) cookieJar?.removeLoginHeader(sourceKey)
                        ""
                    }
                }

                // Bind `book` object
                qjs.define("book") {
                    property("name") { getter { context.book?.title.orEmpty() } }
                    property("title") { getter { context.book?.title.orEmpty() } }
                    property("bookUrl") { getter { context.book?.bookUrl.orEmpty() } }
                    property("tocUrl") { getter { context.book?.tocUrl.orEmpty() } }
                    property("sourceIdentifier") { getter { context.book?.sourceIdentifier.orEmpty() } }
                }

                // Bind `cookie` object
                qjs.define("cookie") {
                    function("getCookie") { args ->
                        val url = args.firstOrNull()?.toString()?.takeIf { it.isNotBlank() } ?: context.baseUrl
                        cookieJar?.getCookieHeader(sourceKey.ifEmpty { context.baseUrl }, url).orEmpty()
                    }
                    function("setCookie") { args ->
                        val url = args.firstOrNull()?.toString().orEmpty()
                        val raw = args.getOrNull(1)?.toString().orEmpty()
                        if (url.isNotEmpty()) {
                            cookieJar?.setRawCookieString(sourceKey.ifEmpty { context.baseUrl }, url, raw)
                        }
                        ""
                    }
                    function("removeCookie") {
                        cookieJar?.removeCookies(sourceKey.ifEmpty { context.baseUrl })
                        ""
                    }
                }

                // Inject globals + safe URL.openConnection / Reader shims + optional source.jsLib
                val prelude = buildString {
                    append("var result = ").append(jsStringLiteral(context.result)).append(";\n")
                    append("var baseUrl = ").append(jsStringLiteral(context.baseUrl)).append(";\n")
                    append("var key = ").append(jsStringLiteral(context.keyword)).append(";\n")
                    append("var page = ").append(context.page).append(";\n")
                    append(URL_OPEN_CONNECTION_SHIM_JS).append("\n")
                    val jsLib = context.source?.jsLib?.trim()
                    if (!jsLib.isNullOrEmpty()) {
                        append(jsLib).append("\n")
                    }
                }

                try {
                    qjs.evaluate<Any?>(prelude)
                    val evalResult = qjs.evaluate<Any?>(trimmed)
                    stringifyJsResult(evalResult)
                } catch (e: QuickJsInterruptedException) {
                    throw BookProviderException.Timeout("书源 JS 执行超时 (${effectiveTimeout}ms)")
                } catch (e: QuickJsException) {
                    throw BookProviderException.ParseError("书源 JS 执行异常：${e.message}", e)
                }
            }
        }
    }

    companion object {
        const val DEFAULT_MEMORY_LIMIT_BYTES = 16L * 1024L * 1024L
        const val DEFAULT_MAX_STACK_BYTES = 512L * 1024L

        private const val URL_OPEN_CONNECTION_SHIM_JS = """
            function InputStreamReader(stream, charset) {
              this._text = (stream && typeof stream._text === 'string') ? stream._text : String(stream == null ? '' : stream);
              this._charset = charset || 'UTF-8';
            }
            function BufferedReader(reader) {
              var raw = (reader && typeof reader._text === 'string') ? reader._text : '';
              this._lines = raw.length > 0 ? raw.replace(/\r\n/g, '\n').replace(/\r/g, '\n').split('\n') : [];
              this._idx = 0;
              this.readLine = function() { return this._idx < this._lines.length ? this._lines[this._idx++] : null; };
              this.close = function() { this._idx = this._lines.length; };
            }
            function URL(raw) {
              this._raw = String(raw == null ? '' : raw);
              var m = this._raw.match(/^([a-zA-Z][a-zA-Z0-9+.-]*):\/\/([^\/?#]+)([^?#]*)/);
              this.protocol = m ? m[1] : '';
              this.host = m ? m[2] : '';
              this.path = m ? (m[3] || '/') : '';
              this.getHost = function() { return this.host; };
              this.getProtocol = function() { return this.protocol; };
              this.getPath = function() { return this.path; };
              this.toString = function() { return this._raw; };
              this.openConnection = function() {
                var targetUrl = this._raw;
                return {
                  _method: 'GET',
                  _headers: {},
                  _connectTimeout: 15000,
                  _readTimeout: 15000,
                  _followRedirects: true,
                  _resp: null,
                  setRequestMethod: function(m) { this._method = String(m || 'GET').toUpperCase(); },
                  setConnectTimeout: function(ms) { this._connectTimeout = Number(ms) || 15000; },
                  setReadTimeout: function(ms) { this._readTimeout = Number(ms) || 15000; },
                  setInstanceFollowRedirects: function(v) { this._followRedirects = Boolean(v); },
                  setRequestProperty: function(k, v) { if (k) this._headers[String(k)] = String(v == null ? '' : v); },
                  _ensure: function() {
                    if (!this._resp) {
                      var tmo = Math.max(this._connectTimeout, this._readTimeout);
                      var rawJson = __legadoNet.directHttp(this._method, targetUrl, JSON.stringify(this._headers), tmo, this._followRedirects);
                      this._resp = JSON.parse(rawJson || '{"statusCode":0,"body":"","contentType":"","contentLength":-1,"headers":{}}');
                    }
                    return this._resp;
                  },
                  getResponseCode: function() { return Number(this._ensure().statusCode) || 0; },
                  getContentType: function() { return String(this._ensure().contentType || ''); },
                  getContentLength: function() { var n = Number(this._ensure().contentLength); return isNaN(n) ? -1 : n; },
                  getHeaderField: function(k) { var h = this._ensure().headers || {}; return h[String(k || '').toLowerCase()] || ''; },
                  getInputStream: function() { return { _text: String(this._ensure().body || '') }; },
                  disconnect: function() { this._resp = null; }
                };
              };
            }
            java.net = { URL: URL };
            java.io = { InputStreamReader: InputStreamReader, BufferedReader: BufferedReader };
        """

        internal fun aesEncodeToString(
            plainText: String,
            key: String,
            transformation: String = "",
            iv: String = "",
            outputBase64: Boolean = true
        ): String = runCatching {
            val resolvedTrans = normalizeAesTransformation(transformation, iv)
            val cipher = Cipher.getInstance(resolvedTrans)
            val keySpec = SecretKeySpec(normalizeAesKeyBytes(key), "AES")
            if (resolvedTrans.contains("/CBC/", ignoreCase = true) || resolvedTrans.contains("/CFB/", ignoreCase = true) || resolvedTrans.contains("/OFB/", ignoreCase = true)) {
                cipher.init(Cipher.ENCRYPT_MODE, keySpec, IvParameterSpec(normalizeAesIvBytes(iv)))
            } else {
                cipher.init(Cipher.ENCRYPT_MODE, keySpec)
            }
            val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            if (outputBase64) {
                Base64.getEncoder().encodeToString(encrypted)
            } else {
                encrypted.joinToString("") { "%02x".format(it) }
            }
        }.getOrDefault("")

        internal fun aesDecodeToString(
            input: String,
            key: String,
            transformation: String = "",
            iv: String = "",
            inputIsBase64: Boolean = true
        ): String = runCatching {
            val cleaned = input.trim().replace(Regex("\\s+"), "")
            val rawBytes = if (inputIsBase64) {
                Base64.getDecoder().decode(cleaned)
            } else {
                if (cleaned.length % 2 == 0 && cleaned.all { it.digitToIntOrNull(16) != null }) {
                    ByteArray(cleaned.length / 2) { i ->
                        ((Character.digit(cleaned[i * 2], 16) shl 4) or Character.digit(cleaned[i * 2 + 1], 16)).toByte()
                    }
                } else {
                    Base64.getDecoder().decode(cleaned)
                }
            }
            val resolvedTrans = normalizeAesTransformation(transformation, iv)
            val cipher = Cipher.getInstance(resolvedTrans)
            val keySpec = SecretKeySpec(normalizeAesKeyBytes(key), "AES")
            if (resolvedTrans.contains("/CBC/", ignoreCase = true) || resolvedTrans.contains("/CFB/", ignoreCase = true) || resolvedTrans.contains("/OFB/", ignoreCase = true)) {
                cipher.init(Cipher.DECRYPT_MODE, keySpec, IvParameterSpec(normalizeAesIvBytes(iv)))
            } else {
                cipher.init(Cipher.DECRYPT_MODE, keySpec)
            }
            String(cipher.doFinal(rawBytes), StandardCharsets.UTF_8)
        }.getOrDefault("")

        private fun normalizeAesTransformation(raw: String, iv: String): String {
            val cleaned = raw.trim()
            if (cleaned.isEmpty()) {
                return if (iv.isNotEmpty()) "AES/CBC/PKCS5Padding" else "AES/ECB/PKCS5Padding"
            }
            return cleaned.replace("PKCS7Padding", "PKCS5Padding", ignoreCase = true)
        }

        private fun normalizeAesKeyBytes(key: String): ByteArray {
            val raw = key.toByteArray(StandardCharsets.UTF_8)
            val targetLen = when {
                raw.size <= 16 -> 16
                raw.size <= 24 -> 24
                else -> 32
            }
            return ByteArray(targetLen) { idx -> if (idx < raw.size) raw[idx] else 0 }
        }

        private fun normalizeAesIvBytes(iv: String): ByteArray {
            val raw = iv.toByteArray(StandardCharsets.UTF_8)
            return ByteArray(16) { idx -> if (idx < raw.size) raw[idx] else 0 }
        }

        internal fun md5Hex(input: String): String {
            val md = MessageDigest.getInstance("MD5")
            return md.digest(input.toByteArray(StandardCharsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }

        internal fun hexDecode(hex: String): String {
            val clean = hex.trim().replace(Regex("\\s+"), "")
            if (clean.length < 2 || clean.length % 2 != 0) return ""
            val bytes = ByteArray(clean.length / 2)
            for (i in bytes.indices) {
                val hi = Character.digit(clean[i * 2], 16)
                val lo = Character.digit(clean[i * 2 + 1], 16)
                if (hi < 0 || lo < 0) return ""
                bytes[i] = ((hi shl 4) or lo).toByte()
            }
            return String(bytes, StandardCharsets.UTF_8)
        }

        private fun jsStringLiteral(value: String): String =
            LegadoBookSource.legadoJson.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(value))

        private fun stringifyJsResult(value: Any?): String = when (value) {
            null -> ""
            is String -> value
            is Double -> if (value % 1.0 == 0.0 && value in Long.MIN_VALUE.toDouble()..Long.MAX_VALUE.toDouble()) {
                value.toLong().toString()
            } else {
                value.toString()
            }
            is List<*> -> {
                val items = value.map { LegadoBookSource.legadoJson.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(it?.toString().orEmpty())) }
                "[${items.joinToString(",")}]"
            }
            else -> value.toString()
        }
    }
}
