package com.novelreader.app.core.providers

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean

data class WiFiUploadedFile(
    val fileName: String,
    val tempFile: File,
    val byteCount: Long
)

/**
 * Authenticated LAN Wi-Fi book & archive upload server matching iOS `WiFiTransferServer.swift`:
 * - Serves `GET /?t=<token>` web upload UI and accepts `POST /upload?t=<token>&filename=<name>`
 * - Enforces constant-time session token verification, anti-DNS-rebinding `Host`/`Origin` checks,
 *   16 KiB header cap, `maxUploadBytes` (default 512 MiB) body streaming cap, safe filename & extension allowlist
 * - Serializes upload handler invocations so concurrent drops never race on shelf/book state
 */
class WiFiTransferServer(
    private val maxUploadBytes: Long = DEFAULT_MAX_UPLOAD_BYTES,
    private val allowedExtensions: Set<String> = DEFAULT_ALLOWED_EXTENSIONS,
    private val uploadHandler: (WiFiUploadedFile) -> Result<String>
) {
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
    private val uploadSerialLock = Any()

    @Volatile
    var accessToken: String = ""
        private set

    @Volatile
    var boundPort: Int = 0
        private set

    @Volatile
    var advertisedHost: String = "127.0.0.1"
        private set

    val isRunning: Boolean get() = running.get()

    fun start(preferredPort: Int = 8080, fixedToken: String? = null): StartResult {
        stop()
        accessToken = fixedToken?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString().replace("-", "")
        advertisedHost = localWiFiIPv4Address() ?: "127.0.0.1"

        val socket = runCatching { ServerSocket(preferredPort) }
            .getOrElse { ServerSocket(0) }
        serverSocket = socket
        boundPort = socket.localPort
        running.set(true)

        val pool = Executors.newFixedThreadPool(MAX_CONCURRENT_CONNECTIONS) { r ->
            Thread(r, "WiFiTransfer-Worker").apply { isDaemon = true }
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
        }, "WiFiTransfer-Accept").apply {
            isDaemon = true
            start()
        }

        return StartResult(
            url = "http://$advertisedHost:$boundPort/?t=$accessToken",
            port = boundPort,
            token = accessToken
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
        val headerBuf = ByteArrayOutputStream()
        var crlfState = 0
        var headerTooLarge = false

        while (true) {
            val b = input.read()
            if (b == -1) return
            headerBuf.write(b)
            if (headerBuf.size() > MAX_HEADER_BYTES) {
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
            sendJson(socket, "431 Request Header Fields Too Large", ok = false, message = "请求头过大")
            return
        }

        val rawHeader = headerBuf.toString(StandardCharsets.UTF_8.name()).removeSuffix("\r\n\r\n")
        val header = parseHttpHeader(rawHeader)
        if (header == null) {
            sendJson(socket, "400 Bad Request", ok = false, message = "无效的 HTTP 请求")
            return
        }
        val (path, query) = splitTarget(header.target)
        if (!hasValidToken(query, header.fields)) {
            sendJson(socket, "401 Unauthorized", ok = false, message = "访问令牌无效或缺失")
            return
        }
        if (!validRequestAuthority(header)) {
            sendJson(socket, "403 Forbidden", ok = false, message = "禁止的 Host 或 Origin")
            return
        }
        if (header.contentLength < 0 || header.contentLength > maxUploadBytes) {
            sendJson(socket, "413 Payload Too Large", ok = false, message = "上传文件超过体积上限")
            return
        }

        when {
            header.method == "GET" && path == "/" -> {
                val html = UPLOAD_PAGE_HTML.replace("__WIFI_TOKEN__", accessToken)
                sendResponse(socket, "200 OK", "text/html; charset=utf-8", html.toByteArray(StandardCharsets.UTF_8))
            }
            header.method == "POST" && path == "/upload" -> {
                if (header.contentLength <= 0L) {
                    sendJson(socket, "400 Bad Request", ok = false, message = "上传内容为空")
                    return
                }
                val rawName = query["filename"]?.trim()
                val safeName = sanitizeFilename(rawName)
                if (safeName == null) {
                    sendJson(socket, "400 Bad Request", ok = false, message = "文件名非法或缺失")
                    return
                }
                val ext = safeName.substringAfterLast('.', "").lowercase()
                if (ext.isEmpty() || ext !in allowedExtensions) {
                    sendJson(socket, "415 Unsupported Media Type", ok = false, message = "不支持的文件类型: .$ext")
                    return
                }

                val tempDir = Files.createTempDirectory("wifi_upload_").toFile()
                val tempFile = File(tempDir, safeName)
                try {
                    var received = 0L
                    val buf = ByteArray(16 * 1024)
                    BufferedOutputStream(FileOutputStream(tempFile)).use { out ->
                        while (received < header.contentLength) {
                            val toRead = minOf(buf.size.toLong(), header.contentLength - received).toInt()
                            val n = input.read(buf, 0, toRead)
                            if (n <= 0) {
                                sendJson(socket, "400 Bad Request", ok = false, message = "上传连接提前中断")
                                return
                            }
                            out.write(buf, 0, n)
                            received += n
                        }
                    }

                    val outcome = synchronized(uploadSerialLock) {
                        uploadHandler(WiFiUploadedFile(fileName = safeName, tempFile = tempFile, byteCount = received))
                    }
                    outcome.fold(
                        onSuccess = { msg -> sendJson(socket, "200 OK", ok = true, message = msg) },
                        onFailure = { err ->
                            sendJson(socket, "422 Unprocessable Entity", ok = false, message = err.message ?: "导入失败")
                        }
                    )
                } finally {
                    tempDir.deleteRecursively()
                }
            }
            else -> sendResponse(socket, "404 Not Found", "text/plain; charset=utf-8", "Not Found".toByteArray(StandardCharsets.UTF_8))
        }
    }

    private fun hasValidToken(query: Map<String, String>, headers: Map<String, String>): Boolean {
        val expected = accessToken
        if (expected.isEmpty()) return false
        val qToken = query["t"] ?: query["token"]
        if (qToken != null && constantTimeEquals(qToken, expected)) return true
        val auth = headers["authorization"]?.trim()
        if (auth != null && auth.lowercase().startsWith("bearer ")) {
            if (constantTimeEquals(auth.drop(7).trim(), expected)) return true
        }
        return false
    }

    private fun validRequestAuthority(header: ParsedHeader): Boolean {
        val host = header.fields["host"]?.trim()?.lowercase() ?: return false
        val allowedHosts = setOf(
            "$advertisedHost:$boundPort".lowercase(),
            "127.0.0.1:$boundPort",
            "localhost:$boundPort",
            advertisedHost.lowercase(),
            "127.0.0.1",
            "localhost"
        )
        if (host !in allowedHosts) return false
        val origin = header.fields["origin"]?.trim()?.lowercase()
        if (origin != null && origin != "http://$host") return false
        return true
    }

    private fun sendJson(socket: Socket, status: String, ok: Boolean, message: String) {
        val json = buildJsonObject {
            put("ok", ok)
            put("message", message)
        }.toString()
        sendResponse(socket, status, "application/json; charset=utf-8", json.toByteArray(StandardCharsets.UTF_8))
    }

    private fun sendResponse(socket: Socket, status: String, contentType: String, body: ByteArray) {
        val head = "HTTP/1.1 $status\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n" +
            "Cache-Control: no-store\r\n" +
            "Referrer-Policy: no-referrer\r\n\r\n"
        val out = socket.getOutputStream()
        out.write(head.toByteArray(StandardCharsets.UTF_8))
        out.write(body)
        out.flush()
    }

    private data class ParsedHeader(
        val method: String,
        val target: String,
        val fields: Map<String, String>,
        val contentLength: Long
    )

    companion object {
        const val DEFAULT_MAX_UPLOAD_BYTES = 512L * 1024L * 1024L
        const val MAX_HEADER_BYTES = 16 * 1024
        const val MAX_CONCURRENT_CONNECTIONS = 8
        const val CONNECTION_TIMEOUT_MS = 30_000

        val DEFAULT_ALLOWED_EXTENSIONS = setOf(
            "txt", "epub", "pdf", "cbz",
            "qtheme", "qthemeset", "guanyebackup",
            "guanyesplash", "guanyeloader", "guanyewidget",
            "red", "qitheme", "qipreset", "styles",
            "ttf", "otf", "ttc", "json",
            "mp3", "m4a", "m4b", "wav", "flac", "aac"
        )

        fun sanitizeFilename(rawName: String?): String? {
            if (rawName.isNullOrBlank()) return null
            if (rawName.contains('\u0000') || rawName.contains('/') || rawName.contains('\\') || rawName.contains("..")) {
                return null
            }
            val clean = File(rawName).name.trim()
            if (clean.isEmpty() || clean == "." || clean == ".." || clean.length > 200) return null
            return clean
        }

        private fun constantTimeEquals(a: String, b: String): Boolean {
            val ab = a.toByteArray(StandardCharsets.UTF_8)
            val bb = b.toByteArray(StandardCharsets.UTF_8)
            if (ab.size != bb.size || ab.isEmpty()) return false
            var diff = 0
            for (i in ab.indices) diff = diff or (ab[i].toInt() xor bb[i].toInt())
            return diff == 0
        }

        private fun parseHttpHeader(raw: String): ParsedHeader? {
            val lines = raw.split("\r\n")
            val first = lines.firstOrNull()?.split(' ') ?: return null
            if (first.size != 3) return null
            val method = first[0]
            val target = first[1]
            val version = first[2]
            if (method !in setOf("GET", "POST")) return null
            if (!target.startsWith("/") || target.startsWith("//")) return null
            if (version != "HTTP/1.1" && version != "HTTP/1.0") return null

            val fields = mutableMapOf<String, String>()
            for (line in lines.drop(1)) {
                val colon = line.indexOf(':')
                if (colon <= 0) return null
                val key = line.substring(0, colon).trim().lowercase()
                if (key.isEmpty() || key in fields) return null
                fields[key] = line.substring(colon + 1).trim()
            }
            if ("transfer-encoding" in fields) return null
            val contentLength = fields["content-length"]?.let {
                if (it.isEmpty() || !it.all(Char::isDigit)) return null
                it.toLongOrNull() ?: return null
            } ?: 0L
            return ParsedHeader(method, target, fields, contentLength)
        }

        private fun splitTarget(target: String): Pair<String, Map<String, String>> {
            val qIdx = target.indexOf('?')
            if (qIdx < 0) return target to emptyMap()
            val path = target.substring(0, qIdx)
            val map = mutableMapOf<String, String>()
            for (pair in target.substring(qIdx + 1).split('&')) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                if (eq < 0) map[urlDecode(pair)] = ""
                else map[urlDecode(pair.substring(0, eq))] = urlDecode(pair.substring(eq + 1))
            }
            return path to map
        }

        private fun urlDecode(s: String): String =
            runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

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

        private const val UPLOAD_PAGE_HTML = """<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>观页 Wi-Fi 传书</title></head><body><h2>观页 · 局域网传书</h2><p>支持 TXT / EPUB / PDF / CBZ / .qtheme / .guanyebackup</p><input id="f" type="file" multiple><script>const t="__WIFI_TOKEN__";document.getElementById("f").onchange=async e=>{for(const file of e.target.files){await fetch("/upload?t="+encodeURIComponent(t)+"&filename="+encodeURIComponent(file.name),{method:"POST",body:file});}};</script></body></html>"""
    }
}
