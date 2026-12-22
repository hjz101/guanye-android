package com.novelreader.app.feature.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

// MARK: - AI Companion Settings State

data class AiCompanionSettingsUiState(
    val endpointUrl: String = "",
    val modelName: String = "gpt-4o-mini",
    val apiKey: String = "",
    val temperature: Float = 0.7f,
    val spoilerFreeGuardEnabled: Boolean = true,
    val isTestingConnection: Boolean = false,
    val testStatusMessage: String? = null
) {
    val isConfigured: Boolean
        get() = endpointUrl.trim().startsWith("https://", ignoreCase = true) ||
            endpointUrl.trim().startsWith("http://", ignoreCase = true)
}

class AiCompanionSettingsStateHolder(
    initialState: AiCompanionSettingsUiState = AiCompanionSettingsUiState()
) {
    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<AiCompanionSettingsUiState> = _uiState.asStateFlow()

    fun updateEndpointUrl(url: String) {
        _uiState.update { it.copy(endpointUrl = url, testStatusMessage = null) }
    }

    fun updateModelName(model: String) {
        _uiState.update { it.copy(modelName = model, testStatusMessage = null) }
    }

    fun updateApiKey(key: String) {
        _uiState.update { it.copy(apiKey = key, testStatusMessage = null) }
    }

    fun setTemperature(value: Float) {
        _uiState.update { it.copy(temperature = value.coerceIn(0f, 1.5f)) }
    }

    fun setSpoilerFreeGuard(enabled: Boolean) {
        _uiState.update { it.copy(spoilerFreeGuardEnabled = enabled) }
    }

    fun setTesting(testing: Boolean, message: String? = null) {
        _uiState.update {
            it.copy(
                isTestingConnection = testing,
                testStatusMessage = message ?: it.testStatusMessage
            )
        }
    }
}

// MARK: - Privacy Lock Settings State

data class PrivacyLockUiState(
    val biometricLockEnabled: Boolean = false,
    val autoLockGraceSeconds: Int = 30,
    val flagSecureScreenshotShield: Boolean = true,
    val abortRadarOnLock: Boolean = true
)

class PrivacyLockStateHolder(
    initialState: PrivacyLockUiState = PrivacyLockUiState()
) {
    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<PrivacyLockUiState> = _uiState.asStateFlow()

    fun setBiometricLockEnabled(enabled: Boolean) {
        _uiState.update { it.copy(biometricLockEnabled = enabled) }
    }

    fun setAutoLockGraceSeconds(seconds: Int) {
        _uiState.update { it.copy(autoLockGraceSeconds = seconds.coerceIn(0, 600)) }
    }

    fun setFlagSecureEnabled(enabled: Boolean) {
        _uiState.update { it.copy(flagSecureScreenshotShield = enabled) }
    }

    companion object {
        val gracePeriodOptions: List<Pair<Int, String>> = listOf(
            0 to "立即锁定",
            15 to "15 秒",
            30 to "30 秒",
            60 to "1 分钟",
            300 to "5 分钟"
        )
    }
}

// MARK: - Diagnostic Logs State

enum class DiagnosticLogCategoryUi(val displayName: String) {
    SYNC("SYNC"),
    PROVIDER("PROVIDER"),
    READER("READER"),
    THEME("THEME"),
    AI("AI"),
    SYSTEM("SYSTEM")
}

enum class DiagnosticLogLevelUi(val displayName: String) {
    INFO("INFO"),
    WARN("WARN"),
    ERROR("ERROR")
}

data class DiagnosticLogEntryUi(
    val id: String,
    val timestampText: String,
    val category: DiagnosticLogCategoryUi,
    val level: DiagnosticLogLevelUi,
    val message: String
)

data class DiagnosticLogsUiState(
    val entries: List<DiagnosticLogEntryUi> = emptyList(),
    val selectedCategory: DiagnosticLogCategoryUi? = null,
    val searchQuery: String = "",
    val statusMessage: String? = null
) {
    val filteredEntries: List<DiagnosticLogEntryUi>
        get() {
            val q = searchQuery.trim().lowercase()
            return entries.filter { entry ->
                val matchesCat = selectedCategory == null || entry.category == selectedCategory
                val matchesQuery = q.isEmpty() ||
                    entry.message.lowercase().contains(q) ||
                    entry.category.displayName.lowercase().contains(q) ||
                    entry.level.displayName.lowercase().contains(q)
                matchesCat && matchesQuery
            }
        }
}

class DiagnosticLogsStateHolder(
    initialEntries: List<DiagnosticLogEntryUi> = emptyList()
) {
    private val _uiState = MutableStateFlow(DiagnosticLogsUiState(entries = initialEntries))
    val uiState: StateFlow<DiagnosticLogsUiState> = _uiState.asStateFlow()

    fun setEntries(entries: List<DiagnosticLogEntryUi>) {
        _uiState.update { it.copy(entries = entries) }
    }

    fun selectCategory(category: DiagnosticLogCategoryUi?) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun clearLogs() {
        _uiState.update { it.copy(entries = emptyList(), statusMessage = "已清空本地诊断日志") }
    }

    fun setStatusMessage(message: String?) {
        _uiState.update { it.copy(statusMessage = message) }
    }
}

// MARK: - AI Book Source Diagnostic Report UI

data class AiSourceDiagnosticUiReport(
    val summary: String,
    val rootCause: String,
    val suggestedRuleFixes: List<String> = emptyList()
)
