package com.novelreader.app.core.providers

import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.model.ChapterCommentsBundle
import com.novelreader.app.core.model.ChapterMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class CustomAPIConfig(
    val baseUrl: String,
    val bearerToken: String = ""
)

@Serializable
data class APIBookDto(
    val id: String,
    val title: String,
    val author: String? = null,
    val intro: String? = null,
    val coverUrl: String? = null,
    val latestChapter: String? = null
)

@Serializable
data class APIChapterDto(
    val id: String,
    val index: Int? = null,
    val title: String,
    val contentUrl: String? = null
)

@Serializable
data class APIChapterContentDto(
    val content: String
)

/**
 * REST JSON adapter for a self-hosted novel backend API matching iOS `CustomAPIProvider.swift`:
 * - `GET {baseUrl}/api/v1/books/search?q={keyword}`
 * - `GET {baseUrl}/api/v1/books/{bookId}/chapters`
 * - `GET {baseUrl}/api/v1/chapters/{chapterId}/content` (or explicit absolute `chapter.url`)
 *
 * Supports bare JSON arrays `[...]`, `{"items":[...]}`, and `{"data":[...]}` envelopes.
 * Enforces same-origin Bearer token confinement so credentials never leak to third-party hosts.
 */
class CustomAPIProvider(
    private val config: CustomAPIConfig,
    private val client: OkHttpClient = defaultClient()
) : BookContentProvider {

    private val baseHttpUrl: HttpUrl?
        get() {
            val trimmed = config.baseUrl.trim()
            if (trimmed.isEmpty()) return null
            val parsed = trimmed.toHttpUrlOrNull() ?: return null
            return if (parsed.scheme == "http" || parsed.scheme == "https") parsed else null
        }

    suspend fun search(keyword: String): List<SearchBookResult> {
        val base = baseHttpUrl
            ?: throw BookProviderException.NotConfigured("请先在「设置 → 自有后端 API」配置有效的接口地址。")
        val url = base.newBuilder()
            .addPathSegments("api/v1/books/search")
            .addQueryParameter("q", keyword)
            .build()
        val body = sendGet(url)
        val books = decodeList(APIBookDto.serializer(), body)
        return books.map { dto ->
            SearchBookResult(
                id = "api:${dto.id}",
                title = dto.title,
                author = dto.author ?: "未知作者",
                intro = dto.intro ?: "",
                coverUrl = dto.coverUrl,
                bookUrl = dto.id,
                tocUrl = dto.id,
                latestChapter = dto.latestChapter,
                sourceName = "自有 API",
                sourceIdentifier = dto.id,
                sourceType = BookSourceType.CUSTOM_API
            )
        }
    }

    override suspend fun fetchChapters(book: BookDescriptor): List<ChapterMeta> {
        val base = baseHttpUrl
            ?: throw BookProviderException.NotConfigured("未配置自有后端 API 地址")
        val bookId = book.sourceIdentifier.ifBlank { book.bookUrl }
        val url = base.newBuilder()
            .addPathSegments("api/v1/books")
            .addPathSegment(bookId)
            .addPathSegment("chapters")
            .build()
        val body = sendGet(url)
        val dtos = decodeList(APIChapterDto.serializer(), body)
        return dtos.mapIndexed { offset, dto ->
            val chapterUrl = dto.contentUrl?.takeIf { it.isNotEmpty() } ?: dto.id
            ChapterMeta(
                index = dto.index ?: offset,
                title = dto.title,
                url = chapterUrl
            )
        }
    }

    override suspend fun fetchContent(book: BookDescriptor, chapter: ChapterMeta): String {
        val base = baseHttpUrl
            ?: throw BookProviderException.NotConfigured("未配置自有后端 API 地址")
        val url = if (chapter.url.startsWith("http://", ignoreCase = true) ||
            chapter.url.startsWith("https://", ignoreCase = true)
        ) {
            chapter.url.toHttpUrlOrNull()
                ?: throw BookProviderException.NetworkError("无效的章节地址: ${chapter.url}")
        } else {
            base.newBuilder()
                .addPathSegments("api/v1/chapters")
                .addPathSegment(chapter.url)
                .addPathSegment("content")
                .build()
        }

        val body = sendGet(url)
        val dto = runCatching { providerJson.decodeFromString(APIChapterContentDto.serializer(), body) }.getOrNull()
        if (dto != null) return dto.content
        if (body.isNotEmpty()) return body
        throw BookProviderException.ParseError("章节正文响应格式无法解析")
    }

    suspend fun fetchComments(book: BookDescriptor, chapter: ChapterMeta): ChapterCommentsBundle {
        val base = baseHttpUrl ?: return ChapterCommentsBundle.EMPTY
        if (chapter.url.isBlank()) return ChapterCommentsBundle.EMPTY
        val url = if (chapter.url.startsWith("http://", ignoreCase = true) ||
            chapter.url.startsWith("https://", ignoreCase = true)
        ) {
            "${chapter.url.trimEnd('/')}/comments".toHttpUrlOrNull() ?: return ChapterCommentsBundle.EMPTY
        } else {
            base.newBuilder()
                .addPathSegments("api/v1/chapters")
                .addPathSegment(chapter.url)
                .addPathSegment("comments")
                .build()
        }
        return runCatching {
            val body = sendGet(url)
            providerJson.decodeFromString(ChapterCommentsBundle.serializer(), body)
        }.getOrDefault(ChapterCommentsBundle.EMPTY)
    }

    suspend fun testConnection(): String {
        val results = search("test")
        return "连接成功，搜索接口返回 ${results.size} 条记录。"
    }

    private fun isSameOrigin(target: HttpUrl, base: HttpUrl): Boolean =
        target.scheme.equals(base.scheme, ignoreCase = true) &&
            target.host.equals(base.host, ignoreCase = true) &&
            target.port == base.port

    private suspend fun sendGet(url: HttpUrl): String = withContext(Dispatchers.IO) {
        val base = baseHttpUrl
        val reqBuilder = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
        if (config.bearerToken.isNotEmpty() && base != null && isSameOrigin(url, base)) {
            reqBuilder.header("Authorization", "Bearer ${config.bearerToken}")
        }

        val noCrossOriginRedirectClient = client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        var currentUrl = url
        var redirects = 0
        while (true) {
            val builder = Request.Builder()
                .url(currentUrl)
                .get()
                .header("Accept", "application/json")
            if (config.bearerToken.isNotEmpty() && base != null && isSameOrigin(currentUrl, base)) {
                builder.header("Authorization", "Bearer ${config.bearerToken}")
            }
            noCrossOriginRedirectClient.newCall(builder.build()).execute().use { response ->
                if (response.code in listOf(301, 302, 303, 307, 308) && redirects < 5) {
                    val loc = response.header("Location")
                        ?: throw BookProviderException.NetworkError("重定向缺少 Location 头")
                    currentUrl = currentUrl.resolve(loc)
                        ?: throw BookProviderException.NetworkError("无效的重定向地址: $loc")
                    redirects++
                    continue
                }
                if (!response.isSuccessful) {
                    throw BookProviderException.NetworkError("HTTP ${response.code}")
                }
                return@withContext response.body?.string() ?: ""
            }
        }
        @Suppress("UNREACHABLE_CODE")
        ""
    }

    companion object {
        internal val providerJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        /**
         * Decodes either a bare JSON array `[...]`, `{"items":[...]}`, or `{"data":[...]}` envelope.
         */
        fun <T> decodeList(itemSerializer: KSerializer<T>, jsonString: String): List<T> {
            val element = runCatching { providerJson.parseToJsonElement(jsonString) }
                .getOrElse { throw BookProviderException.ParseError("无法解析 JSON 列表响应", it) }
            val listSerializer = ListSerializer(itemSerializer)
            return when (element) {
                is JsonArray -> providerJson.decodeFromJsonElement(listSerializer, element)
                is JsonObject -> {
                    val itemsArr = element["items"] as? JsonArray
                    val dataArr = element["data"] as? JsonArray
                    val target = itemsArr ?: dataArr
                        ?: throw BookProviderException.ParseError("JSON 对象缺少 items 或 data 数组字段")
                    providerJson.decodeFromJsonElement(listSerializer, target)
                }
                else -> throw BookProviderException.ParseError("无法解析 JSON 列表响应")
            }
        }
    }
}
