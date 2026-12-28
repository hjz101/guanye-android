package com.novelreader.app.core.reader

import androidx.compose.ui.graphics.Color
import com.novelreader.app.core.model.HighlightRule
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.ChapterTitleThemeConfig
import com.novelreader.app.core.theme.CommentStyleThemeConfig
import com.novelreader.app.core.theme.DialogueHighlightStyle
import com.novelreader.app.core.theme.ImmersiveReadingEffectsConfig
import com.novelreader.app.core.theme.ReaderFontFamily
import com.novelreader.app.core.theme.ReaderHeaderFooterConfig
import com.novelreader.app.core.theme.ReaderPaperTexture
import com.novelreader.app.core.theme.TTSHighlightStyle
import com.novelreader.app.core.theme.ThemeColorUtils
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ReaderTheme(
    val rawValue: String,
    val displayName: String,
    val backgroundHex: String,
    val textHex: String
) {
    @SerialName("day")
    DAY("day", "日间", "#FCFCFC", "#212126"),

    @SerialName("paper")
    PAPER("paper", "纸感", "#F5EBD6", "#3D2E21"),

    @SerialName("green")
    GREEN("green", "护眼", "#CCE8CF", "#1F3624"),

    @SerialName("dark")
    DARK("dark", "夜间", "#1A1A1F", "#C7C7D1"),

    @SerialName("oledBlack")
    OLED_BLACK("oledBlack", "纯黑", "#000000", "#B8B8BF"),

    @SerialName("custom")
    CUSTOM("custom", "自定义", "#F5EBD6", "#3D2E21");

    val id: String get() = rawValue
    val isDark: Boolean get() = this == DARK || this == OLED_BLACK

    companion object {
        val presetCases: List<ReaderTheme> = listOf(DAY, PAPER, GREEN, DARK, OLED_BLACK)

        fun fromRaw(raw: String?): ReaderTheme =
            entries.firstOrNull { it.rawValue.equals(raw, ignoreCase = true) } ?: PAPER
    }
}

@Serializable
enum class ReaderTextAlignment(val rawValue: String, val displayName: String) {
    @SerialName("justified")
    JUSTIFIED("justified", "两端对齐"),

    @SerialName("left")
    LEFT("left", "左对齐"),

    @SerialName("center")
    CENTER("center", "居中");

    companion object {
        fun fromRaw(raw: String?): ReaderTextAlignment =
            entries.firstOrNull { it.rawValue.equals(raw, ignoreCase = true) } ?: JUSTIFIED
    }
}

@Serializable
enum class ReaderSingleColumnWidthMode(
    val rawValue: String,
    val displayName: String,
    val shortName: String,
    val maxContentWidthDp: Float?
) {
    @SerialName("comfortable")
    COMFORTABLE("comfortable", "适中 (680dp)", "适中", 680f),

    @SerialName("wide")
    WIDE("wide", "宽幅 (820dp)", "宽幅", 820f),

    @SerialName("full")
    FULL("full", "铺满", "铺满", null);

    companion object {
        fun fromRaw(raw: String?): ReaderSingleColumnWidthMode =
            entries.firstOrNull { it.rawValue.equals(raw, ignoreCase = true) } ?: COMFORTABLE
    }
}

enum class DialogueBubbleSide(val rawValue: Int) {
    LEFT(0),
    RIGHT(1)
}

/**
 * A single paginated slice of chapter text (1:1 with iOS `PageSlice`).
 * Offsets are UTF-16 character indices inside the chapter's rendered string.
 */
data class PageSlice(
    val pageIndex: Int,
    val startOffset: Int,
    val endOffset: Int,
    val plainTextPreview: String
) {
    val length: Int get() = (endOffset - startOffset).coerceAtLeast(0)
    val range: IntRange get() = startOffset until endOffset
}

data class PageRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

/**
 * Immutable typography & visual configuration for a chapter pagination/render pass,
 * matching iOS `ReaderTypographyConfig.swift` 1:1.
 */
data class ReaderTypographyConfig(
    val fontFamily: ReaderFontFamily = ReaderFontFamily.SYSTEM,
    val customFontName: String? = null,
    val fontSize: Float = 19f,
    val lineSpacing: Float = 8f,
    val paragraphSpacing: Float = 12f,
    val leftMargin: Float = 20f,
    val rightMargin: Float = 20f,
    val verticalInsetTop: Float = 44f,
    val verticalInsetBottom: Float = 40f,
    val letterSpacing: Float = 0f,
    val cjkEditorialKerningEnabled: Boolean = true,
    val firstLineIndentEnabled: Boolean = true,
    val textAlignment: ReaderTextAlignment = ReaderTextAlignment.JUSTIFIED,
    val theme: ReaderTheme = ReaderTheme.PAPER,
    val customBackgroundHex: String? = null,
    val customTextHex: String? = null,
    val linkedBackgroundHex: String? = null,
    val linkedTextHex: String? = null,
    val chapterTitleStyle: ChapterTitleThemeConfig = ChapterTitleThemeConfig.DEFAULT,
    val commentStyle: CommentStyleThemeConfig = CommentStyleThemeConfig.DEFAULT,
    val headerFooterStyle: ReaderHeaderFooterConfig = ReaderHeaderFooterConfig.DEFAULT,
    val chapterTitleCSS: String? = null,
    val commentBubbleCSS: String? = null,
    val godCommentCSS: String? = null,
    val themeAccentHex: String? = null,
    val paperBackgroundImageFilename: String? = null,
    val paperBackgroundBlur: Double = 0.0,
    val paperBackgroundTileMode: Boolean = false,
    val paperBackgroundOverlayOpacity: Double = 0.65,
    val paperTexture: ReaderPaperTexture = ReaderPaperTexture.NONE,
    val paperTextureIntensity: Double = 0.45,
    val dialogueColorHex: String? = null,
    val dialogueHighlightStyle: DialogueHighlightStyle = DialogueHighlightStyle.TEXT_COLOR,
    val dialogueBubbleStripQuotes: Boolean = true,
    val immersiveEffects: ImmersiveReadingEffectsConfig = ImmersiveReadingEffectsConfig.DEFAULT,
    val ttsHighlightStyle: TTSHighlightStyle = TTSHighlightStyle.TINT_PILL,
    val ttsHighlightHex: String? = null,
    val highlightRules: List<HighlightRule> = emptyList(),
    val showFooterTimeAndBattery: Boolean = true,
    val dualColumnInLandscape: Boolean = true,
    val singleColumnWidthMode: ReaderSingleColumnWidthMode = ReaderSingleColumnWidthMode.COMFORTABLE,
    val bionicReadingEnabled: Boolean = false,
    val bionicStrength: Double = 0.45,
    val verticalWritingEnabled: Boolean = false
) {
    val horizontalMargin: Float
        get() = (leftMargin + rightMargin) * 0.5f

    fun resolvedBackgroundColor(palette: AppSkinPalette): Color {
        ThemeColorUtils.parseHexColor(linkedBackgroundHex)?.let { return it }
        if (theme == ReaderTheme.CUSTOM) {
            ThemeColorUtils.parseHexColor(customBackgroundHex)?.let { return it }
        }
        return ThemeColorUtils.parseHexColor(theme.backgroundHex) ?: palette.canvasTop
    }

    fun resolvedTextColor(palette: AppSkinPalette): Color {
        ThemeColorUtils.parseHexColor(linkedTextHex)?.let { return it }
        if (theme == ReaderTheme.CUSTOM) {
            ThemeColorUtils.parseHexColor(customTextHex)?.let { return it }
        }
        return ThemeColorUtils.parseHexColor(theme.textHex) ?: palette.inkPrimary
    }

    fun resolvedSecondaryColor(palette: AppSkinPalette): Color =
        resolvedTextColor(palette).copy(alpha = 0.55f)

    fun resolvedIsDark(palette: AppSkinPalette): Boolean =
        ThemeColorUtils.isPerceivedDark(resolvedBackgroundColor(palette))

    fun resolvedAccentColor(palette: AppSkinPalette): Color =
        ThemeColorUtils.parseHexColor(themeAccentHex) ?: palette.accent
}
