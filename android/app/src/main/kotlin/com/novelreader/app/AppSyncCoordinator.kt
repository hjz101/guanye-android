package com.novelreader.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.novelreader.app.core.model.BookCollectionEntity
import com.novelreader.app.core.model.CharacterEntity
import com.novelreader.app.core.model.ForeshadowingEntity
import com.novelreader.app.core.model.GuanyeDatabase
import com.novelreader.app.core.model.TtsPronunciationRuleEntity
import com.novelreader.app.core.model.VocabularyEntity
import com.novelreader.app.core.model.WorldbuildingEntryEntity
import com.novelreader.app.core.providers.GuanyeCloudSpaceService
import com.novelreader.app.core.providers.GuanyeCloudSyncStatus
import com.novelreader.app.core.sync.BackgroundBackupChannel
import com.novelreader.app.core.sync.BackgroundBackupCoordinator
import com.novelreader.app.core.sync.BackupSyncMode
import com.novelreader.app.core.sync.BookCollectionBackupDto
import com.novelreader.app.core.sync.CharacterBackupDto
import com.novelreader.app.core.sync.CredentialAccount
import com.novelreader.app.core.sync.CredentialStore
import com.novelreader.app.core.sync.EyeCareBackupDto
import com.novelreader.app.core.sync.ForeshadowingBackupDto
import com.novelreader.app.core.sync.LocalBackupArchiveCodec
import com.novelreader.app.core.sync.LocalSyncSnapshot
import com.novelreader.app.core.sync.NovelReaderBackupPayload
import com.novelreader.app.core.sync.SyncConflictCenter
import com.novelreader.app.core.sync.SyncConflictReport
import com.novelreader.app.core.sync.SyncConflictResolution
import com.novelreader.app.core.sync.TtsPronunciationRuleBackupDto
import com.novelreader.app.core.sync.VocabularyEntryBackupDto
import com.novelreader.app.core.sync.WorldbuildingBackupDto
import com.novelreader.app.core.sync.WebDAVBackupScope
import com.novelreader.app.core.sync.WebDAVBackgroundSyncHost
import com.novelreader.app.core.sync.WebDAVClient
import com.novelreader.app.core.sync.WebDAVConfigSnapshot
import com.novelreader.app.core.sync.WebDAVOperationGate
import com.novelreader.app.core.sync.WebDAVSyncMerger
import com.novelreader.app.core.theme.EyeCareSettingsConfig
import com.novelreader.app.core.theme.ThemePack
import com.novelreader.app.feature.settings.SyncConflictResolutionChoice
import com.novelreader.app.feature.settings.SyncConflictUiItem
import com.novelreader.app.feature.settings.ThemeStudioStateHolder
import com.novelreader.app.feature.settings.WebDAVSettingsStateHolder
import com.novelreader.app.feature.settings.WebDAVSettingsUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.time.Instant

/**
 * Coordinates WebDAV v4 sync, Conflict Center, WorkManager silent background sync,
 * encrypted `.guanyebackup` snapshots, and Keystore-backed credentials for `:app`.
 */
class AppSyncCoordinator(
    context: Context,
    private val database: GuanyeDatabase,
    private val credentialStore: CredentialStore,
    private val themeStudioStateHolder: ThemeStudioStateHolder,
    private val eyeCareProvider: () -> EyeCareSettingsConfig? = { null },
    private val onRestoreEyeCare: (EyeCareSettingsConfig) -> Unit = {}
) : WebDAVBackgroundSyncHost {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val backupJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    @Volatile
    private var pendingRemotePayload: NovelReaderBackupPayload? = null

    @Volatile
    private var pendingConflictReport: SyncConflictReport? = null

    private val pendingChoices = LinkedHashMap<String, SyncConflictResolution>()

    fun initialWebDavUiState(): WebDAVSettingsUiState = WebDAVSettingsUiState(
        serverUrl = prefs.getString(KEY_WEBDAV_URL, "").orEmpty(),
        username = prefs.getString(KEY_WEBDAV_USER, "").orEmpty(),
        password = credentialStore.get(CredentialAccount.WEBDAV_PASSWORD).orEmpty()
    )

    fun savedCustomApiBaseUrl(): String = prefs.getString(KEY_CUSTOM_API_URL, "").orEmpty()

    fun savedCustomApiToken(): String =
        credentialStore.get(CredentialAccount.CUSTOM_API_TOKEN).orEmpty()

    fun saveCustomApiConfig(baseUrl: String, bearerToken: String) {
        prefs.edit().putString(KEY_CUSTOM_API_URL, baseUrl.trim()).apply()
        if (bearerToken.isBlank()) {
            credentialStore.remove(CredentialAccount.CUSTOM_API_TOKEN)
        } else {
            credentialStore.set(CredentialAccount.CUSTOM_API_TOKEN, bearerToken.trim())
        }
    }

    fun saveWebDavCredentials(url: String, username: String, password: String) {
        prefs.edit()
            .putString(KEY_WEBDAV_URL, url.trim())
            .putString(KEY_WEBDAV_USER, username.trim())
            .apply()
        if (password.isEmpty()) {
            credentialStore.remove(CredentialAccount.WEBDAV_PASSWORD)
        } else {
            credentialStore.set(CredentialAccount.WEBDAV_PASSWORD, password)
        }
    }

    override suspend fun isAutoSyncEnabled(): Boolean =
        !prefs.getString(KEY_WEBDAV_URL, "").isNullOrBlank() &&
            credentialStore.contains(CredentialAccount.WEBDAV_PASSWORD)

    override suspend fun loadConfig(): WebDAVConfigSnapshot? {
        val url = prefs.getString(KEY_WEBDAV_URL, "").orEmpty().trim()
        val user = prefs.getString(KEY_WEBDAV_USER, "").orEmpty().trim()
        val pass = credentialStore.get(CredentialAccount.WEBDAV_PASSWORD).orEmpty()
        if (url.isBlank() || user.isBlank() || pass.isEmpty()) return null
        return WebDAVConfigSnapshot(
            serverURL = url,
            username = user,
            password = pass
        )
    }

    override suspend fun loadBackupScope(): WebDAVBackupScope = WebDAVBackupScope.ALL

    override suspend fun snapshotLocalState(): LocalSyncSnapshot = withContext(Dispatchers.IO) {
        val books = database.bookDao().getAll()
        val bookmarks = books.flatMap { database.bookmarkDao().getForBook(it.id) }
        val notes = books.flatMap { database.bookmarkDao().getNotesForBook(it.id) }
        val sources = database.bookSourceDao().getEnabled()
        val replaceRules = database.ruleDao().getEnabledReplaceRules()
        val sessions = database.readingSessionDao().getAll()
        val vocabEntities = database.vocabularyDao().getAll()
        val characters = database.characterDao().getAll()
        val foreshadowing = database.foreshadowingDao().getAll()
        val worldbuilding = database.worldbuildingDao().getAll()
        val collections = database.bookCollectionDao().getAll()
        val pronunciationRules = database.ttsPronunciationDao().getAll()
        val themeState = themeStudioStateHolder.uiState.value
        LocalSyncSnapshot(
            books = books,
            bookmarks = bookmarks,
            bookSources = sources,
            replaceRules = replaceRules,
            notes = notes,
            readingSessions = sessions,
            customThemes = themeState.customPacks,
            activeThemePackId = themeState.activePackId,
            eyeCare = eyeCareProvider()?.let { cfg ->
                EyeCareBackupDto(
                    isEnabled = cfg.isEnabled,
                    colorTemperature = cfg.warmthIntensity.toDouble(),
                    tintIntensity = cfg.dimOverlayAlpha.toDouble()
                )
            },
            vocabularyEntries = vocabEntities.map { v ->
                VocabularyEntryBackupDto(
                    id = v.id,
                    word = v.word,
                    translation = v.definition,
                    contextSentence = v.contextSentence,
                    bookTitle = v.bookTitle,
                    chapterTitle = v.chapterTitle,
                    isMastered = v.isMastered,
                    createdAt = Instant.ofEpochMilli(v.createdAt).toString(),
                    phonetic = v.phonetic,
                    definition = v.definition,
                    masteryLevel = v.masteryLevel
                )
            },
            characters = characters.map { c ->
                CharacterBackupDto(
                    id = c.id,
                    bookId = c.bookId,
                    name = c.name,
                    aliases = c.aliases,
                    role = c.role,
                    relationshipNotes = c.relationshipNotes,
                    firstChapterIndex = c.firstChapterIndex,
                    lastMentionChapterIndex = c.lastMentionChapterIndex,
                    appearanceChaptersJson = c.appearanceChaptersJson,
                    createdAt = Instant.ofEpochMilli(c.createdAt).toString()
                )
            },
            foreshadowing = foreshadowing.map { f ->
                ForeshadowingBackupDto(
                    id = f.id,
                    bookId = f.bookId,
                    title = f.title,
                    plantedChapterIndex = f.plantedChapterIndex,
                    clueExcerpt = f.clueExcerpt,
                    resolvedChapterIndex = f.resolvedChapterIndex,
                    resolutionNote = f.resolutionNote,
                    statusRaw = f.statusRaw,
                    createdAt = Instant.ofEpochMilli(f.createdAt).toString()
                )
            },
            worldbuilding = worldbuilding.map { w ->
                WorldbuildingBackupDto(
                    id = w.id,
                    bookId = w.bookId,
                    categoryRaw = w.categoryRaw,
                    name = w.name,
                    summary = w.summary,
                    firstChapterIndex = w.firstChapterIndex,
                    createdAt = Instant.ofEpochMilli(w.createdAt).toString()
                )
            },
            collections = collections.map { col ->
                BookCollectionBackupDto(
                    id = col.id,
                    name = col.name,
                    iconName = col.iconName,
                    bookIds = col.bookIds,
                    sortOrder = col.sortOrder,
                    createdAt = Instant.ofEpochMilli(col.createdAt).toString()
                )
            },
            ttsPronunciationRules = pronunciationRules.map { rule ->
                TtsPronunciationRuleBackupDto(
                    id = rule.id,
                    pattern = rule.source,
                    replacement = rule.spoken,
                    isRegex = false,
                    isEnabled = rule.isEnabled,
                    bookId = rule.bookId,
                    note = rule.note
                )
            }
        )
    }

    override suspend fun persistMergedState(state: LocalSyncSnapshot) {
        withContext(Dispatchers.IO) {
            if (state.books.isNotEmpty()) database.bookDao().upsertAll(state.books)
            if (state.bookmarks.isNotEmpty()) database.bookmarkDao().upsertAll(state.bookmarks)
            if (state.notes.isNotEmpty()) database.bookmarkDao().upsertNotes(state.notes)
            if (state.bookSources.isNotEmpty()) database.bookSourceDao().upsertAll(state.bookSources)
            if (state.replaceRules.isNotEmpty()) database.ruleDao().upsertReplaceRules(state.replaceRules)
            if (state.readingSessions.isNotEmpty()) database.readingSessionDao().insertAll(state.readingSessions)
            if (state.vocabularyEntries.isNotEmpty()) {
                database.vocabularyDao().upsertAll(
                    state.vocabularyEntries.map { item ->
                        VocabularyEntity(
                            id = item.id,
                            word = item.word,
                            phonetic = item.phonetic.orEmpty(),
                            definition = item.definition ?: item.translation,
                            contextSentence = item.contextSentence,
                            bookTitle = item.bookTitle,
                            chapterTitle = item.chapterTitle,
                            masteryLevel = item.masteryLevel ?: if (item.isMastered) 2 else 0,
                            createdAt = runCatching { Instant.parse(item.createdAt).toEpochMilli() }
                                .getOrDefault(System.currentTimeMillis())
                        )
                    }
                )
            }
            if (state.characters.isNotEmpty()) {
                database.characterDao().upsertAll(
                    state.characters.map { c ->
                        CharacterEntity(
                            id = c.id,
                            bookId = c.bookId,
                            name = c.name,
                            aliases = c.aliases,
                            role = c.role,
                            relationshipNotes = c.relationshipNotes,
                            firstChapterIndex = c.firstChapterIndex,
                            lastMentionChapterIndex = c.lastMentionChapterIndex,
                            appearanceChaptersJson = c.appearanceChaptersJson,
                            createdAt = runCatching { Instant.parse(c.createdAt).toEpochMilli() }
                                .getOrDefault(System.currentTimeMillis())
                        )
                    }
                )
            }
            if (state.foreshadowing.isNotEmpty()) {
                database.foreshadowingDao().upsertAll(
                    state.foreshadowing.map { f ->
                        ForeshadowingEntity(
                            id = f.id,
                            bookId = f.bookId,
                            title = f.title,
                            plantedChapterIndex = f.plantedChapterIndex,
                            clueExcerpt = f.clueExcerpt,
                            resolvedChapterIndex = f.resolvedChapterIndex,
                            resolutionNote = f.resolutionNote,
                            statusRaw = f.statusRaw,
                            createdAt = runCatching { Instant.parse(f.createdAt).toEpochMilli() }
                                .getOrDefault(System.currentTimeMillis())
                        )
                    }
                )
            }
            if (state.worldbuilding.isNotEmpty()) {
                database.worldbuildingDao().upsertAll(
                    state.worldbuilding.map { w ->
                        WorldbuildingEntryEntity(
                            id = w.id,
                            bookId = w.bookId,
                            categoryRaw = w.categoryRaw,
                            name = w.name,
                            summary = w.summary,
                            firstChapterIndex = w.firstChapterIndex,
                            createdAt = runCatching { Instant.parse(w.createdAt).toEpochMilli() }
                                .getOrDefault(System.currentTimeMillis())
                        )
                    }
                )
            }
            if (state.collections.isNotEmpty()) {
                database.bookCollectionDao().upsertAll(
                    state.collections.map { col ->
                        BookCollectionEntity(
                            id = col.id,
                            name = col.name,
                            iconName = col.iconName,
                            bookIdsJson = BookCollectionEntity.encodeBookIds(col.bookIds),
                            sortOrder = col.sortOrder,
                            createdAt = runCatching { Instant.parse(col.createdAt).toEpochMilli() }
                                .getOrDefault(System.currentTimeMillis())
                        )
                    }
                )
            }
            if (state.ttsPronunciationRules.isNotEmpty()) {
                database.ttsPronunciationDao().upsertAll(
                    state.ttsPronunciationRules.map { dto ->
                        TtsPronunciationRuleEntity(
                            id = dto.id,
                            source = dto.pattern,
                            spoken = dto.replacement,
                            bookId = dto.bookId,
                            isEnabled = dto.isEnabled,
                            note = dto.note
                        )
                    }
                )
            }
            for (pack in state.customThemes) {
                themeStudioStateHolder.addImportedPack(pack, activate = false)
            }
            state.activeThemePackId?.let { id ->
                val mappedId = if (id == "builtin.warmIvoryGlass") {
                    ThemePack.builtInPacks.first().id
                } else {
                    id
                }
                themeStudioStateHolder.selectPack(mappedId)
            }
            state.eyeCare?.let { dto ->
                onRestoreEyeCare(
                    EyeCareSettingsConfig(
                        isEnabled = dto.isEnabled,
                        warmthIntensity = dto.colorTemperature.toFloat(),
                        blueLightFilterEnabled = true,
                        dimOverlayAlpha = dto.tintIntensity.toFloat()
                    ).normalized()
                )
            }
        }
    }

    suspend fun runManualBackup(
        uiState: WebDAVSettingsUiState,
        holder: WebDAVSettingsStateHolder
    ) {
        holder.setSyncing(true, "正在上传 WebDAV 备份...")
        runCatching {
            saveWebDavCredentials(uiState.serverUrl, uiState.username, uiState.password)
            val config = WebDAVConfigSnapshot(
                serverURL = uiState.serverUrl.trim(),
                username = uiState.username.trim(),
                password = uiState.password
            )
            val client = createClient(config)
            val scope = toCoreScope(uiState)
            val snapshot = snapshotLocalState()
            val payload = WebDAVSyncMerger.buildPayload(localState = snapshot, scope = scope)
            WebDAVOperationGate.withGate(client.operationKey) {
                client.ensureRemoteDirectory()
                client.uploadBackup(payload)
            }
        }.onSuccess {
            holder.setSyncing(false, "WebDAV 备份上传成功")
        }.onFailure { err ->
            holder.setSyncing(false, "WebDAV 备份失败：${err.message ?: err.javaClass.simpleName}")
        }
    }

    suspend fun runManualRestoreMerge(
        uiState: WebDAVSettingsUiState,
        holder: WebDAVSettingsStateHolder
    ) {
        holder.setSyncing(true, "正在拉取云端备份并检测冲突...")
        runCatching {
            saveWebDavCredentials(uiState.serverUrl, uiState.username, uiState.password)
            val config = WebDAVConfigSnapshot(
                serverURL = uiState.serverUrl.trim(),
                username = uiState.username.trim(),
                password = uiState.password
            )
            val client = createClient(config)
            val download = WebDAVOperationGate.withGate(client.operationKey) {
                client.downloadBackup()
            }
            client.acceptRestoredBase(download.remoteVersion)
            val local = snapshotLocalState()
            val report = SyncConflictCenter.detectConflicts(local, download.payload)
            if (report.hasConflicts) {
                pendingRemotePayload = download.payload
                pendingConflictReport = report
                pendingChoices.clear()
                val uiItems = report.conflicts.map { item ->
                    SyncConflictUiItem(
                        id = item.id,
                        category = item.kind.displayName,
                        title = item.title,
                        localSummary = item.localSummary,
                        remoteSummary = item.remoteSummary
                    )
                }
                holder.setConflicts(uiItems, openCenter = true)
                holder.setSyncing(false, "检测到 ${uiItems.size} 项冲突，请在冲突中心裁决")
            } else {
                val merged = WebDAVSyncMerger.mergeRestore(localState = local, remote = download.payload)
                persistMergedState(merged.state)
                holder.setSyncing(
                    false,
                    "云端合并恢复完成：书籍 ${merged.state.books.size} 本，书源 ${merged.state.bookSources.size} 个"
                )
            }
        }.onFailure { err ->
            holder.setSyncing(false, "WebDAV 恢复失败：${err.message ?: err.javaClass.simpleName}")
        }
    }

    suspend fun applyConflictChoice(
        conflictId: String,
        choice: SyncConflictResolutionChoice,
        holder: WebDAVSettingsStateHolder
    ) {
        pendingChoices[conflictId] = when (choice) {
            SyncConflictResolutionChoice.KEEP_LOCAL -> SyncConflictResolution.KEEP_LOCAL
            SyncConflictResolutionChoice.KEEP_REMOTE -> SyncConflictResolution.KEEP_REMOTE
            SyncConflictResolutionChoice.MERGE_NEWEST -> SyncConflictResolution.MERGE_NEWEST
        }
        val payload = pendingRemotePayload ?: return
        val report = pendingConflictReport ?: return
        if (pendingChoices.size >= report.conflicts.size) {
            runCatching {
                val local = snapshotLocalState()
                val applied = SyncConflictCenter.applyResolutions(
                    localState = local,
                    remotePayload = payload,
                    report = report,
                    resolutions = pendingChoices.toMap()
                )
                persistMergedState(applied.mergedState)
                pendingRemotePayload = null
                pendingConflictReport = null
                pendingChoices.clear()
                holder.setConflicts(emptyList(), openCenter = false)
                val totalHandled = applied.appliedRemoteCount + applied.keptLocalCount + applied.mergedNewestCount
                holder.setSyncing(false, "冲突裁决已应用（共处理 $totalHandled 项）")
            }.onFailure { err ->
                holder.setSyncing(false, "应用冲突裁决失败：${err.message}")
            }
        }
    }

    suspend fun buildEncryptedSnapshotBytes(password: String): ByteArray = withContext(Dispatchers.IO) {
        val snapshot = snapshotLocalState()
        val payload = WebDAVSyncMerger.buildPayload(localState = snapshot, scope = WebDAVBackupScope.ALL)
        val payloadBytes = backupJson.encodeToString(payload).toByteArray(StandardCharsets.UTF_8)
        LocalBackupArchiveCodec.packSnapshot(
            moduleFiles = mapOf("backup.json" to payloadBytes),
            deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android" },
            createdAtIso8601 = Instant.now().toString(),
            label = "manual",
            moduleCounts = mapOf(
                "books" to snapshot.books.size,
                "bookSources" to snapshot.bookSources.size,
                "customThemes" to snapshot.customThemes.size
            ),
            password = password
        )
    }

    suspend fun restoreEncryptedSnapshotBytes(
        archiveBytes: ByteArray,
        password: String
    ): String = withContext(Dispatchers.IO) {
        val verified = LocalBackupArchiveCodec.unpackAndVerify(archiveBytes, password = password)
        val jsonBytes = verified.entries["backup.json"]
            ?: verified.entries.entries.firstOrNull { it.key.endsWith(".json") }?.value
            ?: throw IllegalArgumentException("备份快照缺少 backup.json 数据文件")
        val payload = backupJson.decodeFromString(
            NovelReaderBackupPayload.serializer(),
            String(jsonBytes, StandardCharsets.UTF_8)
        )
        val local = snapshotLocalState()
        val merged = WebDAVSyncMerger.mergeRestore(localState = local, remote = payload)
        persistMergedState(merged.state)
        "时光机快照恢复成功：书籍 ${merged.state.books.size} 本，书源 ${merged.state.bookSources.size} 个"
    }

    suspend fun buildCloudBackupJson(
        scope: WebDAVBackupScope = WebDAVBackupScope.ALL
    ): String = withContext(Dispatchers.IO) {
        val snapshot = snapshotLocalState()
        val prepared = WebDAVSyncMerger.prepareUploadPayload(
            localState = snapshot,
            scope = scope,
            mode = BackupSyncMode.INCREMENTAL_LOCAL_WINS
        )
        backupJson.encodeToString(prepared.payload)
    }

    suspend fun mergeCloudBackupJson(rawJson: String): String = withContext(Dispatchers.IO) {
        val payload = backupJson.decodeFromString(NovelReaderBackupPayload.serializer(), rawJson)
        val local = snapshotLocalState()
        val merged = WebDAVSyncMerger.mergeRestore(localState = local, remote = payload)
        persistMergedState(merged.state)
        "云空间恢复合并完成：书籍 ${merged.state.books.size} 本，书源 ${merged.state.bookSources.size} 个，笔记 ${merged.state.notes.size} 条"
    }

    fun launchBackgroundCloudUpload(
        coordinator: BackgroundBackupCoordinator,
        cloudService: GuanyeCloudSpaceService,
        inviteCode: String,
        knownRemoteStatus: GuanyeCloudSyncStatus? = null,
        onCompleted: (Result<String>) -> Unit = {}
    ): Boolean = coordinator.launchBackup(
        channel = BackgroundBackupChannel.CLOUD_SPACE,
        actionLabel = "观页云空间增量上传",
        initialDetail = "正在打包本地阅读快照…"
    ) { reportProgress ->
        runCatching {
            reportProgress(0.25, "正在构建 Schema v4 增量快照…")
            val payloadJson = buildCloudBackupJson()
            reportProgress(0.60, "正在上传至观页云空间…")
            val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "观页 Android" }
            val res = cloudService.uploadSnapshotJson(
                snapshotJson = payloadJson,
                deviceName = deviceName,
                inviteCode = inviteCode.trim().takeIf { it.isNotEmpty() },
                knownRemoteStatus = knownRemoteStatus
            )
            reportProgress(1.0, res.message)
            res.message
        }.also(onCompleted).getOrThrow()
    }

    fun launchBackgroundCloudDownloadMerge(
        coordinator: BackgroundBackupCoordinator,
        cloudService: GuanyeCloudSpaceService,
        onCompleted: (Result<String>) -> Unit = {}
    ): Boolean = coordinator.launchBackup(
        channel = BackgroundBackupChannel.CLOUD_SPACE,
        actionLabel = "观页云空间恢复合并",
        initialDetail = "正在拉取云端最新快照…"
    ) { reportProgress ->
        runCatching {
            reportProgress(0.35, "正在下载云空间备份 JSON…")
            val raw = cloudService.downloadSnapshotJson()
            reportProgress(0.75, "正在与本机按时间戳智能合并…")
            val summary = mergeCloudBackupJson(raw)
            reportProgress(1.0, summary)
            summary
        }.also(onCompleted).getOrThrow()
    }

    private fun toCoreScope(uiState: WebDAVSettingsUiState): WebDAVBackupScope = WebDAVBackupScope(
        booksAndProgress = uiState.scope.includeBooks,
        sourcesAndRules = uiState.scope.includeSources || uiState.scope.includeRules,
        notesAndStudy = uiState.scope.includeBooks,
        themes = uiState.scope.includeThemes,
        localBooks = uiState.scope.includeLocalBooks
    )

    companion object {
        private const val PREFS_NAME = "guanye_sync_prefs"
        private const val KEY_WEBDAV_URL = "webdav_url"
        private const val KEY_WEBDAV_USER = "webdav_user"
        private const val KEY_CUSTOM_API_URL = "custom_api_url"
    }
}
