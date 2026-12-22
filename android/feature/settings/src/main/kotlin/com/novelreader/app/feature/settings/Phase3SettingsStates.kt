package com.novelreader.app.feature.settings

import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.model.HighlightRuleEntity
import com.novelreader.app.core.model.HighlightRuleStyle
import com.novelreader.app.core.model.ReplaceRuleEngine
import com.novelreader.app.core.model.ReplaceRuleEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

// MARK: - TTS & Voice Settings State

enum class TtsEngineOption(val rawValue: String, val displayName: String) {
    SYSTEM("system", "系统 TTS"),
    EDGE_TTS("edgeTts", "EdgeTTS"),
    CUSTOM_HTTP("customHttp", "自定义 HTTP")
}

data class TtsVoicePresetUi(
    val id: String,
    val displayName: String,
    val engine: TtsEngineOption
) {
    companion object {
        val defaultPresets: List<TtsVoicePresetUi> = listOf(
            TtsVoicePresetUi("sys-default", "系统默认中文", TtsEngineOption.SYSTEM),
            TtsVoicePresetUi("zh-CN-XiaoxiaoNeural", "晓晓（温润女声）", TtsEngineOption.EDGE_TTS),
            TtsVoicePresetUi("zh-CN-YunxiNeural", "云希（清朗男声）", TtsEngineOption.EDGE_TTS),
            TtsVoicePresetUi("zh-CN-YunjianNeural", "云健（磁性评书）", TtsEngineOption.EDGE_TTS),
            TtsVoicePresetUi("custom-default", "自定义语音端点", TtsEngineOption.CUSTOM_HTTP)
        )
    }
}

data class TtsSettingsUiState(
    val engine: TtsEngineOption = TtsEngineOption.SYSTEM,
    val selectedVoiceId: String = "sys-default",
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val multiVoiceDialogueEnabled: Boolean = false,
    val smartSpeedSilenceSkip: Boolean = true,
    val defaultSleepTimerMinutes: Int = 30,
    val customHttpEndpoint: String = "",
    val voicePresets: List<TtsVoicePresetUi> = TtsVoicePresetUi.defaultPresets
) {
    val availableVoicesForEngine: List<TtsVoicePresetUi>
        get() = voicePresets.filter { it.engine == engine }
}

class TtsSettingsStateHolder(
    initialState: TtsSettingsUiState = TtsSettingsUiState()
) {
    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<TtsSettingsUiState> = _uiState.asStateFlow()

    fun selectEngine(engine: TtsEngineOption) {
        _uiState.update { state ->
            val firstVoice = state.voicePresets.firstOrNull { it.engine == engine }?.id
                ?: state.selectedVoiceId
            state.copy(engine = engine, selectedVoiceId = firstVoice)
        }
    }

    fun selectVoice(voiceId: String) {
        _uiState.update { it.copy(selectedVoiceId = voiceId) }
    }

    fun setSpeechRate(rate: Float) {
        _uiState.update { it.copy(speechRate = rate.coerceIn(0.5f, 2.5f)) }
    }

    fun setPitch(pitch: Float) {
        _uiState.update { it.copy(pitch = pitch.coerceIn(0.5f, 2.0f)) }
    }

    fun setMultiVoiceDialogue(enabled: Boolean) {
        _uiState.update { it.copy(multiVoiceDialogueEnabled = enabled) }
    }

    fun setSmartSpeedSilenceSkip(enabled: Boolean) {
        _uiState.update { it.copy(smartSpeedSilenceSkip = enabled) }
    }

    fun setDefaultSleepTimerMinutes(minutes: Int) {
        _uiState.update { it.copy(defaultSleepTimerMinutes = minutes.coerceIn(-1, 180)) }
    }

    fun updateCustomHttpEndpoint(endpoint: String) {
        _uiState.update { it.copy(customHttpEndpoint = endpoint) }
    }
}

// MARK: - Replace & Highlight Rules Manager State

enum class RulesManagerTab(val displayName: String) {
    REPLACE("替换规则"),
    HIGHLIGHT("高亮规则")
}

data class RulesManagerUiState(
    val activeTab: RulesManagerTab = RulesManagerTab.REPLACE,
    val replaceRules: List<ReplaceRuleEntity> = emptyList(),
    val highlightRules: List<HighlightRuleEntity> = emptyList(),
    val statusMessage: String? = null
)

class RulesManagerStateHolder(
    initialReplaceRules: List<ReplaceRuleEntity> = emptyList(),
    initialHighlightRules: List<HighlightRuleEntity> = emptyList()
) {
    private val _uiState = MutableStateFlow(
        RulesManagerUiState(
            replaceRules = initialReplaceRules,
            highlightRules = initialHighlightRules
        )
    )
    val uiState: StateFlow<RulesManagerUiState> = _uiState.asStateFlow()

    fun setRules(
        replaceRules: List<ReplaceRuleEntity>,
        highlightRules: List<HighlightRuleEntity>
    ) {
        _uiState.update { it.copy(replaceRules = replaceRules, highlightRules = highlightRules) }
    }

    fun selectTab(tab: RulesManagerTab) {
        _uiState.update { it.copy(activeTab = tab, statusMessage = null) }
    }

    fun upsertReplaceRule(rule: ReplaceRuleEntity) {
        _uiState.update { state ->
            val exists = state.replaceRules.any { it.id == rule.id }
            val updated = if (exists) {
                state.replaceRules.map { if (it.id == rule.id) rule else it }
            } else {
                listOf(rule) + state.replaceRules
            }
            state.copy(replaceRules = updated, statusMessage = "已保存替换规则：${rule.name}")
        }
    }

    fun toggleReplaceRule(id: String) {
        _uiState.update { state ->
            state.copy(
                replaceRules = state.replaceRules.map {
                    if (it.id == id) it.copy(isEnabled = !it.isEnabled) else it
                }
            )
        }
    }

    fun deleteReplaceRule(id: String) {
        _uiState.update { state ->
            state.copy(
                replaceRules = state.replaceRules.filterNot { it.id == id },
                statusMessage = "已删除替换规则"
            )
        }
    }

    fun upsertHighlightRule(rule: HighlightRuleEntity) {
        _uiState.update { state ->
            val exists = state.highlightRules.any { it.id == rule.id }
            val updated = if (exists) {
                state.highlightRules.map { if (it.id == rule.id) rule else it }
            } else {
                listOf(rule) + state.highlightRules
            }
            state.copy(highlightRules = updated, statusMessage = "已保存高亮规则：${rule.name}")
        }
    }

    fun toggleHighlightRule(id: String) {
        _uiState.update { state ->
            state.copy(
                highlightRules = state.highlightRules.map {
                    if (it.id == id) it.copy(isEnabled = !it.isEnabled) else it
                }
            )
        }
    }

    fun deleteHighlightRule(id: String) {
        _uiState.update { state ->
            state.copy(
                highlightRules = state.highlightRules.filterNot { it.id == id },
                statusMessage = "已删除高亮规则"
            )
        }
    }

    fun importLegadoReplaceRulesJson(rawJson: String): Result<List<ReplaceRuleEntity>> {
        return runCatching {
            val snapshots = ReplaceRuleEngine.decodeLegadoRules(rawJson)
            val created = snapshots.map { snap ->
                ReplaceRuleEntity(
                    id = UUID.randomUUID().toString(),
                    name = snap.name,
                    pattern = snap.pattern,
                    replacement = snap.replacement,
                    isRegex = snap.isRegex,
                    isEnabled = snap.isEnabled,
                    scope = snap.scope
                )
            }
            _uiState.update { state ->
                state.copy(
                    replaceRules = created + state.replaceRules,
                    statusMessage = "成功导入 ${created.size} 条 Legado 替换规则"
                )
            }
            created
        }.onFailure { err ->
            _uiState.update { it.copy(statusMessage = err.message ?: "替换规则 JSON 解析失败") }
        }
    }

    fun exportLegadoReplaceRulesJson(): String {
        val rules = _uiState.value.replaceRules
        if (rules.isEmpty()) return "[]"
        fun esc(s: String): String = s
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
        return rules.joinToString(separator = ",\n", prefix = "[\n", postfix = "\n]") { r ->
            """  {"name":"${esc(r.name)}","pattern":"${esc(r.pattern)}","replacement":"${esc(r.replacement)}","isRegex":${r.isRegex},"isEnabled":${r.isEnabled},"scope":"${esc(r.scope)}"}"""
        }
    }

    fun createNewReplaceRule(
        name: String,
        pattern: String,
        replacement: String,
        isRegex: Boolean,
        scope: String
    ): ReplaceRuleEntity = ReplaceRuleEntity(
        id = UUID.randomUUID().toString(),
        name = name.trim().ifEmpty { pattern.trim() },
        pattern = pattern.trim(),
        replacement = replacement,
        isRegex = isRegex,
        isEnabled = true,
        scope = scope.trim()
    )

    fun createNewHighlightRule(
        name: String,
        pattern: String,
        isRegex: Boolean,
        color: HighlightInkColor,
        style: HighlightRuleStyle,
        scope: String
    ): HighlightRuleEntity = HighlightRuleEntity(
        id = UUID.randomUUID().toString(),
        name = name.trim().ifEmpty { pattern.trim() },
        pattern = pattern.trim(),
        isRegex = isRegex,
        colorHex = color.hex,
        styleRaw = style.rawValue,
        isEnabled = true,
        scope = scope.trim()
    )
}

// MARK: - GMS-Free Translation & OCR Settings State

enum class OcrProviderMode(val rawValue: String, val displayName: String, val subtitle: String) {
    LOCAL_ONNX("localOnnx", "本地 ONNX 模型", "端侧 RapidOCR / PaddleOCR，无网络与 GMS 依赖"),
    VISION_AI_API("visionAiApi", "视觉 AI API", "调用上方 OpenAI 兼容多模态模型识别漫画气泡"),
    DISABLED("disabled", "关闭", "停用漫画文字识别")
}

data class TranslationAndOcrUiState(
    val apiEndpoint: String = "",
    val apiKey: String = "",
    val modelName: String = "gpt-4o-mini",
    val targetLanguage: String = "简体中文",
    val ocrMode: OcrProviderMode = OcrProviderMode.VISION_AI_API,
    val localOnnxModelPath: String = "",
    val isGmsFree: Boolean = true,
    val statusMessage: String? = null
) {
    val isTranslationConfigured: Boolean
        get() = apiEndpoint.trim().startsWith("https://", ignoreCase = true) ||
            apiEndpoint.trim().startsWith("http://", ignoreCase = true)
}

class TranslationAndOcrStateHolder(
    initialState: TranslationAndOcrUiState = TranslationAndOcrUiState()
) {
    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<TranslationAndOcrUiState> = _uiState.asStateFlow()

    fun updateApiEndpoint(endpoint: String) {
        _uiState.update { it.copy(apiEndpoint = endpoint, statusMessage = null) }
    }

    fun updateApiKey(key: String) {
        _uiState.update { it.copy(apiKey = key, statusMessage = null) }
    }

    fun updateModelName(model: String) {
        _uiState.update { it.copy(modelName = model, statusMessage = null) }
    }

    fun selectTargetLanguage(language: String) {
        _uiState.update { it.copy(targetLanguage = language) }
    }

    fun selectOcrMode(mode: OcrProviderMode) {
        _uiState.update { it.copy(ocrMode = mode) }
    }

    fun updateLocalOnnxModelPath(path: String) {
        _uiState.update { it.copy(localOnnxModelPath = path) }
    }

    fun setStatusMessage(message: String?) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    companion object {
        val supportedTargetLanguages = listOf("简体中文", "繁体中文", "English", "日本語")
    }
}
