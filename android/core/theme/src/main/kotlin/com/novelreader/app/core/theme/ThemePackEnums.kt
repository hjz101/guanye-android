package com.novelreader.app.core.theme

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Lenient raw-string enum serializer matching iOS `decodeLenientEnum`:
 * an unknown or legacy raw value (e.g. `"frostedCloud"` from older v4 `.qtheme` files)
 * gracefully falls back to [fallback] instead of throwing a deserialization error.
 */
abstract class LenientRawEnumSerializer<E : Enum<E>>(
    serialName: String,
    private val values: Array<E>,
    private val rawValueOf: (E) -> String,
    private val fallback: E
) : KSerializer<E> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor(serialName, PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: E) {
        encoder.encodeString(rawValueOf(value))
    }

    override fun deserialize(decoder: Decoder): E {
        val raw = runCatching { decoder.decodeString() }.getOrNull() ?: return fallback
        return values.firstOrNull { rawValueOf(it) == raw } ?: fallback
    }
}

// MARK: - Core Skin & Glass Enums

object AppSkinKindSerializer : LenientRawEnumSerializer<AppSkinKind>(
    "AppSkinKind", AppSkinKind.entries.toTypedArray(), { it.rawValue }, AppSkinKind.PURE_GLASS
)

@Serializable(with = AppSkinKindSerializer::class)
enum class AppSkinKind(
    val rawValue: String,
    val displayName: String,
    val tagline: String
) {
    PURE_GLASS("pureGlass", "原生清朗", "极净纯色与清透液态玻璃"),
    MIST_CELADON("mistCeladon", "青岚琉璃", "淡青护眼与青瓷液态玻璃"),
    MIDNIGHT_PRISM("midnightPrism", "静谧深海", "冷净画布与深海靛蓝玻璃");

    val id: String get() = rawValue

    companion object {
        fun fromRawValue(raw: String?): AppSkinKind =
            entries.firstOrNull { it.rawValue == raw } ?: PURE_GLASS
    }
}

object GlassMaterialStyleSerializer : LenientRawEnumSerializer<GlassMaterialStyle>(
    "GlassMaterialStyle", GlassMaterialStyle.entries.toTypedArray(), { it.rawValue }, GlassMaterialStyle.CLEAR
)

@Serializable(with = GlassMaterialStyleSerializer::class)
enum class GlassMaterialStyle(
    val rawValue: String,
    val displayName: String
) {
    CLEAR("clear", "清透无底玻璃"),
    REGULAR("regular", "标准液态玻璃"),
    FROSTED("frosted", "柔雾磨砂"),
    SOLID("solid", "实体高对比");

    val id: String get() = rawValue

    companion object {
        fun fromRawValue(raw: String?): GlassMaterialStyle =
            entries.firstOrNull { it.rawValue == raw } ?: CLEAR
    }
}

typealias LiquidGlassMaterialStyle = GlassMaterialStyle

object AppAppearanceModeSerializer : LenientRawEnumSerializer<AppAppearanceMode>(
    "AppAppearanceMode", AppAppearanceMode.entries.toTypedArray(), { it.rawValue }, AppAppearanceMode.SYSTEM
)

@Serializable(with = AppAppearanceModeSerializer::class)
enum class AppAppearanceMode(
    val rawValue: String,
    val displayName: String,
    val shortName: String
) {
    SYSTEM("system", "跟随系统", "跟随系统"),
    LIGHT("light", "始终浅色", "浅色"),
    DARK("dark", "始终深色", "深色");

    val id: String get() = rawValue

    companion object {
        fun fromRawValue(raw: String?): AppAppearanceMode =
            entries.firstOrNull { it.rawValue.equals(raw, ignoreCase = true) } ?: SYSTEM
    }
}

// MARK: - Paper, Title, Dialogue & Chrome Enums

object ReaderPaperTextureSerializer : LenientRawEnumSerializer<ReaderPaperTexture>(
    "ReaderPaperTexture", ReaderPaperTexture.entries.toTypedArray(), { it.rawValue }, ReaderPaperTexture.NONE
)

@Serializable(with = ReaderPaperTextureSerializer::class)
enum class ReaderPaperTexture(
    val rawValue: String,
    val displayName: String,
    val deterministicSeed: ULong
) {
    NONE("none", "无纹理", 1uL),
    XUAN_PAPER("xuanPaper", "宣纸纤维", 0xA11CE501uL),
    KRAFT("kraft", "牛皮纸", 0xB00C2A47uL),
    PARCHMENT("parchment", "羊皮古卷", 0xC4A917E3uL),
    GRID_JOURNAL("gridJournal", "护眼方格", 0xD77F0091uL);

    val id: String get() = rawValue
}

object ChapterTitleAlignmentSerializer : LenientRawEnumSerializer<ChapterTitleAlignment>(
    "ChapterTitleAlignment", ChapterTitleAlignment.entries.toTypedArray(), { it.rawValue }, ChapterTitleAlignment.LEFT
)

@Serializable(with = ChapterTitleAlignmentSerializer::class)
enum class ChapterTitleAlignment(val rawValue: String, val displayName: String) {
    LEFT("left", "左对齐"),
    CENTER("center", "居中");

    val id: String get() = rawValue
}

object ChapterTitleDecorationSerializer : LenientRawEnumSerializer<ChapterTitleDecoration>(
    "ChapterTitleDecoration", ChapterTitleDecoration.entries.toTypedArray(), { it.rawValue }, ChapterTitleDecoration.NONE
)

@Serializable(with = ChapterTitleDecorationSerializer::class)
enum class ChapterTitleDecoration(val rawValue: String, val displayName: String) {
    NONE("none", "无装饰"),
    THIN_LINE("thinLine", "极简细线"),
    DOUBLE_BOOK_LINE("doubleBookLine", "古籍双线"),
    CINNABAR_STAMP("cinnabarStamp", "朱砂印记"),
    BANNER_TINT("bannerTint", "淡底色带"),
    DIAMOND_ORNAMENT("diamondOrnament", "居中菱纹");

    val id: String get() = rawValue
}

object TTSHighlightStyleSerializer : LenientRawEnumSerializer<TTSHighlightStyle>(
    "TTSHighlightStyle", TTSHighlightStyle.entries.toTypedArray(), { it.rawValue }, TTSHighlightStyle.TINT_PILL
)

@Serializable(with = TTSHighlightStyleSerializer::class)
enum class TTSHighlightStyle(val rawValue: String, val displayName: String) {
    TINT_PILL("tintPill", "柔光底块"),
    UNDERLINE("underline", "底部细线"),
    LEFT_BAR("leftBar", "左侧墨条");

    val id: String get() = rawValue
}

object DialogueHighlightStyleSerializer : LenientRawEnumSerializer<DialogueHighlightStyle>(
    "DialogueHighlightStyle", DialogueHighlightStyle.entries.toTypedArray(), { it.rawValue }, DialogueHighlightStyle.TEXT_COLOR
)

@Serializable(with = DialogueHighlightStyleSerializer::class)
enum class DialogueHighlightStyle(
    val rawValue: String,
    val displayName: String,
    val subtitle: String
) {
    TEXT_COLOR("textColor", "文字染色", "保留正文流 · 仅对话文字染色"),
    LIQUID_GLASS_BUBBLES("liquidGlassBubbles", "微信液态气泡", "左右错落 · 液态玻璃聊天气泡"),
    BOOK_QUOTE_BAR("bookQuoteBar", "书卷引文条", "左侧细竖线 · 暖纸淡底零出戏"),
    HIGHLIGHTER_BAND("highlighterBand", "手账荧光划亮", "下半字荧光笔刷 · 原位零重排"),
    LIGHT_NOVEL_BOX("lightNovelBox", "轻小说台词框", "通栏轻玻璃框 · 悬浮角色胶囊"),
    STAGE_SCRIPT("stageScript", "舞台剧本式", "左栏角色名 · 「」台词缩进"),
    MAGAZINE_INTERVIEW("magazineInterview", "杂志访谈式", "细描边轻错落 · 极简刊物留白"),
    CINEMA_SUBTITLE("cinemaSubtitle", "电影字幕风", "居中暖光晕 · 电影台词呼吸感"),
    XUAN_PAPER_SEAL("xuanPaperSeal", "宣纸朱印风", "行首朱砂小圆印 · 古籍宣纸韵"),
    MANGA_WIREFRAME("mangaWireframe", "轻漫分镜框", "细线漫框尖角 · 轻漫分镜节奏"),
    SPEAKER_COLOR_RAIL("speakerColorRail", "极简色道轨", "页边角色色点轨 · 纯书版不移位");

    val id: String get() = rawValue

    val usesBlockContainer: Boolean
        get() = this != TEXT_COLOR && this != HIGHLIGHTER_BAND

    val supportsStripQuotes: Boolean
        get() = when (this) {
            LIQUID_GLASS_BUBBLES, LIGHT_NOVEL_BOX, STAGE_SCRIPT,
            MAGAZINE_INTERVIEW, CINEMA_SUBTITLE, MANGA_WIREFRAME -> true
            TEXT_COLOR, BOOK_QUOTE_BAR, HIGHLIGHTER_BAND,
            XUAN_PAPER_SEAL, SPEAKER_COLOR_RAIL -> false
        }
}

object ThemeTitleFontStyleSerializer : LenientRawEnumSerializer<ThemeTitleFontStyle>(
    "ThemeTitleFontStyle", ThemeTitleFontStyle.entries.toTypedArray(), { it.rawValue }, ThemeTitleFontStyle.SYSTEM_MODERN
)

@Serializable(with = ThemeTitleFontStyleSerializer::class)
enum class ThemeTitleFontStyle(val rawValue: String, val displayName: String) {
    SYSTEM_MODERN("systemModern", "现代无衬线"),
    BOOK_SERIF("bookSerif", "书房宋体"),
    ROUNDED("rounded", "圆润柔和");

    val id: String get() = rawValue
}

object ThemeListDensitySerializer : LenientRawEnumSerializer<ThemeListDensity>(
    "ThemeListDensity", ThemeListDensity.entries.toTypedArray(), { it.rawValue }, ThemeListDensity.STANDARD
)

@Serializable(with = ThemeListDensitySerializer::class)
enum class ThemeListDensity(
    val rawValue: String,
    val displayName: String,
    val rowVerticalPaddingDp: Float
) {
    COMPACT("compact", "紧凑", 9f),
    STANDARD("standard", "标准", 13f),
    AIRY("airy", "舒展", 16f);

    val id: String get() = rawValue
}

object ReaderHeaderFooterStyleSerializer : LenientRawEnumSerializer<ReaderHeaderFooterStyle>(
    "ReaderHeaderFooterStyle", ReaderHeaderFooterStyle.entries.toTypedArray(), { it.rawValue }, ReaderHeaderFooterStyle.MINIMAL
)

@Serializable(with = ReaderHeaderFooterStyleSerializer::class)
enum class ReaderHeaderFooterStyle(val rawValue: String, val displayName: String) {
    MINIMAL("minimal", "极简无框"),
    GLASS_CAPSULE("glassCapsule", "液态微胶囊");

    val id: String get() = rawValue
}

object ReaderProgressBarStyleSerializer : LenientRawEnumSerializer<ReaderProgressBarStyle>(
    "ReaderProgressBarStyle", ReaderProgressBarStyle.entries.toTypedArray(), { it.rawValue }, ReaderProgressBarStyle.HAIRLINE
)

@Serializable(with = ReaderProgressBarStyleSerializer::class)
enum class ReaderProgressBarStyle(val rawValue: String, val displayName: String) {
    HAIRLINE("hairline", "发丝细线"),
    CHAPTER_TICKS("chapterTicks", "章节刻度"),
    GLOW_CAPSULE("glowCapsule", "柔光胶囊"),
    HIDDEN("hidden", "隐藏");

    val id: String get() = rawValue
}

object ReaderTextAlignmentModeSerializer : LenientRawEnumSerializer<ReaderTextAlignmentMode>(
    "ReaderTextAlignmentMode", ReaderTextAlignmentMode.entries.toTypedArray(), { it.rawValue }, ReaderTextAlignmentMode.JUSTIFIED
)

@Serializable(with = ReaderTextAlignmentModeSerializer::class)
enum class ReaderTextAlignmentMode(val rawValue: String, val displayName: String) {
    JUSTIFIED("justified", "两端对齐"),
    LEADING("leading", "左对齐");

    val id: String get() = rawValue
}

object ReaderMarginSlotSerializer : LenientRawEnumSerializer<ReaderMarginSlot>(
    "ReaderMarginSlot", ReaderMarginSlot.entries.toTypedArray(), { it.rawValue }, ReaderMarginSlot.NONE
)

@Serializable(with = ReaderMarginSlotSerializer::class)
enum class ReaderMarginSlot(val rawValue: String, val displayName: String) {
    NONE("none", "留空"),
    BOOK_TITLE("bookTitle", "书名"),
    CHAPTER_TITLE("chapterTitle", "章节名"),
    PROGRESS_PERCENT("progressPercent", "进度 %"),
    PAGE_NUMBER("pageNumber", "页码"),
    TIME("time", "时间"),
    BATTERY("battery", "电量"),
    TIME_AND_BATTERY("timeAndBattery", "时间+电量");

    val id: String get() = rawValue
}

object ReaderMarginLayoutModeSerializer : LenientRawEnumSerializer<ReaderMarginLayoutMode>(
    "ReaderMarginLayoutMode", ReaderMarginLayoutMode.entries.toTypedArray(), { it.rawValue }, ReaderMarginLayoutMode.CLASSIC_GRID
)

@Serializable(with = ReaderMarginLayoutModeSerializer::class)
enum class ReaderMarginLayoutMode(val rawValue: String, val displayName: String) {
    CLASSIC_GRID("classicGrid", "经典六宫格"),
    FREE_CANVAS("freeCanvas", "自由拖拽");

    val id: String get() = rawValue
}

enum class ReaderFreeWidgetCategory(val displayName: String) {
    BASIC("基础"),
    PROGRESS("进度"),
    TIME("时间"),
    BATTERY("电池"),
    DURATION("阅读时长"),
    OTHER("其他")
}

object ReaderFreeWidgetKindSerializer : LenientRawEnumSerializer<ReaderFreeWidgetKind>(
    "ReaderFreeWidgetKind", ReaderFreeWidgetKind.entries.toTypedArray(), { it.rawValue }, ReaderFreeWidgetKind.CHAPTER_TITLE
)

@Serializable(with = ReaderFreeWidgetKindSerializer::class)
enum class ReaderFreeWidgetKind(
    val rawValue: String,
    val displayName: String,
    val category: ReaderFreeWidgetCategory
) {
    BOOK_TITLE("bookTitle", "书名", ReaderFreeWidgetCategory.BASIC),
    CHAPTER_TITLE("chapterTitle", "章节名", ReaderFreeWidgetCategory.BASIC),
    CHAPTER_TITLE_SHORT("chapterTitleShort", "章节名(简短)", ReaderFreeWidgetCategory.BASIC),
    CHAPTER_PAGE_RATIO("pageNumber", "本章进度", ReaderFreeWidgetCategory.PROGRESS),
    CHAPTER_PAGE_TEXT("chapterPageText", "本章进度(文字)", ReaderFreeWidgetCategory.PROGRESS),
    TOTAL_PROGRESS("progressPercent", "总进度", ReaderFreeWidgetCategory.PROGRESS),
    PROGRESS_BAR("progressBar", "进度条", ReaderFreeWidgetCategory.PROGRESS),
    CHAPTER_COUNT("chapterCount", "章节数", ReaderFreeWidgetCategory.PROGRESS),
    CHAPTER_COUNT_SHORT("chapterCountShort", "章节(简短)", ReaderFreeWidgetCategory.PROGRESS),
    TIME("time", "当前时间", ReaderFreeWidgetCategory.TIME),
    TIME_WITH_SECONDS("timeWithSeconds", "时间(含秒)", ReaderFreeWidgetCategory.TIME),
    CURRENT_DATE("currentDate", "当前日期", ReaderFreeWidgetCategory.TIME),
    CUSTOM_DATE_FORMAT("customDateFormat", "自定义日期格式", ReaderFreeWidgetCategory.TIME),
    WEEKDAY("weekday", "星期", ReaderFreeWidgetCategory.TIME),
    BATTERY_PERCENT("batteryPercent", "电量", ReaderFreeWidgetCategory.BATTERY),
    BATTERY("battery", "电量图标", ReaderFreeWidgetCategory.BATTERY),
    BATTERY_ICON_WITH_NUMBER("batteryIconWithNumber", "电量图标(数字)", ReaderFreeWidgetCategory.BATTERY),
    BATTERY_BAR("batteryBar", "电量条", ReaderFreeWidgetCategory.BATTERY),
    TIME_AND_BATTERY("timeAndBattery", "时间+电量", ReaderFreeWidgetCategory.BATTERY),
    READING_DURATION("readingDuration", "阅读时长", ReaderFreeWidgetCategory.DURATION),
    REMAINING_TIME("remainingTime", "剩余时间", ReaderFreeWidgetCategory.DURATION),
    CUSTOM_TEXT("customText", "自定义文本", ReaderFreeWidgetCategory.OTHER);

    val id: String get() = rawValue
    val isBarKind: Boolean get() = this == PROGRESS_BAR || this == BATTERY_BAR
    val needsSecondTicker: Boolean get() = this == TIME_WITH_SECONDS
    val needsClockTicker: Boolean
        get() = category == ReaderFreeWidgetCategory.TIME ||
            category == ReaderFreeWidgetCategory.BATTERY ||
            this == READING_DURATION

    companion object {
        fun fromSlot(slot: ReaderMarginSlot): ReaderFreeWidgetKind? = when (slot) {
            ReaderMarginSlot.NONE -> null
            ReaderMarginSlot.BOOK_TITLE -> BOOK_TITLE
            ReaderMarginSlot.CHAPTER_TITLE -> CHAPTER_TITLE
            ReaderMarginSlot.PROGRESS_PERCENT -> TOTAL_PROGRESS
            ReaderMarginSlot.PAGE_NUMBER -> CHAPTER_PAGE_RATIO
            ReaderMarginSlot.TIME -> TIME
            ReaderMarginSlot.BATTERY -> BATTERY
            ReaderMarginSlot.TIME_AND_BATTERY -> TIME_AND_BATTERY
        }
    }
}

object ReaderMarginHorizontalAnchorSerializer : LenientRawEnumSerializer<ReaderMarginHorizontalAnchor>(
    "ReaderMarginHorizontalAnchor", ReaderMarginHorizontalAnchor.entries.toTypedArray(), { it.rawValue }, ReaderMarginHorizontalAnchor.LEADING
)

@Serializable(with = ReaderMarginHorizontalAnchorSerializer::class)
enum class ReaderMarginHorizontalAnchor(val rawValue: String, val displayName: String) {
    LEADING("leading", "左对齐"),
    CENTER("center", "居中"),
    TRAILING("trailing", "右对齐");

    val id: String get() = rawValue
}

// MARK: - Comment & Settings Card Enums

object CommentBubbleStyleSerializer : LenientRawEnumSerializer<CommentBubbleStyle>(
    "CommentBubbleStyle", CommentBubbleStyle.entries.toTypedArray(), { it.rawValue }, CommentBubbleStyle.BRACKETS
)

@Serializable(with = CommentBubbleStyleSerializer::class)
enum class CommentBubbleStyle(val rawValue: String, val displayName: String) {
    BRACKETS("brackets", "古籍括弧"),
    CAPSULE("capsule", "圆角胶囊"),
    STAMP("stamp", "方形印章"),
    MINIMAL("minimal", "极简角标");

    val id: String get() = rawValue
}

object GodCommentCardStyleSerializer : LenientRawEnumSerializer<GodCommentCardStyle>(
    "GodCommentCardStyle", GodCommentCardStyle.entries.toTypedArray(), { it.rawValue }, GodCommentCardStyle.ACCENT_BAR
)

@Serializable(with = GodCommentCardStyleSerializer::class)
enum class GodCommentCardStyle(val rawValue: String, val displayName: String) {
    ACCENT_BAR("accentBar", "竖线引用"),
    TINTED_CARD("tintedCard", "淡底卡片"),
    CLASSIC_BOX("classicBox", "古籍批注框");

    val id: String get() = rawValue
}

object ChapterCommentBarStyleSerializer : LenientRawEnumSerializer<ChapterCommentBarStyle>(
    "ChapterCommentBarStyle", ChapterCommentBarStyle.entries.toTypedArray(), { it.rawValue }, ChapterCommentBarStyle.LIQUID_GLASS
)

@Serializable(with = ChapterCommentBarStyleSerializer::class)
enum class ChapterCommentBarStyle(val rawValue: String, val displayName: String) {
    LIQUID_GLASS("liquidGlass", "液态玻璃"),
    FROSTED_CARD("frostedCard", "磨砂卡片"),
    PAPER_CARD("paperCard", "纸面卡片"),
    MINIMAL_BANNER("minimalBanner", "极简横条");

    val id: String get() = rawValue
}

object SettingsIconBadgeStyleSerializer : LenientRawEnumSerializer<SettingsIconBadgeStyle>(
    "SettingsIconBadgeStyle", SettingsIconBadgeStyle.entries.toTypedArray(), { it.rawValue }, SettingsIconBadgeStyle.TINTED_ROUNDED
)

@Serializable(with = SettingsIconBadgeStyleSerializer::class)
enum class SettingsIconBadgeStyle(val rawValue: String, val displayName: String) {
    TINTED_ROUNDED("tintedRounded", "浅色方框"),
    GLASS_CIRCLE("glassCircle", "液态圆球"),
    OUTLINE("outline", "细线描边"),
    PLAIN("plain", "纯净无框");

    val id: String get() = rawValue
}

object SettingsCardDecorationPositionSerializer : LenientRawEnumSerializer<SettingsCardDecorationPosition>(
    "SettingsCardDecorationPosition", SettingsCardDecorationPosition.entries.toTypedArray(), { it.rawValue }, SettingsCardDecorationPosition.TOP_TRAILING
)

@Serializable(with = SettingsCardDecorationPositionSerializer::class)
enum class SettingsCardDecorationPosition(val rawValue: String, val displayName: String) {
    TOP_TRAILING("topTrailing", "右上角花"),
    BOTTOM_TRAILING("bottomTrailing", "右下角花"),
    TOP_LEADING("topLeading", "左上角花"),
    HEADER_STRIP("headerStrip", "顶边装饰");

    val id: String get() = rawValue
}

object SettingsCardOrnamentDisplayModeSerializer : LenientRawEnumSerializer<SettingsCardOrnamentDisplayMode>(
    "SettingsCardOrnamentDisplayMode", SettingsCardOrnamentDisplayMode.entries.toTypedArray(), { it.rawValue }, SettingsCardOrnamentDisplayMode.CORNER_PERCH
)

@Serializable(with = SettingsCardOrnamentDisplayModeSerializer::class)
enum class SettingsCardOrnamentDisplayMode(val rawValue: String, val displayName: String) {
    CORNER_PERCH("cornerPerch", "骑角不挡字"),
    SUBTLE_WATERMARK("subtleWatermark", "柔和底纹"),
    LARGE_CARDS_ONLY("largeCardsOnly", "仅饰大卡");

    val id: String get() = rawValue
}

object CardNineSliceModeSerializer : LenientRawEnumSerializer<CardNineSliceMode>(
    "CardNineSliceMode", CardNineSliceMode.entries.toTypedArray(), { it.rawValue }, CardNineSliceMode.NINE_SLICE
)

@Serializable(with = CardNineSliceModeSerializer::class)
enum class CardNineSliceMode(val rawValue: String, val displayName: String) {
    NINE_SLICE("nineSlice", "九宫格拉伸"),
    STRETCH("stretch", "整图拉伸"),
    COVER("cover", "等比铺满");

    val id: String get() = rawValue
}

// MARK: - Book Detail, Font & Asset Enums

object BookDetailLayoutStyleSerializer : LenientRawEnumSerializer<BookDetailLayoutStyle>(
    "BookDetailLayoutStyle", BookDetailLayoutStyle.entries.toTypedArray(), { it.rawValue }, BookDetailLayoutStyle.BENTO
)

@Serializable(with = BookDetailLayoutStyleSerializer::class)
enum class BookDetailLayoutStyle(val rawValue: String, val displayName: String, val shortDescription: String) {
    BENTO("bento", "Bento 看板", "模块化拼图卡片，一屏总览核心信息"),
    CENTERED("centered", "居中封帧", "大号居中硬壳书封，最大化留白与主题壁纸");

    val id: String get() = rawValue
}

object BookDetailModuleIDSerializer : LenientRawEnumSerializer<BookDetailModuleID>(
    "BookDetailModuleID", BookDetailModuleID.entries.toTypedArray(), { it.rawValue }, BookDetailModuleID.HERO
)

@Serializable(with = BookDetailModuleIDSerializer::class)
enum class BookDetailModuleID(val rawValue: String, val cssSelector: String, val displayName: String) {
    HERO("hero", ".bd-hero", "书籍头图"),
    CUSTOM_CARD("customCard", ".bd-custom-card", "自定义 HTML 卡片"),
    METRICS("metrics", ".bd-metrics", "核心数据指标"),
    TAGS("tags", ".bd-tags", "横滑标签胶囊"),
    TOC("toc", ".bd-toc", "目录模块"),
    COMMENTS("comments", ".bd-comments", "书评与源站扩展"),
    INTRO("intro", ".bd-intro", "作品简介"),
    CHARACTERS("characters", ".bd-characters", "AI 人物与看点"),
    SOURCES("sources", ".bd-sources", "多书源切换");

    val id: String get() = rawValue
}

object BookDetailMetricIDSerializer : LenientRawEnumSerializer<BookDetailMetricID>(
    "BookDetailMetricID", BookDetailMetricID.entries.toTypedArray(), { it.rawValue }, BookDetailMetricID.WORDS
)

@Serializable(with = BookDetailMetricIDSerializer::class)
enum class BookDetailMetricID(val rawValue: String, val cssSelector: String) {
    WORDS("words", ".bd-metric-words"),
    CHAPTERS("chapters", ".bd-metric-chapters"),
    SOURCES("sources", ".bd-metric-sources"),
    STATUS("status", ".bd-metric-status");

    val id: String get() = rawValue
}

object ReaderFontFamilySerializer : LenientRawEnumSerializer<ReaderFontFamily>(
    "ReaderFontFamily", ReaderFontFamily.entries.toTypedArray(), { it.rawValue }, ReaderFontFamily.SYSTEM
)

@Serializable(with = ReaderFontFamilySerializer::class)
enum class ReaderFontFamily(val rawValue: String, val displayName: String) {
    SYSTEM("system", "系统默认"),
    SONGTI("songti", "宋体"),
    KAITI("kaiti", "楷体"),
    PINGFANG("pingfang", "苹方");

    val id: String get() = rawValue
}

object ThemeAssetKindSerializer : LenientRawEnumSerializer<ThemeAssetKind>(
    "ThemeAssetKind", ThemeAssetKind.entries.toTypedArray(), { it.rawValue }, ThemeAssetKind.WALLPAPER
)

@Serializable(with = ThemeAssetKindSerializer::class)
enum class ThemeAssetKind(val rawValue: String, val displayName: String) {
    WALLPAPER("wallpaper", "壁纸"),
    TEXTURE("texture", "底纹"),
    ICON("icon", "图标"),
    SVG("svg", "SVG 装饰"),
    CSS("css", "CSS 样式");

    val id: String get() = rawValue
}

object AppGlobalFontPresetSerializer : LenientRawEnumSerializer<AppGlobalFontPreset>(
    "AppGlobalFontPreset", AppGlobalFontPreset.entries.toTypedArray(), { it.rawValue }, AppGlobalFontPreset.FOLLOW_THEME
)

@Serializable(with = AppGlobalFontPresetSerializer::class)
enum class AppGlobalFontPreset(val rawValue: String, val displayName: String) {
    FOLLOW_THEME("followTheme", "跟随主题"),
    SYSTEM_DEFAULT("systemDefault", "系统默认"),
    ROUNDED("rounded", "圆润黑体"),
    SERIF("serif", "经典宋体"),
    KAI("kai", "楷体手写"),
    FANGSONG("fangsong", "仿宋清雅"),
    MONOSPACED("monospaced", "等宽字体"),
    CUSTOM("custom", "自定义字体");

    val id: String get() = rawValue
}
