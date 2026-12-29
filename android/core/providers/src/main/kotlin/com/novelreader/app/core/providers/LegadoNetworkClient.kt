package com.novelreader.app.core.providers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class LegadoHttpResponse(
    val finalUrl: String,
    val body: String,
    val statusCode: Int,
    val headers: Map<String, String> = emptyMap(),
    val setCookies: List<String> = emptyList(),
    val cookieMap: Map<String, String> = emptyMap()
)

data class LegadoRequestOption(
    val method: String? = null,
    val body: String? = null,
    val charset: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val webView: Boolean = false,
    val webJs: String? = null,
    val webViewDelayTime: Int? = null
)

/**
 * HTTP client for Legado 3.0 book sources matching iOS `LegadoNetwork.swift`:
 * - Parses Legado URL specs (`url,{"method":"POST","body":"...","charset":"gbk","headers":{...},"webView":true}`)
 * - Handles virtual `data:;base64,...` URLs without hitting the network
 * - Decodes UTF-8, GB18030, GBK, GB2312, Big5, and UTF-16 responses accurately
 * - Enforces `16 MiB` response body cap, per-source `concurrentRate` throttling, and `LegadoCookieJar`
 * - Delegates `webView = true` requests to injectable [webViewFetcher]
 */
class LegadoNetworkClient(
    private val client: OkHttpClient? = null,
    val cookieJar: LegadoCookieJar = LegadoCookieJar(),
    private val webViewFetcher: LegadoBackstageWebViewFetcher? = null,
    val allowLoopbackForTesting: Boolean = false
) {
    private val effectiveClient: OkHttpClient = client ?: defaultClient(allowLoopback = allowLoopbackForTesting)
    private val rateMutexes = ConcurrentHashMap<String, Mutex>()
    private val lastRequestTimestamps = ConcurrentHashMap<String, MutableList<Long>>()

    suspend fun fetch(
        urlSpec: String,
        baseUrl: String,
        sourceHeaderJson: String? = null,
        keyword: String = "",
        page: Int = 1,
        sourceKey: String = baseUrl,
        enabledCookieJar: Boolean = false,
        concurrentRate: String? = null,
        forceWebView: Boolean = false,
        overrideWebJs: String? = null
    ): LegadoHttpResponse {
        val (rawUrlPart, option) = parseUrlSpec(urlSpec)

        if (rawUrlPart.startsWith("data:", ignoreCase = true)) {
            return LegadoHttpResponse(
                finalUrl = rawUrlPart,
                body = decodeDataUrlToHex(rawUrlPart),
                statusCode = 200
            )
        }

        waitForConcurrentRate(sourceKey, concurrentRate)

        val requestCharset = resolveCharset(option?.charset)
        val encodedKeyword = runCatching { URLEncoder.encode(keyword, requestCharset.name()) }.getOrDefault(keyword)
        val expandedUrl = expandUrlPlaceholders(rawUrlPart, encodedKeyword, page, baseUrl)
        val resolvedUrl = resolveRelativeUrl(expandedUrl, baseUrl)

        val mergedHeaders = linkedMapOf<String, String>()
        mergedHeaders["User-Agent"] = DEFAULT_USER_AGENT
        parseHeaderJson(sourceHeaderJson).forEach { (k, v) -> mergedHeaders[k] = v }
        // Legado 3.0 merges JSON `loginHeader` above `source.header` and below per-request options (commit 13b5ef6).
        if (sourceKey.isNotBlank()) {
            cookieJar.getLoginHeaderMap(sourceKey).forEach { (k, v) -> mergedHeaders[k] = v }
        }
        option?.headers?.forEach { (k, v) -> mergedHeaders[k] = v }

        val hasExplicitCookie = mergedHeaders.keys.any { it.equals("cookie", ignoreCase = true) }
        if (enabledCookieJar && !hasExplicitCookie) {
            val cookieStr = cookieJar.getCookieHeader(sourceKey, resolvedUrl)
            if (cookieStr.isNotEmpty()) mergedHeaders["Cookie"] = cookieStr
        }

        val method = (option?.method ?: if (option?.body != null) "POST" else "GET").uppercase()
        val expandedBody = option?.body?.let { bodyTpl ->
            bodyTpl
                .replace("{{key}}", encodedKeyword)
                .replace("{{page}}", page.toString())
        }

        if ((forceWebView || option?.webView == true) && webViewFetcher != null) {
            val webReq = LegadoBackstageWebViewRequest(
                url = resolvedUrl,
                headers = mergedHeaders,
                webJs = overrideWebJs ?: option?.webJs,
                delayMs = option?.webViewDelayTime ?: 0
            )
            val result = webViewFetcher.fetch(webReq)
            if (enabledCookieJar && result.cookies.isNotEmpty()) {
                cookieJar.setRawCookieString(sourceKey, result.finalUrl, result.cookies)
            }
            return LegadoHttpResponse(
                finalUrl = result.finalUrl,
                body = result.body,
                statusCode = result.statusCode,
                headers = result.headers,
                cookieMap = cookieJar.getCookieMap(sourceKey, result.finalUrl)
            )
        }

        return withContext(Dispatchers.IO) {
            executeOkHttp(
                url = resolvedUrl,
                method = method,
                headers = mergedHeaders,
                body = expandedBody,
                requestCharset = requestCharset,
                explicitResponseCharset = option?.charset,
                sourceKey = sourceKey,
                enabledCookieJar = enabledCookieJar
            )
        }
    }

    /** Synchronous wrapper for JS sandbox `java.ajax()` / `java.get()` / `java.post()`. */
    fun fetchSync(
        urlSpec: String,
        baseUrl: String,
        sourceHeaderJson: String? = null,
        keyword: String = "",
        page: Int = 1,
        sourceKey: String = baseUrl,
        enabledCookieJar: Boolean = false
    ): LegadoHttpResponse {
        val (rawUrlPart, option) = parseUrlSpec(urlSpec)
        if (rawUrlPart.startsWith("data:", ignoreCase = true)) {
            return LegadoHttpResponse(rawUrlPart, decodeDataUrlToHex(rawUrlPart), 200)
        }
        val requestCharset = resolveCharset(option?.charset)
        val encodedKeyword = runCatching { URLEncoder.encode(keyword, requestCharset.name()) }.getOrDefault(keyword)
        val resolvedUrl = resolveRelativeUrl(expandUrlPlaceholders(rawUrlPart, encodedKeyword, page, baseUrl), baseUrl)
        val mergedHeaders = linkedMapOf<String, String>("User-Agent" to DEFAULT_USER_AGENT)
        parseHeaderJson(sourceHeaderJson).forEach { (k, v) -> mergedHeaders[k] = v }
        if (sourceKey.isNotBlank()) {
            cookieJar.getLoginHeaderMap(sourceKey).forEach { (k, v) -> mergedHeaders[k] = v }
        }
        option?.headers?.forEach { (k, v) -> mergedHeaders[k] = v }
        val hasExplicitCookie = mergedHeaders.keys.any { it.equals("cookie", ignoreCase = true) }
        if (enabledCookieJar && !hasExplicitCookie) {
            val cookieStr = cookieJar.getCookieHeader(sourceKey, resolvedUrl)
            if (cookieStr.isNotEmpty()) mergedHeaders["Cookie"] = cookieStr
        }
        val method = (option?.method ?: if (option?.body != null) "POST" else "GET").uppercase()
        val expandedBody = option?.body
            ?.replace("{{key}}", encodedKeyword)
            ?.replace("{{page}}", page.toString())
        return executeOkHttp(
            url = resolvedUrl,
            method = method,
            headers = mergedHeaders,
            body = expandedBody,
            requestCharset = requestCharset,
            explicitResponseCharset = option?.charset,
            sourceKey = sourceKey,
            enabledCookieJar = enabledCookieJar
        )
    }

    private fun executeOkHttp(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: String?,
        requestCharset: Charset,
        explicitResponseCharset: String?,
        sourceKey: String,
        enabledCookieJar: Boolean
    ): LegadoHttpResponse {
        LegadoUrlSafetyGuard.requireAllowedUrl(url, allowLoopback = allowLoopbackForTesting)
        val builder = Request.Builder().url(url)
        for ((k, v) in headers) builder.header(k, v)

        if (method == "POST" || method == "PUT" || method == "PATCH") {
            val contentTypeHeader = headers.entries.firstOrNull { it.key.equals("content-type", ignoreCase = true) }?.value
                ?: if (body?.trimStart()?.startsWith("{") == true || body?.trimStart()?.startsWith("[") == true) {
                    "application/json; charset=${requestCharset.name()}"
                } else {
                    "application/x-www-form-urlencoded; charset=${requestCharset.name()}"
                }
            val payloadBytes = (body ?: "").toByteArray(requestCharset)
            builder.method(method, payloadBytes.toRequestBody(contentTypeHeader.toMediaTypeOrNull()))
        } else {
            builder.method(method, null)
        }

        effectiveClient.newCall(builder.build()).execute().use { response ->
            val rawBytes = readBodyUpTo(response.body, MAX_RESPONSE_BYTES)
            val finalUrl = response.request.url.toString()
            val setCookies = response.headers("Set-Cookie")
            val cookieMap = if (enabledCookieJar && setCookies.isNotEmpty()) {
                cookieJar.mergeSetCookieHeaders(sourceKey, finalUrl, setCookies)
            } else {
                emptyMap()
            }
            val contentType = response.header("Content-Type")
            val decodedBody = decodeResponseBytes(rawBytes, explicitResponseCharset, contentType)
            val respHeaders = linkedMapOf<String, String>()
            for (name in response.headers.names()) {
                respHeaders[name] = response.headers(name).joinToString(", ")
            }
            return LegadoHttpResponse(
                finalUrl = finalUrl,
                body = decodedBody,
                statusCode = response.code,
                headers = respHeaders,
                setCookies = setCookies,
                cookieMap = cookieMap
            )
        }
    }

    private suspend fun waitForConcurrentRate(sourceKey: String, concurrentRate: String?) {
        val raw = concurrentRate?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val parts = raw.split('/')
        val maxRequests: Int
        val windowMs: Long
        if (parts.size == 2) {
            maxRequests = parts[0].trim().toIntOrNull()?.coerceAtLeast(1) ?: return
            windowMs = parts[1].trim().toLongOrNull()?.coerceAtLeast(1L) ?: return
        } else {
            maxRequests = 1
            windowMs = raw.toLongOrNull()?.coerceAtLeast(1L) ?: return
        }

        val mutex = rateMutexes.computeIfAbsent(sourceKey) { Mutex() }
        val waitMs = mutex.withLock {
            val now = System.currentTimeMillis()
            val timestamps = lastRequestTimestamps.computeIfAbsent(sourceKey) { mutableListOf() }
            timestamps.removeAll { now - it >= windowMs }
            if (timestamps.size < maxRequests) {
                timestamps.add(now)
                0L
            } else {
                val oldest = timestamps.first()
                val sleep = (windowMs - (now - oldest)).coerceAtLeast(1L)
                timestamps.add(now + sleep)
                sleep
            }
        }
        if (waitMs > 0L) delay(waitMs)
    }

    companion object {
        const val MAX_RESPONSE_BYTES = 16 * 1024 * 1024
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        fun defaultClient(allowLoopback: Boolean = false): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .apply {
                if (!allowLoopback) {
                    dns(LegadoUrlSafetyGuard.safeDns)
                }
            }
            .build()

        internal fun readBodyUpTo(body: ResponseBody?, maxBytes: Int = MAX_RESPONSE_BYTES): ByteArray {
            if (body == null) return ByteArray(0)
            val declared = body.contentLength()
            if (declared > maxBytes.toLong()) {
                throw BookProviderException.NetworkError("响应体积超出 ${maxBytes / (1024 * 1024)} MB 限制")
            }
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            body.byteStream().use { input ->
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > maxBytes.toLong()) {
                        throw BookProviderException.NetworkError("响应体积超出 ${maxBytes / (1024 * 1024)} MB 限制")
                    }
                    out.write(buf, 0, n)
                }
            }
            return out.toByteArray()
        }

        /**
         * Splits Legado URL specs of the form `https://host/search,{"method":"POST","body":"q={{key}}","charset":"gbk"}`.
         */
        fun parseUrlSpec(urlSpec: String): Pair<String, LegadoRequestOption?> {
            val trimmed = urlSpec.trim()
            if (trimmed.isEmpty()) return "" to null
            val commaBraceIdx = findUrlOptionSeparator(trimmed)
            if (commaBraceIdx < 0) return trimmed to null

            val urlPart = trimmed.substring(0, commaBraceIdx).trim()
            val jsonPart = trimmed.substring(commaBraceIdx + 1).trim()
            val obj = runCatching { LegadoBookSource.legadoJson.parseToJsonElement(jsonPart).jsonObject }.getOrNull()
                ?: return trimmed to null

            val headersMap = linkedMapOf<String, String>()
            when (val hElem = obj["headers"]) {
                is JsonObject -> hElem.forEach { (k, v) ->
                    (v as? JsonPrimitive)?.contentOrNull?.let { headersMap[k] = it }
                }
                is JsonPrimitive -> hElem.contentOrNull?.let { parseHeaderJson(it).forEach { (k, v) -> headersMap[k] = v } }
                else -> Unit
            }

            val webViewFlag = (obj["webView"] as? JsonPrimitive)?.let { p ->
                p.booleanOrNull ?: p.contentOrNull?.let { it.equals("true", ignoreCase = true) || it == "1" }
            } ?: false

            val option = LegadoRequestOption(
                method = (obj["method"] as? JsonPrimitive)?.contentOrNull,
                body = (obj["body"] as? JsonPrimitive)?.contentOrNull,
                charset = (obj["charset"] as? JsonPrimitive)?.contentOrNull,
                headers = headersMap,
                webView = webViewFlag,
                webJs = (obj["webJs"] as? JsonPrimitive)?.contentOrNull,
                webViewDelayTime = (obj["webViewDelayTime"] as? JsonPrimitive)?.intOrNull
            )
            return urlPart to option
        }

        private fun findUrlOptionSeparator(spec: String): Int {
            var idx = spec.indexOf(',')
            while (idx >= 0) {
                val tail = spec.substring(idx + 1).trimStart()
                if (tail.startsWith("{")) return idx
                idx = spec.indexOf(',', idx + 1)
            }
            return -1
        }

        fun parseHeaderJson(raw: String?): Map<String, String> {
            val trimmed = raw?.trim().orEmpty()
            if (!trimmed.startsWith("{")) return emptyMap()
            val obj = runCatching { LegadoBookSource.legadoJson.parseToJsonElement(trimmed).jsonObject }.getOrNull()
                ?: return emptyMap()
            return buildMap {
                for ((k, v) in obj) {
                    (v as? JsonPrimitive)?.contentOrNull?.let { put(k, it) }
                }
            }
        }

        fun resolveCharset(name: String?): Charset {
            val norm = name?.trim()?.lowercase().orEmpty()
            return when {
                norm.isEmpty() || norm == "utf-8" || norm == "utf8" -> StandardCharsets.UTF_8
                norm == "gbk" || norm == "gb2312" || norm == "gb18030" ->
                    runCatching { Charset.forName("GB18030") }.getOrDefault(StandardCharsets.UTF_8)
                norm == "big5" ->
                    runCatching { Charset.forName("Big5") }.getOrDefault(StandardCharsets.UTF_8)
                else -> runCatching { Charset.forName(name) }.getOrDefault(StandardCharsets.UTF_8)
            }
        }

        fun decodeResponseBytes(bytes: ByteArray, explicitCharset: String?, contentType: String?): String {
            if (bytes.isEmpty()) return ""
            if (!explicitCharset.isNullOrBlank()) {
                return String(bytes, resolveCharset(explicitCharset))
            }
            val ctCharset = contentType?.let { ct ->
                Regex("""charset\s*=\s*["']?([A-Za-z0-9_\-]+)""", RegexOption.IGNORE_CASE)
                    .find(ct)?.groupValues?.getOrNull(1)
            }
            if (!ctCharset.isNullOrBlank()) {
                return String(bytes, resolveCharset(ctCharset))
            }
            // Check HTML <meta charset="..."> in ASCII head
            val headAscii = String(bytes, 0, minOf(bytes.size, 2048), StandardCharsets.ISO_8859_1)
            val metaCharset = Regex("""charset\s*=\s*["']?([A-Za-z0-9_\-]+)""", RegexOption.IGNORE_CASE)
                .find(headAscii)?.groupValues?.getOrNull(1)
            if (!metaCharset.isNullOrBlank()) {
                return String(bytes, resolveCharset(metaCharset))
            }
            val utf8 = String(bytes, StandardCharsets.UTF_8)
            if (!utf8.contains('\uFFFD')) return utf8.removePrefix("\uFEFF")
            return runCatching { String(bytes, Charset.forName("GB18030")) }.getOrDefault(utf8)
        }

        private fun expandUrlPlaceholders(rawUrl: String, encodedKey: String, page: Int, baseUrl: String): String =
            rawUrl
                .replace("{{key}}", encodedKey)
                .replace("{{page}}", page.toString())
                .replace("{{baseUrl}}", baseUrl)

        private fun resolveRelativeUrl(url: String, baseUrl: String): String {
            if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) return url
            if (baseUrl.isBlank()) return url
            return runCatching { URI(baseUrl).resolve(url).toString() }.getOrDefault(url)
        }

        /**
         * Direct low-level HTTP request helper backing the Legado JS `URL.openConnection()` shim (`d20b640`).
         */
        fun fetchDirectHttp(
            method: String,
            url: String,
            headers: Map<String, String> = emptyMap(),
            timeoutMs: Long = 15_000L,
            followRedirects: Boolean = true,
            baseClient: OkHttpClient? = null,
            allowLoopback: Boolean = false
        ): LegadoHttpResponse {
            LegadoUrlSafetyGuard.requireAllowedUrl(url, allowLoopback = allowLoopback)
            val safeTimeout = timeoutMs.coerceIn(1_000L, 60_000L)
            val customClient = (baseClient ?: defaultClient(allowLoopback = allowLoopback)).newBuilder()
                .connectTimeout(safeTimeout, TimeUnit.MILLISECONDS)
                .readTimeout(safeTimeout, TimeUnit.MILLISECONDS)
                .followRedirects(followRedirects)
                .followSslRedirects(followRedirects)
                .apply {
                    if (!allowLoopback) {
                        dns(LegadoUrlSafetyGuard.safeDns)
                    }
                }
                .build()
            val reqBuilder = Request.Builder().url(url)
            if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                reqBuilder.header("User-Agent", DEFAULT_USER_AGENT)
            }
            for ((k, v) in headers) {
                if (k.isNotBlank()) reqBuilder.header(k, v)
            }
            when (method.uppercase()) {
                "HEAD" -> reqBuilder.head()
                "POST" -> reqBuilder.post("".toRequestBody(null))
                else -> reqBuilder.get()
            }
            return customClient.newCall(reqBuilder.build()).execute().use { resp ->
                val rawBytes = readBodyUpTo(resp.body, MAX_RESPONSE_BYTES)
                val body = decodeResponseBytes(rawBytes, null, resp.header("Content-Type"))
                val respHeaders = linkedMapOf<String, String>()
                for (i in 0 until resp.headers.size) {
                    respHeaders[resp.headers.name(i).lowercase()] = resp.headers.value(i)
                }
                LegadoHttpResponse(
                    finalUrl = resp.request.url.toString(),
                    body = body,
                    statusCode = resp.code,
                    headers = respHeaders
                )
            }
        }

        fun decodeDataUrlToHex(dataUrl: String): String {
            val comma = dataUrl.indexOf(',')
            if (comma < 0) return ""
            val meta = dataUrl.substring(0, comma).lowercase()
            val payload = dataUrl.substring(comma + 1)
            val bytes = if (meta.contains("base64")) {
                runCatching { Base64.getDecoder().decode(payload.replace(Regex("\\s+"), "")) }.getOrDefault(ByteArray(0))
            } else {
                payload.toByteArray(StandardCharsets.UTF_8)
            }
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}

/**
 * Shared SSRF & scheme guard for untrusted Legado 3.0 book sources (OkHttp, JS sandbox, and WebView).
 * Blocks non-`http(s)` schemes (`file://`, `content://`, `javascript:`) and loopback/link-local targets
 * (`localhost`, `127.0.0.0/8`, `::1`, `0.0.0.0`, `169.254.0.0/16`) including DNS-rebinding & redirects.
 */
object LegadoUrlSafetyGuard {
    val safeDns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val resolved = Dns.SYSTEM.lookup(hostname)
            if (resolved.any { isBlockedAddress(it) }) {
                throw UnknownHostException("已拦截禁止访问的回环或链路本地地址: $hostname")
            }
            return resolved
        }
    }

    fun isAllowedExternalUrl(rawUrl: String, allowLoopback: Boolean = false): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.trim()?.lowercase()?.removePrefix("[")?.removeSuffix("]").orEmpty()
        if (host.isEmpty()) return false
        if (allowLoopback) return true
        return !isBlockedHostLiteral(host)
    }

    fun requireAllowedUrl(rawUrl: String, allowLoopback: Boolean = false) {
        if (!isAllowedExternalUrl(rawUrl, allowLoopback = allowLoopback)) {
            throw BookProviderException.NetworkError("已拦截不安全的书源请求地址: $rawUrl")
        }
    }

    private fun isBlockedHostLiteral(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".localhost") || host == "0.0.0.0" || host == "::1" || host == "::") {
            return true
        }
        if (host.startsWith("127.") || host.startsWith("169.254.") || host.startsWith("fe80:")) {
            return true
        }
        if (host.startsWith("::ffff:127.") || host.startsWith("::ffff:169.254.")) {
            return true
        }
        return false
    }

    private fun isBlockedAddress(addr: InetAddress): Boolean =
        addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress
}

/**
 * Parses `legado://import/bookSource?...` deep links intercepted from WebView or OS intents (`f7bb786`).
 */
data class LegadoBookSourceImportUri(
    val sourceUrl: String? = null,
    val inlineJson: String? = null
) {
    val displaySummary: String
        get() = sourceUrl ?: "内联书源 JSON（${inlineJson?.length ?: 0} 字符）"
}

object LegadoDeepLinkParser {
    fun parseImportBookSourceUri(rawUri: String): LegadoBookSourceImportUri? {
        val trimmed = rawUri.trim()
        if (!trimmed.startsWith("legado://", ignoreCase = true)) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty().lowercase()
        val isImportBookSource = (host == "import" && (path.contains("booksource") || path.contains("auto"))) ||
            host == "booksource"
        if (!isImportBookSource) return null

        val query = uri.rawQuery.orEmpty()
        val params = query.split('&').mapNotNull { pair ->
            val eq = pair.indexOf('=')
            if (eq <= 0) null
            else pair.substring(0, eq).lowercase() to java.net.URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8.name())
        }.toMap()

        val src = params["src"]?.trim().orEmpty()
        if (src.isEmpty()) return null
        return when {
            src.startsWith("http://", true) || src.startsWith("https://", true) ->
                LegadoBookSourceImportUri(sourceUrl = src)
            src.startsWith("{") || src.startsWith("[") ->
                LegadoBookSourceImportUri(inlineJson = src)
            else -> {
                // Attempt base64-encoded JSON payload
                val decoded = runCatching {
                    String(Base64.getDecoder().decode(src), StandardCharsets.UTF_8).trim()
                }.getOrNull()
                if (decoded != null && (decoded.startsWith("{") || decoded.startsWith("["))) {
                    LegadoBookSourceImportUri(inlineJson = decoded)
                } else {
                    LegadoBookSourceImportUri(sourceUrl = src)
                }
            }
        }
    }
}
