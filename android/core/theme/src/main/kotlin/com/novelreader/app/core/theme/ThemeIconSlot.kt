package com.novelreader.app.core.theme

import kotlinx.serialization.Serializable

/**
 * Functional grouping for all 100 customizable icon slots (matching iOS `v0.3.17` `ThemeIconSlot.swift`).
 */
enum class ThemeIconGroup(val rawValue: String, val displayName: String) {
    TAB_BAR("tabBar", "底部导航栏"),
    BOOKSHELF("bookshelf", "书架·发现·手帐"),
    READER_HUD("readerHUD", "阅读与听书"),
    SETTINGS("settings", "设置入口"),
    THEME_STUDIO("themeStudio", "外观目录");

    val id: String get() = rawValue
}

object ThemeIconSlotSerializer : LenientRawEnumSerializer<ThemeIconSlot>(
    "ThemeIconSlot", ThemeIconSlot.entries.toTypedArray(), { it.rawValue }, ThemeIconSlot.TAB_BOOKSHELF
)

/**
 * Complete registry of 100 customizable interactive icon slots across the entire app
 * (1:1 parity with iOS `v0.3.17` commit `11939c7`).
 */
@Serializable(with = ThemeIconSlotSerializer::class)
enum class ThemeIconSlot(
    val rawValue: String,
    val group: ThemeIconGroup,
    val displayName: String
) {
    // Tab Bar (6)
    TAB_BOOKSHELF("tabBookshelf", ThemeIconGroup.TAB_BAR, "书架"),
    TAB_DISCOVER("tabDiscover", ThemeIconGroup.TAB_BAR, "发现"),
    TAB_AI_COMPANION("tabAICompanion", ThemeIconGroup.TAB_BAR, "伴读"),
    TAB_JOURNAL("tabJournal", ThemeIconGroup.TAB_BAR, "手账"),
    TAB_SETTINGS("tabSettings", ThemeIconGroup.TAB_BAR, "设置"),
    TAB_SEARCH("tabSearch", ThemeIconGroup.TAB_BAR, "搜索"),

    // Bookshelf, Discover, Companion & Journal Top Bars & Menus (30)
    BOOKSHELF_IMPORT("bookshelfImport", ThemeIconGroup.BOOKSHELF, "导入书籍"),
    BOOKSHELF_IMPORT_FILE("bookshelfImportFile", ThemeIconGroup.BOOKSHELF, "从文件导入"),
    BOOKSHELF_WEB_ARTICLE("bookshelfWebArticle", ThemeIconGroup.BOOKSHELF, "收录网页长文"),
    BOOKSHELF_RADAR("bookshelfRadar", ThemeIconGroup.BOOKSHELF, "追更雷达"),
    BOOKSHELF_DAILY_DIGEST("bookshelfDailyDigest", ThemeIconGroup.BOOKSHELF, "今日合刊"),
    BOOKSHELF_STATS("bookshelfStats", ThemeIconGroup.BOOKSHELF, "阅读手账"),
    BOOKSHELF_MORE("bookshelfMore", ThemeIconGroup.BOOKSHELF, "书架更多"),
    BOOKSHELF_SEARCH("bookshelfSearch", ThemeIconGroup.BOOKSHELF, "搜索书架"),
    BOOKSHELF_FULL_TEXT_SEARCH("bookshelfFullTextSearch", ThemeIconGroup.BOOKSHELF, "全书库全文检索"),
    BOOKSHELF_LAYOUT_MODE("bookshelfLayoutMode", ThemeIconGroup.BOOKSHELF, "书架视图"),
    BOOKSHELF_PROGRESS_STYLE("bookshelfProgressStyle", ThemeIconGroup.BOOKSHELF, "进度图案"),
    BOOKSHELF_SORT_ORDER("bookshelfSortOrder", ThemeIconGroup.BOOKSHELF, "排序方式"),
    BOOKSHELF_COLLECTIONS("bookshelfCollections", ThemeIconGroup.BOOKSHELF, "作品合集"),
    BOOKSHELF_BLIND_BOX("bookshelfBlindBox", ThemeIconGroup.BOOKSHELF, "书荒盲盒"),
    BOOKSHELF_HEALTH_CHECK("bookshelfHealthCheck", ThemeIconGroup.BOOKSHELF, "书架一键体检"),
    BOOKSHELF_BATCH_COVER("bookshelfBatchCover", ThemeIconGroup.BOOKSHELF, "批量补齐封面"),
    BOOKSHELF_FATTEN_GOAL("bookshelfFattenGoal", ThemeIconGroup.BOOKSHELF, "养肥开宰提醒"),
    BOOKSHELF_BATCH_MANAGE("bookshelfBatchManage", ThemeIconGroup.BOOKSHELF, "批量整理书籍"),
    BOOKSHELF_PRIVATE_VAULT("bookshelfPrivateVault", ThemeIconGroup.BOOKSHELF, "藏书暗格"),
    DISCOVER_FILTER("discoverFilter", ThemeIconGroup.BOOKSHELF, "发现分类"),
    DISCOVER_TASTE_FILTER("discoverTasteFilter", ThemeIconGroup.BOOKSHELF, "口味防雷"),
    DISCOVER_SORT("discoverSort", ThemeIconGroup.BOOKSHELF, "书源排序"),
    DISCOVER_MANAGE("discoverManage", ThemeIconGroup.BOOKSHELF, "发现管理"),
    DISCOVER_BOOKLIST_PLAZA("discoverBooklistPlaza", ThemeIconGroup.BOOKSHELF, "书荒广场"),
    COMPANION_KNOWLEDGE_BRAIN("companionKnowledgeBrain", ThemeIconGroup.BOOKSHELF, "AI 知识大脑"),
    COMPANION_ADD_BOOK("companionAddBook", ThemeIconGroup.BOOKSHELF, "新建 AI 档案"),
    JOURNAL_ADD_WIDGET("journalAddWidget", ThemeIconGroup.BOOKSHELF, "添加组件"),
    JOURNAL_EDIT_LAYOUT("journalEditLayout", ThemeIconGroup.BOOKSHELF, "编辑手账"),
    JOURNAL_TOOLS("journalTools", ThemeIconGroup.BOOKSHELF, "手账工具箱"),
    JOURNAL_CALENDAR("journalCalendar", ThemeIconGroup.BOOKSHELF, "阅读日历"),

    // Reader Top/Bottom HUD & Audiobook/Video Console (23)
    READER_BACK("readerBack", ThemeIconGroup.READER_HUD, "返回"),
    READER_AUTO_PAGE("readerAutoPage", ThemeIconGroup.READER_HUD, "自动翻页"),
    READER_SEARCH("readerSearch", ThemeIconGroup.READER_HUD, "书内搜索"),
    READER_SOURCE_SWITCH("readerSourceSwitch", ThemeIconGroup.READER_HUD, "切换书源"),
    READER_BOOKMARK("readerBookmark", ThemeIconGroup.READER_HUD, "书签"),
    READER_TOC("readerTOC", ThemeIconGroup.READER_HUD, "目录"),
    READER_COMMENTS("readerComments", ThemeIconGroup.READER_HUD, "章评"),
    READER_TTS("readerTTS", ThemeIconGroup.READER_HUD, "听书"),
    READER_NIGHT("readerNight", ThemeIconGroup.READER_HUD, "日夜切换"),
    READER_TYPOGRAPHY("readerTypography", ThemeIconGroup.READER_HUD, "排版设置"),
    READER_AI("readerAI", ThemeIconGroup.READER_HUD, "AI 伴读"),
    AI_MASCOT_AVATAR("aiMascotAvatar", ThemeIconGroup.READER_HUD, "伴读悬浮形象"),
    READER_HIGHLIGHT("readerHighlight", ThemeIconGroup.READER_HUD, "正文高亮"),
    READER_MORE("readerMore", ThemeIconGroup.READER_HUD, "阅读更多"),
    READER_SPLIT_COMPANION("readerSplitCompanion", ThemeIconGroup.READER_HUD, "分屏伴读"),
    READER_REFRESH("readerRefresh", ThemeIconGroup.READER_HUD, "刷新章节"),
    AUDIO_VOICE_ENGINE("audioVoiceEngine", ThemeIconGroup.READER_HUD, "听书音色"),
    AUDIO_ENHANCE("audioEnhance", ThemeIconGroup.READER_HUD, "听书增强"),
    AUDIO_AMBIENT("audioAmbient", ThemeIconGroup.READER_HUD, "伴读白噪音"),
    AUDIO_SLEEP_TIMER("audioSleepTimer", ThemeIconGroup.READER_HUD, "睡眠定时"),
    AUDIO_TOC("audioTOC", ThemeIconGroup.READER_HUD, "听书目录"),
    AUDIO_PODCAST("audioPodcast", ThemeIconGroup.READER_HUD, "双人 AI 播客"),
    AUDIO_SUBTITLES("audioSubtitles", ThemeIconGroup.READER_HUD, "实时语音字幕"),

    // Settings Rows (27)
    SETTINGS_THEME("settingsTheme", ThemeIconGroup.SETTINGS, "主题工坊"),
    SETTINGS_SOURCES("settingsSources", ThemeIconGroup.SETTINGS, "开源书源"),
    SETTINGS_API("settingsAPI", ThemeIconGroup.SETTINGS, "自有 API"),
    SETTINGS_OPDS("settingsOPDS", ThemeIconGroup.SETTINGS, "私有书库 OPDS"),
    SETTINGS_TYPOGRAPHY("settingsTypography", ThemeIconGroup.SETTINGS, "默认排版"),
    SETTINGS_EYE_CARE("settingsEyeCare", ThemeIconGroup.SETTINGS, "护眼模式"),
    SETTINGS_IPAD_LAYOUT("settingsIPadLayout", ThemeIconGroup.SETTINGS, "大屏分栏布局"),
    SETTINGS_SCENE_AUTOMATION("settingsSceneAutomation", ThemeIconGroup.SETTINGS, "昼夜自动换肤"),
    SETTINGS_LAUNCH_ANIMATION("settingsLaunchAnimation", ThemeIconGroup.SETTINGS, "启动动画"),
    SETTINGS_TTS("settingsTTS", ThemeIconGroup.SETTINGS, "听书语音"),
    SETTINGS_AI("settingsAI", ThemeIconGroup.SETTINGS, "AI 伴读"),
    SETTINGS_READING_STATS("settingsReadingStats", ThemeIconGroup.SETTINGS, "阅读手账统计"),
    SETTINGS_NOTES("settingsNotes", ThemeIconGroup.SETTINGS, "摘录划线"),
    SETTINGS_REPLACE("settingsReplace", ThemeIconGroup.SETTINGS, "净化规则"),
    SETTINGS_HIGHLIGHT("settingsHighlight", ThemeIconGroup.SETTINGS, "高亮规则"),
    SETTINGS_CONTEXTUAL_TYPESETTING("settingsContextualTypesetting", ThemeIconGroup.SETTINGS, "语境排版"),
    SETTINGS_SMART_FORMAT("settingsSmartFormat", ThemeIconGroup.SETTINGS, "网文智能排版"),
    SETTINGS_CLOUD_SPACE("settingsCloudSpace", ThemeIconGroup.SETTINGS, "观页云空间"),
    SETTINGS_ICLOUD("settingsICloud", ThemeIconGroup.SETTINGS, "云同步"),
    SETTINGS_WEBDAV("settingsWebDAV", ThemeIconGroup.SETTINGS, "WebDAV 备份"),
    SETTINGS_TIME_MACHINE("settingsTimeMachine", ThemeIconGroup.SETTINGS, "本地备份与时光机"),
    SETTINGS_WIFI("settingsWiFi", ThemeIconGroup.SETTINGS, "Wi-Fi 传书"),
    SETTINGS_DOWNLOADS("settingsDownloads", ThemeIconGroup.SETTINGS, "离线下载"),
    SETTINGS_CHAPTER_CACHE("settingsChapterCache", ThemeIconGroup.SETTINGS, "章节缓存"),
    SETTINGS_STORAGE("settingsStorage", ThemeIconGroup.SETTINGS, "缓存存储"),
    SETTINGS_PRIVACY("settingsPrivacy", ThemeIconGroup.SETTINGS, "隐私锁"),
    SETTINGS_LOGS("settingsLogs", ThemeIconGroup.SETTINGS, "诊断日志"),

    // Theme Studio Directory Rows (14)
    THEME_SWITCHER("themeSwitcher", ThemeIconGroup.THEME_STUDIO, "主题切换"),
    THEME_ONLINE_STORE("themeOnlineStore", ThemeIconGroup.THEME_STUDIO, "在线主题广场"),
    THEME_READER_STYLE("themeReaderStyle", ThemeIconGroup.THEME_STUDIO, "阅读界面"),
    THEME_TAB_ICONS("themeTabIcons", ThemeIconGroup.THEME_STUDIO, "底栏与图标"),
    THEME_VIBE_BUNDLE("themeVibeBundle", ThemeIconGroup.THEME_STUDIO, "启动加载与白噪音"),
    THEME_BOOKSHELF_COVER("themeBookshelfCover", ThemeIconGroup.THEME_STUDIO, "书架与封面"),
    THEME_PAGE_WALLPAPER("themePageWallpaper", ThemeIconGroup.THEME_STUDIO, "页面壁纸"),
    THEME_CARD_APPEARANCE("themeCardAppearance", ThemeIconGroup.THEME_STUDIO, "卡片九宫格"),
    THEME_GLOBAL_FONT("themeGlobalFont", ThemeIconGroup.THEME_STUDIO, "全局字体"),
    THEME_ASSET_LIBRARY("themeAssetLibrary", ThemeIconGroup.THEME_STUDIO, "主题素材库"),
    THEME_PHOTO_WIZARD("themePhotoWizard", ThemeIconGroup.THEME_STUDIO, "照片生成主题"),
    THEME_IMPORT_PACK("themeImportPack", ThemeIconGroup.THEME_STUDIO, "导入主题包"),
    THEME_LIVE_BRIDGE("themeLiveBridge", ThemeIconGroup.THEME_STUDIO, "实时调试桥"),
    THEME_AI_GUIDE("themeAIGuide", ThemeIconGroup.THEME_STUDIO, "AI 主题设计指南");

    val id: String get() = rawValue

    companion object {
        private val byRawValue: Map<String, ThemeIconSlot> = entries.associateBy { it.rawValue }

        fun fromRawValue(raw: String?): ThemeIconSlot? = raw?.let { byRawValue[it] }

        fun slotsIn(group: ThemeIconGroup): List<ThemeIconSlot> = entries.filter { it.group == group }
    }
}
