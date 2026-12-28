package com.novelreader.app.core.providers

import com.novelreader.app.core.theme.ThemeStoreClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Serializable
data class GuanyeCloudSyncBookPreview(
    val title: String,
    val author: String = "",
    val currentChapterIndex: Int = 0,
    val totalChapters: Int = 0,
    val lastReadAt: String? = null
) {
    val id: String get() = "$title-$author-$currentChapterIndex"
}

@Serializable
data class GuanyeCloudSyncNotePreview(
    val bookTitle: String,
    val chapterTitle: String = "",
    val excerpt: String = "",
    val content: String = "",
    val createdAt: String? = null
) {
    val id: String get() = "$bookTitle-$chapterTitle-${content.take(24)}"
}

@Serializable
data class GuanyeCloudSyncSummary(
    val booksCount: Int = 0,
    val notesCount: Int = 0,
    val bookmarksCount: Int = 0,
    val sourcesCount: Int = 0,
    val aiArchivesCount: Int = 0,
    val recentBooks: List<GuanyeCloudSyncBookPreview> = emptyList(),
    val recentNotes: List<GuanyeCloudSyncNotePreview> = emptyList()
)

@Serializable
data class GuanyeCloudSyncStatus(
    val hasSnapshot: Boolean = false,
    val updatedAt: String? = null,
    val deviceName: String? = null,
    val schemaVersion: Int? = null,
    val payloadBytes: Int? = null,
    val sha256: String? = null,
    val summary: GuanyeCloudSyncSummary? = null
)

data class GuanyeCloudUploadResult(
    val skippedIncremental: Boolean,
    val updatedAt: String = "",
    val deviceName: String = "",
    val payloadBytes: Int = 0,
    val sha256: String = "",
    val message: String = ""
)

/**
 * Guanye Cloud Space sync client mirroring iOS `GuanyeCloudSpaceService.swift`:
 * - Reuses ThemeHub Email OTP session (`guanye_hub_session`)
 * - Supports optional `INVITE_CODE` write gate header
 * - Performs content-hash incremental upload skip when local & remote SHA-256 match
 * - Uploads/downloads full backup snapshot JSON payloads cleanly (zero GMS).
 */
class GuanyeCloudSpaceService(
    private val themeStoreClient: ThemeStoreClient = ThemeStoreClient(),
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()
) {
    private val lastUploadedContentHashByOrigin = ConcurrentHashMap<String, String>()
    private val lastRemoteSha256ByOrigin = ConcurrentHashMap<String, String>()

    suspend fun sendEmailOtp(
        email: String,
        inviteCode: String = "",
        catalogUrl: String = ThemeStoreClient.DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): String = themeStoreClient.sendEmailOtp(email, inviteCode, catalogUrl)

    suspend fun verifyEmailOtp(
        email: String,
        code: String,
        displayName: String = "",
        inviteCode: String = "",
        catalogUrl: String = ThemeStoreClient.DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ) = themeStoreClient.verifyEmailOtp(email, code, displayName, inviteCode, catalogUrl)

    suspend fun fetchStatus(
        catalogUrl: String = ThemeStoreClient.DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): GuanyeCloudSyncStatus = withContext(Dispatchers.IO) {
        val req = buildAuthorizedRequest(
            path = "/api/v1/cloud-sync/status",
            method = "GET",
            catalogUrl = catalogUrl
        )
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw BookProviderException.NetworkError(parseServerError(raw, resp.code))
            }
            LegadoBookSource.legadoJson.decodeFromString(GuanyeCloudSyncStatus.serializer(), raw)
        }
    }

    /**
     * Uploads a serialized backup snapshot JSON string to Cloud Space.
     * When [forceUpload] is false and the SHA-256 matches the last uploaded snapshot & remote status,
     * skips network upload cleanly (`skippedIncremental = true`).
     */
    suspend fun uploadSnapshotJson(
        snapshotJson: String,
        deviceName: String = "Android",
        catalogUrl: String = ThemeStoreClient.DEFAULT_OFFICIAL_SOURCE.catalogUrl,
        inviteCode: String? = null,
        knownRemoteStatus: GuanyeCloudSyncStatus? = null,
        forceUpload: Boolean = false
    ): GuanyeCloudUploadResult = withContext(Dispatchers.IO) {
        val origin = ThemeStoreClient.resolveBaseOrigin(catalogUrl)
        val payloadBytes = snapshotJson.toByteArray(StandardCharsets.UTF_8)
        val localHash = sha256Hex(payloadBytes)

        val prevLocal = lastUploadedContentHashByOrigin[origin]
        val prevRemote = lastRemoteSha256ByOrigin[origin]
        if (!forceUpload &&
            knownRemoteStatus?.hasSnapshot == true &&
            prevLocal == localHash &&
            !knownRemoteStatus.sha256.isNullOrBlank() &&
            prevRemote == knownRemoteStatus.sha256
        ) {
            return@withContext GuanyeCloudUploadResult(
                skippedIncremental = true,
                updatedAt = knownRemoteStatus.updatedAt.orEmpty(),
                deviceName = knownRemoteStatus.deviceName ?: deviceName,
                payloadBytes = payloadBytes.size,
                sha256 = knownRemoteStatus.sha256,
                message = "云空间已是最新，无新增变更（已增量跳过）"
            )
        }

        val req = buildAuthorizedRequest(
            path = "/api/v1/cloud-sync/snapshot",
            method = "PUT",
            catalogUrl = catalogUrl,
            jsonBody = snapshotJson,
            deviceName = deviceName,
            inviteCode = inviteCode
        )
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw BookProviderException.NetworkError(parseServerError(raw, resp.code))
            }
            val obj = runCatching {
                LegadoBookSource.legadoJson.parseToJsonElement(raw) as? JsonObject
            }.getOrNull()
            val updatedAt = (obj?.get("updatedAt") as? JsonPrimitive)?.contentOrNull.orEmpty()
            val respDevice = (obj?.get("deviceName") as? JsonPrimitive)?.contentOrNull ?: deviceName
            val respBytes = (obj?.get("payloadBytes") as? JsonPrimitive)?.intOrNull ?: payloadBytes.size
            val respSha = (obj?.get("sha256") as? JsonPrimitive)?.contentOrNull ?: localHash

            lastUploadedContentHashByOrigin[origin] = localHash
            lastRemoteSha256ByOrigin[origin] = respSha

            GuanyeCloudUploadResult(
                skippedIncremental = false,
                updatedAt = updatedAt,
                deviceName = respDevice,
                payloadBytes = respBytes,
                sha256 = respSha,
                message = "已同步至观页云空间（${respBytes / 1024} KB）"
            )
        }
    }

    suspend fun downloadSnapshotJson(
        catalogUrl: String = ThemeStoreClient.DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): String = withContext(Dispatchers.IO) {
        val req = buildAuthorizedRequest(
            path = "/api/v1/cloud-sync/snapshot",
            method = "GET",
            catalogUrl = catalogUrl
        )
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw BookProviderException.NetworkError(parseServerError(raw, resp.code))
            }
            if (raw.isBlank()) {
                throw BookProviderException.ParseError("云空间暂无可下载的快照内容")
            }
            raw
        }
    }

    fun clearIncrementalCache(catalogUrl: String? = null) {
        if (catalogUrl == null) {
            lastUploadedContentHashByOrigin.clear()
            lastRemoteSha256ByOrigin.clear()
        } else {
            val origin = ThemeStoreClient.resolveBaseOrigin(catalogUrl)
            lastUploadedContentHashByOrigin.remove(origin)
            lastRemoteSha256ByOrigin.remove(origin)
        }
    }

    private fun buildAuthorizedRequest(
        path: String,
        method: String,
        catalogUrl: String,
        jsonBody: String? = null,
        deviceName: String? = null,
        inviteCode: String? = null
    ): Request {
        val origin = ThemeStoreClient.resolveBaseOrigin(catalogUrl)
        val token = themeStoreClient.getSessionToken(catalogUrl)
            ?: throw BookProviderException.NotConfigured("请先登录观页账号后再使用云空间")
        val builder = Request.Builder()
            .url("$origin$path")
            .header("Accept", "application/json")
            .header("Origin", origin)
            .header("Cookie", "guanye_hub_session=$token")
        if (!deviceName.isNullOrBlank()) {
            builder.header("X-Guanye-Device", deviceName.trim())
        }
        if (!inviteCode.isNullOrBlank()) {
            builder.header("X-Invite-Code", inviteCode.trim())
            builder.header("INVITE_CODE", inviteCode.trim())
        }
        when (method.uppercase()) {
            "GET" -> builder.get()
            "DELETE" -> builder.delete()
            else -> builder.method(
                method.uppercase(),
                (jsonBody ?: "").toRequestBody("application/json; charset=utf-8".toMediaType())
            )
        }
        return builder.build()
    }

    private fun parseServerError(raw: String, code: Int): String {
        val obj = runCatching { LegadoBookSource.legadoJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        val msg = (obj?.get("error") as? JsonPrimitive)?.contentOrNull?.trim()
        return if (!msg.isNullOrEmpty()) msg else "云空间请求失败（HTTP $code）"
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
