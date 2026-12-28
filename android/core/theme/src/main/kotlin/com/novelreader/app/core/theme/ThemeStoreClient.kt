package com.novelreader.app.core.theme

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Serializable
data class ThemeStoreSource(
    val id: String,
    val name: String,
    val catalogUrl: String,
    val isBuiltIn: Boolean = false
)

object ThemeStoreResourceKindSerializer : LenientRawEnumSerializer<ThemeStoreResourceKind>(
    "ThemeStoreResourceKind",
    ThemeStoreResourceKind.entries.toTypedArray(),
    { it.rawValue },
    ThemeStoreResourceKind.THEME
)

@Serializable(with = ThemeStoreResourceKindSerializer::class)
enum class ThemeStoreResourceKind(
    val rawValue: String,
    val displayName: String,
    val defaultFileExtension: String
) {
    THEME("theme", "主题", "qtheme"),
    BUBBLE("bubble", "气泡", "css"),
    WIDGET("widget", "手帐小组件", "guanyewidget.json"),
    BOOK_DETAIL("bookDetail", "书籍详情页", "guanyedetail.json");

    val id: String get() = rawValue
}

enum class ThemeStoreSort(val rawValue: String, val displayName: String) {
    LATEST("latest", "最新上架"),
    LIKES("likes", "最多赞"),
    DOWNLOADS("downloads", "最多下载")
}

@Serializable
data class ThemeStorePreviewManifest(
    val lightBg: String? = null,
    val lightPaper: String? = null,
    val lightInk: String? = null,
    val lightAccent: String? = null,
    val darkBg: String? = null,
    val darkPaper: String? = null,
    val darkInk: String? = null,
    val darkAccent: String? = null,
    val iconCount: Int? = null,
    val hasWallpaper: Boolean? = null
)

@Serializable
data class ThemeStoreCatalogItem(
    val id: String,
    val kind: ThemeStoreResourceKind? = null,
    val fileExt: String? = null,
    val name: String,
    val tagline: String = "",
    val author: String = "",
    val authorId: String? = null,
    val baseSkin: String? = null,
    val accentHex: String? = null,
    val canvasLightHex: String? = null,
    val canvasDarkHex: String? = null,
    val tags: List<String> = emptyList(),
    val revision: Int = 1,
    val minAppSchema: Int? = null,
    val changelog: String = "",
    val previewImages: List<String> = emptyList(),
    @SerialName("downloadURL")
    val downloadUrl: String = "",
    val fileSizeBytes: Int = 0,
    val sha256: String = "",
    val downloads: Int = 0,
    val likesCount: Int? = null,
    val likedByMe: Boolean? = null,
    val previewManifest: ThemeStorePreviewManifest? = null,
    val updatedAt: String = ""
) {
    val resolvedKind: ThemeStoreResourceKind get() = kind ?: ThemeStoreResourceKind.THEME

    val resolvedFileExtension: String
        get() {
            val cleaned = fileExt.orEmpty().trim().filter { it.isLetterOrDigit() || it == '.' }
            return cleaned.ifEmpty { resolvedKind.defaultFileExtension }
        }
}

@Serializable
data class ThemeStoreCatalogPayload(
    val catalogVersion: Int = 1,
    val hubName: String? = null,
    val updatedAt: String? = null,
    val themes: List<ThemeStoreCatalogItem> = emptyList()
)

@Serializable
data class ThemeStoreRevisionEntry(
    val revision: Int,
    val fileSizeBytes: Int = 0,
    val sha256: String = "",
    val changelog: String = "",
    val createdAt: String = ""
)

@Serializable
data class ThemeStoreHubUser(
    val id: String,
    val email: String? = null,
    val displayName: String,
    val avatarUrl: String? = null,
    val role: String = "member"
)

@Serializable
data class ThemeStoreComment(
    val id: String,
    val themeId: String,
    val userId: String,
    val authorName: String,
    val body: String,
    val createdAt: String = ""
)

data class ThemeStoreAvailableUpdate(
    val localPack: ThemePack,
    val remoteItem: ThemeStoreCatalogItem,
    val catalogUrl: String
) {
    val id: String get() = localPack.id
    val installedRevision: Int get() = localPack.remoteSource?.installedRevision ?: 0
    val hasLocalEdits: Boolean get() = localPack.remoteSource?.hasLocalEdits ?: false
}

data class ThemeStoreLikeResult(
    val liked: Boolean,
    val likesCount: Int
)

sealed class ThemeStoreException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class InvalidUrl(detail: String = "无效的主题源或下载地址") : ThemeStoreException(detail)
    class BadHttpStatus(val statusCode: Int, detail: String = "主题服务返回错误（HTTP $statusCode）") : ThemeStoreException(detail)
    class ArchiveTooLarge : ThemeStoreException("远端主题包超过 25 MB 安全上限")
    class Sha256Mismatch(val expected: String, val actual: String) :
        ThemeStoreException("主题包校验失败（SHA-256 不一致），已中止安装")
    class ServerMessage(detail: String) : ThemeStoreException(detail)
}

/**
 * Online Theme Hub client (`https://themes.huaiju.xyz`) mirroring iOS `ThemeStoreClient.swift`
 * and `ThemeStoreClient+HubAccountAndPublish.swift` (zero GMS).
 *
 * Supports catalog browse/filter/sort, 1-tap `.qtheme` download with 25 MB + SHA-256 verification,
 * update checks by `packId`/`revision`, Email OTP login, likes/comments, and direct multipart publish
 * with optional `INVITE_CODE` header.
 */
class ThemeStoreClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val sessionTokensByOrigin: MutableMap<String, String> = ConcurrentHashMap()
) {

    fun setSessionToken(catalogUrl: String, token: String?) {
        val origin = resolveBaseOrigin(catalogUrl)
        if (token.isNullOrBlank()) {
            sessionTokensByOrigin.remove(origin)
        } else {
            sessionTokensByOrigin[origin] = token.trim()
        }
    }

    fun getSessionToken(catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl): String? =
        sessionTokensByOrigin[resolveBaseOrigin(catalogUrl)]?.takeIf { it.isNotBlank() }

    /**
     * Fetches the remote `catalog.json` and optionally filters by [kind], [query], [author], and [sort].
     */
    suspend fun fetchCatalog(
        catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl,
        kind: ThemeStoreResourceKind? = null,
        sort: ThemeStoreSort = ThemeStoreSort.LATEST,
        query: String = "",
        author: String? = null
    ): ThemeStoreCatalogPayload = withContext(Dispatchers.IO) {
        val normalizedUrl = normalizeCatalogUrl(catalogUrl)
            ?: throw ThemeStoreException.InvalidUrl()
        val req = buildAuthorizedRequest(url = normalizedUrl, catalogUrl = normalizedUrl, method = "GET")
        val body = executeForBodyString(req)
        val payload = runCatching {
            ThemePackJson.decodeFromString(ThemeStoreCatalogPayload.serializer(), body)
        }.getOrElse {
            throw ThemeStoreException.ServerMessage("主题目录解析失败：${it.message}")
        }
        val filtered = filterAndSortItems(
            items = payload.themes,
            kind = kind,
            sort = sort,
            query = query,
            author = author
        )
        payload.copy(themes = filtered)
    }

    /**
     * Downloads raw archive bytes enforcing [MAX_ARCHIVE_BYTES] and verifying [ThemeStoreCatalogItem.sha256]
     * whenever the catalog item declares a checksum.
     */
    suspend fun downloadArchiveBytes(
        item: ThemeStoreCatalogItem,
        catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): ByteArray = withContext(Dispatchers.IO) {
        val resolvedDownloadUrl = resolveRelativeOrAbsoluteUrl(item.downloadUrl, catalogUrl)
            ?: throw ThemeStoreException.InvalidUrl("无效的主题下载地址")
        validateAllowedUrl(resolvedDownloadUrl)
        val req = buildAuthorizedRequest(url = resolvedDownloadUrl, catalogUrl = catalogUrl, method = "GET")
        val bytes = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw ThemeStoreException.BadHttpStatus(resp.code)
            }
            val contentLength = resp.body?.contentLength() ?: -1L
            if (contentLength > MAX_ARCHIVE_BYTES) {
                throw ThemeStoreException.ArchiveTooLarge()
            }
            val stream = resp.body?.byteStream() ?: return@use ByteArray(0)
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val n = stream.read(chunk)
                if (n <= 0) break
                total += n
                if (total > MAX_ARCHIVE_BYTES) {
                    throw ThemeStoreException.ArchiveTooLarge()
                }
                buffer.write(chunk, 0, n)
            }
            buffer.toByteArray()
        }
        val expectedHash = item.sha256.trim().lowercase()
        if (expectedHash.isNotEmpty()) {
            val actualHash = sha256Hex(bytes)
            if (actualHash != expectedHash) {
                throw ThemeStoreException.Sha256Mismatch(expected = expectedHash, actual = actualHash)
            }
        }
        bytes
    }

    /**
     * One-tap `.qtheme` download, SHA-256 verification, ZIP extraction into [assetStore],
     * and remote revision metadata binding.
     */
    suspend fun downloadAndImportThemePack(
        item: ThemeStoreCatalogItem,
        assetStore: ThemeAssetStore,
        tempDirectory: File,
        catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl,
        fontRegistry: CustomFontRegistry? = null
    ): ThemeArchiveImportResult = withContext(Dispatchers.IO) {
        val bytes = downloadArchiveBytes(item, catalogUrl)
        tempDirectory.mkdirs()
        val tempArchive = File.createTempFile("guanye_store_", ".qtheme", tempDirectory)
        try {
            tempArchive.writeBytes(bytes)
            val imported = ThemeArchiveService.importArchive(
                archiveFile = tempArchive,
                assetStore = assetStore,
                fontRegistry = fontRegistry
            )
            val normalizedCatalog = normalizeCatalogUrl(catalogUrl) ?: catalogUrl
            val stamped = imported.pack.copy(
                remoteSource = ThemeRemoteSourceMetadata(
                    catalogBaseUrl = normalizedCatalog,
                    remoteId = item.id,
                    installedRevision = item.revision,
                    installedSha256 = item.sha256.ifBlank { sha256Hex(bytes) }.lowercase(),
                    author = item.author,
                    changelog = item.changelog,
                    hasLocalEdits = false
                )
            )
            imported.copy(pack = stamped)
        } finally {
            tempArchive.delete()
        }
    }

    // MARK: - Hub Account Auth (Email OTP)

    suspend fun fetchCurrentUser(
        catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): ThemeStoreHubUser? = withContext(Dispatchers.IO) {
        val req = buildApiRequest("/api/v1/auth/me", catalogUrl, "GET")
        val raw = runCatching { executeForBodyString(req) }.getOrNull() ?: return@withContext null
        runCatching {
            val obj = ThemePackJson.parseToJsonElement(raw) as? JsonObject ?: return@runCatching null
            val userElem = obj["user"] as? JsonObject ?: return@runCatching null
            ThemePackJson.decodeFromJsonElement(ThemeStoreHubUser.serializer(), userElem)
        }.getOrNull()
    }

    suspend fun sendEmailOtp(
        email: String,
        inviteCode: String = "",
        catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): String = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("email", email.trim())
            if (inviteCode.isNotBlank()) put("inviteCode", inviteCode.trim())
        }
        val req = buildApiRequest(
            path = "/api/v1/auth/email/send-otp",
            catalogUrl = catalogUrl,
            method = "POST",
            jsonBody = payload.toString(),
            inviteCode = inviteCode.takeIf { it.isNotBlank() }
        )
        val raw = executeForBodyString(req)
        val obj = runCatching { ThemePackJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        val msg = (obj?.get("message") as? JsonPrimitive)?.contentOrNull ?: "验证码已发送"
        val devCode = (obj?.get("devCode") as? JsonPrimitive)?.contentOrNull
        if (!devCode.isNullOrBlank()) "$msg（本地验证码：$devCode）" else msg
    }

    suspend fun verifyEmailOtp(
        email: String,
        code: String,
        displayName: String = "",
        inviteCode: String = "",
        catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): ThemeStoreHubUser = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("email", email.trim())
            put("code", code.trim())
            put("displayName", displayName.trim())
            if (inviteCode.isNotBlank()) put("inviteCode", inviteCode.trim())
        }
        val req = buildApiRequest(
            path = "/api/v1/auth/email/verify",
            catalogUrl = catalogUrl,
            method = "POST",
            jsonBody = payload.toString(),
            inviteCode = inviteCode.takeIf { it.isNotBlank() }
        )
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw ThemeStoreException.ServerMessage(parseServerErrorMessage(raw, resp.code))
            }
            for (setCookie in resp.headers("Set-Cookie")) {
                extractSessionToken(setCookie)?.let { setSessionToken(catalogUrl, it) }
            }
            val obj = ThemePackJson.parseToJsonElement(raw) as? JsonObject
                ?: throw ThemeStoreException.ServerMessage("登录响应格式错误")
            val userElem = obj["user"] as? JsonObject
                ?: throw ThemeStoreException.ServerMessage("登录响应缺少用户信息")
            ThemePackJson.decodeFromJsonElement(ThemeStoreHubUser.serializer(), userElem)
        }
    }

    suspend fun logout(catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl) = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildApiRequest("/api/v1/auth/logout", catalogUrl, "POST", jsonBody = "{}")
            httpClient.newCall(req).execute().close()
        }
        setSessionToken(catalogUrl, null)
    }

    // MARK: - Social (Likes & Comments)

    suspend fun toggleLike(
        themeId: String,
        catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): ThemeStoreLikeResult = withContext(Dispatchers.IO) {
        val encodedId = encodePathSegment(themeId)
        val req = buildApiRequest("/api/v1/themes/$encodedId/like", catalogUrl, "POST", jsonBody = "{}")
        val raw = executeForBodyString(req)
        val obj = ThemePackJson.parseToJsonElement(raw) as? JsonObject
            ?: throw ThemeStoreException.ServerMessage("点赞响应格式错误")
        val liked = (obj["liked"] as? JsonPrimitive)?.booleanOrNull ?: false
        val count = (obj["likesCount"] as? JsonPrimitive)?.intOrNull ?: 0
        ThemeStoreLikeResult(liked = liked, likesCount = count)
    }

    suspend fun fetchComments(
        themeId: String,
        catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): List<ThemeStoreComment> = withContext(Dispatchers.IO) {
        val encodedId = encodePathSegment(themeId)
        val req = buildApiRequest("/api/v1/themes/$encodedId/comments", catalogUrl, "GET")
        val raw = runCatching { executeForBodyString(req) }.getOrNull() ?: return@withContext emptyList()
        runCatching {
            val obj = ThemePackJson.parseToJsonElement(raw) as? JsonObject ?: return@runCatching emptyList()
            val arr = obj["comments"] ?: return@runCatching emptyList()
            ThemePackJson.decodeFromJsonElement(
                kotlinx.serialization.builtins.ListSerializer(ThemeStoreComment.serializer()),
                arr
            )
        }.getOrDefault(emptyList())
    }

    suspend fun postComment(
        themeId: String,
        body: String,
        catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ): ThemeStoreComment = withContext(Dispatchers.IO) {
        val encodedId = encodePathSegment(themeId)
        val payload = buildJsonObject { put("body", body.trim()) }
        val req = buildApiRequest("/api/v1/themes/$encodedId/comments", catalogUrl, "POST", jsonBody = payload.toString())
        val raw = executeForBodyString(req)
        val obj = ThemePackJson.parseToJsonElement(raw) as? JsonObject
            ?: throw ThemeStoreException.ServerMessage("评论响应格式错误")
        val commentObj = obj["comment"] as? JsonObject
            ?: throw ThemeStoreException.ServerMessage("评论响应缺少 comment 字段")
        ThemePackJson.decodeFromJsonElement(ThemeStoreComment.serializer(), commentObj)
    }

    suspend fun deleteComment(
        themeId: String,
        commentId: String,
        catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl
    ) = withContext(Dispatchers.IO) {
        val req = buildApiRequest(
            "/api/v1/themes/${encodePathSegment(themeId)}/comments/${encodePathSegment(commentId)}",
            catalogUrl,
            "DELETE"
        )
        executeForBodyString(req)
        Unit
    }

    // MARK: - Direct Publish / Push Revision

    suspend fun publishThemePack(
        pack: ThemePack,
        assetStore: ThemeAssetStore,
        tempDirectory: File,
        catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl,
        tags: String = "",
        changelog: String = "首次发布",
        existingRemoteId: String? = null,
        inviteCode: String? = null,
        previewImages: List<ByteArray> = emptyList()
    ): ThemeStoreCatalogItem = withContext(Dispatchers.IO) {
        tempDirectory.mkdirs()
        val archiveFile = File.createTempFile("guanye_pub_", ".qtheme", tempDirectory)
        try {
            ThemeArchiveService.exportArchive(pack, assetStore, archiveFile)
            val archiveBytes = archiveFile.readBytes()
            if (archiveBytes.size > MAX_ARCHIVE_BYTES) {
                throw ThemeStoreException.ArchiveTooLarge()
            }
            val manifest = buildPreviewManifest(pack)
            val manifestJson = ThemePackJson.encodeToString(manifest)

            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("kind", ThemeStoreResourceKind.THEME.rawValue)
                .addFormDataPart("name", pack.name.take(40))
                .addFormDataPart("tagline", pack.tagline.take(80))
                .addFormDataPart("tags", tags.trim())
                .addFormDataPart("changelog", changelog.trim().ifEmpty { "首次发布" }.take(240))
                .addFormDataPart("accentHex", manifest.lightAccent ?: "#B43E32")
                .addFormDataPart("canvasLightHex", manifest.lightBg ?: "#F7F5F0")
                .addFormDataPart("canvasDarkHex", manifest.darkBg ?: "#141518")
                .addFormDataPart("baseSkin", pack.baseSkin.rawValue)
                .addFormDataPart("minAppSchema", pack.version.toString())
                .addFormDataPart("previewManifest", manifestJson)
                .addFormDataPart(
                    "archive",
                    "${pack.name.ifBlank { "theme" }.replace("\"", "_")}.qtheme",
                    archiveBytes.toRequestBody("application/octet-stream".toMediaType())
                )
            if (!inviteCode.isNullOrBlank()) {
                multipart.addFormDataPart("inviteCode", inviteCode.trim())
            }
            previewImages.take(3).forEachIndexed { idx, imgBytes ->
                if (imgBytes.isNotEmpty() && imgBytes.size <= 2 * 1024 * 1024) {
                    multipart.addFormDataPart(
                        "previews",
                        "preview_${idx + 1}.jpg",
                        imgBytes.toRequestBody("image/jpeg".toMediaType())
                    )
                }
            }

            val path = if (!existingRemoteId.isNullOrBlank()) {
                "/api/v1/themes/${encodePathSegment(existingRemoteId)}/revisions"
            } else {
                "/api/v1/themes"
            }
            val origin = resolveBaseOrigin(catalogUrl)
            val fullUrl = "$origin$path"
            validateAllowedUrl(fullUrl)
            val reqBuilder = Request.Builder()
                .url(fullUrl)
                .post(multipart.build())
                .header("Accept", "application/json")
                .header("Origin", origin)
            getSessionToken(catalogUrl)?.let { token ->
                reqBuilder.header("Cookie", "guanye_hub_session=$token")
            }
            if (!inviteCode.isNullOrBlank()) {
                reqBuilder.header("X-Invite-Code", inviteCode.trim())
                reqBuilder.header("INVITE_CODE", inviteCode.trim())
            }

            val raw = executeForBodyString(reqBuilder.build())
            val obj = ThemePackJson.parseToJsonElement(raw) as? JsonObject
                ?: throw ThemeStoreException.ServerMessage("发布响应格式错误")
            val themeObj = obj["theme"] as? JsonObject
                ?: throw ThemeStoreException.ServerMessage("发布响应缺少 theme 字段")
            ThemePackJson.decodeFromJsonElement(ThemeStoreCatalogItem.serializer(), themeObj)
        } finally {
            archiveFile.delete()
        }
    }

    private fun buildApiRequest(
        path: String,
        catalogUrl: String,
        method: String,
        jsonBody: String? = null,
        inviteCode: String? = null
    ): Request {
        val origin = resolveBaseOrigin(catalogUrl)
        val fullUrl = "$origin$path"
        validateAllowedUrl(fullUrl)
        return buildAuthorizedRequest(
            url = fullUrl,
            catalogUrl = catalogUrl,
            method = method,
            jsonBody = jsonBody,
            inviteCode = inviteCode
        )
    }

    private fun buildAuthorizedRequest(
        url: String,
        catalogUrl: String,
        method: String,
        jsonBody: String? = null,
        inviteCode: String? = null
    ): Request {
        val origin = resolveBaseOrigin(catalogUrl)
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Origin", origin)
        getSessionToken(catalogUrl)?.let { token ->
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

    private fun executeForBodyString(request: Request): String =
        httpClient.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw ThemeStoreException.ServerMessage(parseServerErrorMessage(raw, resp.code))
            }
            raw
        }

    companion object {
        const val MAX_ARCHIVE_BYTES: Int = 25 * 1024 * 1024
        const val OFFICIAL_ORIGIN: String = "https://themes.huaiju.xyz"

        val DEFAULT_OFFICIAL_SOURCE = ThemeStoreSource(
            id = "official-guanye-hub",
            name = "观页官方主题广场",
            catalogUrl = "$OFFICIAL_ORIGIN/catalog.json",
            isBuiltIn = true
        )

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()

        fun resolveBaseOrigin(catalogUrl: String): String {
            val trimmed = catalogUrl.trim()
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return OFFICIAL_ORIGIN
            val scheme = uri.scheme?.lowercase() ?: return OFFICIAL_ORIGIN
            val host = uri.host ?: return OFFICIAL_ORIGIN
            val portPart = if (uri.port > 0) ":${uri.port}" else ""
            return "$scheme://$host$portPart"
        }

        fun normalizeCatalogUrl(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase() ?: return null
            val host = uri.host?.lowercase() ?: return null
            val isLocal = host == "localhost" || host == "127.0.0.1"
            if (scheme != "https" && !(scheme == "http" && isLocal)) return null
            return if (uri.path.isNullOrEmpty() || uri.path == "/") {
                "${resolveBaseOrigin(trimmed)}/catalog.json"
            } else {
                trimmed
            }
        }

        fun extractSessionToken(setCookieHeader: String): String? {
            for (segment in setCookieHeader.split(',')) {
                val idx = segment.indexOf("guanye_hub_session=")
                if (idx < 0) continue
                val after = segment.substring(idx + "guanye_hub_session=".length)
                val token = after.substringBefore(';').trim()
                if (token.isNotEmpty()) return token
            }
            return null
        }

        fun filterAndSortItems(
            items: List<ThemeStoreCatalogItem>,
            kind: ThemeStoreResourceKind? = null,
            sort: ThemeStoreSort = ThemeStoreSort.LATEST,
            query: String = "",
            author: String? = null
        ): List<ThemeStoreCatalogItem> {
            val q = query.trim().lowercase()
            val authorFilter = author?.trim()?.lowercase().orEmpty()
            val filtered = items.filter { item ->
                val matchesKind = kind == null || item.resolvedKind == kind
                val matchesAuthor = authorFilter.isEmpty() ||
                    item.author.lowercase().contains(authorFilter) ||
                    (item.authorId?.lowercase() == authorFilter)
                val matchesQuery = q.isEmpty() ||
                    item.name.lowercase().contains(q) ||
                    item.tagline.lowercase().contains(q) ||
                    item.author.lowercase().contains(q) ||
                    item.tags.any { it.lowercase().contains(q) }
                matchesKind && matchesAuthor && matchesQuery
            }
            return when (sort) {
                ThemeStoreSort.LATEST -> filtered.sortedByDescending { it.updatedAt }
                ThemeStoreSort.LIKES -> filtered.sortedWith(
                    compareByDescending<ThemeStoreCatalogItem> { it.likesCount ?: 0 }
                        .thenByDescending { it.downloads }
                )
                ThemeStoreSort.DOWNLOADS -> filtered.sortedByDescending { it.downloads }
            }
        }

        /**
         * Checks installed local packs against a fetched remote catalog by `remoteSource.remoteId`
         * (or direct `pack.id` fallback) and `revision` / `sha256`.
         */
        fun checkAvailableUpdates(
            installedPacks: List<ThemePack>,
            catalogItems: List<ThemeStoreCatalogItem>,
            catalogUrl: String = DEFAULT_OFFICIAL_SOURCE.catalogUrl
        ): List<ThemeStoreAvailableUpdate> {
            val byId = catalogItems.associateBy { it.id }
            return installedPacks.mapNotNull { pack ->
                if (pack.isBuiltIn) return@mapNotNull null
                val remoteMeta = pack.remoteSource
                val targetId = remoteMeta?.remoteId ?: pack.id
                val remoteItem = byId[targetId] ?: return@mapNotNull null
                val installedRev = remoteMeta?.installedRevision ?: 0
                val shaDiffers = remoteMeta != null &&
                    remoteMeta.installedSha256.isNotBlank() &&
                    remoteItem.sha256.isNotBlank() &&
                    !remoteMeta.installedSha256.equals(remoteItem.sha256, ignoreCase = true)
                if (remoteItem.revision > installedRev || shaDiffers) {
                    ThemeStoreAvailableUpdate(
                        localPack = pack,
                        remoteItem = remoteItem,
                        catalogUrl = catalogUrl
                    )
                } else {
                    null
                }
            }
        }

        fun buildPreviewManifest(pack: ThemePack): ThemeStorePreviewManifest {
            val hasWallpaper = !pack.chrome.backgroundImageFilename.isNullOrEmpty() ||
                !pack.chrome.darkBackgroundImageFilename.isNullOrEmpty() ||
                !pack.readerPaper.backgroundImageFilename.isNullOrEmpty() ||
                !pack.readerPaper.darkBackgroundImageFilename.isNullOrEmpty()
            return ThemeStorePreviewManifest(
                lightBg = pack.chrome.canvasTintHex ?: "#F7F5F0",
                lightPaper = pack.readerPaper.lightBackgroundHex ?: "#FFFFFF",
                lightInk = pack.readerPaper.lightTextHex ?: "#1A1A1D",
                lightAccent = pack.chrome.accentHex ?: "#B43E32",
                darkBg = pack.chrome.darkCanvasTintHex ?: "#141518",
                darkPaper = pack.readerPaper.darkBackgroundHex ?: "#0D0F12",
                darkInk = pack.readerPaper.darkTextHex ?: "#DCE2EC",
                darkAccent = pack.chrome.darkAccentHex ?: pack.chrome.accentHex ?: "#D86A5E",
                iconCount = pack.iconOverrides.size,
                hasWallpaper = hasWallpaper
            )
        }

        fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256")
                .digest(bytes)
                .joinToString("") { "%02x".format(it) }

        private fun resolveRelativeOrAbsoluteUrl(rawUrl: String, catalogUrl: String): String? {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                return trimmed
            }
            val origin = resolveBaseOrigin(catalogUrl)
            return if (trimmed.startsWith("/")) "$origin$trimmed" else "$origin/$trimmed"
        }

        private fun validateAllowedUrl(url: String) {
            val uri = runCatching { URI(url) }.getOrNull() ?: throw ThemeStoreException.InvalidUrl()
            val scheme = uri.scheme?.lowercase() ?: throw ThemeStoreException.InvalidUrl()
            val host = uri.host?.lowercase() ?: throw ThemeStoreException.InvalidUrl()
            val isLocal = host == "localhost" || host == "127.0.0.1"
            if (scheme != "https" && !(scheme == "http" && isLocal)) {
                throw ThemeStoreException.InvalidUrl("主题服务仅允许 HTTPS 或本地回环调试地址")
            }
        }

        private fun parseServerErrorMessage(raw: String, statusCode: Int): String {
            val obj = runCatching { ThemePackJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            val err = (obj?.get("error") as? JsonPrimitive)?.contentOrNull?.trim()
            return if (!err.isNullOrEmpty()) err else "主题服务返回错误（HTTP $statusCode）"
        }

        private fun encodePathSegment(segment: String): String =
            URLEncoder.encode(segment, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }
}
