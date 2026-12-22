package com.novelreader.app.core.theme

import kotlinx.serialization.Serializable
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID

// MARK: - .guanyesplash (Launch Animation Package Codec)

object LaunchAnimationKindSerializer : LenientRawEnumSerializer<LaunchAnimationKind>(
    "LaunchAnimationKind", LaunchAnimationKind.entries.toTypedArray(), { it.rawValue }, LaunchAnimationKind.BUILT_IN_PAGE_TURN
)

@Serializable(with = LaunchAnimationKindSerializer::class)
enum class LaunchAnimationKind(val rawValue: String, val badgeTitle: String) {
    BUILT_IN_PAGE_TURN("builtInPageTurn", "官方原生"),
    BUILT_IN_LIQUID_RIPPLE("builtInLiquidRipple", "官方原生"),
    BUILT_IN_INK_WASH("builtInInkWash", "官方原生"),
    VIDEO("video", "视频"),
    ANIMATED_IMAGE("animatedImage", "动图"),
    HTML_BUNDLE("htmlBundle", "HTML/SVG");

    val isBuiltIn: Boolean
        get() = this == BUILT_IN_PAGE_TURN || this == BUILT_IN_LIQUID_RIPPLE || this == BUILT_IN_INK_WASH
}

@Serializable
data class LaunchAnimationItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val author: String? = null,
    val tagline: String? = null,
    val kind: LaunchAnimationKind,
    val mediaFilename: String? = null,
    val htmlContent: String? = null,
    val suggestedDuration: Double = 2.1,
    val isBuiltIn: Boolean = false,
    val createdAtEpochMillis: Long = System.currentTimeMillis()
) {
    companion object {
        const val BUILT_IN_PAGE_TURN_ID = "builtin.pageTurn"
        const val BUILT_IN_LIQUID_RIPPLE_ID = "builtin.liquidRipple"
        const val BUILT_IN_INK_WASH_ID = "builtin.inkWash"

        val builtInItems: List<LaunchAnimationItem> = listOf(
            LaunchAnimationItem(
                id = BUILT_IN_PAGE_TURN_ID,
                name = "书页启幕",
                author = "观页官方",
                tagline = "立体书页舒展与墨字浮现，随主题配色联动",
                kind = LaunchAnimationKind.BUILT_IN_PAGE_TURN,
                suggestedDuration = 2.1,
                isBuiltIn = true,
                createdAtEpochMillis = 0L
            ),
            LaunchAnimationItem(
                id = BUILT_IN_LIQUID_RIPPLE_ID,
                name = "液态波纹",
                author = "观页官方",
                tagline = "液态玻璃涟漪扩散与光晕折射",
                kind = LaunchAnimationKind.BUILT_IN_LIQUID_RIPPLE,
                suggestedDuration = 2.2,
                isBuiltIn = true,
                createdAtEpochMillis = 0L
            ),
            LaunchAnimationItem(
                id = BUILT_IN_INK_WASH_ID,
                name = "极简墨韵",
                author = "观页官方",
                tagline = "一笔墨痕横扫与朱印落款，清朗克制",
                kind = LaunchAnimationKind.BUILT_IN_INK_WASH,
                suggestedDuration = 2.0,
                isBuiltIn = true,
                createdAtEpochMillis = 0L
            )
        )
    }
}

/**
 * Portable single-file `.guanyesplash` JSON launch animation package matching iOS `LaunchAnimationPackage`.
 */
@Serializable
data class LaunchAnimationPackage(
    val schemaVersion: Int = 1,
    val name: String,
    val author: String? = null,
    val tagline: String? = null,
    val kind: LaunchAnimationKind,
    val suggestedDuration: Double? = null,
    val htmlContent: String? = null,
    val mediaBase64: String? = null,
    val mediaExtension: String? = null
)

object LaunchAnimationCodec {
    const val MAX_VIDEO_BYTES = 25 * 1024 * 1024
    const val MAX_ANIMATED_IMAGE_BYTES = 12 * 1024 * 1024
    const val MAX_HTML_BYTES = 256 * 1024
    const val MAX_PACKAGE_BYTES = 32 * 1024 * 1024

    private val allowedVideoExts = setOf("mp4", "mov", "m4v")
    private val allowedImageExts = setOf("gif", "webp", "apng", "png")

    fun exportPackage(item: LaunchAnimationItem, mediaDirectory: File? = null): ByteArray {
        val pkg = when (item.kind) {
            LaunchAnimationKind.HTML_BUNDLE -> {
                val html = item.htmlContent?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("启动动画缺少 htmlContent")
                require(html.toByteArray(StandardCharsets.UTF_8).size <= MAX_HTML_BYTES) { "HTML 启动动画超过 256 KB 限制" }
                LaunchAnimationPackage(
                    schemaVersion = 1,
                    name = item.name,
                    author = item.author,
                    tagline = item.tagline,
                    kind = item.kind,
                    suggestedDuration = item.suggestedDuration.coerceIn(1.0, 5.0),
                    htmlContent = html
                )
            }
            LaunchAnimationKind.VIDEO, LaunchAnimationKind.ANIMATED_IMAGE -> {
                val dir = mediaDirectory ?: throw IllegalArgumentException("导出媒体启动动画需要 mediaDirectory")
                val filename = item.mediaFilename?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("启动动画关联的本地媒体文件不存在")
                val file = confinedFile(dir, filename)
                    ?: throw SecurityException("非法媒体路径: $filename")
                require(file.isFile) { "启动动画关联的本地媒体文件不存在" }
                val bytes = file.readBytes()
                val limit = if (item.kind == LaunchAnimationKind.VIDEO) MAX_VIDEO_BYTES else MAX_ANIMATED_IMAGE_BYTES
                require(bytes.size <= limit) { "启动动画媒体文件超出体积上限" }
                LaunchAnimationPackage(
                    schemaVersion = 1,
                    name = item.name,
                    author = item.author,
                    tagline = item.tagline,
                    kind = item.kind,
                    suggestedDuration = item.suggestedDuration.coerceIn(1.0, 5.0),
                    mediaBase64 = Base64.getEncoder().encodeToString(bytes),
                    mediaExtension = file.extension.lowercase().ifEmpty { if (item.kind == LaunchAnimationKind.VIDEO) "mp4" else "gif" }
                )
            }
            else -> LaunchAnimationPackage(
                schemaVersion = 1,
                name = item.name,
                author = item.author,
                tagline = item.tagline,
                kind = item.kind,
                suggestedDuration = item.suggestedDuration.coerceIn(1.0, 5.0)
            )
        }
        return ThemePackJson.encodeToString(LaunchAnimationPackage.serializer(), pkg)
            .toByteArray(StandardCharsets.UTF_8)
    }

    fun importPackage(
        data: ByteArray,
        mediaDirectory: File,
        fallbackName: String = "导入启动动画"
    ): LaunchAnimationItem {
        require(data.isNotEmpty() && data.size <= MAX_PACKAGE_BYTES) {
            "启动动画包体积超过上限（32 MB）"
        }
        val pkg = ThemePackJson.decodeFromString(
            LaunchAnimationPackage.serializer(),
            String(data, StandardCharsets.UTF_8)
        )
        val cleanName = pkg.name.trim().ifEmpty { fallbackName }
        val duration = (pkg.suggestedDuration ?: 2.1).finiteOr(2.1).coerceIn(1.0, 5.0)

        return when (pkg.kind) {
            LaunchAnimationKind.HTML_BUNDLE -> {
                val html = pkg.htmlContent?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("启动动画包缺少 htmlContent")
                require(html.toByteArray(StandardCharsets.UTF_8).size <= MAX_HTML_BYTES) {
                    "HTML 启动动画体积超过 256 KB 上限"
                }
                LaunchAnimationItem(
                    name = cleanName,
                    author = pkg.author?.trim()?.takeIf { it.isNotEmpty() },
                    tagline = pkg.tagline?.trim()?.takeIf { it.isNotEmpty() },
                    kind = LaunchAnimationKind.HTML_BUNDLE,
                    htmlContent = html,
                    suggestedDuration = duration,
                    isBuiltIn = false
                )
            }
            LaunchAnimationKind.VIDEO, LaunchAnimationKind.ANIMATED_IMAGE -> {
                val b64 = pkg.mediaBase64?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("启动动画包缺少 mediaBase64")
                val rawMedia = ReaderSVGValidator.decodeBase64Lenient(b64)
                    ?.takeIf { it.isNotEmpty() }
                    ?: throw IllegalArgumentException("启动动画包 mediaBase64 解码失败")
                val isVideo = pkg.kind == LaunchAnimationKind.VIDEO
                val limit = if (isVideo) MAX_VIDEO_BYTES else MAX_ANIMATED_IMAGE_BYTES
                require(rawMedia.size <= limit) {
                    "启动动画媒体超过体积上限（${if (isVideo) "25 MB" else "12 MB"}）"
                }
                val rawExt = pkg.mediaExtension?.trim()?.lowercase()?.removePrefix(".") ?: ""
                val ext = if (isVideo) {
                    rawExt.takeIf { it in allowedVideoExts } ?: "mp4"
                } else {
                    rawExt.takeIf { it in allowedImageExts } ?: "gif"
                }
                if (!mediaDirectory.exists()) mediaDirectory.mkdirs()
                val storedName = "splash_${UUID.randomUUID()}.$ext"
                val dest = confinedFile(mediaDirectory, storedName)
                    ?: throw SecurityException("非法媒体路径")
                dest.writeBytes(rawMedia)
                LaunchAnimationItem(
                    name = cleanName,
                    author = pkg.author?.trim()?.takeIf { it.isNotEmpty() },
                    tagline = pkg.tagline?.trim()?.takeIf { it.isNotEmpty() },
                    kind = pkg.kind,
                    mediaFilename = storedName,
                    suggestedDuration = duration,
                    isBuiltIn = false
                )
            }
            else -> LaunchAnimationItem(
                name = cleanName,
                author = pkg.author?.trim()?.takeIf { it.isNotEmpty() },
                tagline = pkg.tagline?.trim()?.takeIf { it.isNotEmpty() },
                kind = pkg.kind,
                suggestedDuration = duration,
                isBuiltIn = false
            )
        }
    }
}

// MARK: - .guanyeloader (Loading Animation Package Codec)

object LoadingAnimationKindSerializer : LenientRawEnumSerializer<LoadingAnimationKind>(
    "LoadingAnimationKind", LoadingAnimationKind.entries.toTypedArray(), { it.rawValue }, LoadingAnimationKind.SYSTEM_SPINNER
)

@Serializable(with = LoadingAnimationKindSerializer::class)
enum class LoadingAnimationKind(val rawValue: String, val badgeTitle: String) {
    SYSTEM_SPINNER("systemSpinner", "系统"),
    BUILT_IN_FLIP_BOOK("builtInFlipBook", "官方"),
    BUILT_IN_INK_DOTS("builtInInkDots", "官方"),
    BUILT_IN_ORBIT_RING("builtInOrbitRing", "官方"),
    ANIMATED_IMAGE("animatedImage", "动图"),
    CUSTOM_STICKER("customSticker", "贴纸动效"),
    HTML_BUNDLE("htmlBundle", "HTML/SVG");

    val isBuiltIn: Boolean
        get() = this == SYSTEM_SPINNER || this == BUILT_IN_FLIP_BOOK ||
            this == BUILT_IN_INK_DOTS || this == BUILT_IN_ORBIT_RING
}

object LoadingStickerMotionSerializer : LenientRawEnumSerializer<LoadingStickerMotion>(
    "LoadingStickerMotion", LoadingStickerMotion.entries.toTypedArray(), { it.rawValue }, LoadingStickerMotion.BOUNCE
)

@Serializable(with = LoadingStickerMotionSerializer::class)
enum class LoadingStickerMotion(val rawValue: String, val displayName: String) {
    BOUNCE("bounce", "轻盈弹跳"),
    PULSE("pulse", "呼吸缩放"),
    SPIN("spin", "顺时针旋转")
}

object LoadingIndicatorSizeSerializer : LenientRawEnumSerializer<LoadingIndicatorSize>(
    "LoadingIndicatorSize", LoadingIndicatorSize.entries.toTypedArray(), { it.rawValue }, LoadingIndicatorSize.REGULAR
)

@Serializable(with = LoadingIndicatorSizeSerializer::class)
enum class LoadingIndicatorSize(val rawValue: String, val displayName: String, val dimensionDp: Float) {
    COMPACT("compact", "小巧", 30f),
    REGULAR("regular", "标准", 44f),
    LARGE("large", "醒目", 60f)
}

@Serializable
data class LoadingAnimationItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val author: String? = null,
    val kind: LoadingAnimationKind,
    val mediaFilename: String? = null,
    val stickerMotion: LoadingStickerMotion? = null,
    val htmlContent: String? = null,
    val isBuiltIn: Boolean = false,
    val createdAtEpochMillis: Long = System.currentTimeMillis()
) {
    companion object {
        const val SYSTEM_SPINNER_ID = "builtin.loader.system"
        const val BUILT_IN_FLIP_BOOK_ID = "builtin.loader.flipBook"
        const val BUILT_IN_INK_DOTS_ID = "builtin.loader.inkDots"
        const val BUILT_IN_ORBIT_RING_ID = "builtin.loader.orbitRing"

        val builtInItems: List<LoadingAnimationItem> = listOf(
            LoadingAnimationItem(BUILT_IN_FLIP_BOOK_ID, "翻页书卷", "观页官方", LoadingAnimationKind.BUILT_IN_FLIP_BOOK, isBuiltIn = true, createdAtEpochMillis = 0L),
            LoadingAnimationItem(BUILT_IN_INK_DOTS_ID, "水墨涟漪", "观页官方", LoadingAnimationKind.BUILT_IN_INK_DOTS, isBuiltIn = true, createdAtEpochMillis = 0L),
            LoadingAnimationItem(BUILT_IN_ORBIT_RING_ID, "液态光环", "观页官方", LoadingAnimationKind.BUILT_IN_ORBIT_RING, isBuiltIn = true, createdAtEpochMillis = 0L),
            LoadingAnimationItem(SYSTEM_SPINNER_ID, "系统默认", "原生", LoadingAnimationKind.SYSTEM_SPINNER, isBuiltIn = true, createdAtEpochMillis = 0L)
        )
    }
}

/**
 * Portable single-file `.guanyeloader` JSON loading animation package matching iOS `LoadingAnimationPackage`.
 */
@Serializable
data class LoadingAnimationPackage(
    val schemaVersion: Int = 1,
    val name: String,
    val author: String? = null,
    val kind: LoadingAnimationKind,
    val stickerMotion: LoadingStickerMotion? = null,
    val htmlContent: String? = null,
    val mediaBase64: String? = null,
    val mediaExtension: String? = null
)

object LoadingAnimationCodec {
    const val MAX_MEDIA_BYTES = 8 * 1024 * 1024
    const val MAX_HTML_BYTES = 128 * 1024
    const val MAX_PACKAGE_BYTES = 12 * 1024 * 1024

    private val allowedMediaExts = setOf("gif", "webp", "apng", "png", "jpg", "jpeg")

    fun exportPackage(item: LoadingAnimationItem, mediaDirectory: File? = null): ByteArray {
        val pkg = when (item.kind) {
            LoadingAnimationKind.HTML_BUNDLE -> {
                val html = item.htmlContent?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("加载动画缺少 htmlContent")
                require(html.toByteArray(StandardCharsets.UTF_8).size <= MAX_HTML_BYTES) {
                    "HTML 加载动画超过 128 KB 上限"
                }
                LoadingAnimationPackage(
                    schemaVersion = 1,
                    name = item.name,
                    author = item.author,
                    kind = item.kind,
                    htmlContent = html
                )
            }
            LoadingAnimationKind.ANIMATED_IMAGE, LoadingAnimationKind.CUSTOM_STICKER -> {
                val dir = mediaDirectory ?: throw IllegalArgumentException("导出媒体加载动画需要 mediaDirectory")
                val filename = item.mediaFilename?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("加载动画关联的本地媒体文件不存在")
                val file = confinedFile(dir, filename)
                    ?: throw SecurityException("非法媒体路径: $filename")
                require(file.isFile) { "加载动画关联的本地媒体文件不存在" }
                val bytes = file.readBytes()
                require(bytes.size <= MAX_MEDIA_BYTES) { "加载动画媒体超过 8 MB 上限" }
                LoadingAnimationPackage(
                    schemaVersion = 1,
                    name = item.name,
                    author = item.author,
                    kind = item.kind,
                    stickerMotion = item.stickerMotion,
                    mediaBase64 = Base64.getEncoder().encodeToString(bytes),
                    mediaExtension = file.extension.lowercase().ifEmpty { "png" }
                )
            }
            else -> LoadingAnimationPackage(
                schemaVersion = 1,
                name = item.name,
                author = item.author,
                kind = item.kind,
                stickerMotion = item.stickerMotion
            )
        }
        return ThemePackJson.encodeToString(LoadingAnimationPackage.serializer(), pkg)
            .toByteArray(StandardCharsets.UTF_8)
    }

    fun importPackage(
        data: ByteArray,
        mediaDirectory: File,
        fallbackName: String = "导入加载动画"
    ): LoadingAnimationItem {
        require(data.isNotEmpty() && data.size <= MAX_PACKAGE_BYTES) {
            "加载动画包体积超过上限（12 MB）"
        }
        val pkg = ThemePackJson.decodeFromString(
            LoadingAnimationPackage.serializer(),
            String(data, StandardCharsets.UTF_8)
        )
        val cleanName = pkg.name.trim().ifEmpty { fallbackName }

        return when (pkg.kind) {
            LoadingAnimationKind.HTML_BUNDLE -> {
                val html = pkg.htmlContent?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("加载动画包缺少 htmlContent")
                require(html.toByteArray(StandardCharsets.UTF_8).size <= MAX_HTML_BYTES) {
                    "HTML 加载动画体积超过 128 KB 上限"
                }
                LoadingAnimationItem(
                    name = cleanName,
                    author = pkg.author?.trim()?.takeIf { it.isNotEmpty() },
                    kind = LoadingAnimationKind.HTML_BUNDLE,
                    htmlContent = html,
                    isBuiltIn = false
                )
            }
            LoadingAnimationKind.ANIMATED_IMAGE, LoadingAnimationKind.CUSTOM_STICKER -> {
                val b64 = pkg.mediaBase64?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("加载动画包缺少 mediaBase64")
                val rawMedia = ReaderSVGValidator.decodeBase64Lenient(b64)
                    ?.takeIf { it.isNotEmpty() }
                    ?: throw IllegalArgumentException("加载动画包 mediaBase64 解码失败")
                require(rawMedia.size <= MAX_MEDIA_BYTES) { "加载动画媒体超过 8 MB 上限" }
                val rawExt = pkg.mediaExtension?.trim()?.lowercase()?.removePrefix(".") ?: ""
                val ext = rawExt.takeIf { it in allowedMediaExts } ?: "png"
                if (!mediaDirectory.exists()) mediaDirectory.mkdirs()
                val storedName = "loader_${UUID.randomUUID()}.$ext"
                val dest = confinedFile(mediaDirectory, storedName)
                    ?: throw SecurityException("非法媒体路径")
                dest.writeBytes(rawMedia)
                LoadingAnimationItem(
                    name = cleanName,
                    author = pkg.author?.trim()?.takeIf { it.isNotEmpty() },
                    kind = pkg.kind,
                    mediaFilename = storedName,
                    stickerMotion = if (pkg.kind == LoadingAnimationKind.CUSTOM_STICKER) {
                        pkg.stickerMotion ?: LoadingStickerMotion.BOUNCE
                    } else {
                        pkg.stickerMotion
                    },
                    isBuiltIn = false
                )
            }
            else -> LoadingAnimationItem(
                name = cleanName,
                author = pkg.author?.trim()?.takeIf { it.isNotEmpty() },
                kind = pkg.kind,
                stickerMotion = pkg.stickerMotion,
                isBuiltIn = false
            )
        }
    }
}

// MARK: - .guanyewidget / .guanyewidget.json (Reading Journal Widget Codec)

object JournalWidgetSizeSerializer : LenientRawEnumSerializer<JournalWidgetSize>(
    "JournalWidgetSize", JournalWidgetSize.entries.toTypedArray(), { it.rawValue }, JournalWidgetSize.MEDIUM
)

@Serializable(with = JournalWidgetSizeSerializer::class)
enum class JournalWidgetSize(
    val rawValue: String,
    val displayName: String,
    val shortGridLabel: String,
    val preferredHeightDp: Float
) {
    SMALL("small", "小", "1×1", 168f),
    MEDIUM("medium", "中", "2×1", 164f),
    LARGE("large", "大", "2×2", 316f);

    val isHalfWidth: Boolean get() = this == SMALL
}

object JournalWidgetEngineKindSerializer : LenientRawEnumSerializer<JournalWidgetEngineKind>(
    "JournalWidgetEngineKind", JournalWidgetEngineKind.entries.toTypedArray(), { it.rawValue }, JournalWidgetEngineKind.DECLARATIVE
)

@Serializable(with = JournalWidgetEngineKindSerializer::class)
enum class JournalWidgetEngineKind(val rawValue: String, val displayName: String) {
    DECLARATIVE("declarative", "原生积木 (JSON)"),
    HTML("html", "离线网页 (HTML/CSS)")
}

object JournalMetricFieldSerializer : LenientRawEnumSerializer<JournalMetricField>(
    "JournalMetricField", JournalMetricField.entries.toTypedArray(), { it.rawValue }, JournalMetricField.TODAY_MINUTES
)

@Serializable(with = JournalMetricFieldSerializer::class)
enum class JournalMetricField(val rawValue: String, val displayName: String, val unit: String) {
    TODAY_MINUTES("todayMinutes", "今日阅读", "分钟"),
    GOAL_MINUTES("goalMinutes", "每日目标", "分钟"),
    GOAL_PROGRESS("goalProgress", "目标完成率", "%"),
    STREAK_DAYS("streakDays", "连续打卡", "天"),
    LONGEST_STREAK_DAYS("longestStreakDays", "最长连续", "天"),
    TOTAL_MINUTES("totalMinutes", "累计分钟", "分钟"),
    TOTAL_HOURS("totalHours", "累计小时", "小时"),
    WEEK_TOTAL_MINUTES("weekTotalMinutes", "近七日合计", "分钟"),
    BOOKS_COUNT("booksCount", "书架藏书", "本"),
    NOTES_COUNT("notesCount", "摘录笔记", "条"),
    RECENT_BOOK_TITLE("recentBookTitle", "最近在读", ""),
    LATEST_QUOTE("latestQuote", "最新金句", ""),
    TOP_MEDIA_LABEL("topMediaLabel", "主力类型", ""),
    TOP_MEDIA_PERCENT("topMediaPercent", "主力占比", "%");

    val placeholderToken: String get() = "{{$rawValue}}"
}

object JournalDeclarativeBlockKindSerializer : LenientRawEnumSerializer<JournalDeclarativeBlockKind>(
    "JournalDeclarativeBlockKind", JournalDeclarativeBlockKind.entries.toTypedArray(), { it.rawValue }, JournalDeclarativeBlockKind.METRIC
)

@Serializable(with = JournalDeclarativeBlockKindSerializer::class)
enum class JournalDeclarativeBlockKind(val rawValue: String, val displayName: String) {
    METRIC("metric", "数据指标"),
    PROGRESS_RING("progressRing", "目标进度环"),
    PROGRESS_BAR("progressBar", "目标进度条"),
    SPARKLINE("sparkline", "近七日柱图"),
    MINI_HEATMAP("miniHeatmap", "迷你热力格"),
    BOOK_COVERS("bookCovers", "最近书封"),
    QUOTE("quote", "书房金句"),
    TEXT("text", "自定义文本")
}

@Serializable
data class JournalDeclarativeBlock(
    val id: String = UUID.randomUUID().toString(),
    val kind: JournalDeclarativeBlockKind,
    val field: JournalMetricField? = null,
    val title: String? = null,
    val subtitle: String? = null,
    val text: String? = null,
    val icon: String? = null
)

/**
 * Portable `.guanyewidget` / `.guanyewidget.json` reading journal widget package matching iOS `JournalWidgetDefinition`.
 */
@Serializable
data class JournalWidgetDefinition(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val id: String = "widget.${UUID.randomUUID().toString().lowercase()}",
    val name: String,
    val author: String = "第三方作者",
    val version: String = "1.0",
    val summary: String = "",
    val engine: JournalWidgetEngineKind = JournalWidgetEngineKind.DECLARATIVE,
    val supportedSizes: List<JournalWidgetSize> = listOf(JournalWidgetSize.SMALL, JournalWidgetSize.MEDIUM, JournalWidgetSize.LARGE),
    val defaultSize: JournalWidgetSize = JournalWidgetSize.MEDIUM,
    val accentHex: String? = null,
    val backgroundHex: String? = null,
    val useLiquidGlass: Boolean = true,
    val blocks: List<JournalDeclarativeBlock> = emptyList(),
    val htmlTemplate: String? = null,
    val cssTemplate: String? = null,
    val isBuiltInTemplate: Boolean = false
) {
    fun normalizedSize(requested: JournalWidgetSize): JournalWidgetSize =
        if (requested in supportedSizes) requested else defaultSize

    fun normalized(): JournalWidgetDefinition {
        val sizes = supportedSizes.ifEmpty { listOf(JournalWidgetSize.MEDIUM) }
        val resolvedDefault = if (defaultSize in sizes) defaultSize else sizes.first()
        return copy(
            id = id.trim().ifEmpty { "widget.${UUID.randomUUID().toString().lowercase()}" },
            name = name.trim(),
            author = author.trim().ifEmpty { "第三方作者" },
            version = version.trim().ifEmpty { "1.0" },
            supportedSizes = sizes,
            defaultSize = resolvedDefault,
            accentHex = accentHex?.trim()?.takeIf { it.isNotEmpty() },
            backgroundHex = backgroundHex?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val MAX_TEMPLATE_CHARACTERS = 256 * 1024
    }
}

object JournalWidgetCodec {

    fun validate(definition: JournalWidgetDefinition): JournalWidgetDefinition {
        val norm = definition.normalized()
        require(norm.name.isNotBlank()) { "小组件缺少名称（name）" }
        val totalTemplateLen = (norm.htmlTemplate?.length ?: 0) + (norm.cssTemplate?.length ?: 0)
        require(totalTemplateLen <= JournalWidgetDefinition.MAX_TEMPLATE_CHARACTERS) {
            "小组件模板超出 256 KB 体积限制"
        }
        when (norm.engine) {
            JournalWidgetEngineKind.DECLARATIVE ->
                require(norm.blocks.isNotEmpty()) { "小组件内容为空：原生积木需至少 1 个 block" }
            JournalWidgetEngineKind.HTML ->
                require(!norm.htmlTemplate.isNullOrBlank()) { "小组件内容为空：网页模板需填写 htmlTemplate" }
        }
        return norm
    }

    fun exportJson(definition: JournalWidgetDefinition): String {
        val validated = validate(definition).copy(isBuiltInTemplate = false)
        return ThemePackJson.encodeToString(JournalWidgetDefinition.serializer(), validated)
    }

    fun importJson(jsonString: String): JournalWidgetDefinition {
        val decoded = ThemePackJson.decodeFromString(JournalWidgetDefinition.serializer(), jsonString)
        return validate(decoded)
    }

    fun importFile(file: File): JournalWidgetDefinition {
        require(file.isFile) { "小组件文件不存在: ${file.name}" }
        require(file.length() <= 1024 * 1024) { "小组件文件超出 1 MB 限制" }
        return importJson(file.readText(StandardCharsets.UTF_8))
    }

    fun exportFile(definition: JournalWidgetDefinition, outputFile: File): File {
        outputFile.parentFile?.mkdirs()
        outputFile.writeText(exportJson(definition), StandardCharsets.UTF_8)
        return outputFile
    }
}

private fun confinedFile(directory: File, filename: String): File? {
    val clean = filename.trim()
    if (clean.isEmpty() || clean.contains('/') || clean.contains('\\') || clean.contains("..")) return null
    val base = directory.canonicalFile.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
    val candidate = File(directory, clean).canonicalFile
    return if (candidate.path.startsWith(base)) candidate else null
}
