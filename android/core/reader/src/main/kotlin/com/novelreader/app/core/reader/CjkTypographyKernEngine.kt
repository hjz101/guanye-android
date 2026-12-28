package com.novelreader.app.core.reader

/**
 * A single visual-only kerning span targeting exact UTF-16 code-unit offsets without inserting or
 * removing any character, keeping bookmarks, highlights, and TTS alignment 100% bit-exact.
 */
data class EditorialKernSpan(
    val utf16Start: Int,
    val utf16EndExclusive: Int,
    val deltaSp: Float,
    val effectiveLetterSpacingSp: Float
)

/**
 * Editorial Chinese typography micro-kerning engine (WeRead / Apple Books style),
 * 1:1 port of iOS `CJKTypographyKernEngine.swift`.
 *
 * Computes visual-only kerning adjustments for:
 * 1. Pangu CJK-Latin / CJK-digit breathing space (`+0.16 * fontSizeSp`).
 * 2. Consecutive full-width CJK punctuation compression (`-0.36 * fontSizeSp`).
 *
 * Zero characters are added or deleted, preserving 100% exact UTF-16 character offsets.
 */
object CjkTypographyKernEngine {

    private val closingFullWidthPunctuation: Set<Int> = setOf(
        0xFF0C, // ，
        0x3002, // 。
        0xFF01, // ！
        0xFF1F, // ？
        0xFF1B, // ；
        0xFF1A, // ：
        0x3001, // 、
        0xFF09, // ）
        0x300B, // 》
        0x300D, // 」
        0x300F, // 』
        0x201D, // ”
        0x2019, // ’
        0x3011, // 】
        0x3015, // 〕
        0xFF3D, // ］
        0x3009  // 〉
    )

    private val openingFullWidthPunctuation: Set<Int> = setOf(
        0xFF08, // （
        0x300A, // 《
        0x300C, // 「
        0x300E, // 『
        0x201C, // “
        0x2018, // ‘
        0x3010, // 【
        0x3014, // 〔
        0xFF3B, // ［
        0x3008  // 〈
    )

    private fun isCjkIdeograph(cp: Int): Boolean =
        (cp in 0x4E00..0x9FFF) ||
            (cp in 0x3400..0x4DBF) ||
            (cp in 0xF900..0xFAFF) ||
            (cp in 0x20000..0x2A6DF)

    private fun isAsciiAlnum(cp: Int): Boolean =
        (cp in 0x30..0x39) || (cp in 0x41..0x5A) || (cp in 0x61..0x7A)

    /**
     * Computes visual kerning spans for [text] while keeping `text.length` and every UTF-16 offset untouched.
     */
    fun computeEditorialKerns(
        text: String,
        baseLetterSpacingSp: Float = 0f,
        fontSizeSp: Float = 18f,
        panguSpacing: Boolean = true,
        punctuationCompression: Boolean = true
    ): List<EditorialKernSpan> {
        if ((!panguSpacing && !punctuationCompression) || text.isEmpty() || fontSizeSp <= 0f) {
            return emptyList()
        }

        val panguKern = fontSizeSp * 0.16f
        val squeezeKern = -fontSizeSp * 0.36f
        val result = ArrayList<EditorialKernSpan>()

        var prevCodePoint = 0
        var prevOffset = 0
        var prevLen = 0
        var hasPrev = false
        var cursor = 0
        val totalLen = text.length

        while (cursor < totalLen) {
            val cp = Character.codePointAt(text, cursor)
            val charCount = Character.charCount(cp)

            if (hasPrev && prevCodePoint != 0x0A && cp != 0x0A) {
                var delta = 0f
                if (punctuationCompression) {
                    val prevClosing = prevCodePoint in closingFullWidthPunctuation
                    val prevOpening = prevCodePoint in openingFullWidthPunctuation
                    val currClosing = cp in closingFullWidthPunctuation
                    val currOpening = cp in openingFullWidthPunctuation
                    if ((prevClosing && (currClosing || currOpening)) || (prevOpening && currOpening)) {
                        delta = squeezeKern
                    }
                }
                if (delta == 0f && panguSpacing) {
                    val cjkToLatin = isCjkIdeograph(prevCodePoint) && isAsciiAlnum(cp)
                    val latinToCjk = isAsciiAlnum(prevCodePoint) && isCjkIdeograph(cp)
                    if (cjkToLatin || latinToCjk) {
                        delta = panguKern
                    }
                }
                if (delta != 0f) {
                    result.add(
                        EditorialKernSpan(
                            utf16Start = prevOffset,
                            utf16EndExclusive = prevOffset + prevLen,
                            deltaSp = delta,
                            effectiveLetterSpacingSp = baseLetterSpacingSp + delta
                        )
                    )
                }
            }

            prevCodePoint = cp
            prevOffset = cursor
            prevLen = charCount
            hasPrev = true
            cursor += charCount
        }

        return result
    }
}
