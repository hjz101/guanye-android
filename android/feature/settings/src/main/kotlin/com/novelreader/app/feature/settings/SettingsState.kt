package com.novelreader.app.feature.settings

import com.novelreader.app.core.theme.AppAppearanceMode
import com.novelreader.app.core.theme.AppSkinKind
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.ImportedFont
import com.novelreader.app.core.theme.ThemeLiveBridgeCoordinator
import com.novelreader.app.core.theme.ThemePack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class SettingsRoute {
    ROOT,
    HUB_READING_LAYOUT,
    HUB_SOURCES,
    HUB_AUDIO_COMPANION,
    HUB_RULES_CLEANUP,
    HUB_CLOUD_STORAGE,
    THEME_STUDIO,
    THEME_ONLINE_STORE,
    EYE_CARE,
    SCENE_AUTOMATION,
    BOOK_SOURCES,
    WEBDAV_BACKUP,
    CLOUD_SPACE,
    CUSTOM_API_OPDS,
    TTS_VOICE,
    RULES_MANAGER,
    TRANSLATION_OCR,
    AI_COMPANION,
    PRIVACY_LOCK,
    DIAGNOSTIC_LOGS
}

data class ThemeStudioUiState(
    val builtInPacks: List<ThemePack> = ThemePack.builtInPacks,
    val customPacks: List<ThemePack> = emptyList(),
    val activePackId: String = ThemePack.builtInId(AppSkinKind.PURE_GLASS),
    val appearanceMode: AppAppearanceMode = AppAppearanceMode.SYSTEM,
    val liveBridgeRunning: Boolean = false,
    val liveBridgeUrl: String? = null,
    val liveBridgeToken: String? = null,
    val importedFonts: List<ImportedFont> = emptyList(),
    val statusMessage: String? = null
) {
    val allPacks: List<ThemePack>
        get() = builtInPacks + customPacks

    val activePack: ThemePack
        get() = allPacks.firstOrNull { it.id == activePackId } ?: builtInPacks.first()

    fun resolvePalette(systemIsDark: Boolean): AppSkinPalette {
        val isDark = when (appearanceMode) {
            AppAppearanceMode.SYSTEM -> systemIsDark
            AppAppearanceMode.LIGHT -> false
            AppAppearanceMode.DARK -> true
        }
        return AppSkinPalette.forPack(activePack, isDark = isDark)
    }
}

/**
 * Pure, unit-testable state holder for Settings & Theme Studio (`ThemePack`, `AppAppearanceMode`,
 * `ThemeLiveBridgeCoordinator`, and custom `.ttf`/`.otf` fonts).
 */
class ThemeStudioStateHolder(
    initialPacks: List<ThemePack> = ThemePack.builtInPacks,
    initialCustomPacks: List<ThemePack> = emptyList(),
    initialFonts: List<ImportedFont> = emptyList(),
    private val liveBridgeCoordinator: ThemeLiveBridgeCoordinator? = null
) {
    private val _uiState = MutableStateFlow(
        ThemeStudioUiState(
            builtInPacks = initialPacks,
            customPacks = initialCustomPacks,
            importedFonts = initialFonts
        )
    )
    val uiState: StateFlow<ThemeStudioUiState> = _uiState.asStateFlow()

    fun selectPack(packId: String) {
        _uiState.update { state ->
            if (state.allPacks.none { it.id == packId }) state
            else state.copy(activePackId = packId, statusMessage = null)
        }
    }

    fun selectAppearanceMode(mode: AppAppearanceMode) {
        _uiState.update { it.copy(appearanceMode = mode, statusMessage = null) }
    }

    fun addImportedPack(pack: ThemePack, activate: Boolean = true) {
        val normalized = pack.normalized().copy(isBuiltIn = false)
        _uiState.update { state ->
            val updatedCustom = state.customPacks.filterNot { it.id == normalized.id } + normalized
            state.copy(
                customPacks = updatedCustom,
                activePackId = if (activate) normalized.id else state.activePackId,
                statusMessage = "已导入主题：${normalized.name}"
            )
        }
    }

    /**
     * Live-updates an existing built-in or custom [ThemePack] from the 6 in-app Theme Studio visual editors.
     */
    fun updatePack(updatedPack: ThemePack) {
        val normalized = updatedPack.normalized()
        _uiState.update { state ->
            val isBuiltInMatch = state.builtInPacks.any { it.id == normalized.id }
            if (isBuiltInMatch) {
                state.copy(
                    builtInPacks = state.builtInPacks.map { if (it.id == normalized.id) normalized else it },
                    statusMessage = "已应用实时样式修改"
                )
            } else {
                val exists = state.customPacks.any { it.id == normalized.id }
                val nextCustom = if (exists) {
                    state.customPacks.map { if (it.id == normalized.id) normalized else it }
                } else {
                    state.customPacks + normalized
                }
                state.copy(
                    customPacks = nextCustom,
                    activePackId = normalized.id,
                    statusMessage = "已应用实时样式修改"
                )
            }
        }
    }

    fun addImportedFont(font: ImportedFont) {
        _uiState.update { state ->
            val updated = state.importedFonts.filterNot { it.id == font.id } + font
            state.copy(importedFonts = updated, statusMessage = "已导入字体：${font.displayName}")
        }
    }

    fun removeImportedFont(fontId: String) {
        _uiState.update { state ->
            state.copy(
                importedFonts = state.importedFonts.filterNot { it.id == fontId },
                statusMessage = null
            )
        }
    }

    fun toggleLiveBridge(preferredPort: Int = 8765) {
        val currentlyRunning = _uiState.value.liveBridgeRunning
        if (currentlyRunning) {
            liveBridgeCoordinator?.stop()
            _uiState.update {
                it.copy(
                    liveBridgeRunning = false,
                    liveBridgeUrl = null,
                    liveBridgeToken = null,
                    statusMessage = "主题实时联调服务已停止"
                )
            }
        } else {
            val started = runCatching {
                liveBridgeCoordinator?.start(preferredPort = preferredPort)
            }.getOrNull()

            if (started != null) {
                _uiState.update {
                    it.copy(
                        liveBridgeRunning = true,
                        liveBridgeUrl = started.url,
                        liveBridgeToken = started.token,
                        statusMessage = "实时联调已启动：${started.url}"
                    )
                }
            } else {
                // Offline/preview fallback when no coordinator is bound yet
                _uiState.update {
                    it.copy(
                        liveBridgeRunning = true,
                        liveBridgeUrl = "http://127.0.0.1:$preferredPort",
                        liveBridgeToken = "000000",
                        statusMessage = "实时联调预览状态已开启"
                    )
                }
            }
        }
    }
}
