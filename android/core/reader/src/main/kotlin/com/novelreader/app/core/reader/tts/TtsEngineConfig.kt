package com.novelreader.app.core.reader.tts

import com.novelreader.app.core.reader.TextPaginator
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class TtsEngineKind(val rawValue: String, val displayName: String) {
    @SerialName("system")
    SYSTEM("system", "系统语音"),

    @SerialName("edgeTTS")
    EDGE_TTS("edgeTTS", "Edge 神经语音"),

    @SerialName("openAICompat")
    OPENAI_COMPAT("openAICompat", "OpenAI 兼容语音"),

    @SerialName("customHTTP")
    CUSTOM_HTTP("customHTTP", "自定义 HTTP");

    companion object {
        fun fromRaw(raw: String?): TtsEngineKind =
            entries.firstOrNull { it.rawValue.equals(raw, ignoreCase = true) } ?: SYSTEM
    }
}

@Serializable
data class CustomHttpTtsConfig(
    val id: String = "default",
    val name: String = "自定义 HTTP 语音",
    val urlTemplate: String = "",
    val method: String = "POST",
    val headers: Map<String, String> = emptyMap(),
    val bodyTemplate: String = "",
    val voiceName: String = ""
)

@Serializable
data class EdgeVoicePreset(
    val id: String,
    val displayName: String,
    val locale: String,
    val genderLabel: String
) {
    companion object {
        val BUILTIN_PRESETS: List<EdgeVoicePreset> = listOf(
            EdgeVoicePreset("zh-CN-XiaoxiaoNeural", "晓晓 · 温暖女声", "zh-CN", "女"),
            EdgeVoicePreset("zh-CN-YunxiNeural", "云希 · 阳光男声", "zh-CN", "男"),
            EdgeVoicePreset("zh-CN-YunjianNeural", "云健 · 沉稳旁白", "zh-CN", "男"),
            EdgeVoicePreset("zh-CN-XiaoyiNeural", "晓伊 · 灵动女声", "zh-CN", "女"),
            EdgeVoicePreset("zh-CN-YunyangNeural", "云扬 · 播音男声", "zh-CN", "男"),
            EdgeVoicePreset("zh-HK-HiuGaaiNeural", "晓佳 · 粤语女声", "zh-HK", "女"),
            EdgeVoicePreset("en-US-JennyNeural", "Jenny · English", "en-US", "女")
        )
    }
}

@Serializable
data class TtsEngineConfig(
    val activeEngine: TtsEngineKind = TtsEngineKind.SYSTEM,
    val edgeVoiceId: String = "zh-CN-XiaoxiaoNeural",
    val openAiBaseUrl: String = "",
    val openAiApiKey: String = "",
    val openAiModel: String = "tts-1",
    val openAiVoice: String = "alloy",
    val openAiResponseFormat: String = "mp3",
    val customHttp: CustomHttpTtsConfig = CustomHttpTtsConfig(),
    val autoFallbackToSystem: Boolean = true,
    val dualVoiceEnabled: Boolean = false,
    val systemDialogueVoiceId: String = "",
    val edgeDialogueVoiceId: String = "zh-CN-YunxiNeural",
    val openAiDialogueVoice: String = "nova",
    val dialogueRateScale: Double = 1.0
) {
    val canSplitVoices: Boolean
        get() = dualVoiceEnabled && activeEngine != TtsEngineKind.CUSTOM_HTTP

    fun voiceFor(role: TtsDialogueRole): TtsEngineConfig {
        if (role != TtsDialogueRole.DIALOGUE || !canSplitVoices) return this
        return when (activeEngine) {
            TtsEngineKind.EDGE_TTS -> if (edgeDialogueVoiceId.isNotEmpty()) copy(edgeVoiceId = edgeDialogueVoiceId) else this
            TtsEngineKind.OPENAI_COMPAT -> if (openAiDialogueVoice.isNotEmpty()) copy(openAiVoice = openAiDialogueVoice) else this
            TtsEngineKind.SYSTEM, TtsEngineKind.CUSTOM_HTTP -> this
        }
    }

    fun rateFor(role: TtsDialogueRole, baseRate: Float): Float {
        if (role != TtsDialogueRole.DIALOGUE || !canSplitVoices) return baseRate.coerceIn(0.5f, 2.5f)
        return (baseRate * dialogueRateScale.toFloat()).coerceIn(0.5f, 2.5f)
    }
}

/**
 * Smart-speed silence compression config matching iOS `AudioSmartSpeedProcessor`.
 */
@Serializable
data class AudioSmartSpeedConfig(
    val enabled: Boolean = false,
    val silenceThresholdDb: Float = -38f,
    val minSilenceMs: Int = 220,
    val compressedSilenceMs: Int = 90
) {
    /**
     * Estimates effective playback duration after trimming long silence gaps above [minSilenceMs].
     */
    fun estimateTrimmedDurationMs(silenceRunLengthsMs: List<Int>, totalDurationMs: Int): Int {
        if (!enabled || totalDurationMs <= 0) return totalDurationMs.coerceAtLeast(0)
        var saved = 0
        for (run in silenceRunLengthsMs) {
            if (run > minSilenceMs) {
                saved += (run - compressedSilenceMs).coerceAtLeast(0)
            }
        }
        return (totalDurationMs - saved).coerceAtLeast(0)
    }
}

enum class TtsDialogueRole {
    NARRATION,
    DIALOGUE
}

data class TtsDialogueSegment(
    val role: TtsDialogueRole,
    val text: String,
    val speakerName: String? = null
)

/**
 * Splits a paragraph into ordered narration and quoted-dialogue segments
 * matching iOS `TTSDialogueSplitter.swift` 1:1.
 */
object TtsDialogueSplitter {

    private val speechVerbs = listOf(
        "说道", "问道", "笑道", "喊道", "冷笑道", "轻声道", "低声道", "喝道", "叹道",
        "说", "问", "道", "笑", "喊", "叫", "答", "回", "叹", "吼"
    )

    fun segments(text: String): List<TtsDialogueSegment>? {
        val ranges = TextPaginator.dialogueRanges(text)
        if (ranges.isEmpty()) return null

        val out = ArrayList<TtsDialogueSegment>()
        var cursor = 0
        for (range in ranges) {
            if (range.first < cursor) continue
            appendSpeakable(TtsDialogueRole.NARRATION, text.substring(cursor, range.first), null, out)
            appendSpeakable(TtsDialogueRole.DIALOGUE, text.substring(range.first, range.last + 1), null, out)
            cursor = range.last + 1
        }
        if (cursor < text.length) {
            appendSpeakable(TtsDialogueRole.NARRATION, text.substring(cursor), null, out)
        }
        return out.takeIf { list -> list.any { it.role == TtsDialogueRole.DIALOGUE } }
    }

    /**
     * Multi-character splitter attributing quoted dialogue turns to speakers inferred from
     * surrounding narration cues and known character names.
     */
    fun attributedSegments(
        text: String,
        knownCharacters: List<String> = emptyList()
    ): List<TtsDialogueSegment>? {
        val ranges = TextPaginator.dialogueRanges(text)
        if (ranges.isEmpty()) return null

        val out = ArrayList<TtsDialogueSegment>()
        var cursor = 0
        var lastSpeaker: String? = null

        for (i in ranges.indices) {
            val range = ranges[i]
            if (range.first < cursor) continue
            val before = text.substring(cursor, range.first)
            val afterEnd = if (i + 1 < ranges.size) ranges[i + 1].first else text.length
            val after = text.substring(range.last + 1, afterEnd)

            val inferred = inferSpeaker(before = before, after = after, knownCharacters = knownCharacters)
            val speaker = inferred ?: lastSpeaker
            if (inferred != null) lastSpeaker = inferred

            appendSpeakable(TtsDialogueRole.NARRATION, before, null, out)
            appendSpeakable(TtsDialogueRole.DIALOGUE, text.substring(range.first, range.last + 1), speaker, out)
            cursor = range.last + 1
        }
        if (cursor < text.length) {
            appendSpeakable(TtsDialogueRole.NARRATION, text.substring(cursor), null, out)
        }
        return out.takeIf { list -> list.any { it.role == TtsDialogueRole.DIALOGUE } }
    }

    fun dialogueCount(text: String): Int = TextPaginator.dialogueRanges(text).size

    private fun inferSpeaker(before: String, after: String, knownCharacters: List<String>): String? {
        if (knownCharacters.isNotEmpty()) {
            val beforeMatch = knownCharacters
                .filter { it.isNotBlank() && before.contains(it) }
                .maxByOrNull { before.lastIndexOf(it) }
            if (beforeMatch != null) return beforeMatch

            val afterMatch = knownCharacters
                .filter { it.isNotBlank() && after.contains(it) }
                .minByOrNull { after.indexOf(it) }
            if (afterMatch != null) return afterMatch
        }

        // Heuristic fallback: "<Name><speechVerb>" in before/after cue
        for (verb in speechVerbs) {
            val idxBefore = before.lastIndexOf(verb)
            if (idxBefore >= 2) {
                val candidate = before.substring((idxBefore - 4).coerceAtLeast(0), idxBefore)
                    .trim { !it.isLetter() }
                if (candidate.length in 2..4) return candidate
            }
            val idxAfter = after.indexOf(verb)
            if (idxAfter >= 2) {
                val candidate = after.substring((idxAfter - 4).coerceAtLeast(0), idxAfter)
                    .trim { !it.isLetter() }
                if (candidate.length in 2..4) return candidate
            }
        }
        return null
    }

    private fun appendSpeakable(
        role: TtsDialogueRole,
        raw: String,
        speaker: String?,
        out: MutableList<TtsDialogueSegment>
    ) {
        val trimmed = raw.trim()
        if (trimmed.none { it.isLetterOrDigit() }) return
        out.add(TtsDialogueSegment(role = role, text = trimmed, speakerName = speaker))
    }
}
