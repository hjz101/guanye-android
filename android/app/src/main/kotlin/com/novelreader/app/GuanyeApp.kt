package com.novelreader.app

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookSourceEntity
import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.model.ChapterMeta
import com.novelreader.app.core.model.GuanyeDatabase
import com.novelreader.app.core.providers.AiEndpointConfig
import com.novelreader.app.core.providers.AiReadingCompanionService
import com.novelreader.app.core.providers.AndroidBackstageWebViewFetcher
import com.novelreader.app.core.providers.AppDiagnosticLogStore
import com.novelreader.app.core.providers.AudioExcerptClipStore
import com.novelreader.app.core.providers.BilingualDiskCache
import com.novelreader.app.core.providers.BilingualTranslatorConfig
import com.novelreader.app.core.providers.BooklistPlazaService
import com.novelreader.app.core.providers.BookContentProvider
import com.novelreader.app.core.providers.BookDescriptor
import com.novelreader.app.core.providers.BookSourceAiDiagnosticService
import com.novelreader.app.core.providers.BookshelfUpdateRadarService
import com.novelreader.app.core.providers.CustomAPIConfig
import com.novelreader.app.core.providers.CustomAPIProvider
import com.novelreader.app.core.providers.DiagnosticLogCategory
import com.novelreader.app.core.providers.GuanyeCloudSpaceService
import com.novelreader.app.core.providers.LegadoBookSource
import com.novelreader.app.core.providers.LegadoCookieJar
import com.novelreader.app.core.providers.LegadoExecutionPool
import com.novelreader.app.core.providers.LegadoJsSandbox
import com.novelreader.app.core.providers.LegadoNetworkClient
import com.novelreader.app.core.providers.LegadoProvider
import com.novelreader.app.core.providers.MangaOfflineCacheManager
import com.novelreader.app.core.providers.OfflineDownloadManager
import com.novelreader.app.core.providers.OpenAiCompatibleTranslator
import com.novelreader.app.core.providers.QingYueTtsRuntimeBridge
import com.novelreader.app.core.providers.SilentFailoverTracker
import com.novelreader.app.core.providers.SourceCircuitBreakerStore
import com.novelreader.app.core.providers.SpoilerFreeRecallService
import com.novelreader.app.core.providers.WiFiTransferServer
import com.novelreader.app.core.reader.tts.SleepTimerMode
import com.novelreader.app.core.reader.tts.TtsPlaybackController
import com.novelreader.app.core.sync.AndroidKeystoreCredentialStore
import com.novelreader.app.core.sync.BackgroundBackupCoordinator
import com.novelreader.app.core.sync.CredentialStore
import com.novelreader.app.core.sync.ReadingWidgetSnapshotStore
import com.novelreader.app.core.sync.WebDAVBackgroundSyncWorker
import com.novelreader.app.core.theme.AppAppearanceMode
import com.novelreader.app.core.theme.CustomFontRegistry
import com.novelreader.app.core.theme.ExternalThemeImportAdapter
import com.novelreader.app.core.theme.EyeCareSettingsConfig
import com.novelreader.app.core.theme.SceneAutomationConfig
import com.novelreader.app.core.theme.SolarTimeCalculator
import com.novelreader.app.core.theme.ThemeAssetStore
import com.novelreader.app.core.theme.ThemeLiveBridgeCoordinator
import com.novelreader.app.core.theme.ThemeLiveBridgeStore
import com.novelreader.app.core.theme.ThemePack
import com.novelreader.app.core.theme.ThemePackJson
import com.novelreader.app.core.theme.ThemeStoreClient
import com.novelreader.app.feature.bookshelf.WiFiReceivedFileUi
import com.novelreader.app.feature.bookshelf.WiFiTransferStateHolder
import com.novelreader.app.feature.settings.AiCompanionSettingsStateHolder
import com.novelreader.app.feature.settings.CustomApiAndOpdsStateHolder
import com.novelreader.app.feature.settings.PrivacyLockStateHolder
import com.novelreader.app.feature.settings.PrivacyLockUiState
import com.novelreader.app.feature.settings.ThemeStudioStateHolder
import com.novelreader.app.feature.settings.TranslationAndOcrStateHolder
import com.novelreader.app.feature.settings.TtsSettingsStateHolder
import com.novelreader.app.feature.settings.WebDAVSettingsStateHolder
import com.novelreader.app.system.AndroidAmbientSoundEngine
import com.novelreader.app.system.AndroidTtsSpeechDriver
import com.novelreader.app.system.AppLockController
import com.novelreader.app.system.GuanyeLiveNotificationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import java.io.File
import java.time.ZonedDateTime
import java.util.UUID

class GuanyeApp : Application() {

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _databaseStartupError = MutableStateFlow<String?>(null)
    val databaseStartupError: StateFlow<String?> = _databaseStartupError.asStateFlow()

    private val _databaseEpoch = MutableStateFlow(0)
    val databaseEpoch: StateFlow<Int> = _databaseEpoch.asStateFlow()

    lateinit var database: GuanyeDatabase
        private set

    lateinit var themeAssetStore: ThemeAssetStore
        private set

    lateinit var customFontRegistry: CustomFontRegistry
        private set

    lateinit var liveBridgeCoordinator: ThemeLiveBridgeCoordinator
        private set

    lateinit var themeStudioStateHolder: ThemeStudioStateHolder
        private set

    lateinit var localBookImporter: LocalBookImporter
        private set

    lateinit var credentialStore: CredentialStore
        private set

    lateinit var legadoCookieJar: LegadoCookieJar
        private set

    lateinit var legadoNetworkClient: LegadoNetworkClient
        private set

    lateinit var legadoJsSandbox: LegadoJsSandbox
        private set

    lateinit var legadoExecutionPool: LegadoExecutionPool
        private set

    lateinit var sourceCircuitBreaker: SourceCircuitBreakerStore
        private set

    lateinit var silentFailoverTracker: SilentFailoverTracker
        private set

    lateinit var updateRadarService: BookshelfUpdateRadarService
        private set

    lateinit var offlineDownloadManager: OfflineDownloadManager
        private set

    lateinit var wifiTransferStateHolder: WiFiTransferStateHolder
        private set

    lateinit var wifiTransferServer: WiFiTransferServer
        private set

    lateinit var syncCoordinator: AppSyncCoordinator
        private set

    lateinit var webdavSettingsStateHolder: WebDAVSettingsStateHolder
        private set

    lateinit var customApiAndOpdsStateHolder: CustomApiAndOpdsStateHolder
        private set

    lateinit var ttsSpeechDriver: AndroidTtsSpeechDriver
        private set

    lateinit var ambientSoundEngine: AndroidAmbientSoundEngine
        private set

    lateinit var ttsPlaybackController: TtsPlaybackController
        private set

    lateinit var ttsSettingsStateHolder: TtsSettingsStateHolder
        private set

    lateinit var translationOcrStateHolder: TranslationAndOcrStateHolder
        private set

    lateinit var bilingualDiskCache: BilingualDiskCache
        private set

    lateinit var mangaOfflineCacheManager: MangaOfflineCacheManager
        private set

    lateinit var diagnosticLogStore: AppDiagnosticLogStore
        private set

    lateinit var aiCompanionService: AiReadingCompanionService
        private set

    lateinit var spoilerFreeRecallService: SpoilerFreeRecallService
        private set

    lateinit var sourceAiDiagnosticService: BookSourceAiDiagnosticService
        private set

    lateinit var aiCompanionSettingsStateHolder: AiCompanionSettingsStateHolder
        private set

    lateinit var appLockController: AppLockController
        private set

    lateinit var privacyLockStateHolder: PrivacyLockStateHolder
        private set

    lateinit var widgetSnapshotStore: ReadingWidgetSnapshotStore
        private set

    lateinit var liveNotificationManager: GuanyeLiveNotificationManager
        private set

    lateinit var themeStoreClient: ThemeStoreClient
        private set

    lateinit var cloudSpaceService: GuanyeCloudSpaceService
        private set

    lateinit var booklistPlazaService: BooklistPlazaService
        private set

    lateinit var backgroundBackupCoordinator: BackgroundBackupCoordinator
        private set

    lateinit var audioExcerptClipStore: AudioExcerptClipStore
        private set

    lateinit var qingYueTtsRuntimeBridge: QingYueTtsRuntimeBridge
        private set

    private lateinit var uxPrefs: SharedPreferences

    private val _eyeCareConfig = MutableStateFlow(EyeCareSettingsConfig.DEFAULT)
    val eyeCareConfig: StateFlow<EyeCareSettingsConfig> = _eyeCareConfig.asStateFlow()

    private val _sceneAutomationConfig = MutableStateFlow(SceneAutomationConfig.DEFAULT)
    val sceneAutomationConfig: StateFlow<SceneAutomationConfig> = _sceneAutomationConfig.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        uxPrefs = getSharedPreferences("guanye_ux_prefs", Context.MODE_PRIVATE)
        loadPersistedUxConfigs()
        diagnosticLogStore = AppDiagnosticLogStore(maxEntries = 500)
        openDatabaseSafely()
        diagnosticLogStore.info(DiagnosticLogCategory.SYSTEM, "观页应用初始化完成（v0.3.22 · Zero-GMS）")

        themeAssetStore = ThemeAssetStore(File(filesDir, "ThemeAssets"))
        customFontRegistry = CustomFontRegistry(File(filesDir, "Fonts"))
        themeStoreClient = ThemeStoreClient()
        cloudSpaceService = GuanyeCloudSpaceService(themeStoreClient = themeStoreClient)
        booklistPlazaService = BooklistPlazaService(themeStoreClient = themeStoreClient)
        backgroundBackupCoordinator = BackgroundBackupCoordinator(appScope = appScope)

        val bridgeStore = AppThemeLiveBridgeStore(assetStore = themeAssetStore)
        liveBridgeCoordinator = ThemeLiveBridgeCoordinator(bridgeStore)
        themeStudioStateHolder = ThemeStudioStateHolder(
            initialPacks = ThemePack.builtInPacks,
            initialFonts = customFontRegistry.listFonts(),
            liveBridgeCoordinator = liveBridgeCoordinator
        )
        bridgeStore.bind(themeStudioStateHolder)

        localBookImporter = LocalBookImporter(
            database = database,
            booksRootDir = File(filesDir, "Books"),
            themeAssetStore = themeAssetStore,
            customFontRegistry = customFontRegistry
        )

        credentialStore = AndroidKeystoreCredentialStore(applicationContext)
        legadoCookieJar = LegadoCookieJar()
        qingYueTtsRuntimeBridge = QingYueTtsRuntimeBridge(cookieJar = legadoCookieJar)
        audioExcerptClipStore = AudioExcerptClipStore(File(filesDir, "AudioExcerpts"))
        legadoNetworkClient = LegadoNetworkClient(
            cookieJar = legadoCookieJar,
            webViewFetcher = AndroidBackstageWebViewFetcher(applicationContext)
        )
        legadoJsSandbox = LegadoJsSandbox()
        legadoExecutionPool = LegadoExecutionPool()
        sourceCircuitBreaker = SourceCircuitBreakerStore()
        silentFailoverTracker = SilentFailoverTracker()
        updateRadarService = BookshelfUpdateRadarService(pool = legadoExecutionPool)

        offlineDownloadManager = OfflineDownloadManager(maxConcurrent = 3).apply {
            configureRunner { task ->
                val book = database.bookDao().getById(task.bookId)
                    ?: throw IllegalStateException("书籍不存在：${task.bookTitle}")
                val provider = resolveProviderForBook(book)
                    ?: throw IllegalStateException("未找到可用书源：${book.sourceIdentifier}")
                val descriptor = book.toDescriptor()
                val chapterEntity = database.chapterDao().getChapterByIndex(book.id, task.chapterIndex)
                val meta = chapterEntity?.toMeta()
                    ?: ChapterMeta(index = task.chapterIndex, title = task.title, url = task.chapterUrl)
                val content = provider.fetchContent(descriptor, meta)
                if (chapterEntity != null) {
                    database.chapterDao().updateCachedContent(chapterEntity.id, content)
                }
                content.toByteArray(Charsets.UTF_8).size.toLong()
            }
        }

        wifiTransferStateHolder = WiFiTransferStateHolder()
        wifiTransferServer = WiFiTransferServer { uploaded ->
            val lower = uploaded.fileName.lowercase()
            runCatching {
                val summary = when {
                    lower.endsWith(".qtheme") || lower.endsWith(".red") || lower.endsWith(".qitheme") ||
                        lower.endsWith(".qipreset") || lower.endsWith(".styles") -> {
                        val imported = ExternalThemeImportAdapter.importAnySupportedFile(
                            file = uploaded.tempFile,
                            assetStore = themeAssetStore,
                            fontRegistry = customFontRegistry
                        )
                        themeStudioStateHolder.addImportedPack(imported.pack, activate = true)
                        "已导入主题：${imported.pack.name}"
                    }
                    lower.endsWith(".ttf") || lower.endsWith(".otf") || lower.endsWith(".ttc") -> {
                        val font = customFontRegistry.importFont(uploaded.tempFile)
                        themeStudioStateHolder.addImportedFont(font)
                        "已导入字体：${font.displayName}"
                    }
                    else -> {
                        val book = runBlocking {
                            localBookImporter.importBookFromFile(uploaded.tempFile, uploaded.fileName)
                        }
                        "已导入书架：《${book.title}》"
                    }
                }
                wifiTransferStateHolder.recordReceivedFile(
                    WiFiReceivedFileUi(
                        id = UUID.randomUUID().toString(),
                        fileName = uploaded.fileName,
                        byteCount = uploaded.byteCount,
                        statusText = summary
                    )
                )
                diagnosticLogStore.info(DiagnosticLogCategory.PROVIDER, "Wi-Fi 传书接收：${uploaded.fileName}")
                summary
            }.also {
                uploaded.tempFile.delete()
            }
        }

        syncCoordinator = AppSyncCoordinator(
            context = applicationContext,
            database = database,
            credentialStore = credentialStore,
            themeStudioStateHolder = themeStudioStateHolder,
            eyeCareProvider = { _eyeCareConfig.value },
            onRestoreEyeCare = { updateEyeCareConfig(it) }
        )
        WebDAVBackgroundSyncWorker.registeredHost = syncCoordinator

        webdavSettingsStateHolder = WebDAVSettingsStateHolder(
            initialState = syncCoordinator.initialWebDavUiState()
        )
        customApiAndOpdsStateHolder = CustomApiAndOpdsStateHolder().apply {
            updateCustomApiBaseUrl(syncCoordinator.savedCustomApiBaseUrl())
            updateCustomApiToken(syncCoordinator.savedCustomApiToken())
        }

        ttsSpeechDriver = AndroidTtsSpeechDriver(
            context = applicationContext,
            scope = appScope,
            qingYueBridge = qingYueTtsRuntimeBridge
        )
        ambientSoundEngine = AndroidAmbientSoundEngine()
        ttsPlaybackController = TtsPlaybackController(
            driver = ttsSpeechDriver,
            onRequestNextChapter = { loadNextChapterForTts() }
        )
        appScope.launch {
            ttsPlaybackController.state
                .map { it.ambientMixer }
                .distinctUntilChanged()
                .collect { mixerState -> ambientSoundEngine.update(mixerState) }
        }
        appScope.launch {
            var tickerJob: Job? = null
            ttsPlaybackController.state
                .map { it.sleepTimer.mode is SleepTimerMode.Countdown }
                .distinctUntilChanged()
                .collect { countdownActive ->
                    tickerJob?.cancel()
                    tickerJob = if (countdownActive) {
                        appScope.launch(Dispatchers.Default) {
                            while (isActive && ttsPlaybackController.state.value.sleepTimer.mode is SleepTimerMode.Countdown) {
                                delay(1_000L)
                                ttsPlaybackController.tickSleepTimerSeconds(1)
                            }
                        }
                    } else {
                        null
                    }
                }
        }
        ttsSettingsStateHolder = TtsSettingsStateHolder()
        translationOcrStateHolder = TranslationAndOcrStateHolder()
        bilingualDiskCache = BilingualDiskCache(File(cacheDir, "BilingualCache"))
        mangaOfflineCacheManager = MangaOfflineCacheManager(File(cacheDir, "MangaCache"))

        aiCompanionService = AiReadingCompanionService()
        spoilerFreeRecallService = SpoilerFreeRecallService(aiCompanionService)
        sourceAiDiagnosticService = BookSourceAiDiagnosticService(aiCompanionService)
        aiCompanionSettingsStateHolder = AiCompanionSettingsStateHolder()

        appLockController = AppLockController(
            context = applicationContext,
            onPrivacyLockStateChanged = { locked ->
                updateRadarService.setPrivacyLocked(locked)
                offlineDownloadManager.setPrivacyLocked(locked)
                diagnosticLogStore.info(
                    DiagnosticLogCategory.SYSTEM,
                    if (locked) "隐私锁已触发：已中断后台追更与缓存" else "隐私锁已解锁"
                )
            }
        )
        val initialLock = appLockController.state.value
        privacyLockStateHolder = PrivacyLockStateHolder(
            initialState = PrivacyLockUiState(
                biometricLockEnabled = initialLock.biometricEnabled,
                autoLockGraceSeconds = initialLock.autoLockGraceSeconds,
                flagSecureScreenshotShield = initialLock.flagSecureEnabled,
                abortRadarOnLock = true
            )
        )

        widgetSnapshotStore = ReadingWidgetSnapshotStore.forContext(applicationContext)
        liveNotificationManager = GuanyeLiveNotificationManager(applicationContext)
        applySceneAutomationIfNeeded()
    }

    private fun loadPersistedUxConfigs() {
        uxPrefs.getString("eye_care_json", null)?.let { raw ->
            runCatching { ThemePackJson.decodeFromString(EyeCareSettingsConfig.serializer(), raw) }
                .getOrNull()
                ?.let { _eyeCareConfig.value = it.normalized() }
        }
        uxPrefs.getString("scene_auto_json", null)?.let { raw ->
            runCatching { ThemePackJson.decodeFromString(SceneAutomationConfig.serializer(), raw) }
                .getOrNull()
                ?.let { _sceneAutomationConfig.value = it.normalized() }
        }
    }

    fun updateEyeCareConfig(config: EyeCareSettingsConfig) {
        val normalized = config.normalized()
        _eyeCareConfig.value = normalized
        uxPrefs.edit()
            .putString("eye_care_json", ThemePackJson.encodeToString(normalized))
            .apply()
    }

    fun updateSceneAutomationConfig(config: SceneAutomationConfig) {
        val normalized = config.normalized()
        _sceneAutomationConfig.value = normalized
        uxPrefs.edit()
            .putString("scene_auto_json", ThemePackJson.encodeToString(normalized))
            .apply()
        applySceneAutomationIfNeeded()
    }

    fun applySceneAutomationIfNeeded() {
        val cfg = _sceneAutomationConfig.value
        if (!cfg.isEnabled) return
        val now = ZonedDateTime.now()
        val nowMinute = now.hour * 60 + now.minute
        val isNightSolar = SolarTimeCalculator.isNight(dateTime = now)
        val targetPackId = cfg.resolveTargetPackId(nowMinute = nowMinute, isNightSolar = isNightSolar)
        if (!targetPackId.isNullOrBlank()) {
            themeStudioStateHolder.selectPack(targetPackId)
        }
    }

    fun currentAiEndpointConfig(): AiEndpointConfig {
        val state = aiCompanionSettingsStateHolder.uiState.value
        return AiEndpointConfig(
            endpointUrl = state.endpointUrl.trim(),
            apiKey = state.apiKey.trim(),
            model = state.modelName.trim().ifBlank { "gpt-4o-mini" },
            temperature = state.temperature.toDouble(),
            spoilerFreeGuardEnabled = state.spoilerFreeGuardEnabled
        )
    }

    fun decodeLegadoSource(entity: BookSourceEntity): LegadoBookSource? =
        runCatching { LegadoBookSource.decodeSources(entity.rawJSON).firstOrNull() }.getOrNull()

    fun createLegadoProvider(source: LegadoBookSource): LegadoProvider = LegadoProvider(
        source = source,
        networkClient = legadoNetworkClient,
        jsSandbox = legadoJsSandbox,
        executionPool = legadoExecutionPool
    )

    fun createCustomApiProvider(): CustomAPIProvider? {
        val state = customApiAndOpdsStateHolder.uiState.value
        val base = state.customApiBaseUrl.trim()
        if (base.isEmpty()) return null
        return CustomAPIProvider(
            config = CustomAPIConfig(baseUrl = base, bearerToken = state.customApiBearerToken.trim())
        )
    }

    fun createBilingualTranslator(): OpenAiCompatibleTranslator? {
        val cfg = translationOcrStateHolder.uiState.value
        if (!cfg.isTranslationConfigured) return null
        return OpenAiCompatibleTranslator(
            config = BilingualTranslatorConfig(
                endpointUrl = cfg.apiEndpoint.trim(),
                apiKey = cfg.apiKey.trim(),
                model = cfg.modelName.trim().ifBlank { "gpt-4o-mini" }
            ),
            diskCache = bilingualDiskCache
        )
    }

    suspend fun resolveProviderForBook(book: BookEntity): BookContentProvider? {
        if (book.sourceType == BookSourceType.CUSTOM_API) {
            return createCustomApiProvider()
        }
        if (book.sourceType.isLegadoBacked) {
            val entity = database.bookSourceDao().getByUrl(book.sourceIdentifier) ?: return null
            val decoded = decodeLegadoSource(entity) ?: return null
            return createLegadoProvider(decoded)
        }
        return null
    }

    fun rawDatabaseFile(): File = getDatabasePath(GuanyeDatabase.DATABASE_NAME)

    private fun buildRoomDatabase(): GuanyeDatabase =
        Room.databaseBuilder(
            applicationContext,
            GuanyeDatabase::class.java,
            GuanyeDatabase.DATABASE_NAME
        )
            .addMigrations(*GuanyeDatabase.ALL_MIGRATIONS)
            .build()

    private fun openDatabaseSafely(): Boolean {
        return runCatching {
            val db = buildRoomDatabase()
            db.openHelper.writableDatabase
            database = db
            _databaseStartupError.value = null
            true
        }.getOrElse { err ->
            if (!::database.isInitialized) {
                database = buildRoomDatabase()
            }
            val msg = err.message ?: err.javaClass.simpleName
            _databaseStartupError.value = "数据库打开或迁移失败：$msg"
            diagnosticLogStore.error(DiagnosticLogCategory.SYSTEM, "数据库启动异常：$msg")
            false
        }
    }

    fun retryOpenDatabase(): Boolean {
        runCatching { if (::database.isInitialized) database.close() }
        val ok = openDatabaseSafely()
        if (ok) {
            rebindDatabaseDependents()
        }
        return ok
    }

    fun backupAndResetDatabase(): String {
        runCatching { if (::database.isInitialized) database.close() }
        val backupDir = File(filesDir, "DatabaseRescueBackups/rescue_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        val dbFile = rawDatabaseFile()
        listOf(dbFile, File("${dbFile.path}-wal"), File("${dbFile.path}-shm")).forEach { f ->
            if (f.isFile) {
                runCatching { f.copyTo(File(backupDir, f.name), overwrite = true) }
            }
        }
        deleteDatabase(GuanyeDatabase.DATABASE_NAME)
        val ok = openDatabaseSafely()
        if (ok) {
            rebindDatabaseDependents()
        }
        return if (ok) {
            "旧库已备份至 ${backupDir.name} 并重建成功"
        } else {
            "重建失败：${_databaseStartupError.value.orEmpty()}"
        }
    }

    private fun rebindDatabaseDependents() {
        localBookImporter = LocalBookImporter(
            database = database,
            booksRootDir = File(filesDir, "Books"),
            themeAssetStore = themeAssetStore,
            customFontRegistry = customFontRegistry
        )
        syncCoordinator = AppSyncCoordinator(
            context = applicationContext,
            database = database,
            credentialStore = credentialStore,
            themeStudioStateHolder = themeStudioStateHolder,
            eyeCareProvider = { _eyeCareConfig.value },
            onRestoreEyeCare = { updateEyeCareConfig(it) }
        )
        WebDAVBackgroundSyncWorker.registeredHost = syncCoordinator
        _databaseEpoch.value += 1
    }

    private fun loadNextChapterForTts() {
        val current = ttsPlaybackController.state.value
        if (current.bookId.isBlank()) return
        val nextIndex = current.chapterIndex + 1
        appScope.launch(Dispatchers.IO) {
            val book = database.bookDao().getById(current.bookId) ?: return@launch
            val nextChapter = database.chapterDao().getChapterByIndex(book.id, nextIndex) ?: return@launch
            val content = when {
                !nextChapter.cachedContent.isNullOrEmpty() -> nextChapter.cachedContent!!
                book.sourceType == BookSourceType.LOCAL_TXT || book.sourceType == BookSourceType.LOCAL_EPUB -> {
                    localBookImporter.loadReaderChapters(book).firstOrNull { it.index == nextIndex }?.content.orEmpty()
                }
                else -> {
                    runCatching {
                        resolveProviderForBook(book)?.fetchContent(book.toDescriptor(), nextChapter.toMeta()).orEmpty()
                    }.getOrDefault("")
                }
            }
            if (content.isNotBlank()) {
                database.bookDao().updateReadingPosition(book.id, nextIndex, 0, System.currentTimeMillis())
                ttsPlaybackController.loadChapter(
                    bookId = book.id,
                    bookTitle = book.title,
                    chapterIndex = nextIndex,
                    chapterTitle = nextChapter.title,
                    chapterContent = content,
                    startParagraphIndex = 0,
                    autoPlay = true
                )
            }
        }
    }

    override fun onTerminate() {
        backgroundBackupCoordinator.cancelActive()
        appScope.cancel()
        liveBridgeCoordinator.stop()
        wifiTransferServer.stop()
        updateRadarService.cancel()
        ttsPlaybackController.stop()
        ttsSpeechDriver.release()
        ambientSoundEngine.stop()
        super.onTerminate()
    }
}

internal fun BookEntity.toDescriptor(): BookDescriptor = BookDescriptor(
    id = id,
    title = title,
    sourceType = sourceType,
    sourceIdentifier = sourceIdentifier,
    bookUrl = bookURL,
    tocUrl = tocURL
)

/**
 * Bridges [ThemeLiveBridgeCoordinator] HTTP live-authoring mutations directly into
 * [ThemeStudioStateHolder] so `guanye-theme-mcp` edits render in real time on device.
 */
private class AppThemeLiveBridgeStore(
    override val assetStore: ThemeAssetStore
) : ThemeLiveBridgeStore {

    override val appVersion: String = "0.3.22"

    @Volatile
    private var holder: ThemeStudioStateHolder? = null

    fun bind(stateHolder: ThemeStudioStateHolder) {
        holder = stateHolder
    }

    override var appearanceMode: AppAppearanceMode
        get() = holder?.uiState?.value?.appearanceMode ?: AppAppearanceMode.SYSTEM
        set(value) {
            holder?.selectAppearanceMode(value)
        }

    override val activePack: ThemePack
        get() = holder?.uiState?.value?.activePack ?: ThemePack.builtInPacks.first()

    override val allPacks: List<ThemePack>
        get() = holder?.uiState?.value?.allPacks ?: ThemePack.builtInPacks

    override val customPacks: List<ThemePack>
        get() = holder?.uiState?.value?.customPacks ?: emptyList()

    override fun duplicatePack(source: ThemePack, name: String, activateGlobal: Boolean): ThemePack {
        val copy = source.copy(
            id = "live-${UUID.randomUUID().toString().take(8)}",
            name = name,
            isBuiltIn = false
        )
        holder?.addImportedPack(copy, activate = activateGlobal)
        return copy
    }

    override fun updatePack(pack: ThemePack, pruneOrphans: Boolean): Boolean {
        val stateHolder = holder ?: return false
        stateHolder.addImportedPack(pack, activate = true)
        if (pruneOrphans) {
            val referenced = stateHolder.uiState.value.allPacks
                .flatMapTo(mutableSetOf()) { it.referencedAssetFilenames }
            assetStore.pruneOrphans(referenced)
        }
        return true
    }

    override fun selectPack(packId: String) {
        holder?.selectPack(packId)
    }
}
