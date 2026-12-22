package com.novelreader.app.feature.settings

import com.novelreader.app.core.model.BookSourceEntity
import com.novelreader.app.core.providers.LegadoBookSource
import com.novelreader.app.core.providers.OPDSCatalog
import com.novelreader.app.core.providers.OPDSFeed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

// MARK: - Book Source Manager & Debugger State

enum class BookSourceHealthStatus(val displayName: String) {
    HEALTHY("健康"),
    DEGRADED("波动"),
    CIRCUIT_OPEN("已熔断"),
    UNKNOWN("未检测")
}

data class BookSourceManagerUiState(
    val sources: List<BookSourceEntity> = emptyList(),
    val healthByUrl: Map<String, BookSourceHealthStatus> = emptyMap(),
    val searchQuery: String = "",
    val selectedGroup: String? = null,
    val statusMessage: String? = null
) {
    val groups: List<String>
        get() = sources.map { it.groupName.ifBlank { "未分组" } }.distinct().sorted()

    val filteredSources: List<BookSourceEntity>
        get() {
            val q = searchQuery.trim().lowercase()
            return sources.filter { src ->
                val srcGroup = src.groupName.ifBlank { "未分组" }
                val matchesGroup = selectedGroup == null || srcGroup == selectedGroup
                val matchesQuery = q.isEmpty() ||
                    src.name.lowercase().contains(q) ||
                    src.sourceURL.lowercase().contains(q) ||
                    srcGroup.lowercase().contains(q)
                matchesGroup && matchesQuery
            }
        }

    val enabledCount: Int get() = sources.count { it.enabled }
}

class BookSourceManagerStateHolder(
    initialSources: List<BookSourceEntity> = emptyList()
) {
    private val _uiState = MutableStateFlow(BookSourceManagerUiState(sources = initialSources))
    val uiState: StateFlow<BookSourceManagerUiState> = _uiState.asStateFlow()

    fun setSources(sources: List<BookSourceEntity>) {
        _uiState.update { it.copy(sources = sources) }
    }

    fun setHealthMap(health: Map<String, BookSourceHealthStatus>) {
        _uiState.update { it.copy(healthByUrl = health) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectGroup(group: String?) {
        _uiState.update { it.copy(selectedGroup = group) }
    }

    fun toggleEnabled(sourceUrl: String) {
        _uiState.update { state ->
            state.copy(
                sources = state.sources.map { src ->
                    if (src.sourceURL == sourceUrl) src.copy(enabled = !src.enabled) else src
                }
            )
        }
    }

    fun deleteSource(sourceUrl: String) {
        _uiState.update { state ->
            state.copy(
                sources = state.sources.filterNot { it.sourceURL == sourceUrl },
                statusMessage = "已删除书源"
            )
        }
    }

    /**
     * Parses a Legado 3.0 JSON object or array using [LegadoBookSource.decodeSources] and merges
     * by `sourceURL`. Returns the list of newly imported/updated entities.
     */
    fun importFromJson(rawJson: String): Result<List<BookSourceEntity>> {
        return runCatching {
            val decoded = LegadoBookSource.decodeSources(rawJson)
            val rawObjects = extractTopLevelJsonObjects(rawJson)
            val now = System.currentTimeMillis()
            val entities = decoded.mapIndexed { idx, source ->
                val matchedRaw = rawObjects.firstOrNull { it.contains(source.bookSourceUrl) }
                    ?: rawObjects.getOrNull(idx)
                    ?: buildMinimalSourceJson(source)
                BookSourceEntity(
                    sourceURL = source.bookSourceUrl,
                    name = source.bookSourceName,
                    groupName = source.bookSourceGroup.orEmpty(),
                    enabled = source.enabled,
                    rawJSON = matchedRaw,
                    updatedAt = now
                )
            }
            _uiState.update { state ->
                val byUrl = LinkedHashMap<String, BookSourceEntity>()
                for (existing in state.sources) byUrl[existing.sourceURL] = existing
                for (incoming in entities) byUrl[incoming.sourceURL] = incoming
                state.copy(
                    sources = byUrl.values.toList(),
                    statusMessage = "成功导入 ${entities.size} 个 Legado 3.0 书源"
                )
            }
            entities
        }.onFailure { err ->
            _uiState.update { it.copy(statusMessage = err.message ?: "导入书源 JSON 失败") }
        }
    }

    private fun buildMinimalSourceJson(source: LegadoBookSource): String {
        fun esc(s: String): String = s
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
        return buildString {
            append('{')
            append("\"bookSourceUrl\":\"").append(esc(source.bookSourceUrl)).append("\",")
            append("\"bookSourceName\":\"").append(esc(source.bookSourceName)).append("\",")
            append("\"bookSourceGroup\":\"").append(esc(source.bookSourceGroup.orEmpty())).append("\",")
            append("\"enabled\":").append(source.enabled)
            append('}')
        }
    }

    private fun extractTopLevelJsonObjects(raw: String): List<String> {
        val result = mutableListOf<String>()
        var depth = 0
        var inString = false
        var escaped = false
        var startIdx = -1
        for (i in raw.indices) {
            val ch = raw[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{' -> {
                    if (depth == 0) startIdx = i
                    depth += 1
                }
                '}' -> {
                    depth -= 1
                    if (depth == 0 && startIdx >= 0) {
                        result.add(raw.substring(startIdx, i + 1).trim())
                        startIdx = -1
                    }
                }
            }
        }
        return result
    }

    /**
     * Exports filtered (or all) book sources as a valid Legado 3.0 JSON array string.
     */
    fun exportJson(onlyFiltered: Boolean = false): String {
        val target = if (onlyFiltered) _uiState.value.filteredSources else _uiState.value.sources
        if (target.isEmpty()) return "[]"
        return target.joinToString(separator = ",\n", prefix = "[\n", postfix = "\n]") { it.rawJSON.trim() }
    }
}

enum class RuleDebugStage(val displayName: String) {
    SEARCH("1. 搜索"),
    BOOK_INFO("2. 详情"),
    TOC("3. 目录"),
    CONTENT("4. 正文")
}

enum class RuleDebugStepStatus(val displayName: String) {
    PENDING("待执行"),
    RUNNING("执行中"),
    SUCCESS("通过"),
    FAILURE("失败")
}

data class RuleDebugStepUi(
    val stage: RuleDebugStage,
    val status: RuleDebugStepStatus = RuleDebugStepStatus.PENDING,
    val durationMs: Long = 0L,
    val summary: String = "",
    val rawPreview: String = ""
)

data class BookSourceDebuggerUiState(
    val source: BookSourceEntity,
    val keyword: String = "凡人",
    val isRunning: Boolean = false,
    val steps: List<RuleDebugStepUi> = RuleDebugStage.entries.map { RuleDebugStepUi(stage = it) },
    val summaryMessage: String? = null
)

class BookSourceDebuggerStateHolder(
    source: BookSourceEntity,
    initialKeyword: String = "凡人"
) {
    private val _uiState = MutableStateFlow(
        BookSourceDebuggerUiState(source = source, keyword = initialKeyword)
    )
    val uiState: StateFlow<BookSourceDebuggerUiState> = _uiState.asStateFlow()

    fun updateKeyword(keyword: String) {
        _uiState.update { it.copy(keyword = keyword) }
    }

    fun startDebug() {
        _uiState.update { state ->
            state.copy(
                isRunning = true,
                steps = RuleDebugStage.entries.map {
                    RuleDebugStepUi(
                        stage = it,
                        status = if (it == RuleDebugStage.SEARCH) {
                            RuleDebugStepStatus.RUNNING
                        } else {
                            RuleDebugStepStatus.PENDING
                        }
                    )
                },
                summaryMessage = "正在调试「${state.source.name}」..."
            )
        }
    }

    fun recordStep(step: RuleDebugStepUi) {
        _uiState.update { state ->
            val updated = state.steps.map { existing ->
                if (existing.stage == step.stage) step else existing
            }
            state.copy(steps = updated)
        }
    }

    fun finishDebug(message: String? = null) {
        _uiState.update { state ->
            val passed = state.steps.count { it.status == RuleDebugStepStatus.SUCCESS }
            val failed = state.steps.count { it.status == RuleDebugStepStatus.FAILURE }
            state.copy(
                isRunning = false,
                summaryMessage = message ?: "调试完成：$passed 步通过，$failed 步失败"
            )
        }
    }
}

// MARK: - WebDAV & Encrypted .guanyebackup State

enum class SyncConflictResolutionChoice(val displayName: String) {
    KEEP_LOCAL("保留本地"),
    KEEP_REMOTE("使用云端"),
    MERGE_NEWEST("合并最新")
}

data class SyncConflictUiItem(
    val id: String,
    val category: String,
    val title: String,
    val localSummary: String,
    val remoteSummary: String,
    val resolution: SyncConflictResolutionChoice? = null
)

data class WebDAVBackupScope(
    val includeBooks: Boolean = true,
    val includeSources: Boolean = true,
    val includeRules: Boolean = true,
    val includeThemes: Boolean = true,
    val includeThemeAssets: Boolean = false,
    val includeLocalBooks: Boolean = false
)

enum class BackupPasswordAction {
    EXPORT_SNAPSHOT,
    IMPORT_SNAPSHOT
}

data class WebDAVSettingsUiState(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val scope: WebDAVBackupScope = WebDAVBackupScope(),
    val isSyncing: Boolean = false,
    val lastSyncSummary: String? = null,
    val conflicts: List<SyncConflictUiItem> = emptyList(),
    val showConflictCenter: Boolean = false,
    val pendingPasswordAction: BackupPasswordAction? = null,
    val validationError: String? = null
) {
    val isValidHttpsUrl: Boolean
        get() = serverUrl.trim().startsWith("https://", ignoreCase = true)

    val unresolvedConflictCount: Int
        get() = conflicts.count { it.resolution == null }
}

class WebDAVSettingsStateHolder(
    initialState: WebDAVSettingsUiState = WebDAVSettingsUiState()
) {
    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<WebDAVSettingsUiState> = _uiState.asStateFlow()

    fun updateServerUrl(url: String) {
        val trimmed = url.trim()
        val error = if (trimmed.isNotEmpty() && !trimmed.startsWith("https://", ignoreCase = true)) {
            "WebDAV 仅允许安全 HTTPS 地址（禁止明文 HTTP）"
        } else {
            null
        }
        _uiState.update { it.copy(serverUrl = url, validationError = error) }
    }

    fun updateUsername(username: String) {
        _uiState.update { it.copy(username = username) }
    }

    fun updatePassword(password: String) {
        _uiState.update { it.copy(password = password) }
    }

    fun updateScope(transform: (WebDAVBackupScope) -> WebDAVBackupScope) {
        _uiState.update { it.copy(scope = transform(it.scope)) }
    }

    fun setSyncing(syncing: Boolean, message: String? = null) {
        _uiState.update {
            it.copy(
                isSyncing = syncing,
                lastSyncSummary = message ?: it.lastSyncSummary
            )
        }
    }

    fun setConflicts(conflicts: List<SyncConflictUiItem>, openCenter: Boolean = conflicts.isNotEmpty()) {
        _uiState.update {
            it.copy(
                conflicts = conflicts,
                showConflictCenter = openCenter
            )
        }
    }

    fun resolveConflict(conflictId: String, choice: SyncConflictResolutionChoice) {
        _uiState.update { state ->
            state.copy(
                conflicts = state.conflicts.map { item ->
                    if (item.id == conflictId) item.copy(resolution = choice) else item
                }
            )
        }
    }

    fun openConflictCenter() {
        _uiState.update { it.copy(showConflictCenter = true) }
    }

    fun dismissConflictCenter() {
        _uiState.update { it.copy(showConflictCenter = false) }
    }

    fun requestPasswordAction(action: BackupPasswordAction?) {
        _uiState.update { it.copy(pendingPasswordAction = action) }
    }
}

// MARK: - Custom API & OPDS State

data class CustomApiAndOpdsUiState(
    val customApiBaseUrl: String = "",
    val customApiBearerToken: String = "",
    val customApiStatus: String? = null,
    val opdsCatalogs: List<OPDSCatalog> = emptyList(),
    val selectedCatalogId: String? = null,
    val currentFeed: OPDSFeed? = null,
    val isLoadingFeed: Boolean = false,
    val opdsError: String? = null
) {
    val selectedCatalog: OPDSCatalog?
        get() = opdsCatalogs.firstOrNull { it.id == selectedCatalogId }
}

class CustomApiAndOpdsStateHolder(
    initialCatalogs: List<OPDSCatalog> = emptyList()
) {
    private val _uiState = MutableStateFlow(
        CustomApiAndOpdsUiState(opdsCatalogs = initialCatalogs)
    )
    val uiState: StateFlow<CustomApiAndOpdsUiState> = _uiState.asStateFlow()

    fun updateCustomApiBaseUrl(url: String) {
        _uiState.update { it.copy(customApiBaseUrl = url, customApiStatus = null) }
    }

    fun updateCustomApiToken(token: String) {
        _uiState.update { it.copy(customApiBearerToken = token, customApiStatus = null) }
    }

    fun setCustomApiStatus(status: String) {
        _uiState.update { it.copy(customApiStatus = status) }
    }

    fun addOpdsCatalog(name: String, url: String) {
        val cleanName = name.trim().ifEmpty { "OPDS 书库" }
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) return
        val catalog = OPDSCatalog(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            url = cleanUrl
        )
        _uiState.update { state ->
            state.copy(
                opdsCatalogs = state.opdsCatalogs + catalog,
                selectedCatalogId = catalog.id,
                opdsError = null
            )
        }
    }

    fun removeOpdsCatalog(catalogId: String) {
        _uiState.update { state ->
            val updated = state.opdsCatalogs.filterNot { it.id == catalogId }
            state.copy(
                opdsCatalogs = updated,
                selectedCatalogId = if (state.selectedCatalogId == catalogId) null else state.selectedCatalogId,
                currentFeed = if (state.selectedCatalogId == catalogId) null else state.currentFeed
            )
        }
    }

    fun selectCatalog(catalogId: String) {
        _uiState.update { it.copy(selectedCatalogId = catalogId, isLoadingFeed = true, opdsError = null) }
    }

    fun setFeed(feed: OPDSFeed?, error: String? = null) {
        _uiState.update { it.copy(currentFeed = feed, isLoadingFeed = false, opdsError = error) }
    }
}
