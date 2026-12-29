package com.novelreader.app.core.theme

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean

data class ThemeLiveBridgeEvent(
    val id: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val action: String,
    val detail: String,
    val isError: Boolean = false
)

/**
 * Store abstraction backing [ThemeLiveBridgeCoordinator] so both Android app state and JVM tests
 * can bind live theme edits cleanly without coupling to Android UI/Context.
 */
interface ThemeLiveBridgeStore {
    val appVersion: String get() = "0.3.21"
    var appearanceMode: AppAppearanceMode
    val activePack: ThemePack
    val allPacks: List<ThemePack>
    val customPacks: List<ThemePack>
    val assetStore: ThemeAssetStore

    fun duplicatePack(source: ThemePack, name: String, activateGlobal: Boolean = true): ThemePack
    fun updatePack(pack: ThemePack, pruneOrphans: Boolean = false): Boolean
    fun selectPack(packId: String)
}

/**
 * Thread-safe in-memory [ThemeLiveBridgeStore] suitable for tests and standalone headless previews.
 */
class InMemoryThemeLiveBridgeStore(
    override val assetStore: ThemeAssetStore,
    initialPacks: List<ThemePack> = ThemePack.builtInPacks,
    initialActiveId: String = ThemePack.builtInId(AppSkinKind.PURE_GLASS)
) : ThemeLiveBridgeStore {
    private val lock = Any()
    private val packs = initialPacks.toMutableList()
    private var activeId: String = initialActiveId

    override var appearanceMode: AppAppearanceMode = AppAppearanceMode.SYSTEM
        get() = synchronized(lock) { field }
        set(value) = synchronized(lock) { field = value }

    override val activePack: ThemePack
        get() = synchronized(lock) {
            packs.firstOrNull { it.id == activeId } ?: packs.first()
        }

    override val allPacks: List<ThemePack>
        get() = synchronized(lock) { packs.toList() }

    override val customPacks: List<ThemePack>
        get() = synchronized(lock) { packs.filterNot { it.isBuiltIn } }

    override fun duplicatePack(source: ThemePack, name: String, activateGlobal: Boolean): ThemePack = synchronized(lock) {
        val copy = source.copy(
            id = "live-${UUID.randomUUID().toString().take(8)}",
            name = name,
            isBuiltIn = false
        )
        packs.add(copy)
        if (activateGlobal) activeId = copy.id
        copy
    }

    override fun updatePack(pack: ThemePack, pruneOrphans: Boolean): Boolean = synchronized(lock) {
        val idx = packs.indexOfFirst { it.id == pack.id }
        if (idx >= 0) packs[idx] = pack else packs.add(pack)
        if (pruneOrphans) {
            val referenced = packs.flatMapTo(mutableSetOf()) { it.referencedAssetFilenames }
            assetStore.pruneOrphans(referenced)
        }
        true
    }

    override fun selectPack(packId: String) = synchronized(lock) {
        if (packs.any { it.id == packId }) activeId = packId
    }
}

/**
 * Authenticated LAN HTTP bridge for real-time AI theme authoring via `guanye-theme-mcp`,
 * matching iOS `ThemeLiveBridgeServer.swift` routes, security boundaries, and JSON payloads 1:1.
 *
 * Security boundaries:
 * - Opt-in only; off by default; stops immediately via [stop].
 * - Fresh 6-digit session token (`Authorization: Bearer <token>` or `?token=` / `?t=`) verified in constant time.
 * - Rejects non-local `Host` headers (anti-DNS-rebinding).
 * - Enforces `16 KB` header cap (431), `16 MB` body cap (413), `8` concurrent connections, and `25s` socket timeout.
 */
class ThemeLiveBridgeServer(
    private val handler: (Request) -> Response
) {
    data class Request(
        val method: String,
        val path: String,
        val queryItems: Map<String, String> = emptyMap(),
        val body: ByteArray = ByteArray(0)
    )

    data class Response(
        val statusLine: String,
        val contentType: String,
        val body: ByteArray
    ) {
        companion object {
            fun json(obj: JsonObject, status: String = "200 OK"): Response = Response(
                statusLine = status,
                contentType = "application/json; charset=utf-8",
                body = ThemePackJson.encodeToString(JsonObject.serializer(), obj).toByteArray(StandardCharsets.UTF_8)
            )

            fun error(message: String, status: String = "400 Bad Request"): Response = json(
                buildJsonObject {
                    put("ok", false)
                    put("error", message)
                },
                status = status
            )
        }
    }

    data class StartResult(
        val url: String,
        val port: Int,
        val token: String
    )

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workerPool: ExecutorService? = null
    private val connectionSlots = Semaphore(MAX_CONCURRENT_CONNECTIONS)

    @Volatile
    var sessionToken: String = ""
        private set

    @Volatile
    var boundPort: Int = 0
        private set

    @Volatile
    var advertisedHost: String = "127.0.0.1"
        private set

    val isRunning: Boolean get() = running.get()

    fun start(preferredPort: Int = 8765, fixedToken: String? = null): StartResult {
        stop()
        val rng = SecureRandom()
        sessionToken = fixedToken?.takeIf { it.isNotBlank() }
            ?: String.format("%06d", 100_000 + rng.nextInt(900_000))
        advertisedHost = localWiFiIPv4Address() ?: "127.0.0.1"

        val socket = runCatching { ServerSocket(preferredPort) }
            .getOrElse { ServerSocket(0) }
        serverSocket = socket
        boundPort = socket.localPort
        running.set(true)

        val pool = Executors.newFixedThreadPool(MAX_CONCURRENT_CONNECTIONS) { r ->
            Thread(r, "ThemeLiveBridge-Worker").apply { isDaemon = true }
        }
        workerPool = pool

        acceptThread = Thread({
            while (running.get() && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                if (!connectionSlots.tryAcquire()) {
                    runCatching { client.close() }
                    continue
                }
                pool.execute {
                    try {
                        handleClient(client)
                    } finally {
                        runCatching { client.close() }
                        connectionSlots.release()
                    }
                }
            }
        }, "ThemeLiveBridge-Accept").apply {
            isDaemon = true
            start()
        }

        return StartResult(
            url = "http://$advertisedHost:$boundPort",
            port = boundPort,
            token = sessionToken
        )
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        workerPool?.shutdownNow()
        workerPool = null
        acceptThread = null
        boundPort = 0
    }

    private fun handleClient(socket: Socket) {
        socket.soTimeout = CONNECTION_TIMEOUT_MS
        val input = BufferedInputStream(socket.getInputStream())
        val headerBytes = ByteArrayOutputStream()
        var crlfState = 0
        var headerTooLarge = false

        while (true) {
            val b = input.read()
            if (b == -1) return
            headerBytes.write(b)
            if (headerBytes.size() > MAX_HEADER_BYTES) {
                headerTooLarge = true
                break
            }
            crlfState = when {
                crlfState == 0 && b == '\r'.code -> 1
                crlfState == 1 && b == '\n'.code -> 2
                crlfState == 2 && b == '\r'.code -> 3
                crlfState == 3 && b == '\n'.code -> 4
                b == '\r'.code -> 1
                else -> 0
            }
            if (crlfState == 4) break
        }

        if (headerTooLarge) {
            sendResponse(socket, Response.error("请求头过大", "431 Request Header Fields Too Large"))
            return
        }

        val rawHeader = headerBytes.toString(StandardCharsets.UTF_8.name()).removeSuffix("\r\n\r\n")
        val parsed = parseHttpHeader(rawHeader)
        if (parsed == null) {
            sendResponse(socket, Response.error("无效 HTTP 请求", "400 Bad Request"))
            return
        }
        if (!isAuthorized(parsed)) {
            sendResponse(socket, Response.error("配对码无效或缺失", "401 Unauthorized"))
            return
        }
        if (!isAllowedHost(parsed.fields["host"])) {
            sendResponse(socket, Response.error("禁止的 Host", "403 Forbidden"))
            return
        }
        if (parsed.contentLength < 0 || parsed.contentLength > MAX_BODY_BYTES) {
            sendResponse(socket, Response.error("请求体超过 16MB 限制", "413 Payload Too Large"))
            return
        }

        val body = ByteArray(parsed.contentLength)
        var offset = 0
        while (offset < parsed.contentLength) {
            val n = input.read(body, offset, parsed.contentLength - offset)
            if (n <= 0) {
                sendResponse(socket, Response.error("请求体未完整接收", "400 Bad Request"))
                return
            }
            offset += n
        }

        val (path, queryItems) = splitTarget(parsed.target)
        val req = Request(method = parsed.method, path = path, queryItems = queryItems, body = body)
        val response = runCatching { handler(req) }.getOrElse {
            Response.error("内部错误：${it.message ?: "unknown"}", "500 Internal Server Error")
        }
        sendResponse(socket, response)
    }

    private fun sendResponse(socket: Socket, response: Response) {
        val head = "HTTP/1.1 ${response.statusLine}\r\n" +
            "Content-Type: ${response.contentType}\r\n" +
            "Content-Length: ${response.body.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        val out = socket.getOutputStream()
        out.write(head.toByteArray(StandardCharsets.UTF_8))
        out.write(response.body)
        out.flush()
    }

    private data class ParsedHeader(
        val method: String,
        val target: String,
        val fields: Map<String, String>,
        val contentLength: Int
    )

    private fun isAuthorized(header: ParsedHeader): Boolean {
        val expected = sessionToken
        if (expected.isEmpty()) return false
        val auth = header.fields["authorization"]?.trim()
        if (auth != null && auth.lowercase().startsWith("bearer ")) {
            val candidate = auth.drop(7).trim()
            if (constantTimeEquals(candidate, expected)) return true
        }
        val (_, query) = splitTarget(header.target)
        val qToken = query["token"] ?: query["t"]
        if (qToken != null && constantTimeEquals(qToken, expected)) return true
        return false
    }

    private fun isAllowedHost(rawHost: String?): Boolean {
        val host = rawHost?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        val hostOnly = host.substringBefore(':')
        val allowed = setOf(advertisedHost.lowercase(), "127.0.0.1", "localhost")
        return hostOnly in allowed
    }

    companion object {
        const val MAX_HEADER_BYTES = 16 * 1024
        const val MAX_BODY_BYTES = 16 * 1024 * 1024
        const val MAX_CONCURRENT_CONNECTIONS = 8
        const val CONNECTION_TIMEOUT_MS = 25_000

        fun constantTimeEquals(a: String, b: String): Boolean {
            val ab = a.toByteArray(StandardCharsets.UTF_8)
            val bb = b.toByteArray(StandardCharsets.UTF_8)
            if (ab.size != bb.size || ab.isEmpty()) return false
            var diff = 0
            for (i in ab.indices) {
                diff = diff or (ab[i].toInt() xor bb[i].toInt())
            }
            return diff == 0
        }

        private fun parseHttpHeader(raw: String): ParsedHeader? {
            val lines = raw.split("\r\n")
            val requestLine = lines.firstOrNull() ?: return null
            val parts = requestLine.split(' ').filter { it.isNotEmpty() }
            if (parts.size < 2) return null
            val method = parts[0].uppercase()
            val target = parts[1]
            val fields = mutableMapOf<String, String>()
            for (line in lines.drop(1)) {
                val colon = line.indexOf(':')
                if (colon <= 0) continue
                val key = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                fields[key] = value
            }
            val contentLength = fields["content-length"]?.toIntOrNull()
                ?: if (fields.containsKey("content-length")) -1 else 0
            return ParsedHeader(method, target, fields, contentLength)
        }

        private fun splitTarget(target: String): Pair<String, Map<String, String>> {
            val qIdx = target.indexOf('?')
            if (qIdx < 0) return target to emptyMap()
            val path = target.substring(0, qIdx)
            val queryStr = target.substring(qIdx + 1)
            val map = mutableMapOf<String, String>()
            for (pair in queryStr.split('&')) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                if (eq < 0) {
                    map[urlDecode(pair)] = ""
                } else {
                    map[urlDecode(pair.substring(0, eq))] = urlDecode(pair.substring(eq + 1))
                }
            }
            return path to map
        }

        private fun urlDecode(raw: String): String =
            runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)

        fun localWiFiIPv4Address(): String? {
            val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return null
            var fallback: String? = null
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (nif.name.startsWith("wlan") || nif.name == "en0") return ip
                        if (fallback == null) fallback = ip
                    }
                }
            }
            return fallback
        }
    }
}

/**
 * Dispatcher implementing all iOS `ThemeLiveBridgeCoordinator` `/api/...` routes AND friendly
 * aliases (`/health`, `/theme`, `/theme/patch`, `/theme/save`) for seamless `guanye-theme-mcp`
 * live authoring on Android.
 */
class ThemeLiveBridgeCoordinator(
    private val store: ThemeLiveBridgeStore
) {
    private var server: ThemeLiveBridgeServer? = null
    private val eventLog = CopyOnWriteArrayList<ThemeLiveBridgeEvent>()

    val events: List<ThemeLiveBridgeEvent> get() = eventLog.toList()
    val isRunning: Boolean get() = server?.isRunning == true
    val boundPort: Int get() = server?.boundPort ?: 0
    val pairingToken: String get() = server?.sessionToken ?: ""

    fun start(preferredPort: Int = 8765, fixedToken: String? = null): ThemeLiveBridgeServer.StartResult {
        stop()
        val srv = ThemeLiveBridgeServer { request -> handle(request) }
        server = srv
        val result = srv.start(preferredPort = preferredPort, fixedToken = fixedToken)
        appendEvent("服务已启动", result.url, isError = false)
        return result
    }

    fun stop() {
        val wasRunning = server?.isRunning == true
        server?.stop()
        server = null
        if (wasRunning) {
            appendEvent("服务已关闭", "局域网联调已断开", isError = false)
        }
    }

    private fun appendEvent(action: String, detail: String, isError: Boolean) {
        eventLog.add(0, ThemeLiveBridgeEvent(action = action, detail = detail, isError = isError))
        while (eventLog.size > 24) {
            eventLog.removeAt(eventLog.lastIndex)
        }
    }

    fun handle(request: ThemeLiveBridgeServer.Request): ThemeLiveBridgeServer.Response {
        val method = request.method.uppercase()
        return when (method to request.path) {
            "GET" to "/api/ping",
            "GET" to "/health" -> ThemeLiveBridgeServer.Response.json(
                buildJsonObject {
                    put("ok", true)
                    put("app", "观页")
                    put("platform", "android")
                    put("version", store.appVersion)
                    put("appearanceMode", store.appearanceMode.rawValue)
                    put("activePackID", store.activePack.id)
                    put("activePackName", store.activePack.name)
                }
            )

            "GET" to "/api/theme/current",
            "GET" to "/theme" -> {
                val packObj = ThemePackJson.encodeToJsonElement(ThemePack.serializer(), store.activePack).jsonObject
                val customIds = JsonArray(store.customPacks.map { JsonPrimitive(it.id) })
                ThemeLiveBridgeServer.Response.json(
                    buildJsonObject {
                        put("ok", true)
                        put("appearanceMode", store.appearanceMode.rawValue)
                        put("pack", packObj)
                        put("customPackIDs", customIds)
                    }
                )
            }

            "GET" to "/api/theme/asset" -> handleGetAsset(request.queryItems)

            "POST" to "/api/theme/apply",
            "POST" to "/theme/patch" -> handleApply(request.body)

            "POST" to "/api/theme/asset" -> handleUploadAsset(request.body)

            "POST" to "/api/theme/appearance" -> handleAppearance(request.body)

            "POST" to "/api/theme/save",
            "POST" to "/theme/save" -> handleSave(request.body)

            else -> ThemeLiveBridgeServer.Response.error(
                "未知路由：${request.method} ${request.path}",
                status = "404 Not Found"
            )
        }
    }

    private fun ensureEditablePack(preferredName: String? = null): ThemePack {
        val active = store.activePack
        if (!active.isBuiltIn) return active
        val trimmed = preferredName?.trim()?.takeIf { it.isNotEmpty() }
        val name = trimmed ?: "${active.name} · AI 联调"
        return store.duplicatePack(active, name = name, activateGlobal = true)
    }

    private fun handleGetAsset(query: Map<String, String>): ThemeLiveBridgeServer.Response {
        val rawName = query["name"]?.trim()?.takeIf { it.isNotEmpty() }
            ?: return ThemeLiveBridgeServer.Response.error("缺少 name 参数")
        val safeName = File(rawName).name
        val file = store.assetStore.fileFor(safeName)
            ?: return ThemeLiveBridgeServer.Response.error("未找到素材 $safeName", "404 Not Found")
        val data = runCatching { file.readBytes() }.getOrNull()
            ?: return ThemeLiveBridgeServer.Response.error("读取素材失败", "500 Internal Server Error")
        val mime = when (file.extension.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
        return ThemeLiveBridgeServer.Response("200 OK", mime, data)
    }

    private fun handleApply(body: ByteArray): ThemeLiveBridgeServer.Response {
        val payload = runCatching {
            ThemePackJson.parseToJsonElement(String(body, StandardCharsets.UTF_8)).jsonObject
        }.getOrNull() ?: return ThemeLiveBridgeServer.Response.error("请求体必须是 JSON 对象")

        val requestedName = payload["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val activate = payload["activate"]?.jsonPrimitive?.booleanOrNull ?: true

        return runCatching {
            val basePack: ThemePack = when {
                payload["pack"] is JsonObject -> {
                    val fullObj = payload["pack"]!!.jsonObject.toMutableMap()
                    val existingCustom = store.activePack.takeIf { !it.isBuiltIn }
                    val targetId = fullObj["id"]?.jsonPrimitive?.contentOrNull?.trim()
                    if (targetId.isNullOrEmpty() || store.allPacks.any { it.id == targetId && it.isBuiltIn }) {
                        fullObj["id"] = JsonPrimitive(existingCustom?.id ?: "live-ai-${UUID.randomUUID().toString().take(8)}")
                    }
                    fullObj["isBuiltIn"] = JsonPrimitive(false)
                    if (requestedName != null) fullObj["name"] = JsonPrimitive(requestedName)
                    ThemePackJson.decodeFromJsonElement(ThemePack.serializer(), JsonObject(fullObj)).normalized()
                }
                payload["patch"] is JsonObject -> {
                    val editable = ensureEditablePack(requestedName)
                    val baseObj = ThemePackJson.encodeToJsonElement(ThemePack.serializer(), editable).jsonObject
                    val merged = deepMerge(baseObj, payload["patch"]!!.jsonObject).toMutableMap()
                    merged["id"] = JsonPrimitive(editable.id)
                    merged["isBuiltIn"] = JsonPrimitive(false)
                    if (requestedName != null) merged["name"] = JsonPrimitive(requestedName)
                    ThemePackJson.decodeFromJsonElement(ThemePack.serializer(), JsonObject(merged)).normalized()
                }
                else -> return ThemeLiveBridgeServer.Response.error("请提供 pack 或 patch 字段")
            }

            if (!store.updatePack(basePack, pruneOrphans = false)) {
                return ThemeLiveBridgeServer.Response.error("主题持久化失败", "500 Internal Server Error")
            }
            if (activate) store.selectPack(basePack.id)
            appendEvent("实时应用主题", "「${basePack.name}」", isError = false)
            ThemeLiveBridgeServer.Response.json(
                buildJsonObject {
                    put("ok", true)
                    put("packID", basePack.id)
                    put("packName", basePack.name)
                    put("appearanceMode", store.appearanceMode.rawValue)
                }
            )
        }.getOrElse { err ->
            appendEvent("应用失败", err.message ?: "unknown", isError = true)
            ThemeLiveBridgeServer.Response.error("主题解析失败：${err.message}")
        }
    }

    private fun handleUploadAsset(body: ByteArray): ThemeLiveBridgeServer.Response {
        val payload = runCatching {
            ThemePackJson.parseToJsonElement(String(body, StandardCharsets.UTF_8)).jsonObject
        }.getOrNull() ?: return ThemeLiveBridgeServer.Response.error("请求体必须是 JSON 对象")

        val slot = payload["slot"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: return ThemeLiveBridgeServer.Response.error("缺少有效 slot 或 dataBase64 图片数据")
        val b64 = payload["dataBase64"]?.jsonPrimitive?.contentOrNull
            ?: return ThemeLiveBridgeServer.Response.error("缺少有效 slot 或 dataBase64 图片数据")
        val rawData = ReaderSVGValidator.decodeBase64Lenient(b64)?.takeIf { it.isNotEmpty() }
            ?: return ThemeLiveBridgeServer.Response.error("缺少有效 slot 或 dataBase64 图片数据")

        if (rawData.size > 12 * 1024 * 1024) {
            return ThemeLiveBridgeServer.Response.error("单张素材不能超过 12MB", "413 Payload Too Large")
        }
        if (!ThemeAssetStore.isSupportedRasterImage(rawData)) {
            return ThemeLiveBridgeServer.Response.error("无法解码为有效图片（仅支持 PNG/JPG/WebP）")
        }

        val ext = payload["filename"]?.jsonPrimitive?.contentOrNull?.let { File(it).extension.lowercase() }
            ?.takeIf { it in setOf("png", "jpg", "jpeg", "webp") }
            ?: ThemeAssetStore.detectImageExtension(rawData)

        return runCatching {
            val editable = ensureEditablePack()
            val savedName = store.assetStore.saveRawAssetData(rawData, preferredExtension = ext, isIcon = slot.startsWith("icon:"))
            val updated = when (slot) {
                "chrome_bg", "global_light" -> editable.copy(chrome = editable.chrome.copy(backgroundImageFilename = savedName))
                "chrome_dark_bg", "global_dark" -> editable.copy(chrome = editable.chrome.copy(darkBackgroundImageFilename = savedName))
                "reader_bg", "reader_light" -> editable.copy(readerPaper = editable.readerPaper.copy(backgroundImageFilename = savedName))
                "reader_dark_bg", "reader_dark" -> editable.copy(readerPaper = editable.readerPaper.copy(darkBackgroundImageFilename = savedName))
                "settings_card_bg", "theme_tile_cover" -> editable.copy(
                    chrome = editable.chrome.copy(
                        settingsCard = editable.chrome.settingsCard.copy(backgroundImageFilename = savedName)
                    )
                )
                else -> {
                    if (slot.startsWith("icon:")) {
                        val iconKey = slot.removePrefix("icon:").trim()
                        if (iconKey.isEmpty()) return ThemeLiveBridgeServer.Response.error("图标槽位名称为空")
                        val existing = editable.iconOverrides[iconKey] ?: ThemeIconOverride()
                        val nextIcons = editable.iconOverrides.toMutableMap().apply {
                            put(iconKey, existing.copy(imageFilename = savedName))
                        }
                        editable.copy(iconOverrides = nextIcons)
                    } else {
                        return ThemeLiveBridgeServer.Response.error("不支持的素材槽位：$slot")
                    }
                }
            }
            if (!store.updatePack(updated, pruneOrphans = false)) {
                return ThemeLiveBridgeServer.Response.error("绑定素材失败", "500 Internal Server Error")
            }
            store.selectPack(updated.id)
            appendEvent("上传素材", "$slot → $savedName", isError = false)
            ThemeLiveBridgeServer.Response.json(
                buildJsonObject {
                    put("ok", true)
                    put("slot", slot)
                    put("filename", savedName)
                    put("packID", updated.id)
                }
            )
        }.getOrElse { err ->
            appendEvent("素材上传失败", err.message ?: "unknown", isError = true)
            ThemeLiveBridgeServer.Response.error("素材保存失败：${err.message}")
        }
    }

    private fun handleAppearance(body: ByteArray): ThemeLiveBridgeServer.Response {
        val payload = runCatching {
            ThemePackJson.parseToJsonElement(String(body, StandardCharsets.UTF_8)).jsonObject
        }.getOrNull()
        val modeRaw = payload?.get("mode")?.jsonPrimitive?.contentOrNull?.lowercase()
            ?: return ThemeLiveBridgeServer.Response.error("缺少 mode 参数（light / dark / system）")
        val targetMode = when (modeRaw) {
            "light" -> AppAppearanceMode.LIGHT
            "dark" -> AppAppearanceMode.DARK
            "system" -> AppAppearanceMode.SYSTEM
            else -> return ThemeLiveBridgeServer.Response.error("无效模式：$modeRaw")
        }
        store.appearanceMode = targetMode
        appendEvent("切换外观模式", targetMode.shortName, isError = false)
        return ThemeLiveBridgeServer.Response.json(
            buildJsonObject {
                put("ok", true)
                put("appearanceMode", targetMode.rawValue)
            }
        )
    }

    private fun handleSave(body: ByteArray): ThemeLiveBridgeServer.Response {
        val payload = runCatching {
            if (body.isEmpty()) JsonObject(emptyMap())
            else ThemePackJson.parseToJsonElement(String(body, StandardCharsets.UTF_8)).jsonObject
        }.getOrDefault(JsonObject(emptyMap()))

        val reqName = payload["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val reqTagline = (payload["tagline"] ?: payload["author"])?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

        return runCatching {
            var editable = ensureEditablePack(reqName)
            if (reqName != null) editable = editable.copy(name = reqName)
            if (reqTagline != null) editable = editable.copy(tagline = reqTagline)
            if (!store.updatePack(editable, pruneOrphans = true)) {
                return ThemeLiveBridgeServer.Response.error("保存主题失败", "500 Internal Server Error")
            }
            store.selectPack(editable.id)
            appendEvent("保存主题", "「${editable.name}」已定稿", isError = false)
            ThemeLiveBridgeServer.Response.json(
                buildJsonObject {
                    put("ok", true)
                    put("packID", editable.id)
                    put("packName", editable.name)
                }
            )
        }.getOrElse { err ->
            appendEvent("保存失败", err.message ?: "unknown", isError = true)
            ThemeLiveBridgeServer.Response.error("保存失败：${err.message}")
        }
    }

    companion object {
        /**
         * Recursive JSON merge matching iOS `ThemeLiveBridgeCoordinator.deepMerge(base:patch:)`:
         * `JsonNull` deletes keys, nested [JsonObject]s merge recursively, primitives/arrays overwrite.
         */
        fun deepMerge(base: JsonObject, patch: JsonObject): JsonObject {
            val result = base.toMutableMap()
            for ((key, value) in patch) {
                when {
                    value is JsonNull -> result.remove(key)
                    value is JsonObject && result[key] is JsonObject ->
                        result[key] = deepMerge(result[key]!!.jsonObject, value)
                    else -> result[key] = value
                }
            }
            return JsonObject(result)
        }
    }
}
