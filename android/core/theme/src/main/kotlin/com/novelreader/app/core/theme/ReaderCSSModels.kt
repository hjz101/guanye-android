package com.novelreader.app.core.theme

import androidx.compose.ui.graphics.Color
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// MARK: - CSS Value Types (1:1 with iOS ReaderCSSModels.swift)

sealed interface CSSLength {
    data class Points(val value: Float) : CSSLength
    data class Percent(val value: Float) : CSSLength

    fun resolve(relativeTo: Float): Float = when (this) {
        is Points -> value
        is Percent -> relativeTo * (value / 100f)
    }
}

data class CSSEdgeInsets(
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
    val left: Float = 0f
) {
    val hasAnyPositive: Boolean get() = top > 0f || right > 0f || bottom > 0f || left > 0f

    companion object {
        val ZERO = CSSEdgeInsets()
    }
}

enum class CSSBorderLineStyle(val rawValue: String) {
    NONE("none"),
    SOLID("solid"),
    DASHED("dashed"),
    DOTTED("dotted"),
    DOUBLE("double");

    companion object {
        fun fromRawValue(raw: String): CSSBorderLineStyle? =
            entries.firstOrNull { it.rawValue.equals(raw, ignoreCase = true) }
    }
}

data class CSSBorderEdge(
    val width: Float = 0f,
    val style: CSSBorderLineStyle = CSSBorderLineStyle.NONE,
    val color: CSSColorToken? = null
) {
    val isVisible: Boolean get() = width > 0.05f && style != CSSBorderLineStyle.NONE
}

data class CSSBorders(
    val top: CSSBorderEdge = CSSBorderEdge(),
    val right: CSSBorderEdge = CSSBorderEdge(),
    val bottom: CSSBorderEdge = CSSBorderEdge(),
    val left: CSSBorderEdge = CSSBorderEdge()
) {
    val hasAny: Boolean get() = top.isVisible || right.isVisible || bottom.isVisible || left.isVisible
    val isUniform: Boolean get() = top == right && right == bottom && bottom == left
}

sealed interface CSSColorToken {
    data class Rgba(val r: Float, val g: Float, val b: Float, val a: Float) : CSSColorToken
    data class Variable(val name: String) : CSSColorToken
    data object Clear : CSSColorToken

    fun resolveColor(accent: Color, ink: Color, secondaryInk: Color, paper: Color): Color = when (this) {
        is Rgba -> Color(
            red = r.coerceIn(0f, 1f),
            green = g.coerceIn(0f, 1f),
            blue = b.coerceIn(0f, 1f),
            alpha = a.coerceIn(0f, 1f)
        )
        Clear -> Color.Transparent
        is Variable -> when (name.lowercase()) {
            "--accent" -> accent
            "--ink" -> ink
            "--ink-secondary" -> secondaryInk
            "--paper" -> paper
            else -> accent
        }
    }
}

data class CSSGradient(
    val angleDegrees: Float = 90f,
    val stops: List<CSSColorToken>
)

data class CSSShadow(
    val offsetX: Float,
    val offsetY: Float,
    val blur: Float,
    val color: CSSColorToken
)

sealed interface CSSBackgroundSize {
    data object Stretch : CSSBackgroundSize
    data object Contain : CSSBackgroundSize
    data object Cover : CSSBackgroundSize
    data object Auto : CSSBackgroundSize
    data class Explicit(val width: CSSLength?, val height: CSSLength?) : CSSBackgroundSize
}

data class CSSBackgroundPosition(
    val horizontalFraction: Float = 0.5f,
    val verticalFraction: Float = 0.5f,
    val offsetX: Float? = null,
    val offsetY: Float? = null
) {
    companion object {
        val CENTER = CSSBackgroundPosition(0.5f, 0.5f)
        val BOTTOM_CENTER = CSSBackgroundPosition(0.5f, 1.0f)
        val TOP_LEFT = CSSBackgroundPosition(0.0f, 0.0f)
    }
}

enum class CSSBackgroundRepeat(val rawValue: String) {
    NO_REPEAT("no-repeat"),
    REPEAT_ALL("repeat"),
    REPEAT_X("repeat-x"),
    REPEAT_Y("repeat-y");

    companion object {
        fun fromRawValue(raw: String): CSSBackgroundRepeat =
            entries.firstOrNull { it.rawValue.equals(raw, ignoreCase = true) } ?: NO_REPEAT
    }
}

enum class CSSTextAlignment {
    LEFT, CENTER, RIGHT
}

data class CSSPseudoContent(
    val text: String? = null,
    val color: CSSColorToken? = null
)

data class CSSStyleBlock(
    val color: CSSColorToken? = null,
    val fontSize: CSSLength? = null,
    val fontSizeEm: Float? = null,
    val fontWeight: Int? = null,
    val isItalic: Boolean? = null,
    val fontFamilyName: String? = null,
    val letterSpacing: Float? = null,
    val lineHeight: Float? = null,
    val textAlignment: CSSTextAlignment? = null,
    val opacity: Float? = null,
    val baselineOffset: Float? = null,
    val backgroundColor: CSSColorToken? = null,
    val backgroundGradient: CSSGradient? = null,
    val backgroundSVGXML: String? = null,
    val backgroundImageData: ByteArray? = null,
    val clearsBackgroundImage: Boolean = false,
    val backgroundSize: CSSBackgroundSize = CSSBackgroundSize.Stretch,
    val backgroundPosition: CSSBackgroundPosition = CSSBackgroundPosition.CENTER,
    val backgroundRepeat: CSSBackgroundRepeat = CSSBackgroundRepeat.NO_REPEAT,
    val svgCapInsets: CSSEdgeInsets? = null,
    val borders: CSSBorders = CSSBorders(),
    val borderRadius: Float? = null,
    val borderRadiusIsCapsule: Boolean = false,
    val padding: CSSEdgeInsets = CSSEdgeInsets.ZERO,
    val margin: CSSEdgeInsets = CSSEdgeInsets.ZERO,
    val shadow: CSSShadow? = null,
    val width: Float? = null,
    val minWidth: Float? = null,
    val height: Float? = null,
    val minHeight: Float? = null,
    val bubbleScale: Float = 1.0f,
    val textOffsetX: Float = 0f,
    val textOffsetY: Float = 0f,
    val prefersSplitHeading: Boolean = false,
    val contentOverride: String? = null,
    val before: CSSPseudoContent = CSSPseudoContent(),
    val after: CSSPseudoContent = CSSPseudoContent()
) {
    val hasBoxDecoration: Boolean
        get() = backgroundColor != null || backgroundGradient != null ||
            backgroundSVGXML != null || backgroundImageData != null ||
            borders.hasAny || shadow != null

    val hasExplicitBubbleGeometry: Boolean
        get() = width != null || minWidth != null || height != null || minHeight != null ||
            abs(bubbleScale - 1.0f) > 0.005f || abs(textOffsetX) > 0.05f || abs(textOffsetY) > 0.05f

    data class CommentBubbleMetrics(
        val width: Float,
        val height: Float,
        val textShiftX: Float,
        val textShiftY: Float
    )

    fun resolvedCommentBubbleMetrics(textWidth: Float, ascent: Float, descent: Float): CommentBubbleMetrics {
        val scale = bubbleScale.coerceIn(0.5f, 2.5f)
        val padLeft = if (hasBoxDecoration) max(4.0f, padding.left) else padding.left
        val padRight = if (hasBoxDecoration) max(4.0f, padding.right) else padding.right
        val padTop = if (hasBoxDecoration) max(1.5f, padding.top) else padding.top
        val padBottom = if (hasBoxDecoration) max(1.5f, padding.bottom) else padding.bottom

        val textHeight = max(1f, ascent + descent)
        val naturalHeight = textHeight + padTop + padBottom
        val naturalWidth = textWidth + padLeft + padRight

        val baseHeight = if (height != null && height > 0f) height else max(naturalHeight, minHeight ?: 0f)
        val baseWidth = if (width != null && width > 0f) {
            width
        } else {
            val minAutoW = if (hasBoxDecoration) max(18.0f, baseHeight) else 0f
            max(max(naturalWidth, minWidth ?: 0f), minAutoW)
        }

        val resolvedWidth = max(8f, baseWidth * scale)
        val resolvedHeight = max(8f, baseHeight * scale)
        val padShiftX = (padLeft - padRight) * 0.5f * scale
        val padShiftY = (padTop - padBottom) * 0.5f * scale

        return CommentBubbleMetrics(
            width = resolvedWidth,
            height = resolvedHeight,
            textShiftX = padShiftX + textOffsetX,
            textShiftY = padShiftY + textOffsetY
        )
    }

    fun resolvedFontSize(baseFontSize: Float, fallback: Float): Float {
        fontSizeEm?.let { return (baseFontSize * it).coerceIn(6f, 54f) }
        fontSize?.let { return it.resolve(baseFontSize).coerceIn(6f, 54f) }
        return fallback
    }

    fun resolvedCornerRadius(height: Float): Float {
        if (borderRadiusIsCapsule) return height * 0.5f
        val r = borderRadius ?: return 0f
        return r.coerceIn(0f, height * 0.5f)
    }

    fun merge(other: CSSStyleBlock): CSSStyleBlock {
        var nextFontSize = fontSize
        var nextFontSizeEm = fontSizeEm
        if (other.fontSize != null) {
            nextFontSize = other.fontSize
            nextFontSizeEm = null
        }
        if (other.fontSizeEm != null) {
            nextFontSizeEm = other.fontSizeEm
            nextFontSize = null
        }

        var nextBgGradient = backgroundGradient
        var nextBgSVG = backgroundSVGXML
        var nextBgImage = backgroundImageData
        var nextClearsBg = clearsBackgroundImage
        if (other.clearsBackgroundImage) {
            nextBgGradient = null
            nextBgSVG = null
            nextBgImage = null
            nextClearsBg = true
        }
        if (other.backgroundGradient != null) {
            nextBgGradient = other.backgroundGradient
            nextClearsBg = false
        }
        if (other.backgroundSVGXML != null) {
            nextBgSVG = other.backgroundSVGXML
            nextBgImage = null
            nextClearsBg = false
        }
        if (other.backgroundImageData != null) {
            nextBgImage = other.backgroundImageData
            nextBgSVG = null
            nextClearsBg = false
        }

        val mergedBorders = CSSBorders(
            top = if (other.borders.top.style != CSSBorderLineStyle.NONE || other.borders.top.width > 0f) other.borders.top else borders.top,
            right = if (other.borders.right.style != CSSBorderLineStyle.NONE || other.borders.right.width > 0f) other.borders.right else borders.right,
            bottom = if (other.borders.bottom.style != CSSBorderLineStyle.NONE || other.borders.bottom.width > 0f) other.borders.bottom else borders.bottom,
            left = if (other.borders.left.style != CSSBorderLineStyle.NONE || other.borders.left.width > 0f) other.borders.left else borders.left
        )

        val mergedPadding = CSSEdgeInsets(
            top = if (other.padding.top > 0f) other.padding.top else padding.top,
            right = if (other.padding.right > 0f) other.padding.right else padding.right,
            bottom = if (other.padding.bottom > 0f) other.padding.bottom else padding.bottom,
            left = if (other.padding.left > 0f) other.padding.left else padding.left
        )

        val mergedMargin = CSSEdgeInsets(
            top = if (other.margin.top != 0f) other.margin.top else margin.top,
            right = if (other.margin.right != 0f) other.margin.right else margin.right,
            bottom = if (other.margin.bottom != 0f) other.margin.bottom else margin.bottom,
            left = if (other.margin.left != 0f) other.margin.left else margin.left
        )

        return copy(
            color = other.color ?: color,
            fontSize = nextFontSize,
            fontSizeEm = nextFontSizeEm,
            fontWeight = other.fontWeight ?: fontWeight,
            isItalic = other.isItalic ?: isItalic,
            fontFamilyName = other.fontFamilyName ?: fontFamilyName,
            letterSpacing = other.letterSpacing ?: letterSpacing,
            lineHeight = other.lineHeight ?: lineHeight,
            textAlignment = other.textAlignment ?: textAlignment,
            opacity = other.opacity ?: opacity,
            baselineOffset = other.baselineOffset ?: baselineOffset,
            backgroundColor = other.backgroundColor ?: backgroundColor,
            backgroundGradient = nextBgGradient,
            backgroundSVGXML = nextBgSVG,
            backgroundImageData = nextBgImage,
            clearsBackgroundImage = nextClearsBg,
            backgroundSize = if (other.backgroundSize != CSSBackgroundSize.Stretch) other.backgroundSize else backgroundSize,
            backgroundPosition = if (other.backgroundPosition != CSSBackgroundPosition.CENTER) other.backgroundPosition else backgroundPosition,
            backgroundRepeat = if (other.backgroundRepeat != CSSBackgroundRepeat.NO_REPEAT) other.backgroundRepeat else backgroundRepeat,
            svgCapInsets = other.svgCapInsets ?: svgCapInsets,
            borders = mergedBorders,
            borderRadius = other.borderRadius ?: borderRadius,
            borderRadiusIsCapsule = borderRadiusIsCapsule || other.borderRadiusIsCapsule,
            padding = mergedPadding,
            margin = mergedMargin,
            shadow = other.shadow ?: shadow,
            width = other.width ?: width,
            minWidth = other.minWidth ?: minWidth,
            height = other.height ?: height,
            minHeight = other.minHeight ?: minHeight,
            bubbleScale = if (abs(other.bubbleScale - 1.0f) > 0.005f) other.bubbleScale else bubbleScale,
            textOffsetX = if (abs(other.textOffsetX) > 0.005f) other.textOffsetX else textOffsetX,
            textOffsetY = if (abs(other.textOffsetY) > 0.005f) other.textOffsetY else textOffsetY,
            prefersSplitHeading = prefersSplitHeading || other.prefersSplitHeading,
            contentOverride = other.contentOverride ?: contentOverride,
            before = CSSPseudoContent(
                text = other.before.text ?: before.text,
                color = other.before.color ?: before.color
            ),
            after = CSSPseudoContent(
                text = other.after.text ?: after.text,
                color = other.after.color ?: after.color
            )
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CSSStyleBlock) return false
        return color == other.color &&
            fontSize == other.fontSize &&
            fontSizeEm == other.fontSizeEm &&
            fontWeight == other.fontWeight &&
            isItalic == other.isItalic &&
            fontFamilyName == other.fontFamilyName &&
            letterSpacing == other.letterSpacing &&
            lineHeight == other.lineHeight &&
            textAlignment == other.textAlignment &&
            opacity == other.opacity &&
            baselineOffset == other.baselineOffset &&
            backgroundColor == other.backgroundColor &&
            backgroundGradient == other.backgroundGradient &&
            backgroundSVGXML == other.backgroundSVGXML &&
            ((backgroundImageData == null && other.backgroundImageData == null) ||
                (backgroundImageData != null && other.backgroundImageData != null && backgroundImageData.contentEquals(other.backgroundImageData))) &&
            clearsBackgroundImage == other.clearsBackgroundImage &&
            backgroundSize == other.backgroundSize &&
            backgroundPosition == other.backgroundPosition &&
            backgroundRepeat == other.backgroundRepeat &&
            svgCapInsets == other.svgCapInsets &&
            borders == other.borders &&
            borderRadius == other.borderRadius &&
            borderRadiusIsCapsule == other.borderRadiusIsCapsule &&
            padding == other.padding &&
            margin == other.margin &&
            shadow == other.shadow &&
            width == other.width &&
            minWidth == other.minWidth &&
            height == other.height &&
            minHeight == other.minHeight &&
            bubbleScale == other.bubbleScale &&
            textOffsetX == other.textOffsetX &&
            textOffsetY == other.textOffsetY &&
            prefersSplitHeading == other.prefersSplitHeading &&
            contentOverride == other.contentOverride &&
            before == other.before &&
            after == other.after
    }

    override fun hashCode(): Int {
        var result = color?.hashCode() ?: 0
        result = 31 * result + (fontSize?.hashCode() ?: 0)
        result = 31 * result + (fontSizeEm?.hashCode() ?: 0)
        result = 31 * result + (fontWeight ?: 0)
        result = 31 * result + (isItalic?.hashCode() ?: 0)
        result = 31 * result + (fontFamilyName?.hashCode() ?: 0)
        result = 31 * result + (backgroundColor?.hashCode() ?: 0)
        result = 31 * result + (backgroundGradient?.hashCode() ?: 0)
        result = 31 * result + (backgroundSVGXML?.hashCode() ?: 0)
        result = 31 * result + (backgroundImageData?.contentHashCode() ?: 0)
        result = 31 * result + borders.hashCode()
        result = 31 * result + (borderRadius?.hashCode() ?: 0)
        result = 31 * result + padding.hashCode()
        result = 31 * result + margin.hashCode()
        result = 31 * result + before.hashCode()
        result = 31 * result + after.hashCode()
        return result
    }
}

data class ReaderCSSDiagnostic(
    val id: String = UUID.randomUUID().toString(),
    val line: Int,
    val severity: Severity,
    val message: String
) {
    enum class Severity(val rawValue: String) { WARNING("warning"), ERROR("error") }
}

enum class ReaderCSSScope(val rawValue: String) {
    CHAPTER_TITLE(".chapter-title"),
    COMMENT_BUBBLE(".comment-bubble"),
    GOD_COMMENT(".god-comment")
}

data class ParsedReaderCSSBlock(
    val rules: List<Rule>,
    val diagnostics: List<ReaderCSSDiagnostic>
) {
    data class Declaration(
        val property: String,
        val value: String,
        val line: Int
    )

    data class Rule(
        val selector: String,
        val isDark: Boolean,
        val declarations: List<Declaration>
    )
}

data class ResolvedReaderCSS(
    val chapterTitle: CSSStyleBlock,
    val chapterKicker: CSSStyleBlock,
    val commentBubble: CSSStyleBlock,
    val godComment: CSSStyleBlock,
    val godCommentTag: CSSStyleBlock,
    val godCommentText: CSSStyleBlock,
    val usesCustomTitleCSS: Boolean,
    val usesCustomBubbleCSS: Boolean,
    val usesCustomGodCSS: Boolean
)
