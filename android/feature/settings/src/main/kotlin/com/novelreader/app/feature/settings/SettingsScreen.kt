package com.novelreader.app.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Tablet
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.BookSourceEntity
import com.novelreader.app.core.model.HighlightRuleEntity
import com.novelreader.app.core.model.ReplaceRuleEntity
import com.novelreader.app.core.theme.AppAppearanceMode
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.EyeCareSettingsConfig
import com.novelreader.app.core.theme.ImportedFont
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.theme.SceneAutomationConfig
import com.novelreader.app.core.theme.ThemePack
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import com.novelreader.app.core.uiglass.PorcelainBentoCard
import com.novelreader.app.core.uiglass.SettingsBentoGlaze
import com.novelreader.app.core.uiglass.liquidGlassSurface
import com.novelreader.app.core.uiglass.rememberDockScrollCollapseConnection

/**
 * Convenience entrypoint backed by an internal [ThemeStudioStateHolder].
 */
@Composable
fun SettingsScreen(
    onThemeStateChanged: (ThemeStudioUiState) -> Unit = {},
    onImportThemeFile: () -> Unit = {},
    onImportFontFile: () -> Unit = {},
    onOpenSection: (String) -> Unit = {},
    todayReadingMinutes: Int = 0,
    streakDays: Int = 0,
    last7DayMinutes: List<Int> = emptyList(),
    onOpenJournal: () -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    val holder = remember { ThemeStudioStateHolder() }
    val state by holder.uiState.collectAsState()

    SettingsScreen(
        themeState = state,
        onSelectThemePack = { id ->
            holder.selectPack(id)
            onThemeStateChanged(holder.uiState.value)
        },
        onSelectAppearanceMode = { mode ->
            holder.selectAppearanceMode(mode)
            onThemeStateChanged(holder.uiState.value)
        },
        onImportThemeFile = onImportThemeFile,
        onToggleLiveBridge = {
            holder.toggleLiveBridge()
            onThemeStateChanged(holder.uiState.value)
        },
        onImportFontFile = onImportFontFile,
        onDeleteFont = { id ->
            holder.removeImportedFont(id)
            onThemeStateChanged(holder.uiState.value)
        },
        onUpdateThemePack = { updated ->
            holder.updatePack(updated)
            onThemeStateChanged(holder.uiState.value)
        },
        onOpenSection = onOpenSection,
        todayReadingMinutes = todayReadingMinutes,
        streakDays = streakDays,
        last7DayMinutes = last7DayMinutes,
        onOpenJournal = onOpenJournal,
        dockVisibility = dockVisibility,
        modifier = modifier
    )
}

/**
 * 1:1 iOS Settings Dashboard (`SettingsView.swift`):
 * - Top row: `设置` large title + top-right Sun/Moon Liquid Glass Orb (tap toggles Light/Dark;
 *   long-press opens DropdownMenu for 跟随系统 / 浅色 / 深色)
 * - Journal Bento Strip Card with 7-day mini bar chart -> jumps to Journal
 * - Unified Appearance & Theme Hero Card -> opens `ThemeStudioScreen`
 * - 5 clean InsetGrouped sections in exact iOS order + `BackHandler` for all sub-routes
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    themeState: ThemeStudioUiState,
    onSelectThemePack: (String) -> Unit,
    onSelectAppearanceMode: (AppAppearanceMode) -> Unit,
    onImportThemeFile: () -> Unit = {},
    onToggleLiveBridge: () -> Unit = {},
    onImportFontFile: () -> Unit = {},
    onDeleteFont: (String) -> Unit = {},
    onOpenSection: (String) -> Unit = {},
    todayReadingMinutes: Int = 0,
    streakDays: Int = 0,
    last7DayMinutes: List<Int> = emptyList(),
    onOpenJournal: () -> Unit = {},
    bookSources: List<BookSourceEntity> = emptyList(),
    sourceHealthByUrl: Map<String, BookSourceHealthStatus> = emptyMap(),
    onToggleSourceEnabled: (BookSourceEntity) -> Unit = {},
    onDeleteSource: (BookSourceEntity) -> Unit = {},
    onImportJsonSources: (List<BookSourceEntity>) -> Unit = {},
    onImportSourceFile: () -> Unit = {},
    onImportSourceUrl: (String) -> Unit = {},
    onExportSourcesJson: (String) -> Unit = {},
    onRunSourceDebug: (source: BookSourceEntity, keyword: String, onStep: (RuleDebugStepUi) -> Unit, onDone: (String?) -> Unit) -> Unit = { _, _, _, onDone ->
        onDone("请绑定 LegadoProvider.debugSource 执行实时规则调试")
    },
    onRunAiSourceDiagnostic: ((source: BookSourceEntity, steps: List<RuleDebugStepUi>, onResult: (AiSourceDiagnosticUiReport) -> Unit) -> Unit)? = null,
    webdavStateHolder: WebDAVSettingsStateHolder = remember { WebDAVSettingsStateHolder() },
    onSaveWebDavCredentials: (url: String, username: String, password: String) -> Unit = { _, _, _ -> },
    onManualWebDavBackup: (WebDAVSettingsUiState) -> Unit = {},
    onManualWebDavRestore: (WebDAVSettingsUiState) -> Unit = {},
    onApplyConflictResolution: (conflictId: String, choice: SyncConflictResolutionChoice) -> Unit = { _, _ -> },
    onExportEncryptedSnapshot: (password: String) -> Unit = {},
    onImportEncryptedSnapshot: (password: String) -> Unit = {},
    customApiAndOpdsStateHolder: CustomApiAndOpdsStateHolder = remember { CustomApiAndOpdsStateHolder() },
    onSaveCustomApi: (baseUrl: String, bearerToken: String) -> Unit = { _, _ -> },
    onTestCustomApi: (baseUrl: String, bearerToken: String) -> Unit = { _, _ -> },
    ttsStateHolder: TtsSettingsStateHolder = remember { TtsSettingsStateHolder() },
    onTtsConfigChanged: (TtsSettingsUiState) -> Unit = {},
    replaceRules: List<ReplaceRuleEntity> = emptyList(),
    highlightRules: List<HighlightRuleEntity> = emptyList(),
    onSaveReplaceRule: (ReplaceRuleEntity) -> Unit = {},
    onDeleteReplaceRule: (ReplaceRuleEntity) -> Unit = {},
    onSaveHighlightRule: (HighlightRuleEntity) -> Unit = {},
    onDeleteHighlightRule: (HighlightRuleEntity) -> Unit = {},
    onImportReplaceRules: (List<ReplaceRuleEntity>) -> Unit = {},
    onExportReplaceRulesJson: (String) -> Unit = {},
    translationOcrStateHolder: TranslationAndOcrStateHolder = remember { TranslationAndOcrStateHolder() },
    onSaveTranslationOcrConfig: (TranslationAndOcrUiState) -> Unit = {},
    aiCompanionStateHolder: AiCompanionSettingsStateHolder = remember { AiCompanionSettingsStateHolder() },
    onSaveAiCompanionConfig: (AiCompanionSettingsUiState) -> Unit = {},
    onTestAiCompanionConnection: (AiCompanionSettingsUiState) -> Unit = {},
    privacyLockStateHolder: PrivacyLockStateHolder = remember { PrivacyLockStateHolder() },
    onPrivacyLockConfigChanged: (PrivacyLockUiState) -> Unit = {},
    diagnosticLogs: List<DiagnosticLogEntryUi> = emptyList(),
    onClearDiagnosticLogs: () -> Unit = {},
    onExportDiagnosticReport: () -> Unit = {},
    themeStoreItems: List<ThemeStoreItemUi> = emptyList(),
    themeStoreInstalledVersions: Map<String, Int> = emptyMap(),
    hubUser: ThemeStoreHubUserUi? = null,
    isThemeStoreRefreshing: Boolean = false,
    themeStoreError: String? = null,
    onRefreshThemeStore: () -> Unit = {},
    onInstallThemeStoreItem: (ThemeStoreItemUi) -> Unit = {},
    onToggleThemeStoreLike: (ThemeStoreItemUi) -> Unit = {},
    onRequestHubOtp: (email: String) -> Unit = {},
    onVerifyHubOtp: (email: String, code: String) -> Unit = { _, _ -> },
    onPublishLocalThemePack: (packId: String, inviteCode: String) -> Unit = { _, _ -> },
    cloudSnapshot: CloudSnapshotSummaryUi = CloudSnapshotSummaryUi(),
    backgroundBackupBanner: BackgroundBackupBannerUi = BackgroundBackupBannerUi(),
    cloudStatusBanner: String? = null,
    cloudErrorMessage: String? = null,
    onCloudUploadIncremental: (inviteCode: String) -> Unit = {},
    onCloudDownloadMerge: () -> Unit = {},
    onCancelBackgroundBackup: () -> Unit = {},
    onDeleteCloudSnapshot: () -> Unit = {},
    onCopyCloudWorkspaceUrl: (String) -> Unit = {},
    onUpdateThemePack: (ThemePack) -> Unit = {},
    onImportWallpaper: () -> Unit = {},
    onExportThemePack: (ThemePack) -> Unit = {},
    eyeCareConfig: EyeCareSettingsConfig = EyeCareSettingsConfig.DEFAULT,
    onEyeCareConfigChanged: (EyeCareSettingsConfig) -> Unit = {},
    sceneAutomationConfig: SceneAutomationConfig = SceneAutomationConfig(),
    onSceneAutomationConfigChanged: (SceneAutomationConfig) -> Unit = {},
    onOpenWiFiTransfer: () -> Unit = { onOpenSection("wifiTransfer") },
    onOpenOfflineDownloads: () -> Unit = { onOpenSection("offlineDownloads") },
    onOpenDefaultTypography: () -> Unit = { onOpenSection("defaultTypography") },
    onOpenTabletLayout: () -> Unit = { onOpenSection("tabletLayout") },
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    var route by rememberSaveable { mutableStateOf(SettingsRoute.ROOT) }
    var parentRoute by rememberSaveable { mutableStateOf(SettingsRoute.ROOT) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var localEyeCare by remember(eyeCareConfig) { mutableStateOf(eyeCareConfig) }
    var localSceneAuto by remember(sceneAutomationConfig) { mutableStateOf(sceneAutomationConfig) }
    val privacyState by privacyLockStateHolder.uiState.collectAsState()

    fun navigateTo(target: SettingsRoute, from: SettingsRoute = SettingsRoute.ROOT) {
        parentRoute = from
        route = target
    }

    fun navigateBack() {
        route = when (route) {
            SettingsRoute.ROOT -> SettingsRoute.ROOT
            SettingsRoute.HUB_READING_LAYOUT,
            SettingsRoute.HUB_SOURCES,
            SettingsRoute.HUB_AUDIO_COMPANION,
            SettingsRoute.HUB_RULES_CLEANUP,
            SettingsRoute.HUB_CLOUD_STORAGE -> SettingsRoute.ROOT
            SettingsRoute.THEME_ONLINE_STORE ->
                if (parentRoute == SettingsRoute.THEME_STUDIO) SettingsRoute.THEME_STUDIO else SettingsRoute.ROOT
            else -> if (parentRoute != route) parentRoute else SettingsRoute.ROOT
        }
        if (route == SettingsRoute.ROOT) {
            parentRoute = SettingsRoute.ROOT
        }
    }

    BackHandler(enabled = route != SettingsRoute.ROOT || searchQuery.isNotEmpty()) {
        if (route != SettingsRoute.ROOT) {
            navigateBack()
        } else {
            searchQuery = ""
        }
    }

    val palette = LocalAppSkinPalette.current
    val enabledSourcesCount = remember(bookSources) { bookSources.count { it.enabled } }

    when (route) {
        SettingsRoute.HUB_READING_LAYOUT -> {
            HideMainDockEffect(active = true, dockVisibility = dockVisibility)
            SettingsLevel2BentoHubScreen(
                title = "阅读与排版",
                subtitle = "默认正文排版 · 护眼色温滤镜 · 昼夜场景自动换肤 · 大屏布局",
                glaze = SettingsBentoGlaze.PARCHMENT_AMBER,
                palette = palette,
                onBack = { navigateBack() },
                items = listOf(
                    BentoHubEntry(
                        icon = Icons.Rounded.TextFields,
                        title = "默认正文排版与字体",
                        subtitle = "自定义字体、中文精排与主题默认字号预设",
                        glaze = SettingsBentoGlaze.PARCHMENT_AMBER,
                        onClick = {
                            onOpenDefaultTypography()
                            navigateTo(SettingsRoute.THEME_STUDIO, from = SettingsRoute.HUB_READING_LAYOUT)
                        }
                    ),
                    BentoHubEntry(
                        icon = Icons.Rounded.RemoveRedEye,
                        title = "护眼色温滤镜",
                        subtitle = if (localEyeCare.isEnabled) "已开启 · 暖色温 ${(localEyeCare.warmthIntensity * 100).toInt()}%" else "未开启 · 柔光蓝光过滤与专注提醒",
                        glaze = SettingsBentoGlaze.PARCHMENT_AMBER,
                        onClick = { navigateTo(SettingsRoute.EYE_CARE, from = SettingsRoute.HUB_READING_LAYOUT) }
                    ),
                    BentoHubEntry(
                        icon = Icons.Rounded.WbSunny,
                        title = "昼夜场景自动换肤",
                        subtitle = if (localSceneAuto.isEnabled) "${localSceneAuto.mode.displayName} · 自动日夜主题切换" else "离线太阳历 / 定时自动换肤",
                        glaze = SettingsBentoGlaze.ROSE_ACCENT,
                        onClick = { navigateTo(SettingsRoute.SCENE_AUTOMATION, from = SettingsRoute.HUB_READING_LAYOUT) }
                    ),
                    BentoHubEntry(
                        icon = Icons.Rounded.Tablet,
                        title = "大屏与交互布局",
                        subtitle = "折叠屏 / 平板左侧液态导航栏与横屏双栏排版",
                        glaze = SettingsBentoGlaze.SKY_SLATE,
                        onClick = onOpenTabletLayout
                    )
                ),
                modifier = modifier
            )
            return
        }

        SettingsRoute.HUB_SOURCES -> {
            HideMainDockEffect(active = true, dockVisibility = dockVisibility)
            SettingsLevel2BentoHubScreen(
                title = "书源与书库",
                subtitle = "Legado 3.0 开源书源 · 私有书库 OPDS · 自有后端 API",
                glaze = SettingsBentoGlaze.CELADON_JADE,
                palette = palette,
                onBack = { navigateBack() },
                items = listOf(
                    BentoHubEntry(
                        icon = Icons.Rounded.Refresh,
                        title = "开源书源 3.0",
                        subtitle = if (bookSources.isEmpty()) "导入 Legado JSON、legado:// 与规则调试" else "$enabledSourcesCount / ${bookSources.size} 个启用",
                        glaze = SettingsBentoGlaze.CELADON_JADE,
                        onClick = { navigateTo(SettingsRoute.BOOK_SOURCES, from = SettingsRoute.HUB_SOURCES) }
                    ),
                    BentoHubEntry(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        title = "私有书库 OPDS",
                        subtitle = "连接 Calibre-Web、Komga、Kavita 私有书架",
                        glaze = SettingsBentoGlaze.CELADON_JADE,
                        onClick = { navigateTo(SettingsRoute.CUSTOM_API_OPDS, from = SettingsRoute.HUB_SOURCES) }
                    ),
                    BentoHubEntry(
                        icon = Icons.Rounded.Share,
                        title = "自有后端 API",
                        subtitle = "REST 端点 + Bearer Token 鉴权接口",
                        glaze = SettingsBentoGlaze.SKY_SLATE,
                        onClick = { navigateTo(SettingsRoute.CUSTOM_API_OPDS, from = SettingsRoute.HUB_SOURCES) }
                    )
                ),
                modifier = modifier
            )
            return
        }

        SettingsRoute.HUB_AUDIO_COMPANION -> {
            HideMainDockEffect(active = true, dockVisibility = dockVisibility)
            SettingsLevel2BentoHubScreen(
                title = "听书与 AI 伴读",
                subtitle = "TTS 听书引擎 · AI 伴读配置 · 免 GMS 翻译与 OCR",
                glaze = SettingsBentoGlaze.TWILIGHT_INDIGO,
                palette = palette,
                onBack = { navigateBack() },
                items = listOf(
                    BentoHubEntry(
                        icon = Icons.Rounded.GraphicEq,
                        title = "TTS 听书引擎",
                        subtitle = "系统 TTS / EdgeTTS / 自定义 HTTP · 发音词典与双人播客",
                        glaze = SettingsBentoGlaze.TWILIGHT_INDIGO,
                        onClick = { navigateTo(SettingsRoute.TTS_VOICE, from = SettingsRoute.HUB_AUDIO_COMPANION) }
                    ),
                    BentoHubEntry(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "AI 伴读配置",
                        subtitle = "OpenAI 兼容 SSE 流式伴读 · 无剧透边界与跨书知识库",
                        glaze = SettingsBentoGlaze.TWILIGHT_INDIGO,
                        onClick = { navigateTo(SettingsRoute.AI_COMPANION, from = SettingsRoute.HUB_AUDIO_COMPANION) }
                    ),
                    BentoHubEntry(
                        icon = Icons.Rounded.Translate,
                        title = "翻译与 OCR（免 GMS）",
                        subtitle = "双语对照翻译 · 本地 ONNX / 视觉 AI 识别",
                        glaze = SettingsBentoGlaze.CELADON_JADE,
                        onClick = { navigateTo(SettingsRoute.TRANSLATION_OCR, from = SettingsRoute.HUB_AUDIO_COMPANION) }
                    )
                ),
                modifier = modifier
            )
            return
        }

        SettingsRoute.HUB_RULES_CLEANUP -> {
            HideMainDockEffect(active = true, dockVisibility = dockVisibility)
            SettingsLevel2BentoHubScreen(
                title = "排版与净化",
                subtitle = "替换与高亮规则 · 语境精排与网文净化",
                glaze = SettingsBentoGlaze.PLUM_LAVENDER,
                palette = palette,
                onBack = { navigateBack() },
                items = listOf(
                    BentoHubEntry(
                        icon = Icons.Rounded.Tune,
                        title = "替换与高亮规则",
                        subtitle = "替换 ${replaceRules.size} 条 · 高亮 ${highlightRules.size} 条 · Legado JSON",
                        glaze = SettingsBentoGlaze.PLUM_LAVENDER,
                        onClick = { navigateTo(SettingsRoute.RULES_MANAGER, from = SettingsRoute.HUB_RULES_CLEANUP) }
                    ),
                    BentoHubEntry(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "语境精排与净化",
                        subtitle = "对话气泡、盘古之白、标点挤压与作者 PS 过滤",
                        glaze = SettingsBentoGlaze.PLUM_LAVENDER,
                        onClick = { navigateTo(SettingsRoute.RULES_MANAGER, from = SettingsRoute.HUB_RULES_CLEANUP) }
                    )
                ),
                modifier = modifier
            )
            return
        }

        SettingsRoute.HUB_CLOUD_STORAGE -> {
            HideMainDockEffect(active = true, dockVisibility = dockVisibility)
            SettingsLevel2BentoHubScreen(
                title = "云空间、同步与存储",
                subtitle = "观页云空间 · WebDAV 与时光机 · Wi-Fi 传书 · 离线下载",
                glaze = SettingsBentoGlaze.SKY_SLATE,
                palette = palette,
                onBack = { navigateBack() },
                items = listOf(
                    BentoHubEntry(
                        icon = Icons.Rounded.Cloud,
                        title = "观页云空间",
                        subtitle = hubUser?.let { "已登录：${it.displayName} · 增量覆盖与网页工作台" }
                            ?: "邮箱 OTP 登录 · 跨端同步与电脑网页工作台",
                        glaze = SettingsBentoGlaze.SKY_SLATE,
                        onClick = { navigateTo(SettingsRoute.CLOUD_SPACE, from = SettingsRoute.HUB_CLOUD_STORAGE) }
                    ),
                    BentoHubEntry(
                        icon = Icons.Rounded.CloudSync,
                        title = "WebDAV 与时光机备份",
                        subtitle = "Schema v4 本地覆盖/合并同步 · .guanyebackup 加密快照",
                        glaze = SettingsBentoGlaze.CELADON_JADE,
                        onClick = { navigateTo(SettingsRoute.WEBDAV_BACKUP, from = SettingsRoute.HUB_CLOUD_STORAGE) }
                    ),
                    BentoHubEntry(
                        icon = Icons.Rounded.Wifi,
                        title = "Wi-Fi 传书",
                        subtitle = "局域网浏览器直传 TXT / EPUB / MOBI / AZW3 / 主题与书源",
                        glaze = SettingsBentoGlaze.PARCHMENT_AMBER,
                        onClick = onOpenWiFiTransfer
                    ),
                    BentoHubEntry(
                        icon = Icons.Rounded.CloudDownload,
                        title = "离线下载中心",
                        subtitle = "管理小说与漫画章节离线缓存队列",
                        glaze = SettingsBentoGlaze.TWILIGHT_INDIGO,
                        onClick = onOpenOfflineDownloads
                    )
                ),
                modifier = modifier
            )
            return
        }

        SettingsRoute.EYE_CARE -> {
            EyeCareSettingsScreen(
                config = localEyeCare,
                onConfigChange = { next ->
                    localEyeCare = next
                    onEyeCareConfigChanged(next)
                },
                onBack = { navigateBack() },
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        SettingsRoute.SCENE_AUTOMATION -> {
            SceneAutomationSettingsScreen(
                config = localSceneAuto,
                availablePacks = themeState.allPacks,
                onConfigChange = { next ->
                    localSceneAuto = next
                    onSceneAutomationConfigChanged(next)
                },
                onBack = { navigateBack() },
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        SettingsRoute.THEME_STUDIO -> {
            HideMainDockEffect(active = true, dockVisibility = dockVisibility)
            ThemeStudioScreen(
                state = themeState,
                onBack = { navigateBack() },
                onSelectThemePack = onSelectThemePack,
                onSelectAppearanceMode = onSelectAppearanceMode,
                onImportThemeFile = onImportThemeFile,
                onToggleLiveBridge = onToggleLiveBridge,
                onImportFontFile = onImportFontFile,
                onDeleteFont = onDeleteFont,
                onOpenOnlineStore = { navigateTo(SettingsRoute.THEME_ONLINE_STORE, from = SettingsRoute.THEME_STUDIO) },
                onUpdateThemePack = onUpdateThemePack,
                onImportWallpaper = onImportWallpaper,
                onExportThemePack = onExportThemePack,
                modifier = modifier
            )
            return
        }

        SettingsRoute.THEME_ONLINE_STORE -> {
            ThemeOnlineStoreScreen(
                items = themeStoreItems,
                localCustomPacks = themeState.customPacks,
                installedPackVersions = themeStoreInstalledVersions,
                hubUser = hubUser,
                isRefreshing = isThemeStoreRefreshing,
                errorMessage = themeStoreError,
                onBack = { navigateBack() },
                onRefreshCatalog = onRefreshThemeStore,
                onInstallItem = onInstallThemeStoreItem,
                onToggleLike = onToggleThemeStoreLike,
                onRequestOtpCode = onRequestHubOtp,
                onVerifyOtpLogin = onVerifyHubOtp,
                onPublishLocalPack = onPublishLocalThemePack,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        SettingsRoute.CLOUD_SPACE -> {
            GuanyeCloudSpaceScreen(
                hubUser = hubUser,
                snapshot = cloudSnapshot,
                backupBanner = backgroundBackupBanner,
                statusBanner = cloudStatusBanner,
                errorMessage = cloudErrorMessage,
                onBack = { navigateBack() },
                onRequestOtpCode = onRequestHubOtp,
                onVerifyOtpLogin = onVerifyHubOtp,
                onUploadIncremental = onCloudUploadIncremental,
                onDownloadMerge = onCloudDownloadMerge,
                onCancelBackgroundBackup = onCancelBackgroundBackup,
                onDeleteCloudSnapshot = onDeleteCloudSnapshot,
                onCopyWorkspaceUrl = onCopyCloudWorkspaceUrl,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        SettingsRoute.BOOK_SOURCES -> {
            BookSourceManagerScreen(
                sources = bookSources,
                healthByUrl = sourceHealthByUrl,
                onBack = { navigateBack() },
                onToggleEnabled = onToggleSourceEnabled,
                onDeleteSource = onDeleteSource,
                onImportJsonSources = onImportJsonSources,
                onImportFromFile = onImportSourceFile,
                onImportFromUrl = onImportSourceUrl,
                onExportJson = onExportSourcesJson,
                onRunSourceDebug = onRunSourceDebug,
                onRunAiSourceDiagnostic = onRunAiSourceDiagnostic,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        SettingsRoute.WEBDAV_BACKUP -> {
            WebDAVAndBackupSettingsScreen(
                stateHolder = webdavStateHolder,
                onBack = { navigateBack() },
                onSaveCredentials = onSaveWebDavCredentials,
                onManualBackup = onManualWebDavBackup,
                onManualRestoreMerge = onManualWebDavRestore,
                onApplyConflictResolution = onApplyConflictResolution,
                onExportEncryptedSnapshot = onExportEncryptedSnapshot,
                onImportEncryptedSnapshot = onImportEncryptedSnapshot,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        SettingsRoute.CUSTOM_API_OPDS -> {
            CustomApiAndOpdsScreen(
                stateHolder = customApiAndOpdsStateHolder,
                onBack = { navigateBack() },
                onSaveCustomApi = onSaveCustomApi,
                onTestCustomApi = onTestCustomApi,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        SettingsRoute.TTS_VOICE -> {
            TtsAndVoiceSettingsScreen(
                stateHolder = ttsStateHolder,
                onBack = { navigateBack() },
                onConfigChanged = onTtsConfigChanged,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        SettingsRoute.RULES_MANAGER -> {
            RulesManagerScreen(
                replaceRules = replaceRules,
                highlightRules = highlightRules,
                onBack = { navigateBack() },
                onSaveReplaceRule = onSaveReplaceRule,
                onDeleteReplaceRule = onDeleteReplaceRule,
                onSaveHighlightRule = onSaveHighlightRule,
                onDeleteHighlightRule = onDeleteHighlightRule,
                onImportReplaceRules = onImportReplaceRules,
                onExportReplaceRulesJson = onExportReplaceRulesJson,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        SettingsRoute.TRANSLATION_OCR -> {
            TranslationAndOcrSettingsScreen(
                stateHolder = translationOcrStateHolder,
                onBack = { navigateBack() },
                onSaveConfig = onSaveTranslationOcrConfig,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        SettingsRoute.AI_COMPANION -> {
            AiCompanionSettingsScreen(
                stateHolder = aiCompanionStateHolder,
                onBack = { navigateBack() },
                onSaveConfig = onSaveAiCompanionConfig,
                onTestConnection = onTestAiCompanionConnection,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        SettingsRoute.PRIVACY_LOCK -> {
            PrivacyLockSettingsScreen(
                stateHolder = privacyLockStateHolder,
                onBack = { navigateBack() },
                onConfigChanged = onPrivacyLockConfigChanged,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        SettingsRoute.DIAGNOSTIC_LOGS -> {
            DiagnosticLogsScreen(
                entries = diagnosticLogs,
                onBack = { navigateBack() },
                onClearLogs = onClearDiagnosticLogs,
                onExportRedactedReport = onExportDiagnosticReport,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        SettingsRoute.ROOT -> Unit
    }

    var showAppearanceMenu by remember { mutableStateOf(false) }
    val activeSwatch = remember(themeState.activePack.id, palette.isDarkAppearance) {
        AppSkinPalette.lightweightSwatchColors(themeState.activePack, isDark = palette.isDarkAppearance)
    }
    val scrollConnection = dockVisibility?.let { rememberDockScrollCollapseConnection(it) }
    val scrollModifier = if (scrollConnection != null) {
        Modifier.nestedScroll(scrollConnection)
    } else {
        Modifier
    }

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .then(scrollModifier),
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 12.dp,
                bottom = 112.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Minimal Header + Top-Right Sun/Moon Liquid Glass Orb
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "设置",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary
                    )

                    Box {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .liquidGlassSurface(palette = palette, shape = CircleShape, interactive = true)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "切换浅色与深色模式"
                                }
                                .combinedClickable(
                                    onClick = {
                                        val next = if (palette.isDarkAppearance) {
                                            AppAppearanceMode.LIGHT
                                        } else {
                                            AppAppearanceMode.DARK
                                        }
                                        onSelectAppearanceMode(next)
                                    },
                                    onLongClick = { showAppearanceMenu = true }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (palette.isDarkAppearance) {
                                    Icons.Rounded.DarkMode
                                } else {
                                    Icons.Rounded.LightMode
                                },
                                contentDescription = null,
                                tint = palette.inkPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showAppearanceMenu,
                            onDismissRequest = { showAppearanceMenu = false },
                            containerColor = palette.cardElevated
                        ) {
                            AppAppearanceMode.entries.forEach { mode ->
                                val selected = themeState.appearanceMode == mode
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = mode.displayName,
                                            color = if (selected) palette.accent else palette.inkPrimary
                                        )
                                    },
                                    trailingIcon = if (selected) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp)) }
                                    } else null,
                                    onClick = {
                                        onSelectAppearanceMode(mode)
                                        showAppearanceMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // 2. Global Settings Search Bar (SettingsSearchCatalog 1:1)
            item(key = "global_settings_search") {
                SettingsInlineSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    palette = palette
                )
            }

            if (searchQuery.isNotBlank()) {
                item(key = "search_results") {
                    SettingsSearchResultsList(
                        query = searchQuery,
                        palette = palette,
                        onSelectItem = { item ->
                            searchQuery = ""
                            when (val target = item.target) {
                                is SettingsSearchTarget.Route -> navigateTo(target.route, from = SettingsRoute.ROOT)
                                SettingsSearchTarget.OpenJournal -> onOpenJournal()
                            }
                        }
                    )
                }
                return@LazyColumn
            }

            // 3. Background Backup Active Banner (visible when running across pages)
            if (backgroundBackupBanner.isRunning) {
                item(key = "bg_backup_strip") {
                    PorcelainBentoCard(
                        glaze = SettingsBentoGlaze.SKY_SLATE,
                        palette = palette,
                        cornerRadius = 20.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { navigateTo(SettingsRoute.CLOUD_SPACE, from = SettingsRoute.ROOT) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${backgroundBackupBanner.channelLabel} 后台备份进行中",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.inkPrimary
                                )
                                Text(
                                    text = backgroundBackupBanner.statusText.ifBlank { "切换页面也不会中断上传" },
                                    fontSize = 11.sp,
                                    color = palette.inkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "${(backgroundBackupBanner.progress * 100).toInt().coerceIn(0, 100)}%",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent
                            )
                        }
                    }
                }
            }

            // 4. 7-Day Journal Bento Strip Card -> Journal
            item(key = "journal_bento") {
                GroupedStudyCard(
                    palette = palette,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenJournal)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "阅读手账",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.settingsTitleColor,
                                maxLines = 1
                            )
                            Text("·", fontSize = 14.sp, color = palette.settingsSubtitleColor)
                            Text(
                                text = "今日 $todayReadingMinutes 分钟",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.settingsTitleColor,
                                maxLines = 1
                            )
                            if (streakDays > 0) {
                                Text(
                                    text = "· 连续 $streakDays 天",
                                    fontSize = 12.sp,
                                    color = palette.settingsSubtitleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        SettingsMini7DayBarChart(
                            minutes = last7DayMinutes,
                            palette = palette
                        )
                    }
                }
            }

            // 5. Porcelain Bento Hub #1 (Full-Width Rose-Glaze Hero): 外观与主题工坊 + 在线主题广场
            item(key = "bento_theme_hero") {
                PorcelainBentoCard(
                    glaze = SettingsBentoGlaze.ROSE_ACCENT,
                    palette = palette,
                    cornerRadius = 24.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { navigateTo(SettingsRoute.THEME_STUDIO, from = SettingsRoute.ROOT) }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(activeSwatch.canvasTop)
                                    .border(1.dp, activeSwatch.cardBorder, RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Palette,
                                    contentDescription = null,
                                    tint = activeSwatch.accent,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "外观与主题工坊",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.settingsTitleColor
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(CapsuleShape)
                                            .background(palette.accent.copy(alpha = 0.14f))
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = palette.glassMaterialStyle.displayName,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.accent
                                        )
                                    }
                                }
                                Text(
                                    text = "当前：${themeState.activePack.name} · ${themeState.activePack.tagline}",
                                    fontSize = 12.sp,
                                    color = palette.settingsSubtitleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = palette.inkMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(activeSwatch.canvasTop, activeSwatch.cardSurface, activeSwatch.accent).forEach { dot ->
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(dot)
                                            .border(0.5.dp, palette.cardBorder, CircleShape)
                                    )
                                }
                                Text(
                                    text = if (themeState.liveBridgeRunning) "MCP 联调中" else "双模壁纸 · 字体",
                                    fontSize = 11.sp,
                                    color = if (themeState.liveBridgeRunning) palette.accent else palette.inkMuted
                                )
                            }
                            LiquidGlassCapsuleButton(
                                onClick = { navigateTo(SettingsRoute.THEME_ONLINE_STORE, from = SettingsRoute.ROOT) },
                                palette = palette
                            ) {
                                Icon(Icons.Rounded.Storefront, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text("在线主题广场", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // 6. Exact iOS 2×2 Luminous Porcelain Bento Hub Grid (`SettingsBentoDashboardView.swift`)
            item(key = "bento_grid_row1") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PorcelainHubBentoTile(
                        title = "阅读与排版",
                        subtitle = if (localEyeCare.isEnabled) "护眼已开 · 昼夜换肤" else "默认排版 · 护眼 · 换肤",
                        icon = Icons.Rounded.TextFields,
                        glaze = SettingsBentoGlaze.PARCHMENT_AMBER,
                        palette = palette,
                        onClick = { navigateTo(SettingsRoute.HUB_READING_LAYOUT, from = SettingsRoute.ROOT) },
                        modifier = Modifier.weight(1f)
                    )
                    PorcelainHubBentoTile(
                        title = "书源与书库",
                        subtitle = if (bookSources.isEmpty()) "Legado · OPDS · API" else "$enabledSourcesCount 启用 · OPDS/API",
                        icon = Icons.Rounded.Refresh,
                        glaze = SettingsBentoGlaze.CELADON_JADE,
                        palette = palette,
                        onClick = { navigateTo(SettingsRoute.HUB_SOURCES, from = SettingsRoute.ROOT) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "bento_grid_row2") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PorcelainHubBentoTile(
                        title = "听书与 AI 伴读",
                        subtitle = "TTS · AI 伴读 · 翻译 OCR",
                        icon = Icons.Rounded.GraphicEq,
                        glaze = SettingsBentoGlaze.TWILIGHT_INDIGO,
                        palette = palette,
                        onClick = { navigateTo(SettingsRoute.HUB_AUDIO_COMPANION, from = SettingsRoute.ROOT) },
                        modifier = Modifier.weight(1f)
                    )
                    PorcelainHubBentoTile(
                        title = "排版与净化",
                        subtitle = if (replaceRules.isNotEmpty() || highlightRules.isNotEmpty()) {
                            "${replaceRules.size + highlightRules.size} 项规则启用"
                        } else {
                            "语境精排 · 正文净化"
                        },
                        icon = Icons.Rounded.AutoAwesome,
                        glaze = SettingsBentoGlaze.PLUM_LAVENDER,
                        palette = palette,
                        onClick = { navigateTo(SettingsRoute.HUB_RULES_CLEANUP, from = SettingsRoute.ROOT) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 7. Full-Width Bottom Sky-Slate Card: 云空间、同步与存储 (w/ inline 隐私锁 toggle & 日志 shortcut)
            item(key = "bento_cloud_storage_card") {
                val skyTint = SettingsBentoGlaze.SKY_SLATE.tintColor(palette)
                PorcelainBentoCard(
                    glaze = SettingsBentoGlaze.SKY_SLATE,
                    palette = palette,
                    cornerRadius = 24.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { navigateTo(SettingsRoute.HUB_CLOUD_STORAGE, from = SettingsRoute.ROOT) }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(skyTint.copy(alpha = if (palette.isDarkAppearance) 0.22f else 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cloud,
                                    contentDescription = null,
                                    tint = skyTint,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .liquidGlassSurface(palette = palette, shape = CapsuleShape, interactive = true)
                                    .padding(start = 12.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "隐私锁",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.settingsTitleColor
                                )
                                Switch(
                                    checked = privacyState.biometricLockEnabled,
                                    onCheckedChange = { enabled ->
                                        privacyLockStateHolder.setBiometricLockEnabled(enabled)
                                        onPrivacyLockConfigChanged(privacyLockStateHolder.uiState.value)
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = palette.primaryButtonFg,
                                        checkedTrackColor = palette.accent,
                                        uncheckedThumbColor = palette.inkMuted,
                                        uncheckedTrackColor = palette.cardBorder
                                    )
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "云空间、同步与存储",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.settingsTitleColor
                                )
                                Text(
                                    text = if (hubUser != null) {
                                        "观页云空间已登录 · WebDAV · Wi-Fi 传书 · 离线"
                                    } else {
                                        "观页云空间 · WebDAV · 时光机 · Wi-Fi 传书"
                                    },
                                    fontSize = 11.sp,
                                    color = palette.settingsSubtitleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 44.dp)
                                    .clip(CapsuleShape)
                                    .clickable { navigateTo(SettingsRoute.DIAGNOSTIC_LOGS, from = SettingsRoute.ROOT) }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "日志",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.settingsSubtitleColor
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "诊断与运行日志",
                                    tint = palette.inkMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 8. Compact Privacy Lock & Diagnostic Logs Bar
            item(key = "privacy_diag_bar") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(CapsuleShape)
                                .clickable { navigateTo(SettingsRoute.PRIVACY_LOCK, from = SettingsRoute.ROOT) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                            Text(
                                text = "隐私与安全锁",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(22.dp)
                                .background(palette.cardBorder)
                        )
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(CapsuleShape)
                                .clickable { navigateTo(SettingsRoute.DIAGNOSTIC_LOGS, from = SettingsRoute.ROOT) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                            Text(
                                text = "诊断日志 (${diagnosticLogs.size})",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class BentoHubEntry(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val glaze: SettingsBentoGlaze,
    val onClick: () -> Unit
)

@Composable
private fun PorcelainHubBentoTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    glaze: SettingsBentoGlaze,
    palette: AppSkinPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = glaze.tintColor(palette)
    PorcelainBentoCard(
        glaze = glaze,
        palette = palette,
        cornerRadius = 24.dp,
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 124.dp)
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(tint.copy(alpha = if (palette.isDarkAppearance) 0.22f else 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.settingsTitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = palette.settingsSubtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SettingsLevel2BentoHubScreen(
    title: String,
    subtitle: String,
    glaze: SettingsBentoGlaze,
    palette: AppSkinPalette,
    onBack: () -> Unit,
    items: List<BentoHubEntry>,
    modifier: Modifier = Modifier
) {
    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "topbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassIconOrb(
                        onClick = onBack,
                        palette = palette,
                        contentDescription = "返回设置"
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = title,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = subtitle,
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            item(key = "hub_banner") {
                PorcelainBentoCard(
                    glaze = glaze,
                    palette = palette,
                    cornerRadius = 22.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        items.forEachIndexed { idx, entry ->
                            SettingsRowItem(
                                icon = entry.icon,
                                title = entry.title,
                                subtitle = entry.subtitle,
                                palette = palette,
                                onClick = entry.onClick
                            )
                            if (idx < items.lastIndex) {
                                HorizontalDivider(
                                    color = palette.cardBorder,
                                    modifier = Modifier.padding(start = 52.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsMini7DayBarChart(
    minutes: List<Int>,
    palette: AppSkinPalette
) {
    val padded = remember(minutes) {
        val tail = minutes.takeLast(7)
        if (tail.size >= 7) tail else List(7 - tail.size) { 0 } + tail
    }
    val maxVal = remember(padded) { padded.maxOrNull()?.coerceAtLeast(1) ?: 1 }
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(24.dp)
    ) {
        padded.forEach { mins ->
            val ratio = (mins.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
            val barHeightDp = if (mins <= 0) 4.dp else (6f + ratio * 18f).dp
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(barHeightDp)
                    .clip(CapsuleShape)
                    .background(if (mins > 0) palette.accent else palette.cardBorder)
            )
        }
    }
}

/**
 * Secondary Theme Studio screen:
 * - Switch among the 3 built-in code themes (`pureGlass`, `mistCeladon`, `midnightPrism`) + imported `.qtheme` packs
 * - Light / Dark / System appearance switcher
 * - `.qtheme` file import trigger
 * - `ThemeLiveBridgeServer` start/stop + LAN address & pairing token display
 * - Custom `.ttf`/`.otf` font import list
 */
@Composable
fun ThemeStudioScreen(
    state: ThemeStudioUiState,
    onBack: () -> Unit,
    onSelectThemePack: (String) -> Unit,
    onSelectAppearanceMode: (AppAppearanceMode) -> Unit,
    onImportThemeFile: () -> Unit = {},
    onToggleLiveBridge: () -> Unit = {},
    onImportFontFile: () -> Unit = {},
    onDeleteFont: (String) -> Unit = {},
    onOpenOnlineStore: () -> Unit = {},
    onUpdateThemePack: (ThemePack) -> Unit = {},
    onImportWallpaper: () -> Unit = {},
    onExportThemePack: (ThemePack) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalAppSkinPalette.current
    var activeSubpageName by rememberSaveable { mutableStateOf<String?>(null) }
    var ambientPresetName by rememberSaveable { mutableStateOf(ThemeAmbientVibePreset.NONE.name) }
    val activeSubpage = remember(activeSubpageName) {
        activeSubpageName?.let { name -> ThemeStudioSubpage.entries.firstOrNull { it.name == name } }
    }
    val activeAmbientPreset = remember(ambientPresetName) {
        ThemeAmbientVibePreset.entries.firstOrNull { it.name == ambientPresetName } ?: ThemeAmbientVibePreset.NONE
    }

    if (activeSubpage != null) {
        ThemeStudioSubpageHost(
            subpage = activeSubpage,
            activePack = state.activePack,
            ambientPreset = activeAmbientPreset,
            onSelectAmbientPreset = { ambientPresetName = it.name },
            onUpdateThemePack = onUpdateThemePack,
            onImportWallpaper = onImportWallpaper,
            onExportThemePack = onExportThemePack,
            onBack = { activeSubpageName = null },
            modifier = modifier
        )
        return
    }

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item(key = "topbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassIconOrb(
                        onClick = onBack,
                        palette = palette,
                        contentDescription = "返回设置"
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "主题工坊",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "原生清朗液态玻璃 · 兼容 .qtheme v5",
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            // Rose-glaze Porcelain Bento Online Theme Store Hero Card
            item(key = "online_theme_store_bento") {
                PorcelainBentoCard(
                    glaze = SettingsBentoGlaze.ROSE_ACCENT,
                    palette = palette,
                    cornerRadius = 22.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenOnlineStore)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 68.dp)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(palette.accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Storefront,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "在线主题广场（themes.huaiju.xyz）",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "发现整套主题、气泡皮肤与组件 · 一键下载更新或发布",
                                fontSize = 12.sp,
                                color = palette.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = palette.inkMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // 6 In-App Visual Theme Editors (2×3 Porcelain Bento Grid matching iOS ThemeSubpages/)
            item(key = "visual_editors_bento") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "可视化主题编辑器（6 大工坊）",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    ThemeStudioSubpage.entries.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { subpage ->
                                PorcelainHubBentoTile(
                                    title = subpage.title,
                                    subtitle = subpage.subtitle,
                                    icon = subpage.iconVector(),
                                    glaze = subpage.glaze,
                                    palette = palette,
                                    onClick = { activeSubpageName = subpage.name },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // Appearance mode selector
            item(key = "appearance_mode") {
                SettingsSectionBlock(title = "明暗外观", palette = palette) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppAppearanceMode.entries.forEach { mode ->
                            val selected = state.appearanceMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 44.dp)
                                    .clip(CapsuleShape)
                                    .background(
                                        if (selected) palette.accent.copy(alpha = 0.14f)
                                        else palette.groupedCanvas
                                    )
                                    .clickable { onSelectAppearanceMode(mode) }
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.shortName,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) palette.accent else palette.inkPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Built-in 3 themes + imported custom packs
            item(key = "theme_packs") {
                SettingsSectionBlock(title = "内置与导入主题", palette = palette) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        state.allPacks.forEach { pack ->
                            ThemePackRowCard(
                                pack = pack,
                                selected = state.activePackId == pack.id,
                                isDark = palette.isDarkAppearance,
                                palette = palette,
                                onClick = { onSelectThemePack(pack.id) }
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        LiquidGlassProminentButton(
                            onClick = onImportThemeFile,
                            palette = palette,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("导入 .qtheme / .qthemeset 主题包")
                        }
                    }
                }
            }

            // ThemeLiveBridgeServer control card
            item(key = "live_bridge") {
                SettingsSectionBlock(title = "主题实时联调（guanye-theme-mcp）", palette = palette) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "局域网实时推皮肤服务",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.inkPrimary
                                )
                                Text(
                                    text = "开启后可通过 MCP 实时修改并预览当前主题",
                                    fontSize = 12.sp,
                                    color = palette.inkSecondary
                                )
                            }
                            Switch(
                                checked = state.liveBridgeRunning,
                                onCheckedChange = { onToggleLiveBridge() },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.primaryButtonFg,
                                    checkedTrackColor = palette.accent,
                                    uncheckedThumbColor = palette.inkMuted,
                                    uncheckedTrackColor = palette.cardBorder
                                )
                            )
                        }

                        if (state.liveBridgeRunning) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidGlassSurface(
                                        palette = palette,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "局域网地址：${state.liveBridgeUrl.orEmpty()}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.inkPrimary
                                )
                                Text(
                                    text = "配对口令：${state.liveBridgeToken.orEmpty()}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.accent
                                )
                            }
                        }
                    }
                }
            }

            // Custom .ttf/.otf font import list
            item(key = "custom_fonts") {
                SettingsSectionBlock(title = "自定义字体（.ttf / .otf）", palette = palette) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "安装包不内置大体积中文字体，默认使用系统原生字体，按需导入本地字体文件即可全局切换。",
                            fontSize = 12.sp,
                            color = palette.inkSecondary
                        )

                        if (state.importedFonts.isEmpty()) {
                            Text(
                                text = "暂未导入自定义字体",
                                fontSize = 13.sp,
                                color = palette.inkMuted
                            )
                        } else {
                            state.importedFonts.forEach { font ->
                                ImportedFontRow(
                                    font = font,
                                    palette = palette,
                                    onDelete = { onDeleteFont(font.id) }
                                )
                            }
                        }

                        LiquidGlassCapsuleButton(
                            onClick = onImportFontFile,
                            palette = palette,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("导入本地 .ttf / .otf 字体")
                        }
                    }
                }
            }

            state.statusMessage?.let { msg ->
                item(key = "status") {
                    Text(
                        text = msg,
                        fontSize = 12.sp,
                        color = palette.accent,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionBlock(
    title: String,
    palette: AppSkinPalette,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.inkSecondary,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    palette: AppSkinPalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(palette.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = palette.settingsTitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = palette.settingsSubtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = palette.inkMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ThemePackRowCard(
    pack: ThemePack,
    selected: Boolean,
    isDark: Boolean,
    palette: AppSkinPalette,
    onClick: () -> Unit
) {
    val swatch = remember(pack.id, isDark) {
        AppSkinPalette.lightweightSwatchColors(pack, isDark = isDark)
    }
    val shape = RoundedCornerShape(14.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clip(shape)
            .background(if (selected) palette.accent.copy(alpha = 0.10f) else palette.groupedCanvas)
            .border(
                width = if (selected) 1.5.dp else 0.5.dp,
                color = if (selected) palette.accent else palette.cardBorder,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Mini 3-dot swatch preview from `lightweightSwatchColors`
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(swatch.canvasTop)
                .border(1.dp, swatch.cardBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(swatch.accent)
            )
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = pack.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = pack.tagline,
                fontSize = 12.sp,
                color = palette.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "当前选中",
                tint = palette.accent,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ImportedFontRow(
    font: ImportedFont,
    palette: AppSkinPalette,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.groupedCanvas)
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = font.displayName,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = palette.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = font.filename,
                fontSize = 11.sp,
                color = palette.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        LiquidGlassIconOrb(
            onClick = onDelete,
            palette = palette,
            contentDescription = "删除字体 ${font.displayName}"
        ) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = null,
                tint = palette.destructiveInk,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
