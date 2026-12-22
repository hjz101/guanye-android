package com.novelreader.app.core.providers

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.QuickJsInterruptedException
import com.dokar.quickjs.binding.define
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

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

                    function("timeFormat") { args ->
                        val ms = args.firstOrNull()?.toString()?.toLongOrNull() ?: System.currentTimeMillis()
                        Instant.ofEpochMilli(ms).toString()
                    }

                    function("log") { args ->
                        args.firstOrNull()?.toString().orEmpty()
                    }
                }

                // Bind `source` metadata & variable object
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

                // Inject globals + optional source.jsLib
                val prelude = buildString {
                    append("var result = ").append(jsStringLiteral(context.result)).append(";\n")
                    append("var baseUrl = ").append(jsStringLiteral(context.baseUrl)).append(";\n")
                    append("var key = ").append(jsStringLiteral(context.keyword)).append(";\n")
                    append("var page = ").append(context.page).append(";\n")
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
