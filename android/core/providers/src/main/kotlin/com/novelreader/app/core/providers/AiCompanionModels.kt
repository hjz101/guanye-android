package com.novelreader.app.core.providers

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class AiChatRole(val apiValue: String) {
    SYSTEM("system"),
    USER("user"),
    ASSISTANT("assistant")
}

@Serializable
data class AiEndpointConfig(
    val endpointUrl: String,
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
    val temperature: Double = 0.6,
    val maxTokens: Int = 2048,
    val spoilerFreeGuardEnabled: Boolean = true,
    val customHeaders: Map<String, String> = emptyMap()
) {
    val isConfigured: Boolean
        get() {
            val trimmed = endpointUrl.trim()
            return (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)) &&
                model.isNotBlank()
        }

    /**
     * Resolves the chat completions URL: keeps explicit `/chat/completions`, `/responses`, or
     * custom leaf endpoints as-is, and appends `/chat/completions` when only a `/v1` base URL is given.
     */
    val resolvedChatEndpointUrl: String
        get() {
            val trimmed = endpointUrl.trim().trimEnd('/')
            return when {
                trimmed.endsWith("/chat/completions", ignoreCase = true) -> trimmed
                trimmed.endsWith("/responses", ignoreCase = true) -> trimmed
                trimmed.endsWith("/v1", ignoreCase = true) -> "$trimmed/chat/completions"
                else -> trimmed
            }
        }
}

@Serializable
data class AiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: AiChatRole,
    val content: String,
    val reasoningContent: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

sealed interface AiStreamEvent {
    data class Delta(val text: String) : AiStreamEvent
    data class ReasoningDelta(val text: String) : AiStreamEvent
    data class Completed(val fullText: String, val reasoning: String = "") : AiStreamEvent
    data class Error(val message: String) : AiStreamEvent
}

data class AiChapterContextSlice(
    val chapterIndex: Int,
    val title: String,
    val content: String
)

/**
 * Snapshot of the reader's current position for AI Companion & Spoiler-Free Recall.
 * Builders strictly enforce `chapterIndex <= currentChapterIndex` and slice the current chapter
 * at `0..currentCharOffset` so unread text never leaks into prompts.
 */
data class AiReadingContext(
    val bookTitle: String,
    val author: String = "",
    val currentChapterIndex: Int,
    val currentChapterTitle: String,
    val currentCharOffset: Int,
    val readChapters: List<AiChapterContextSlice>,
    val maxPreviousChapters: Int = 6,
    val maxTotalChars: Int = 10_000
)
