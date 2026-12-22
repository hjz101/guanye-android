package com.novelreader.app.core.providers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/**
 * Builds strict spoiler-free reading context capped at `0..currentChapterIndex` and
 * `0..currentCharOffset` (matching iOS `AIReadingContext.swift`).
 */
object AiReadingContextBuilder {

    /**
     * Produces a spoiler-safe chronological reading excerpt.
     * - Any chapter with `chapterIndex > context.currentChapterIndex` is strictly discarded.
     * - The current chapter (`chapterIndex == context.currentChapterIndex`) is truncated strictly
     *   to `0 until currentCharOffset.coerceIn(0, content.length)`.
     */
    fun buildReadingExcerpt(context: AiReadingContext): String {
        if (context.currentChapterIndex < 0) return ""
        val maxTotal = context.maxTotalChars.coerceAtLeast(500)

        val currentSlice = context.readChapters
            .firstOrNull { it.chapterIndex == context.currentChapterIndex }
        val currentReadText = if (currentSlice != null) {
            val safeEnd = context.currentCharOffset.coerceIn(0, currentSlice.content.length)
            currentSlice.content.substring(0, safeEnd).trim()
        } else {
            ""
        }

        val currentChunk = if (currentReadText.isNotEmpty()) {
            val title = context.currentChapterTitle.ifBlank { currentSlice?.title.orEmpty() }
            "【$title · 已读部分】\n${currentReadText.takeLast(minOf(4_000, maxTotal))}"
        } else {
            ""
        }

        val prevCount = context.maxPreviousChapters.coerceIn(0, 12)
        val minPrevIndex = (context.currentChapterIndex - prevCount).coerceAtLeast(0)
        val previousChapters = context.readChapters
            .filter {
                it.chapterIndex >= minPrevIndex &&
                    it.chapterIndex < context.currentChapterIndex &&
                    it.content.isNotBlank()
            }
            .sortedByDescending { it.chapterIndex }

        val chunks = mutableListOf<String>()
        if (currentChunk.isNotEmpty()) chunks.add(currentChunk)
        var remaining = (maxTotal - currentChunk.length).coerceAtLeast(0)

        for (chapter in previousChapters) {
            val chunk = "【${chapter.title}】\n${chapter.content.trim().takeLast(2_200)}"
            if (chunk.length + 2 > remaining) break
            chunks.add(0, chunk)
            remaining -= (chunk.length + 2)
        }
        return chunks.joinToString("\n\n")
    }

    fun buildSystemPrompt(
        context: AiReadingContext,
        spoilerFreeGuardEnabled: Boolean = true
    ): String {
        val excerpt = buildReadingExcerpt(context)
        return buildString {
            append("你是「观页」AI 伴读助手。当前阅读作品：《").append(context.bookTitle).append("》")
            if (context.author.isNotBlank()) {
                append("（作者：").append(context.author).append("）")
            }
            append("，当前进度：第 ").append(context.currentChapterIndex + 1).append(" 章")
            if (context.currentChapterTitle.isNotBlank()) {
                append("「").append(context.currentChapterTitle).append("」")
            }
            append("。\n")
            if (spoilerFreeGuardEnabled) {
                append("【严格无剧透约束】你只能基于下方已读正文回答，严禁剧透当前阅读位置之后的任何剧情、反转、结局或尚未出场的角色设定。\n")
            }
            if (excerpt.isNotEmpty()) {
                append("\n【已读正文节选（截至当前阅读位置）】\n")
                append(excerpt)
            }
        }
    }
}

/**
 * Pure SSE line parser supporting OpenAI Chat Completions (including `reasoning_content`),
 * OpenAI Responses API, Anthropic, and Gemini-native streaming frames (matching iOS `AICompanionStream.swift`).
 */
class AiSseLineParser {
    var isDone: Boolean = false
        private set

    data class ParsedFrame(
        val contentDelta: String? = null,
        val reasoningDelta: String? = null
    )

    fun consumeLine(rawLine: String): ParsedFrame? {
        if (isDone) return null
        val line = rawLine.trim()
        if (!line.startsWith("data:")) return null
        val payload = line.removePrefix("data:").trim()
        if (payload.isEmpty()) return null
        if (payload == "[DONE]") {
            isDone = true
            return null
        }
        return parsePayload(payload)
    }

    companion object {
        fun parsePayload(jsonText: String): ParsedFrame? {
            val obj = runCatching {
                LegadoBookSource.legadoJson.parseToJsonElement(jsonText) as? JsonObject
            }.getOrNull() ?: return null

            when ((obj["type"] as? JsonPrimitive)?.contentOrNull) {
                "response.output_text.delta" -> {
                    val delta = (obj["delta"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
                    return delta?.let { ParsedFrame(contentDelta = it) }
                }
                "content_block_delta" -> {
                    val deltaObj = obj["delta"] as? JsonObject
                    val delta = (deltaObj?.get("text") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
                    val thinking = (deltaObj?.get("thinking") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
                    return if (delta != null || thinking != null) {
                        ParsedFrame(contentDelta = delta, reasoningDelta = thinking)
                    } else null
                }
                "response.output_text.done", "response.completed", "response.created", "response.in_progress",
                "content_block_start", "content_block_stop", "message_start", "message_stop", "message_delta" -> {
                    return null
                }
            }

            // OpenAI Chat Completions: `choices[0].delta.{content, reasoning_content, reasoning}`
            val firstChoice = (obj["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
            if (firstChoice != null) {
                val deltaObj = (firstChoice["delta"] as? JsonObject) ?: (firstChoice["message"] as? JsonObject)
                if (deltaObj != null) {
                    val content = extractContentElement(deltaObj["content"])
                    val reasoning = ((deltaObj["reasoning_content"] as? JsonPrimitive)?.contentOrNull
                        ?: (deltaObj["reasoning"] as? JsonPrimitive)?.contentOrNull)
                        ?.takeIf { it.isNotEmpty() }
                    if (content != null || reasoning != null) {
                        return ParsedFrame(contentDelta = content, reasoningDelta = reasoning)
                    }
                }
            }

            // Gemini native: `candidates[0].content.parts[].text`
            val parts = (((obj["candidates"] as? JsonArray)?.firstOrNull() as? JsonObject)
                ?.get("content") as? JsonObject)
                ?.get("parts") as? JsonArray
            if (parts != null) {
                val text = buildString {
                    for (part in parts) {
                        val pObj = part as? JsonObject ?: continue
                        if ((pObj["thought"] as? JsonPrimitive)?.booleanOrNull == true) continue
                        (pObj["text"] as? JsonPrimitive)?.contentOrNull?.let { append(it) }
                    }
                }.takeIf { it.isNotEmpty() }
                if (text != null) return ParsedFrame(contentDelta = text)
            }
            return null
        }

        private fun extractContentElement(elem: kotlinx.serialization.json.JsonElement?): String? = when (elem) {
            is JsonPrimitive -> elem.contentOrNull?.takeIf { it.isNotEmpty() }
            is JsonArray -> buildString {
                for (block in elem) {
                    val bObj = block as? JsonObject ?: continue
                    (bObj["text"] as? JsonPrimitive)?.contentOrNull?.let { append(it) }
                }
            }.takeIf { it.isNotEmpty() }
            else -> null
        }
    }
}

/**
 * Zero-GMS OpenAI-compatible SSE streaming AI Reading Companion service.
 */
class AiReadingCompanionService(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()
) {
    /**
     * Streams AI chat completions via SSE (`data: {...}`, `[DONE]`).
     * Automatically cancels the underlying OkHttp call when the collector coroutine is cancelled.
     */
    fun streamChat(
        config: AiEndpointConfig,
        messages: List<AiChatMessage>,
        context: AiReadingContext? = null
    ): Flow<AiStreamEvent> = flow {
        if (!config.isConfigured) {
            emit(AiStreamEvent.Error("请先在「设置 → AI 伴读」配置有效的接口地址与模型名称"))
            return@flow
        }

        val allMessages = buildList {
            if (context != null) {
                add(
                    AiChatMessage(
                        role = AiChatRole.SYSTEM,
                        content = AiReadingContextBuilder.buildSystemPrompt(
                            context = context,
                            spoilerFreeGuardEnabled = config.spoilerFreeGuardEnabled
                        )
                    )
                )
            }
            addAll(messages)
        }

        val requestJson = buildJsonObject {
            put("model", config.model.trim())
            put("temperature", config.temperature.coerceIn(0.0, 2.0))
            put("max_tokens", config.maxTokens.coerceIn(64, 16_384))
            put("stream", true)
            put("messages", buildJsonArray {
                for (msg in allMessages) {
                    add(buildJsonObject {
                        put("role", msg.role.apiValue)
                        put("content", msg.content)
                    })
                }
            })
        }

        val request = buildRequest(config, requestJson.toString())
        val call = httpClient.newCall(request)
        val fullText = StringBuilder()
        val fullReasoning = StringBuilder()

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string()?.take(240).orEmpty()
                    emit(AiStreamEvent.Error("AI 请求失败（HTTP ${response.code}）${if (errorBody.isNotBlank()) "：$errorBody" else ""}"))
                    return@flow
                }
                val body = response.body
                if (body == null) {
                    emit(AiStreamEvent.Error("流式接口返回空响应体"))
                    return@flow
                }

                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (contentType.contains("application/json") && !contentType.contains("event-stream")) {
                    // Graceful fallback when an OpenAI-compatible proxy returns non-SSE JSON despite stream=true
                    val raw = body.string()
                    val parsed = AiSseLineParser.parsePayload(raw)
                    if (parsed?.reasoningDelta != null) {
                        fullReasoning.append(parsed.reasoningDelta)
                        emit(AiStreamEvent.ReasoningDelta(parsed.reasoningDelta))
                    }
                    if (parsed?.contentDelta != null) {
                        fullText.append(parsed.contentDelta)
                        emit(AiStreamEvent.Delta(parsed.contentDelta))
                    }
                } else {
                    val parser = AiSseLineParser()
                    BufferedReader(InputStreamReader(body.byteStream(), StandardCharsets.UTF_8)).use { reader ->
                        while (!parser.isDone) {
                            currentCoroutineContext().ensureActive()
                            val line = reader.readLine() ?: break
                            val frame = parser.consumeLine(line) ?: continue
                            if (frame.reasoningDelta != null) {
                                fullReasoning.append(frame.reasoningDelta)
                                emit(AiStreamEvent.ReasoningDelta(frame.reasoningDelta))
                            }
                            if (frame.contentDelta != null) {
                                fullText.append(frame.contentDelta)
                                emit(AiStreamEvent.Delta(frame.contentDelta))
                            }
                        }
                    }
                }

                if (fullText.isEmpty() && fullReasoning.isEmpty()) {
                    emit(AiStreamEvent.Error("流式接口未返回任何内容"))
                } else {
                    emit(AiStreamEvent.Completed(fullText.toString(), fullReasoning.toString()))
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            call.cancel()
            throw ce
        } catch (t: Throwable) {
            emit(AiStreamEvent.Error(t.message ?: t.javaClass.simpleName))
        }
    }.flowOn(Dispatchers.IO)

    /** Collects a single non-streaming completion for structured prompts (recall / diagnostics). */
    suspend fun completeOnce(
        config: AiEndpointConfig,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = config.maxTokens
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(BookProviderException.NotConfigured("AI 接口未配置"))
        }
        runCatching {
            val payload = buildJsonObject {
                put("model", config.model.trim())
                put("temperature", config.temperature.coerceIn(0.0, 2.0))
                put("max_tokens", maxTokens.coerceIn(64, 16_384))
                put("stream", false)
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", userPrompt)
                    })
                })
            }
            val request = buildRequest(config, payload.toString())
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw BookProviderException.NetworkError("AI 接口返回 HTTP ${resp.code}")
                }
                val raw = resp.body?.string().orEmpty()
                val text = AiSseLineParser.parsePayload(raw)?.contentDelta
                    ?: throw BookProviderException.ParseError("AI 响应中缺少有效文本内容")
                text
            }
        }
    }

    /** Verifies endpoint reachability, authentication, and model availability. */
    suspend fun testConnection(config: AiEndpointConfig): Result<String> {
        val started = System.currentTimeMillis()
        return completeOnce(
            config = config.copy(temperature = 0.0),
            systemPrompt = "Reply with OK.",
            userPrompt = "Ping",
            maxTokens = 64
        ).map { reply ->
            val elapsed = System.currentTimeMillis() - started
            "连接成功（${elapsed}ms）：${reply.trim().take(48)}"
        }
    }

    private fun buildRequest(config: AiEndpointConfig, bodyJson: String): Request {
        val builder = Request.Builder()
            .url(config.resolvedChatEndpointUrl)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream, application/json")
        if (config.apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer ${config.apiKey.trim()}")
        }
        for ((k, v) in config.customHeaders) {
            builder.header(k, v)
        }
        return builder.build()
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
