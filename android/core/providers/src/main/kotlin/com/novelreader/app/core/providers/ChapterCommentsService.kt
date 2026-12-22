package com.novelreader.app.core.providers

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import org.jsoup.Jsoup
import java.net.URI
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Serializable
enum class CommentAnchorKind(val rawValue: String) {
    @SerialName("paragraph") PARAGRAPH("paragraph"),
    @SerialName("godComment") GOD_COMMENT("godComment"),
    @SerialName("chapter") CHAPTER("chapter")
}

@Serializable
data class ChapterCommentItem(
    val id: String = UUID.randomUUID().toString(),
    val author: String = "书友",
    val content: String,
    val likes: Int = 0,
    val isGodComment: Boolean = false,
    val createdAt: String = "刚刚"
)

@Serializable
data class CommentAnchor(
    val id: String = UUID.randomUUID().toString(),
    /** 0-based paragraph index inside cleaned chapter text (`-1` for chapter-level 本章说). */
    val paragraphIndex: Int,
    val kind: CommentAnchorKind,
    val count: Int,
    val previewText: String = "",
    @SerialName("remoteURL")
    val remoteUrl: String? = null,
    val title: String = "段评",
    val nativeComments: List<ChapterCommentItem> = emptyList()
)

@Serializable
data class ChapterHotCommentPreview(
    val id: String,
    val author: String,
    val content: String,
    val likes: Int,
    val isGodComment: Boolean
)

/**
 * Chapter comments bundle matching iOS `ChapterCommentsBundle` (commits `5771a74` & `af903c0`):
 * - Strictly separates chapter-level 本章说 (`CHAPTER`) from inline paragraph 神评 (`GOD_COMMENT`)
 * - Supports 1–5 god comments per paragraph with truncated-preview upgrade, stem deduplication,
 *   ranking (`isGodComment` then `likes` desc), and single-item removal.
 */
@Serializable
data class ChapterCommentsBundle(
    val anchors: List<CommentAnchor> = emptyList()
) {
    val paragraphAnchorsByIndex: Map<Int, CommentAnchor>
        get() = anchors
            .filter { it.kind == CommentAnchorKind.PARAGRAPH }
            .associateBy { it.paragraphIndex }

    val godCommentsByParagraphIndex: Map<Int, List<CommentAnchor>>
        get() = anchors
            .filter { it.kind == CommentAnchorKind.GOD_COMMENT }
            .groupBy { it.paragraphIndex }

    val chapterAnchor: CommentAnchor?
        get() = anchors.firstOrNull { it.kind == CommentAnchorKind.CHAPTER }

    fun anchor(id: String): CommentAnchor? = anchors.firstOrNull { it.id == id }

    /**
     * Selects up to [limit] deduplicated top chapter comments ("本章说") for the chapter-end glass bar:
     * uses ONLY real chapter comments (`chapterAnchor.nativeComments`) and [localNotes] —
     * never falls back to inline paragraph god-comments so 本章说 and 神评 stay strictly distinct.
     */
    fun hotCommentPreviews(limit: Int, localNotes: List<String> = emptyList()): List<ChapterHotCommentPreview> {
        if (limit <= 0) return emptyList()
        val result = mutableListOf<ChapterHotCommentPreview>()
        val seen = HashSet<String>()

        fun appendIfUnique(item: ChapterHotCommentPreview) {
            if (result.size >= limit) return
            val clean = item.content.replace('\n', ' ').trim()
            if (clean.isEmpty() || ChapterCommentsService.isUiNoiseText(clean)) return
            val key = clean.take(36).lowercase()
            if (!seen.add(key)) return
            result.add(
                ChapterHotCommentPreview(
                    id = item.id,
                    author = item.author.trim().ifEmpty { "书友" },
                    content = clean,
                    likes = item.likes.coerceAtLeast(0),
                    isGodComment = item.isGodComment
                )
            )
        }

        val chapterNative = chapterAnchor?.nativeComments.orEmpty()
        if (chapterNative.isNotEmpty()) {
            val sorted = chapterNative.sortedWith(
                compareByDescending<ChapterCommentItem> { it.likes }
                    .thenByDescending { it.isGodComment }
            )
            for (item in sorted) {
                appendIfUnique(
                    ChapterHotCommentPreview(
                        id = item.id,
                        author = item.author,
                        content = item.content,
                        likes = item.likes,
                        isGodComment = item.isGodComment
                    )
                )
            }
        }

        for ((idx, note) in localNotes.withIndex()) {
            appendIfUnique(
                ChapterHotCommentPreview(
                    id = "note-$idx",
                    author = "我的批注",
                    content = note,
                    likes = 0,
                    isGodComment = false
                )
            )
        }
        return result
    }

    fun withInjectedChapterComments(items: List<ChapterCommentItem>): ChapterCommentsBundle {
        val cleanItems = items.filter { !ChapterCommentsService.isUiNoiseText(it.content) }
        if (cleanItems.isEmpty()) return this
        val idx = anchors.indexOfFirst { it.kind == CommentAnchorKind.CHAPTER }
        val updated = anchors.toMutableList()
        if (idx >= 0) {
            val old = updated[idx]
            updated[idx] = old.copy(
                count = maxOf(old.count, cleanItems.size),
                nativeComments = cleanItems
            )
        } else {
            updated.add(
                CommentAnchor(
                    id = "chapter-comments",
                    paragraphIndex = -1,
                    kind = CommentAnchorKind.CHAPTER,
                    count = cleanItems.size,
                    title = "本章说",
                    nativeComments = cleanItems
                )
            )
        }
        return ChapterCommentsBundle(updated)
    }

    fun withExpandedGodComments(expandedByAnchorId: Map<String, String>): ChapterCommentsBundle {
        if (expandedByAnchorId.isEmpty()) return this
        var changed = false
        val updated = anchors.map { anchor ->
            val fullText = expandedByAnchorId[anchor.id]
            if (anchor.kind == CommentAnchorKind.GOD_COMMENT &&
                !fullText.isNullOrBlank() &&
                fullText != anchor.previewText
            ) {
                changed = true
                anchor.copy(previewText = fullText)
            } else {
                anchor
            }
        }
        return if (changed) ChapterCommentsBundle(updated) else this
    }

    /**
     * Merges prefetched hot paragraph comments into inline [CommentAnchorKind.GOD_COMMENT] anchors
     * up to [maxPerParagraph] (clamped to `1..5`) per paragraph, upgrading truncated existing god
     * comments in place and deduplicating overlapping stems (matching commit `af903c0`).
     */
    fun withAppendedGodComments(
        extraByParagraph: Map<Int, List<ChapterCommentItem>>,
        maxPerParagraph: Int = MAX_GOD_COMMENTS_PER_PARAGRAPH
    ): ChapterCommentsBundle {
        val cap = maxPerParagraph.coerceIn(MIN_GOD_COMMENTS_PER_PARAGRAPH, MAX_GOD_COMMENTS_PER_PARAGRAPH)
        if (extraByParagraph.isEmpty()) return this

        val updated = anchors.toMutableList()
        var changed = false
        val paraUrlMap = paragraphAnchorsByIndex.mapValues { it.value.remoteUrl }

        for ((paraIndex, rawItems) in extraByParagraph.toSortedMap()) {
            val sortedItems = rawItems
                .filter { !ChapterCommentsService.isUiNoiseText(it.content) }
                .sortedWith(
                    compareByDescending<ChapterCommentItem> { it.isGodComment }
                        .thenByDescending { it.likes }
                )
            if (sortedItems.isEmpty()) continue

            val existingIndices = mutableListOf<Int>()
            val seenStems = mutableListOf<String>()
            for (idx in updated.indices) {
                val anchor = updated[idx]
                if (anchor.kind == CommentAnchorKind.GOD_COMMENT && anchor.paragraphIndex == paraIndex) {
                    existingIndices.add(idx)
                    seenStems.add(normalizedStem(anchor.previewText))
                }
            }

            // 1. Upgrade truncated existing god comment whose stem matches a fuller fetched item.
            for (idx in existingIndices) {
                val existing = updated[idx]
                val stem = normalizedStem(existing.previewText)
                if (stem.isEmpty()) continue
                val matchPrefix = stem.take(minOf(10, stem.length))
                val fullMatch = sortedItems.firstOrNull { item ->
                    val candStem = normalizedStem(item.content)
                    matchPrefix.isNotEmpty() &&
                        candStem.contains(matchPrefix) &&
                        item.content.length > existing.previewText.length
                }
                if (fullMatch != null) {
                    updated[idx] = existing.copy(
                        count = maxOf(existing.count, fullMatch.likes),
                        previewText = fullMatch.content.replace('\n', ' ').trim(),
                        remoteUrl = existing.remoteUrl ?: paraUrlMap[paraIndex]
                    )
                    seenStems.add(normalizedStem(fullMatch.content))
                    changed = true
                }
            }

            var currentCount = existingIndices.size
            if (currentCount >= cap) continue

            val fallbackUrl = existingIndices.firstNotNullOfOrNull { updated[it].remoteUrl }
                ?: paraUrlMap[paraIndex]

            var appendedOffset = 0
            for (item in sortedItems) {
                if (currentCount >= cap) break
                val cleanContent = item.content.replace('\n', ' ').trim()
                if (cleanContent.isEmpty() || ChapterCommentsService.isUiNoiseText(cleanContent)) continue

                val candStem = normalizedStem(cleanContent)
                val candPrefix = candStem.take(minOf(14, candStem.length))
                val isDup = seenStems.any { existingStem ->
                    if (existingStem.isEmpty() || candPrefix.isEmpty()) return@any false
                    val existingPrefix = existingStem.take(minOf(14, existingStem.length))
                    existingStem.contains(candPrefix) || candStem.contains(existingPrefix)
                }
                if (isDup) continue

                seenStems.add(candStem)
                updated.add(
                    CommentAnchor(
                        id = "god-extra-$paraIndex-$appendedOffset-${candPrefix.hashCode()}",
                        paragraphIndex = paraIndex,
                        kind = CommentAnchorKind.GOD_COMMENT,
                        count = maxOf(1, item.likes),
                        previewText = cleanContent,
                        remoteUrl = fallbackUrl,
                        title = "神评",
                        nativeComments = listOf(item)
                    )
                )
                appendedOffset++
                currentCount++
                changed = true
            }
        }
        return if (changed) ChapterCommentsBundle(updated) else this
    }

    /** Removes a single inline god comment by anchor ID without affecting other god comments. */
    fun removingGodComment(anchorId: String): ChapterCommentsBundle {
        val filtered = anchors.filterNot {
            it.kind == CommentAnchorKind.GOD_COMMENT && it.id == anchorId
        }
        return if (filtered.size == anchors.size) this else ChapterCommentsBundle(filtered)
    }

    /** Removes a single inline god comment by paragraph index and 0-based position within that paragraph. */
    fun removingGodComment(paragraphIndex: Int, indexInParagraph: Int): ChapterCommentsBundle {
        val target = godCommentsByParagraphIndex[paragraphIndex]?.getOrNull(indexInParagraph)
            ?: return this
        return removingGodComment(target.id)
    }

    companion object {
        const val MIN_GOD_COMMENTS_PER_PARAGRAPH = 1
        const val MAX_GOD_COMMENTS_PER_PARAGRAPH = 5
        val EMPTY = ChapterCommentsBundle(emptyList())

        private val whitespaceRegex = Regex("\\s+")

        internal fun normalizedStem(text: String): String =
            text.replace("...", "")
                .replace("…", "")
                .replace(whitespaceRegex, "")
                .trim()
                .lowercase()
    }
}

/**
 * Parses captured XHR/fetch JSON and HTML chapter/paragraph comments with exact SPA UI noise
 * filtering (commit `5771a74`) and 1–5 god comment per paragraph support (commit `af903c0`).
 */
object ChapterCommentsService {

    private val whitespaceRegex = Regex("\\s+")
    private val pureNumberRegex = Regex("^\\d+$")
    private val countLabelRegex = Regex("^(?:共\\s*)?\\d+\\s*条(?:评论|热评|回复|本章说|段评)?$")

    private val exactNoiseLabels = setOf(
        "加载中", "正在加载", "加载更多", "加载更多评论", "点击加载更多", "点击加载更多评论",
        "查看更多", "查看更多评论", "查看全部", "查看全部评论", "展开更多", "展开更多评论",
        "没有更多", "没有更多了", "没有更多评论", "没有更多评论了",
        "已加载全部", "已经到底", "已经到底了", "到底了", "暂无评论", "暂无热评", "还没有评论",
        "展开全部", "收起", "写评论", "发表评论", "写本章说", "返回", "关闭", "刷新",
        "登录", "重新加载", "点击重试", "全部评论", "热门", "最新", "热门评论", "最新评论",
        "按热度", "按时间", "本章说", "本章讨论", "段评", "神评", "热评", "回复", "点赞", "举报"
    )

    private val shortNoiseSubstrings = listOf(
        "加载更多", "展开更多", "正在加载", "加载中", "点击加载", "没有更多", "已加载全部",
        "暂无评论", "暂无热评", "还没有评论", "展开全部", "查看全部", "点击展开",
        "登录后查看", "请先登录", "加载失败", "网络错误", "点击重试", "快来抢沙发"
    )

    private val contentKeys = listOf(
        "content", "comment", "reviewContent", "commentContent", "text", "body", "msg", "message"
    )
    private val priorityContainerKeys = listOf(
        "list", "reviewList", "commentList", "comments", "reviews", "items", "data", "records", "rows", "result"
    )
    private val authorKeys = listOf(
        "nickName", "nickname", "userName", "username", "author", "authorName", "user_name", "name"
    )
    private val likeKeys = listOf(
        "likeCount", "likes", "diggCount", "agreeCount", "thumbUpCount", "praiseCount", "upCount", "voteCount"
    )
    private val htmlCardSelectors = listOf(
        ".comment-item", ".review-item", ".cmt-item", ".comment-card",
        "[class*='comment-item']", "[class*='review-item']", ".comment-list li",
        "article", ".item"
    )
    private val htmlContentSelectors = listOf(
        ".comment-content", ".review-content", ".content", ".text", ".body", "p"
    )
    private val htmlAuthorSelectors = listOf(
        ".author", ".nickname", ".nick", ".user-name", ".username", ".name"
    )
    private val htmlLikeSelectors = listOf(
        ".like-count", ".likes", ".digg", ".agree", "[class*='like']"
    )

    /** JS hook injected into off-screen WebView to capture SPA XHR/fetch JSON comment responses. */
    const val NETWORK_HOOK_JS: String = """
        (function() {
          if (window.__guanyeNetHooked) return;
          window.__guanyeNetHooked = true;
          window.__guanyeNetPayloads = [];
          function record(text) {
            try {
              if (typeof text !== 'string') return;
              var t = text.trim();
              if (t.length < 20 || t.length > 250000) return;
              if (t[0] !== '{' && t[0] !== '[') return;
              if (window.__guanyeNetPayloads.length < 12) window.__guanyeNetPayloads.push(t);
            } catch (e) {}
          }
          if (window.fetch) {
            var origFetch = window.fetch;
            window.fetch = function() {
              return origFetch.apply(this, arguments).then(function(resp) {
                try { resp.clone().text().then(record).catch(function(){}); } catch (e) {}
                return resp;
              });
            };
          }
          if (window.XMLHttpRequest) {
            var origSend = XMLHttpRequest.prototype.send;
            XMLHttpRequest.prototype.send = function() {
              this.addEventListener('load', function() {
                try {
                  if (!this.responseType || this.responseType === 'text') record(this.responseText);
                } catch (e) {}
              });
              return origSend.apply(this, arguments);
            };
          }
        })();
    """

    private val memoryCache = ConcurrentHashMap<String, List<ChapterCommentItem>>()
    private const val MAX_CACHE_ENTRIES = 128

    /**
     * Filters out SPA skeleton / pagination / button labels (e.g. "加载更多", "展开更多",
     * "收起", "查看全部", pure numeric counters) so UI boilerplate is never mistaken for comments.
     */
    fun isUiNoiseText(raw: String): Boolean {
        val s = raw.replace(whitespaceRegex, " ").trim()
        if (s.isEmpty()) return true
        if (pureNumberRegex.matches(s)) return true
        if (s in exactNoiseLabels) return true
        if (s.length <= 18) {
            if (shortNoiseSubstrings.any { s.contains(it) }) return true
            if (countLabelRegex.matches(s)) return true
        }
        return false
    }

    /** Parses comments from JSON API response, HTML embedded script JSON, or structured HTML DOM. */
    fun parseComments(payload: String, limit: Int = 20): List<ChapterCommentItem> {
        val trimmed = payload.trim()
        if (trimmed.isEmpty() || limit <= 0) return emptyList()

        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val fromJson = extractCommentsFromJson(trimmed, limit)
            if (fromJson.isNotEmpty()) return fromJson
        }
        if (trimmed.contains("<")) {
            val fromScripts = extractCommentsFromEmbeddedScripts(trimmed, limit)
            if (fromScripts.isNotEmpty()) return fromScripts
            val fromHtml = extractCommentsFromHtml(trimmed, limit)
            if (fromHtml.isNotEmpty()) return fromHtml
        }
        return emptyList()
    }

    /** Parses one or more captured XHR/fetch JSON payloads and deduplicates merged comments. */
    fun parseCapturedNetworkPayloads(payloads: List<String>, limit: Int = 20): List<ChapterCommentItem> {
        if (payloads.isEmpty() || limit <= 0) return emptyList()
        val merged = mutableListOf<ChapterCommentItem>()
        val seen = HashSet<String>()
        for (payload in payloads) {
            if (merged.size >= limit) break
            val items = parseComments(payload, limit - merged.size)
            for (item in items) {
                if (merged.size >= limit) break
                val key = item.content.take(40).lowercase()
                if (seen.add(key)) {
                    merged.add(item)
                }
            }
        }
        return merged
    }

    /** Fetches remote chapter/paragraph comments over HTTP with optional WebView SPA fallback. */
    suspend fun fetchChapterComments(
        url: String,
        sourceKey: String? = null,
        limit: Int = 8,
        networkClient: LegadoNetworkClient = LegadoNetworkClient()
    ): List<ChapterCommentItem> {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return emptyList()
        }
        memoryCache[trimmed]?.takeIf { it.isNotEmpty() }?.let { return it.take(limit) }

        val response = runCatching {
            networkClient.fetch(
                urlSpec = trimmed,
                baseUrl = trimmed,
                sourceKey = sourceKey ?: trimmed,
                enabledCookieJar = true
            )
        }.getOrNull() ?: return emptyList()

        if (response.statusCode !in 200..399) return emptyList()
        val parsed = parseComments(response.body, limit = maxOf(limit, 8))
        if (parsed.isNotEmpty()) {
            cache(trimmed, parsed)
            return parsed.take(limit)
        }
        return emptyList()
    }

    fun clearCache() {
        memoryCache.clear()
    }

    private fun cache(url: String, items: List<ChapterCommentItem>) {
        if (memoryCache.size >= MAX_CACHE_ENTRIES) {
            memoryCache.clear()
        }
        memoryCache[url] = items
    }

    private fun extractCommentsFromJson(jsonText: String, limit: Int): List<ChapterCommentItem> {
        val root = runCatching { LegadoBookSource.legadoJson.parseToJsonElement(jsonText) }.getOrNull()
            ?: return emptyList()
        val collected = mutableListOf<ChapterCommentItem>()
        val seen = HashSet<String>()
        collectJsonComments(root, collected, seen, limit, depth = 0)
        return collected
    }

    private fun collectJsonComments(
        node: JsonElement,
        result: MutableList<ChapterCommentItem>,
        seen: MutableSet<String>,
        limit: Int,
        depth: Int
    ) {
        if (result.size >= limit || depth >= 7) return
        when (node) {
            is JsonArray -> {
                for (item in node) {
                    if (result.size >= limit) break
                    collectJsonComments(item, result, seen, limit, depth + 1)
                }
            }
            is JsonObject -> {
                val rawContent = contentKeys.firstNotNullOfOrNull { key ->
                    val str = (node[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return@firstNotNullOfOrNull null
                    val cleaned = stripHtmlTags(str).trim()
                    cleaned.takeIf { it.length in 2..400 && !isUiNoiseText(it) }
                }
                if (rawContent != null) {
                    val dedupKey = rawContent.take(40).lowercase()
                    if (seen.add(dedupKey)) {
                        val author = extractAuthor(node)
                        val likes = extractLikes(node)
                        val created = stringField(node, "createTime")
                            ?: stringField(node, "createdAt")
                            ?: stringField(node, "time")
                            ?: ""
                        val isGod = boolField(node, "isGod")
                            ?: boolField(node, "isHot")
                            ?: boolField(node, "isBest")
                            ?: false
                        val id = stringField(node, "id")
                            ?: stringField(node, "commentId")
                            ?: stringField(node, "reviewId")
                            ?: "remote-${result.size}"
                        result.add(
                            ChapterCommentItem(
                                id = id,
                                author = author.ifEmpty { "书友" },
                                content = rawContent,
                                likes = likes,
                                isGodComment = isGod,
                                createdAt = created
                            )
                        )
                    }
                }
                for (key in priorityContainerKeys) {
                    val child = node[key] ?: continue
                    if (child is JsonArray || child is JsonObject) {
                        collectJsonComments(child, result, seen, limit, depth + 1)
                    }
                }
                if (result.size < limit) {
                    for ((k, v) in node) {
                        if (k in priorityContainerKeys) continue
                        if (v is JsonArray || v is JsonObject) {
                            collectJsonComments(v, result, seen, limit, depth + 1)
                        }
                    }
                }
            }
            else -> Unit
        }
    }

    private fun extractAuthor(obj: JsonObject): String {
        for (k in authorKeys) {
            val value = stringField(obj, k)?.trim()
            if (!value.isNullOrEmpty()) return value
        }
        val nested = (obj["user"] as? JsonObject) ?: (obj["userInfo"] as? JsonObject)
        if (nested != null) {
            for (k in authorKeys) {
                val value = stringField(nested, k)?.trim()
                if (!value.isNullOrEmpty()) return value
            }
        }
        return "书友"
    }

    private fun extractLikes(obj: JsonObject): Int {
        for (k in likeKeys) {
            val prim = obj[k] as? JsonPrimitive ?: continue
            prim.intOrNull?.let { return it.coerceAtLeast(0) }
            prim.doubleOrNull?.let { return it.toInt().coerceAtLeast(0) }
            prim.contentOrNull?.filter { it.isDigit() }?.toIntOrNull()?.let { return it.coerceAtLeast(0) }
        }
        return 0
    }

    private fun stringField(obj: JsonObject, key: String): String? =
        (obj[key] as? JsonPrimitive)?.contentOrNull

    private fun boolField(obj: JsonObject, key: String): Boolean? =
        (obj[key] as? JsonPrimitive)?.booleanOrNull

    private fun extractCommentsFromEmbeddedScripts(html: String, limit: Int): List<ChapterCommentItem> {
        val doc = runCatching { Jsoup.parse(html) }.getOrNull() ?: return emptyList()
        for (script in doc.select("script")) {
            val code = script.data()
            if (!code.contains("content") && !code.contains("comment") && !code.contains("review")) continue
            val objStart = code.indexOf('{')
            val objEnd = code.lastIndexOf('}')
            if (objStart in 0 until objEnd) {
                val items = extractCommentsFromJson(code.substring(objStart, objEnd + 1), limit)
                if (items.isNotEmpty()) return items
            }
            val arrStart = code.indexOf('[')
            val arrEnd = code.lastIndexOf(']')
            if (arrStart in 0 until arrEnd) {
                val items = extractCommentsFromJson(code.substring(arrStart, arrEnd + 1), limit)
                if (items.isNotEmpty()) return items
            }
        }
        return emptyList()
    }

    private fun extractCommentsFromHtml(html: String, limit: Int): List<ChapterCommentItem> {
        val doc = runCatching { Jsoup.parse(html) }.getOrNull() ?: return emptyList()
        doc.select("script, style, nav, header, footer, button, [role='button'], [class*='load'], [class*='more'], [class*='btn'], [class*='empty']").remove()

        val result = mutableListOf<ChapterCommentItem>()
        val seen = HashSet<String>()
        for (selector in htmlCardSelectors) {
            val nodes = doc.select(selector)
            if (nodes.isEmpty()) continue
            for (node in nodes) {
                if (result.size >= limit) break
                val contentText = htmlContentSelectors
                    .firstNotNullOfOrNull { sel -> node.selectFirst(sel)?.text()?.trim()?.takeIf { it.isNotEmpty() } }
                    ?: node.text().trim()
                if (contentText.length !in 2..320 || isUiNoiseText(contentText)) continue
                val key = contentText.take(40).lowercase()
                if (!seen.add(key)) continue

                val author = htmlAuthorSelectors
                    .firstNotNullOfOrNull { sel -> node.selectFirst(sel)?.text()?.trim()?.takeIf { it.isNotEmpty() } }
                    ?: "书友"
                val likes = htmlLikeSelectors
                    .firstNotNullOfOrNull { sel ->
                        node.selectFirst(sel)?.text()?.filter { it.isDigit() }?.toIntOrNull()
                    }
                    ?: 0
                result.add(
                    ChapterCommentItem(
                        id = "html-${result.size}",
                        author = author,
                        content = contentText,
                        likes = likes
                    )
                )
            }
            if (result.isNotEmpty()) break
        }
        return result
    }

    private fun stripHtmlTags(raw: String): String {
        if (!raw.contains('<') || !raw.contains('>')) return raw
        return runCatching { Jsoup.parseBodyFragment(raw).text() }.getOrDefault(raw)
    }
}

// MARK: - Audiobook Episode & Album Comments (matches iOS AudioCommentsService.swift)

@Serializable
data class AudioCommentReply(
    val id: String,
    val nickname: String,
    val content: String,
    val likes: Int = 0
)

@Serializable
data class AudioCommentItem(
    val id: String,
    val nickname: String,
    val content: String,
    val likes: Int = 0,
    val createdAtMs: Long? = null,
    val replyCount: Int = 0,
    val isPinned: Boolean = false,
    val isHighQuality: Boolean = false,
    val anchorLiked: Boolean = false,
    val region: String? = null,
    val score: Int? = null,
    val replies: List<AudioCommentReply> = emptyList()
)

@Serializable
data class AudioCommentTag(
    val id: String,
    val tag: String,
    val count: Int
)

@Serializable
data class AudioCommentsPage(
    val items: List<AudioCommentItem>,
    val totalCount: Int,
    val currentPage: Int,
    val maxPage: Int,
    val albumScore: Double? = null,
    val tags: List<AudioCommentTag> = emptyList(),
    val providerLabel: String = ""
) {
    val hasMore: Boolean get() = currentPage < maxPage && items.isNotEmpty()
}

enum class AudioCommentScope(val displayName: String) {
    EPISODE("本集评论"),
    ALBUM("专辑书评")
}

enum class AudioCommentSort(val displayName: String) {
    HOT("最热"),
    LATEST("最新")
}

data class AudioSourceIdentifiers(
    val albumId: String? = null,
    val trackId: String? = null
) {
    val hasAny: Boolean get() = albumId != null || trackId != null
}

/**
 * Fetches & parses audiobook episode and album comments (matching iOS `AudioCommentsService.swift`).
 */
object AudioCommentsService {
    private val albumPathPatterns = listOf(
        Regex("/album/(\\d{4,})", RegexOption.IGNORE_CASE),
        Regex("/youshengshu/(\\d{4,})", RegexOption.IGNORE_CASE),
        Regex("/book/(\\d{4,})", RegexOption.IGNORE_CASE)
    )
    private val trackPathPatterns = listOf(
        Regex("/sound/(\\d{4,})", RegexOption.IGNORE_CASE),
        Regex("/track/(\\d{4,})", RegexOption.IGNORE_CASE),
        Regex("/youshengshu/\\d{4,}/(\\d{4,})", RegexOption.IGNORE_CASE)
    )

    fun extractIdentifiers(
        bookUrl: String,
        tocUrl: String = "",
        chapterUrl: String? = null,
        sourceIdentifier: String = ""
    ): AudioSourceIdentifiers {
        val albumId = extractId(
            rawUrls = listOfNotNull(bookUrl, tocUrl, chapterUrl, sourceIdentifier),
            preferredQueryKeys = listOf("albumId", "album_id", "aid", "bookId", "book_id"),
            fallbackIdWhenPathMatches = listOf("album", "detail", "xmly", "yousheng"),
            pathPatterns = albumPathPatterns
        )
        val rawTrackId = extractId(
            rawUrls = listOfNotNull(chapterUrl),
            preferredQueryKeys = listOf("trackId", "track_id", "soundId", "sound_id", "tid", "itemId", "item_id", "id"),
            fallbackIdWhenPathMatches = emptyList(),
            pathPatterns = trackPathPatterns
        )
        val lowerChapter = chapterUrl?.lowercase().orEmpty()
        val resolvedTrackId = when {
            rawTrackId != null && rawTrackId != albumId -> rawTrackId
            lowerChapter.contains("track") || lowerChapter.contains("sound") -> rawTrackId
            else -> null
        }
        return AudioSourceIdentifiers(albumId = albumId, trackId = resolvedTrackId)
    }

    /** Parses audiobook comment JSON payload (generic or Ximalaya-shaped) with UI noise filtering. */
    fun parseCommentsJson(
        jsonText: String,
        page: Int = 1,
        providerLabel: String = "听书评论"
    ): AudioCommentsPage {
        val root = runCatching { LegadoBookSource.legadoJson.parseToJsonElement(jsonText) as? JsonObject }
            .getOrNull() ?: return AudioCommentsPage(emptyList(), 0, page, page, providerLabel = providerLabel)
        val dataObj = (root["data"] as? JsonObject) ?: root
        val commentsArray = (dataObj["comments"] as? JsonArray)
            ?: (dataObj["list"] as? JsonArray)
            ?: (dataObj["commentList"] as? JsonArray)
            ?: JsonArray(emptyList())

        val items = commentsArray.mapIndexedNotNull { idx, elem ->
            val obj = elem as? JsonObject ?: return@mapIndexedNotNull null
            val content = (obj["content"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (content.isEmpty() || ChapterCommentsService.isUiNoiseText(content)) return@mapIndexedNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.contentOrNull
                ?: (obj["commentId"] as? JsonPrimitive)?.contentOrNull
                ?: "audio-$page-$idx"
            val nick = (obj["nickname"] as? JsonPrimitive)?.contentOrNull
                ?: (obj["nickName"] as? JsonPrimitive)?.contentOrNull
                ?: "听友"
            val likes = (obj["likes"] as? JsonPrimitive)?.intOrNull
                ?: (obj["likeCount"] as? JsonPrimitive)?.intOrNull
                ?: 0
            val replyCount = (obj["replyCount"] as? JsonPrimitive)?.intOrNull ?: 0
            val replies = (obj["replies"] as? JsonArray).orEmpty().mapIndexedNotNull { rIdx, rElem ->
                val rObj = rElem as? JsonObject ?: return@mapIndexedNotNull null
                val rContent = (rObj["content"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (rContent.isEmpty() || ChapterCommentsService.isUiNoiseText(rContent)) return@mapIndexedNotNull null
                AudioCommentReply(
                    id = (rObj["id"] as? JsonPrimitive)?.contentOrNull ?: "$id-r$rIdx",
                    nickname = (rObj["nickname"] as? JsonPrimitive)?.contentOrNull ?: "听友",
                    content = rContent,
                    likes = (rObj["likes"] as? JsonPrimitive)?.intOrNull ?: 0
                )
            }
            AudioCommentItem(
                id = id,
                nickname = nick,
                content = content,
                likes = likes.coerceAtLeast(0),
                replyCount = maxOf(replyCount, replies.size),
                isPinned = (obj["isPinned"] as? JsonPrimitive)?.booleanOrNull ?: false,
                isHighQuality = (obj["isHighQuality"] as? JsonPrimitive)?.booleanOrNull ?: false,
                anchorLiked = (obj["anchorLiked"] as? JsonPrimitive)?.booleanOrNull ?: false,
                region = (obj["region"] as? JsonPrimitive)?.contentOrNull,
                score = (obj["score"] as? JsonPrimitive)?.intOrNull,
                replies = replies
            )
        }
        val total = (dataObj["totalCount"] as? JsonPrimitive)?.intOrNull
            ?: (dataObj["total"] as? JsonPrimitive)?.intOrNull
            ?: items.size
        val maxPage = (dataObj["maxPage"] as? JsonPrimitive)?.intOrNull
            ?: (dataObj["maxPageId"] as? JsonPrimitive)?.intOrNull
            ?: maxOf(page, if (items.isEmpty()) page else page)
        val albumScore = (dataObj["albumScore"] as? JsonPrimitive)?.doubleOrNull
        return AudioCommentsPage(
            items = items,
            totalCount = total,
            currentPage = page,
            maxPage = maxPage,
            albumScore = albumScore,
            providerLabel = providerLabel
        )
    }

    /** Fetches audiobook comments from an explicit comment endpoint URL (or source proxy). */
    suspend fun fetchCommentsFromEndpoint(
        endpointUrl: String,
        page: Int = 1,
        bearerToken: String? = null,
        providerLabel: String = "听书评论",
        networkClient: LegadoNetworkClient = LegadoNetworkClient()
    ): AudioCommentsPage {
        val headerJson = if (!bearerToken.isNullOrBlank()) {
            """{"Authorization":"Bearer ${bearerToken.trim().replace("\"", "\\\"")}"}"""
        } else {
            null
        }
        val response = networkClient.fetch(
            urlSpec = endpointUrl,
            baseUrl = endpointUrl,
            sourceHeaderJson = headerJson,
            enabledCookieJar = true
        )
        if (response.statusCode !in 200..299) {
            throw BookProviderException.NetworkError("听书评论加载失败（HTTP ${response.statusCode}）")
        }
        return parseCommentsJson(response.body, page = page, providerLabel = providerLabel)
    }

    private fun extractId(
        rawUrls: List<String>,
        preferredQueryKeys: List<String>,
        fallbackIdWhenPathMatches: List<String>,
        pathPatterns: List<Regex>
    ): String? {
        for (raw in rawUrls) {
            if (raw.isBlank()) continue
            val clean = raw.substringBefore(',').trim()
            val uri = runCatching { URI(clean) }.getOrNull()
            if (uri != null && !uri.rawQuery.isNullOrEmpty()) {
                val queryMap = uri.rawQuery.split('&').mapNotNull { pair ->
                    val eq = pair.indexOf('=')
                    if (eq <= 0) null else pair.substring(0, eq).lowercase() to pair.substring(eq + 1).trim()
                }.toMap()
                for (key in preferredQueryKeys) {
                    val value = queryMap[key.lowercase()]
                    if (value != null && isLikelyNumericId(value)) return value
                }
                val pathLower = uri.path.orEmpty().lowercase()
                val fallback = queryMap["id"]
                if (fallback != null && isLikelyNumericId(fallback) &&
                    fallbackIdWhenPathMatches.any { pathLower.contains(it) }
                ) {
                    return fallback
                }
            }
            for (pattern in pathPatterns) {
                val match = pattern.find(clean)?.groupValues?.getOrNull(1)
                if (match != null && isLikelyNumericId(match)) return match
            }
        }
        return null
    }

    private fun isLikelyNumericId(value: String): Boolean =
        value.length in 4..18 && value.all { it.isDigit() }
}
