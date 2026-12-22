package com.novelreader.app.core.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderCSSStyleSheetTest {

    @Test
    fun parsesScopedRulesAndDarkModeOverrides() {
        val css = """
            /* Chapter title style */
            font-size: 24px;
            font-weight: 700;
            color: #1A2B3C;
            padding: 4px 8px 10px 8px;
            border-bottom: 1.5px solid var(--accent);

            .chapter-kicker {
              font-size: 12px;
              color: var(--accent);
              letter-spacing: 1.5px;
            }

            .dark {
              color: #F0F4F8;
              background-color: rgba(255, 255, 255, 0.08);
            }
        """.trimIndent()

        val light = ReaderCSSStyleSheet.resolve(
            titleCSS = css,
            bubbleCSS = null,
            godCSS = null,
            legacyTitle = ChapterTitleThemeConfig.DEFAULT,
            legacyComments = CommentStyleThemeConfig.DEFAULT,
            isDark = false
        )
        assertTrue(light.usesCustomTitleCSS)
        assertFalse(light.usesCustomBubbleCSS)
        assertEquals(CSSLength.Points(24f), light.chapterTitle.fontSize)
        assertEquals(700, light.chapterTitle.fontWeight)
        assertEquals(CSSEdgeInsets(4f, 8f, 10f, 8f), light.chapterTitle.padding)
        assertEquals(CSSBorderLineStyle.SOLID, light.chapterTitle.borders.bottom.style)
        assertEquals(CSSColorToken.Variable("--accent"), light.chapterTitle.borders.bottom.color)
        assertEquals(1.5f, light.chapterKicker.letterSpacing!!, 0.001f)
        assertNull(light.chapterTitle.backgroundColor)

        val dark = ReaderCSSStyleSheet.resolve(
            titleCSS = css,
            bubbleCSS = null,
            godCSS = null,
            legacyTitle = ChapterTitleThemeConfig.DEFAULT,
            legacyComments = CommentStyleThemeConfig.DEFAULT,
            isDark = true
        )
        assertNotNull(dark.chapterTitle.backgroundColor)
        assertEquals(ReaderCSSStyleSheet.parseColor("#F0F4F8"), dark.chapterTitle.color)
    }

    @Test
    fun resolvesCommentBubbleGeometryAndTransformOverrides() {
        val bubbleCss = """
            .comment-bubble {
              background: linear-gradient(135deg, #FF6B6B, #FFD93D);
              border-radius: 999px;
              transform: translate(2px, -1px) scale(1.2);
              padding: 2px 8px;
            }
        """.trimIndent()

        val resolved = ReaderCSSStyleSheet.resolve(
            titleCSS = null,
            bubbleCSS = bubbleCss,
            godCSS = null,
            legacyTitle = ChapterTitleThemeConfig.DEFAULT,
            legacyComments = CommentStyleThemeConfig(bubbleWidth = 36.0),
            isDark = false
        )
        val bubble = resolved.commentBubble
        assertTrue(bubble.borderRadiusIsCapsule)
        assertNotNull(bubble.backgroundGradient)
        assertEquals(135f, bubble.backgroundGradient!!.angleDegrees, 0.01f)
        assertEquals(1.2f, bubble.bubbleScale, 0.001f)
        assertEquals(36f, bubble.width!!, 0.001f)
        assertEquals(2f, bubble.textOffsetX, 0.001f)
        assertEquals(-1f, bubble.textOffsetY, 0.001f)

        val metrics = bubble.resolvedCommentBubbleMetrics(textWidth = 14f, ascent = 10f, descent = 2f)
        assertTrue(metrics.width > 30f)
        assertTrue(metrics.height > 10f)
    }

    @Test
    fun svgValidatorAllowsSafeSvgAndBlocksScriptOrExternalLinks() {
        val safe = "url(\"data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 10 10'><circle cx='5' cy='5' r='4'/></svg>\")"
        assertNotNull(ReaderSVGValidator.extractSVGXML(safe))

        val scriptSvg = "<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>"
        assertNull(ReaderSVGValidator.extractSVGXML(scriptSvg))

        val foreignSvg = "<svg xmlns='http://www.w3.org/2000/svg'><foreignObject><div>x</div></foreignObject></svg>"
        assertNull(ReaderSVGValidator.extractSVGXML(foreignSvg))

        val externalSvg = "<svg xmlns='http://www.w3.org/2000/svg'><image href='https://evil.example/a.png'/></svg>"
        assertNull(ReaderSVGValidator.extractSVGXML(externalSvg))
    }

    @Test
    fun headingSplitHandlesChineseAndEnglishChapterTitles() {
        assertEquals("第十二章" to "灰雾之上", ChapterTitleThemeConfig.splitHeading("第十二章 灰雾之上"))
        assertEquals("第12回" to "山雨欲来", ChapterTitleThemeConfig.splitHeading("第12回：山雨欲来"))
        assertEquals("Chapter 4" to "The Fool", ChapterTitleThemeConfig.splitHeading("Chapter 4 - The Fool"))
        assertEquals(null to "楔子", ChapterTitleThemeConfig.splitHeading("楔子"))
    }
}
