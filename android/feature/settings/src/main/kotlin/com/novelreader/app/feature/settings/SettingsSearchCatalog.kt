package com.novelreader.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.liquidGlassSurface

sealed interface SettingsSearchTarget {
    data class Route(val route: SettingsRoute) : SettingsSearchTarget
    data object OpenJournal : SettingsSearchTarget
}

data class SettingsSearchItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val section: String,
    val iconKey: String,
    val keywords: List<String>,
    val target: SettingsSearchTarget
)

/**
 * 1:1 port of iOS v0.3.21 `SettingsSearchCatalog.swift` (commit `a3e066a`):
 * Instant weighted keyword search across 20+ settings entries with 1-tap route jump.
 */
object SettingsSearchCatalog {
    val allItems: List<SettingsSearchItem> = listOf(
        SettingsSearchItem(
            id = "themeStudio",
            title = "外观、主题与壁纸工坊",
            subtitle = "主题切换、双模壁纸、图标槽位、MCP 联调与自定义字体",
            section = "外观与主题",
            iconKey = "palette",
            keywords = listOf("主题", "壁纸", "图标", "液态玻璃", "深色", "浅色", "字体", "theme", "qtheme", "mcp"),
            target = SettingsSearchTarget.Route(SettingsRoute.THEME_STUDIO)
        ),
        SettingsSearchItem(
            id = "themeOnlineStore",
            title = "在线主题广场（themes.huaiju.xyz）",
            subtitle = "浏览整套主题、气泡皮肤、桌面组件，一键安装、更新与创作者发布",
            section = "外观与主题",
            iconKey = "store",
            keywords = listOf("广场", "在线主题", "商店", "下载", "发布", "更新", "点赞", "气泡", "组件", "huaiju"),
            target = SettingsSearchTarget.Route(SettingsRoute.THEME_ONLINE_STORE)
        ),
        SettingsSearchItem(
            id = "customFonts",
            title = "自定义本地字体（.ttf / .otf）",
            subtitle = "按需导入本地宋体、楷体等字体文件并应用于正文排版",
            section = "外观与主题",
            iconKey = "palette",
            keywords = listOf("字体", "font", "ttf", "otf", "排版", "精排", "宋体", "楷体"),
            target = SettingsSearchTarget.Route(SettingsRoute.THEME_STUDIO)
        ),
        SettingsSearchItem(
            id = "bookSources",
            title = "开源书源 3.0 管理与规则调试",
            subtitle = "导入 Legado JSON、legado:// 链接、远程订阅、书源体检与实时调试",
            section = "书源与书库",
            iconKey = "sources",
            keywords = listOf("书源", "订阅", "legado", "json", "体检", "失效", "规则", "导入", "换源", "source"),
            target = SettingsSearchTarget.Route(SettingsRoute.BOOK_SOURCES)
        ),
        SettingsSearchItem(
            id = "customApi",
            title = "自有后端 API 书城接口",
            subtitle = "接入私有阅读 REST 端点与 Bearer Token 鉴权",
            section = "书源与书库",
            iconKey = "api",
            keywords = listOf("api", "接口", "私有", "服务器", "token", "rest"),
            target = SettingsSearchTarget.Route(SettingsRoute.CUSTOM_API_OPDS)
        ),
        SettingsSearchItem(
            id = "opds",
            title = "私有书库 OPDS 1.2",
            subtitle = "连接 Calibre-Web、Komga、Kavita 远程书库与局域网书架",
            section = "书源与书库",
            iconKey = "api",
            keywords = listOf("opds", "calibre", "komga", "kavita", "nas", "私有书库"),
            target = SettingsSearchTarget.Route(SettingsRoute.CUSTOM_API_OPDS)
        ),
        SettingsSearchItem(
            id = "ttsEngine",
            title = "TTS 听书语音与多角色剧场",
            subtitle = "系统语音、EdgeTTS、自定义 HTTP 音源、发音词典与双人 AI 播客",
            section = "阅读与听书",
            iconKey = "tts",
            keywords = listOf("tts", "听书", "语音", "朗读", "音色", "发音", "词典", "edge", "http", "多角色", "播客"),
            target = SettingsSearchTarget.Route(SettingsRoute.TTS_VOICE)
        ),
        SettingsSearchItem(
            id = "ttsPronunciation",
            title = "TTS 发音词典与求票过滤",
            subtitle = "修正常见多音字与人名读音，自动跳过作者 PS 与求月票",
            section = "阅读与听书",
            iconKey = "tts",
            keywords = listOf("发音", "多音字", "词典", "求月票", "作者ps", "听书过滤"),
            target = SettingsSearchTarget.Route(SettingsRoute.TTS_VOICE)
        ),
        SettingsSearchItem(
            id = "replaceRules",
            title = "正文净化与正则替换规则",
            subtitle = "正则表达式去广告、站点水印、错别字替换与 Legado JSON 互通",
            section = "阅读与听书",
            iconKey = "rules",
            keywords = listOf("净化", "替换", "广告", "水印", "正则", "regex", "replace"),
            target = SettingsSearchTarget.Route(SettingsRoute.RULES_MANAGER)
        ),
        SettingsSearchItem(
            id = "highlightRules",
            title = "正文关键词高亮规则",
            subtitle = "自动高亮设定词、人物名与自定义标注颜色",
            section = "阅读与听书",
            iconKey = "rules",
            keywords = listOf("高亮", "关键词", "颜色", "highlight", "设定"),
            target = SettingsSearchTarget.Route(SettingsRoute.RULES_MANAGER)
        ),
        SettingsSearchItem(
            id = "translationOcr",
            title = "双语对照翻译与离线 OCR（免 GMS）",
            subtitle = "段落双语对照、本地 ONNX OCR 与视觉大模型识别",
            section = "阅读与听书",
            iconKey = "translate",
            keywords = listOf("翻译", "双语", "ocr", "识别", "漫画翻译", "onnx", "translate"),
            target = SettingsSearchTarget.Route(SettingsRoute.TRANSLATION_OCR)
        ),
        SettingsSearchItem(
            id = "readingJournal",
            title = "阅读手账与时长统计",
            subtitle = "阅读热力图、连续打卡、月报卡片、摘录笔记与 Obsidian 导出",
            section = "阅读与手账",
            iconKey = "ai",
            keywords = listOf("手账", "统计", "热力图", "月报", "打卡", "笔记", "摘录", "划线", "obsidian"),
            target = SettingsSearchTarget.OpenJournal
        ),
        SettingsSearchItem(
            id = "cloudSpace",
            title = "观页云空间（跨端同步与网页工作台）",
            subtitle = "邮箱验证码登录、增量覆盖上传或合并恢复、电脑端网页工作台",
            section = "云空间与备份",
            iconKey = "cloud",
            keywords = listOf("云空间", "云同步", "跨端", "网页", "工作台", "cloudflare", "otp", "邀请码", "同步"),
            target = SettingsSearchTarget.Route(SettingsRoute.CLOUD_SPACE)
        ),
        SettingsSearchItem(
            id = "webdavBackup",
            title = "WebDAV 云备份同步",
            subtitle = "坚果云 / 群晖 / Alist Schema v4 增量覆盖与冲突合并同步",
            section = "云空间与备份",
            iconKey = "webdav",
            keywords = listOf("webdav", "坚果云", "群晖", "nas", "alist", "云备份", "同步", "增量"),
            target = SettingsSearchTarget.Route(SettingsRoute.WEBDAV_BACKUP)
        ),
        SettingsSearchItem(
            id = "timeMachine",
            title = "本地时光机加密快照",
            subtitle = "AES-GCM 加密 .guanyebackup 导出与一键本地恢复",
            section = "云空间与备份",
            iconKey = "webdav",
            keywords = listOf("本地备份", "备份", "恢复", "时光机", "加密", "快照", "guanyebackup", "backup"),
            target = SettingsSearchTarget.Route(SettingsRoute.WEBDAV_BACKUP)
        ),
        SettingsSearchItem(
            id = "aiCompanion",
            title = "AI 伴读模型与服务商配置",
            subtitle = "OpenAI 兼容 SSE 流式伴读、防剧透边界、人物志与跨书知识库",
            section = "AI 伴读与系统",
            iconKey = "ai",
            keywords = listOf("ai", "伴读", "模型", "人物", "伏笔", "脑图", "剧情", "apikey", "llm", "gemini", "deepseek"),
            target = SettingsSearchTarget.Route(SettingsRoute.AI_COMPANION)
        ),
        SettingsSearchItem(
            id = "privacyLock",
            title = "生物识别隐私锁与截屏保护",
            subtitle = "BiometricPrompt 生物锁、FLAG_SECURE 防截屏与锁定中断追更",
            section = "AI 伴读与系统",
            iconKey = "lock",
            keywords = listOf("隐私", "指纹", "面容", "锁", "生物识别", "截屏", "privacy", "biometric"),
            target = SettingsSearchTarget.Route(SettingsRoute.PRIVACY_LOCK)
        ),
        SettingsSearchItem(
            id = "diagnosticLogs",
            title = "诊断日志与脱敏报告导出",
            subtitle = "查看书源、导入、备份与渲染日志，一键导出自动脱敏凭据报告",
            section = "AI 伴读与系统",
            iconKey = "info",
            keywords = listOf("日志", "诊断", "崩溃", "报错", "调试", "log", "crash", "脱敏"),
            target = SettingsSearchTarget.Route(SettingsRoute.DIAGNOSTIC_LOGS)
        ),
        SettingsSearchItem(
            id = "eyeCare",
            title = "护眼色温滤镜与蓝光保护",
            subtitle = "柔光暖色温强度、蓝光过滤、夜间压暗遮罩与用眼休息提醒",
            section = "阅读与排版",
            iconKey = "palette",
            keywords = listOf("护眼", "色温", "蓝光", "柔光", "压暗", "休息", "eye", "eyecare"),
            target = SettingsSearchTarget.Route(SettingsRoute.EYE_CARE)
        ),
        SettingsSearchItem(
            id = "sceneAutomation",
            title = "昼夜场景自动换肤",
            subtitle = "离线太阳历日出日落或定时段自动切换日间与夜间主题包",
            section = "阅读与排版",
            iconKey = "palette",
            keywords = listOf("自动换肤", "日出", "日落", "太阳历", "定时", "昼夜", "场景", "solar", "scene"),
            target = SettingsSearchTarget.Route(SettingsRoute.SCENE_AUTOMATION)
        ),
        SettingsSearchItem(
            id = "readingLayoutHub",
            title = "阅读与排版中心",
            subtitle = "默认正文排版与字体、护眼滤镜、昼夜自动换肤与大屏布局",
            section = "阅读与排版",
            iconKey = "palette",
            keywords = listOf("阅读中心", "排版中心", "默认排版", "大屏", "双栏"),
            target = SettingsSearchTarget.Route(SettingsRoute.HUB_READING_LAYOUT)
        ),
        SettingsSearchItem(
            id = "sourcesHub",
            title = "书源与书库中心",
            subtitle = "统一管理 Legado 书源、私有 API 与 OPDS 书库",
            section = "书源与书库",
            iconKey = "sources",
            keywords = listOf("书库", "书源中心", "hub"),
            target = SettingsSearchTarget.Route(SettingsRoute.HUB_SOURCES)
        ),
        SettingsSearchItem(
            id = "audioCompanionHub",
            title = "听书与 AI 伴读中心",
            subtitle = "集中配置 TTS 听书引擎、AI 伴读与免 GMS 翻译 OCR",
            section = "听书与 AI 伴读",
            iconKey = "tts",
            keywords = listOf("听书中心", "伴读中心", "播客"),
            target = SettingsSearchTarget.Route(SettingsRoute.HUB_AUDIO_COMPANION)
        ),
        SettingsSearchItem(
            id = "rulesCleanupHub",
            title = "排版与净化中心",
            subtitle = "正文替换与高亮规则、语境精排与网文智能净化",
            section = "排版与净化",
            iconKey = "rules",
            keywords = listOf("规则中心", "净化中心", "语境"),
            target = SettingsSearchTarget.Route(SettingsRoute.HUB_RULES_CLEANUP)
        ),
        SettingsSearchItem(
            id = "cloudStorageHub",
            title = "云空间、同步与存储中心",
            subtitle = "观页云空间、WebDAV 同步、本地时光机、Wi-Fi 传书与离线下载",
            section = "云空间、同步与存储",
            iconKey = "cloud",
            keywords = listOf("备份中心", "同步中心", "wifi", "传书", "离线下载"),
            target = SettingsSearchTarget.Route(SettingsRoute.HUB_CLOUD_STORAGE)
        )
    )

    fun search(rawQuery: String): List<SettingsSearchItem> {
        val tokens = rawQuery
            .trim()
            .lowercase()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()

        return allItems.mapNotNull { item ->
            val titleLower = item.title.lowercase()
            val subLower = item.subtitle.lowercase()
            val secLower = item.section.lowercase()
            val keysLower = item.keywords.map { it.lowercase() }

            var score = 0
            for (token in tokens) {
                score += when {
                    titleLower.contains(token) -> 10
                    keysLower.any { it.contains(token) } -> 6
                    subLower.contains(token) -> 4
                    secLower.contains(token) -> 2
                    else -> return@mapNotNull null
                }
            }
            item to score
        }.sortedWith(
            compareByDescending<Pair<SettingsSearchItem, Int>> { it.second }
                .thenBy { (item, _) ->
                    val target = item.target
                    if (target is SettingsSearchTarget.Route && target.route.name.startsWith("HUB_")) 1 else 0
                }
                .thenBy { it.first.title }
        ).map { it.first }
    }
}

@Composable
internal fun SettingsInlineSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    palette: AppSkinPalette,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 46.dp)
            .liquidGlassSurface(palette = palette, shape = CapsuleShape, interactive = true)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = palette.inkMuted,
            modifier = Modifier.size(18.dp)
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = "搜索设置项（如 备份、云空间、TTS、书源、主题…）",
                    fontSize = 13.sp,
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = palette.inkPrimary, fontSize = 14.sp),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable { onQueryChange("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Clear,
                    contentDescription = "清空设置搜索",
                    tint = palette.inkMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
internal fun SettingsSearchResultsList(
    query: String,
    palette: AppSkinPalette,
    onSelectItem: (SettingsSearchItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val hits = remember(query) { SettingsSearchCatalog.search(query) }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "搜索结果（${hits.size}）",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.inkSecondary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        if (hits.isEmpty()) {
            GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "未找到与「$query」相关的设置项",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.inkSecondary
                    )
                    Text(
                        text = "试试搜索：主题、广场、书源、TTS、AI、云空间、WebDAV、隐私锁",
                        fontSize = 12.sp,
                        color = palette.inkMuted
                    )
                }
            }
        } else {
            GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    hits.forEachIndexed { idx, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .clickable { onSelectItem(item) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = searchIconVector(item.iconKey),
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = item.title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${item.section} · ${item.subtitle}",
                                    fontSize = 11.sp,
                                    color = palette.inkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = palette.inkMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (idx < hits.lastIndex) {
                            HorizontalDivider(
                                color = palette.cardBorder,
                                modifier = Modifier.padding(start = 58.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun searchIconVector(iconKey: String): ImageVector = when (iconKey) {
    "palette" -> Icons.Rounded.Palette
    "store" -> Icons.Rounded.Storefront
    "sources" -> Icons.Rounded.Refresh
    "api" -> Icons.Rounded.Share
    "tts" -> Icons.Rounded.GraphicEq
    "rules" -> Icons.Rounded.Tune
    "translate" -> Icons.Rounded.Translate
    "cloud" -> Icons.Rounded.Cloud
    "webdav" -> Icons.Rounded.CloudSync
    "lock" -> Icons.Rounded.Lock
    "info" -> Icons.Rounded.Info
    else -> Icons.Rounded.AutoAwesome
}
