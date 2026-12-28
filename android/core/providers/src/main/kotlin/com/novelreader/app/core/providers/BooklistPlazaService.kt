package com.novelreader.app.core.providers

import com.novelreader.app.core.theme.ThemeStoreClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

@Serializable
data class CommunityBooklistItem(
    val title: String,
    val author: String = "",
    val rating: Double = 5.0,
    val review: String = "",
    val tags: List<String> = emptyList()
) {
    val id: String get() = "$title|$author"
}

@Serializable
data class CommunityBooklist(
    val id: String,
    val authorId: String = "",
    val authorName: String = "",
    val title: String,
    val tagline: String = "",
    val tags: List<String> = emptyList(),
    val items: List<CommunityBooklistItem> = emptyList(),
    val booksCount: Int = items.size,
    val likesCount: Int = 0,
    val importsCount: Int = 0,
    val likedByMe: Boolean? = null,
    val createdAt: String = "",
    val updatedAt: String = ""
)

enum class BooklistPlazaSort(val rawValue: String, val label: String) {
    LATEST("latest", "最新分享"),
    LIKED("liked", "最多赞"),
    IMPORTED("imported", "最多收藏")
}

data class BooklistLikeResult(
    val liked: Boolean,
    val likesCount: Int
)

@Serializable
private data class CreateBooklistPayload(
    val title: String,
    val tagline: String,
    val tags: List<String>,
    val items: List<CommunityBooklistItem>
)

/**
 * Client for 「书荒广场」 (Booklist Plaza) hosted on Guanye ThemeHub (`https://themes.huaiju.xyz`).
 * Mirrors iOS `BooklistPlazaService.swift` (zero GMS).
 */
class BooklistPlazaService(
    private val themeStoreClient: ThemeStoreClient = ThemeStoreClient(),
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
) {

    suspend fun fetchBooklists(
        sort: BooklistPlazaSort = BooklistPlazaSort.LATEST,
        query: String = "",
        catalogUrl: String = ThemeStoreClient.DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): List<CommunityBooklist> = withContext(Dispatchers.IO) {
        val qs = buildString {
            append("sort=").append(sort.rawValue)
            val trimmed = query.trim()
            if (trimmed.isNotEmpty()) {
                append("&q=").append(URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name()))
            }
        }
        val req = buildRequest("/api/v1/booklists?$qs", "GET", catalogUrl)
        val raw = executeForBody(req)
        val obj = LegadoBookSource.legadoJson.parseToJsonElement(raw) as? JsonObject
            ?: return@withContext emptyList()
        val arr = obj["booklists"] ?: return@withContext emptyList()
        LegadoBookSource.legadoJson.decodeFromJsonElement(ListSerializer(CommunityBooklist.serializer()), arr)
    }

    suspend fun fetchDetail(
        id: String,
        catalogUrl: String = ThemeStoreClient.DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): CommunityBooklist = withContext(Dispatchers.IO) {
        val req = buildRequest("/api/v1/booklists/${encodePath(id)}", "GET", catalogUrl)
        val raw = executeForBody(req)
        val obj = LegadoBookSource.legadoJson.parseToJsonElement(raw) as? JsonObject
            ?: throw BookProviderException.ParseError("书单详情格式错误")
        val bl = obj["booklist"] ?: throw BookProviderException.ParseError("缺少 booklist 字段")
        LegadoBookSource.legadoJson.decodeFromJsonElement(CommunityBooklist.serializer(), bl)
    }

    suspend fun publishBooklist(
        title: String,
        tagline: String,
        tags: List<String>,
        items: List<CommunityBooklistItem>,
        catalogUrl: String = ThemeStoreClient.DEFAULT_OFFICIAL_SOURCE.catalogUrl,
        inviteCode: String? = null
    ): CommunityBooklist = withContext(Dispatchers.IO) {
        val body = LegadoBookSource.legadoJson.encodeToString(
            CreateBooklistPayload(title.trim(), tagline.trim(), tags, items)
        )
        val req = buildRequest(
            path = "/api/v1/booklists",
            method = "POST",
            catalogUrl = catalogUrl,
            requireAuth = true,
            jsonBody = body,
            inviteCode = inviteCode
        )
        val raw = executeForBody(req)
        val obj = LegadoBookSource.legadoJson.parseToJsonElement(raw) as? JsonObject
            ?: throw BookProviderException.ParseError("发布书单响应格式错误")
        val bl = obj["booklist"] ?: throw BookProviderException.ParseError("发布响应缺少 booklist 字段")
        LegadoBookSource.legadoJson.decodeFromJsonElement(CommunityBooklist.serializer(), bl)
    }

    suspend fun toggleLike(
        id: String,
        catalogUrl: String = ThemeStoreClient.DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): BooklistLikeResult = withContext(Dispatchers.IO) {
        val req = buildRequest(
            path = "/api/v1/booklists/${encodePath(id)}/like",
            method = "POST",
            catalogUrl = catalogUrl,
            requireAuth = true,
            jsonBody = "{}"
        )
        val raw = executeForBody(req)
        val obj = LegadoBookSource.legadoJson.parseToJsonElement(raw) as? JsonObject
            ?: throw BookProviderException.ParseError("点赞响应格式错误")
        BooklistLikeResult(
            liked = (obj["liked"] as? JsonPrimitive)?.booleanOrNull ?: false,
            likesCount = (obj["likesCount"] as? JsonPrimitive)?.intOrNull ?: 0
        )
    }

    suspend fun recordImport(
        id: String,
        catalogUrl: String = ThemeStoreClient.DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildRequest("/api/v1/booklists/${encodePath(id)}/import", "POST", catalogUrl, jsonBody = "{}")
            httpClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun deleteBooklist(
        id: String,
        catalogUrl: String = ThemeStoreClient.DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ) = withContext(Dispatchers.IO) {
        val req = buildRequest("/api/v1/booklists/${encodePath(id)}", "DELETE", catalogUrl, requireAuth = true)
        executeForBody(req)
        Unit
    }

    private fun buildRequest(
        path: String,
        method: String,
        catalogUrl: String,
        requireAuth: Boolean = false,
        jsonBody: String? = null,
        inviteCode: String? = null
    ): Request {
        val origin = ThemeStoreClient.resolveBaseOrigin(catalogUrl)
        val token = themeStoreClient.getSessionToken(catalogUrl)
        if (requireAuth && token.isNullOrBlank()) {
            throw BookProviderException.NotConfigured("请先登录观页账号后再操作")
        }
        val builder = Request.Builder()
            .url("$origin$path")
            .header("Accept", "application/json")
            .header("Origin", origin)
        if (!token.isNullOrBlank()) {
            builder.header("Cookie", "guanye_hub_session=$token")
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

    private fun executeForBody(req: Request): String = httpClient.newCall(req).execute().use { resp ->
        val raw = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
            val obj = runCatching { LegadoBookSource.legadoJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            val err = (obj?.get("error") as? JsonPrimitive)?.contentOrNull?.trim()
            throw BookProviderException.NetworkError(err?.takeIf { it.isNotEmpty() } ?: "书荒广场请求失败（HTTP ${resp.code}）")
        }
        raw
    }

    companion object {
        fun parseDeepLinkBooklistId(rawUri: String): String? {
            val uri = runCatching { URI(rawUri.trim()) }.getOrNull() ?: return null
            if (!uri.scheme.equals("guanye", ignoreCase = true) ||
                !uri.host.equals("booklist", ignoreCase = true)
            ) return null
            val query = uri.rawQuery.orEmpty()
            for (pair in query.split('&')) {
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                if (pair.substring(0, eq).equals("id", ignoreCase = true)) {
                    val value = pair.substring(eq + 1).trim()
                    if (value.isNotEmpty()) return value
                }
            }
            return null
        }

        private fun encodePath(segment: String): String =
            URLEncoder.encode(segment, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }
}
