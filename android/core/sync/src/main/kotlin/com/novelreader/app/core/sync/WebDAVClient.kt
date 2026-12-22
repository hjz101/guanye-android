package com.novelreader.app.core.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URI
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

sealed class WebDAVException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class NotConfigured(message: String) : WebDAVException(message)
    class NetworkError(message: String, cause: Throwable? = null) : WebDAVException(message, cause)
    class ConflictError(message: String) : WebDAVException(message)
    class ParseError(message: String, cause: Throwable? = null) : WebDAVException(message, cause)
}

interface WebDAVVersionStore {
    suspend fun version(scopeKey: String): WebDAVRemoteVersion?
    suspend fun replace(value: WebDAVRemoteVersion?, scopeKey: String, expected: WebDAVRemoteVersion?)
}

class InMemoryWebDAVVersionStore : WebDAVVersionStore {
    private val map = ConcurrentHashMap<String, WebDAVRemoteVersion>()

    override suspend fun version(scopeKey: String): WebDAVRemoteVersion? = map[scopeKey]

    override suspend fun replace(value: WebDAVRemoteVersion?, scopeKey: String, expected: WebDAVRemoteVersion?) {
        if (map[scopeKey] != expected) return
        if (value == null) {
            map.remove(scopeKey)
        } else {
            map[scopeKey] = value
        }
    }
}

/**
 * Serializes upload & restore per `(endpoint, username)` so snapshots always reflect the latest
 * completed restore and conditional write baselines cannot race.
 */
object WebDAVOperationGate {
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun <T> withGate(key: String, block: suspend () -> T): T {
        val mutex = locks.computeIfAbsent(key) { Mutex() }
        return mutex.withLock { block() }
    }
}

data class WebDAVDownloadResult(
    val payload: NovelReaderBackupPayload,
    val remoteVersion: WebDAVRemoteVersion?
)

/**
 * Native OkHttp HTTPS-only WebDAV client matching iOS `WebDAVSyncService.swift`:
 * - Rejects non-HTTPS endpoints (Basic credentials never sent in cleartext).
 * - Uses strong validators (`If-Match` / `If-Unmodified-Since` / `If-None-Match: *`) by default,
 *   failing closed on weak ETags or unknown existing remotes.
 * - Supports `skipConditionalWriteHeaders` for Alist / OpenList compatibility gateways.
 */
class WebDAVClient(
    val config: WebDAVConfigSnapshot,
    private val httpClient: OkHttpClient = OkHttpClient(),
    private val versionStore: WebDAVVersionStore = InMemoryWebDAVVersionStore()
) {
    val operationKey: String
        get() = "${config.serverURL.trim().lowercase()}|${config.username.trim()}|${config.remoteFolder.trim('/')}"

    fun folderUrl(): String {
        val rawServer = config.serverURL.trim()
        if (rawServer.isEmpty()) {
            throw WebDAVException.NotConfigured("请填写有效的 HTTPS WebDAV 服务器地址（如 https://dav.jianguoyun.com/dav/）")
        }
        val normalizedBase = if (rawServer.endsWith("/")) rawServer else "$rawServer/"
        val uri = runCatching { URI(normalizedBase) }.getOrNull()
            ?: throw WebDAVException.NotConfigured("WebDAV 服务器地址格式无效")
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            throw WebDAVException.NotConfigured("请填写有效的 HTTPS WebDAV 服务器地址（禁止明文 HTTP）")
        }
        if (config.username.trim().isEmpty() || config.password.isEmpty()) {
            throw WebDAVException.NotConfigured("请填写 WebDAV 账号与应用密码")
        }
        val cleanFolder = config.remoteFolder.trim().trim('/')
        return if (cleanFolder.isEmpty()) normalizedBase else "$normalizedBase$cleanFolder/"
    }

    fun backupFileUrl(): String = "${folderUrl()}$BACKUP_FILE_NAME"

    fun themeAssetUrl(filename: String): String {
        val safeName = filename.substringAfterLast('/').substringAfterLast('\\')
        require(safeName.isNotEmpty() && safeName != "." && safeName != "..") { "Invalid asset filename" }
        return "${folderUrl()}ThemeAssets/$safeName"
    }

    suspend fun testConnection(): String = withContext(Dispatchers.IO) {
        val url = folderUrl()
        val req = authorizedRequestBuilder(url)
            .method("PROPFIND", "".toRequestBody(null))
            .header("Depth", "0")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            when (resp.code) {
                in 200..299 -> "连接成功，备份目录已就绪（HTTP ${resp.code}）"
                404 -> {
                    ensureRemoteDirectory()
                    "连接成功，已自动创建目录「${config.remoteFolder}」"
                }
                401, 403 -> throw WebDAVException.NetworkError("账号或应用密码认证失败（HTTP ${resp.code}）")
                else -> throw WebDAVException.NetworkError("服务器返回 HTTP ${resp.code}")
            }
        }
    }

    suspend fun ensureRemoteDirectory(subPath: String? = null) = withContext(Dispatchers.IO) {
        val cleanFolder = config.remoteFolder.trim().trim('/')
        if (cleanFolder.isEmpty() && subPath.isNullOrBlank()) return@withContext
        val targetUrl = if (subPath.isNullOrBlank()) {
            folderUrl()
        } else {
            "${folderUrl()}${subPath.trim('/')}/"
        }
        val req = authorizedRequestBuilder(targetUrl)
            .method("MKCOL", ByteArray(0).toRequestBody(null))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (resp.code !in 200..299 && resp.code != 405 && resp.code != 301) {
                throw WebDAVException.NetworkError("创建目录失败（HTTP ${resp.code}）")
            }
        }
    }

    /**
     * Downloads and validates `novelreader_backup.json`. Note: downloading alone does NOT authorize
     * subsequent conditional uploads until the caller actually applies/merges the restore and calls [acceptRestoredBase].
     */
    suspend fun downloadBackup(): WebDAVDownloadResult = withContext(Dispatchers.IO) {
        val url = backupFileUrl()
        val req = authorizedRequestBuilder(url).get().build()
        httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 404) {
                throw WebDAVException.NetworkError("云端尚未存在备份文件（HTTP 404）")
            }
            if (resp.code !in 200..299) {
                throw WebDAVException.NetworkError("下载云端备份失败（HTTP ${resp.code}）")
            }
            val body = resp.body?.string()
                ?: throw WebDAVException.ParseError("云端备份响应体为空")
            val payload = try {
                NovelReaderBackupPayload.decodeFromJson(body)
            } catch (e: Throwable) {
                throw WebDAVException.ParseError("云端备份解析失败：${e.message}", e)
            }
            val version = WebDAVRemoteVersion.fromHeaders(
                etag = resp.header("ETag"),
                lastModified = resp.header("Last-Modified"),
                date = resp.header("Date")
            )
            WebDAVDownloadResult(payload = payload, remoteVersion = version)
        }
    }

    suspend fun acceptRestoredBase(version: WebDAVRemoteVersion?) {
        val current = versionStore.version(operationKey)
        versionStore.replace(value = version, scopeKey = operationKey, expected = current)
    }

    /**
     * Uploads [payload] with optimistic concurrency protection matching iOS `WebDAVBackupTests`:
     * - Probes remote via `GET` first.
     * - If `404`, creates with `If-None-Match: *`.
     * - If `200`, verifies remote validator matches locally known base before issuing `PUT` with `If-Match` / `If-Unmodified-Since`.
     * - Rejects unversioned / weak-ETag / diverged remotes unless [forceOverwrite] or `skipConditionalWriteHeaders` is set.
     */
    suspend fun uploadBackup(
        payload: NovelReaderBackupPayload,
        forceOverwrite: Boolean = false
    ): WebDAVRemoteVersion? = withContext(Dispatchers.IO) {
        payload.validateVersion()
        val url = backupFileUrl()
        val knownBase = versionStore.version(operationKey)
        var createOnly = false
        var expectedHeaderVersion: WebDAVRemoteVersion? = null

        if (!forceOverwrite && !config.skipConditionalWriteHeaders) {
            val probeReq = authorizedRequestBuilder(url).get().build()
            httpClient.newCall(probeReq).execute().use { probe ->
                when (probe.code) {
                    404 -> createOnly = true
                    in 200..299 -> {
                        val remoteVersion = WebDAVRemoteVersion.fromHeaders(
                            etag = probe.header("ETag"),
                            lastModified = probe.header("Last-Modified"),
                            date = probe.header("Date")
                        ) ?: throw WebDAVException.ConflictError("云端存在未提供强校验头（ETag/Last-Modified）的备份，请先恢复或开启强制覆盖")
                        if (knownBase == null || knownBase != remoteVersion) {
                            throw WebDAVException.ConflictError("云端存在更新的备份版本，请先下载合并后再上传")
                        }
                        expectedHeaderVersion = remoteVersion
                    }
                    else -> throw WebDAVException.NetworkError("检查云端备份状态失败（HTTP ${probe.code}）")
                }
            }
        }

        val jsonBytes = WebDAVBackupJson.encodeToString(NovelReaderBackupPayload.serializer(), payload)
            .toByteArray(Charsets.UTF_8)
        val putBuilder = authorizedRequestBuilder(url)
            .put(jsonBytes.toRequestBody(JSON_MEDIA_TYPE))

        if (!forceOverwrite && !config.skipConditionalWriteHeaders) {
            when {
                createOnly -> putBuilder.header("If-None-Match", "*")
                expectedHeaderVersion is WebDAVRemoteVersion.ETag ->
                    putBuilder.header("If-Match", expectedHeaderVersion.value)
                expectedHeaderVersion is WebDAVRemoteVersion.LastModified ->
                    putBuilder.header("If-Unmodified-Since", expectedHeaderVersion.value)
            }
        }

        httpClient.newCall(putBuilder.build()).execute().use { resp ->
            if (resp.code == 412) {
                throw WebDAVException.ConflictError("云端备份在上传期间被其他设备修改（HTTP 412），请重新合并同步")
            }
            if (resp.code !in 200..299) {
                throw WebDAVException.NetworkError("上传云端备份失败（HTTP ${resp.code}）")
            }
            val newVersion = WebDAVRemoteVersion.fromHeaders(
                etag = resp.header("ETag"),
                lastModified = resp.header("Last-Modified"),
                date = resp.header("Date")
            )
            versionStore.replace(value = newVersion, scopeKey = operationKey, expected = knownBase)
            newVersion
        }
    }

    suspend fun uploadThemeAsset(filename: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        ensureRemoteDirectory("ThemeAssets")
        val req = authorizedRequestBuilder(themeAssetUrl(filename))
            .put(bytes.toRequestBody(OCTET_STREAM_MEDIA_TYPE))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (resp.code !in 200..299) {
                throw WebDAVException.NetworkError("上传主题素材 $filename 失败（HTTP ${resp.code}）")
            }
        }
    }

    suspend fun downloadThemeAsset(filename: String): ByteArray? = withContext(Dispatchers.IO) {
        val req = authorizedRequestBuilder(themeAssetUrl(filename)).get().build()
        httpClient.newCall(req).execute().use { resp ->
            if (resp.code == 404) return@withContext null
            if (resp.code !in 200..299) {
                throw WebDAVException.NetworkError("下载主题素材 $filename 失败（HTTP ${resp.code}）")
            }
            resp.body?.bytes()
        }
    }

    private fun authorizedRequestBuilder(url: String): Request.Builder =
        Request.Builder()
            .url(url)
            .header("Authorization", buildBasicAuthHeader(config.username.trim(), config.password))

    companion object {
        const val BACKUP_FILE_NAME = "novelreader_backup.json"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val OCTET_STREAM_MEDIA_TYPE = "application/octet-stream".toMediaType()

        fun buildBasicAuthHeader(username: String, password: String): String {
            val token = Base64.getEncoder().encodeToString("$username:$password".toByteArray(Charsets.UTF_8))
            return "Basic $token"
        }
    }
}
