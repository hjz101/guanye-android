package com.novelreader.app.core.providers

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Base64

/**
 * Pure-Kotlin TrueType (`TTF`) glyph-contour fingerprinter matching iOS `LegadoQueryTTF.swift`.
 * Parses `head`, `maxp`, `cmap` (Format 4 BMP & Format 12 Full Unicode), `loca` (short & long),
 * and `glyf` contour bytes directly from raw TTF binary data — zero Android/CoreText/GMS dependencies,
 * deterministic across Android API 33+ and JVM unit tests.
 */
class LegadoQueryTTF private constructor(
    private val unicodeToGlyf: Map<Int, String>,
    private val glyfToUnicode: Map<String, Int>
) {
    val glyphCount: Int get() = unicodeToGlyf.size

    fun getGlyfByUnicode(unicode: Int): String? = unicodeToGlyf[unicode]

    fun getGlyf(ch: Char): String? = unicodeToGlyf[ch.code]

    fun getUnicodeByGlyf(glyfDigest: String): Int? = glyfToUnicode[glyfDigest]

    fun getCharByGlyf(glyfDigest: String): Char? =
        glyfToUnicode[glyfDigest]?.takeIf { it in 0..0xFFFF }?.toChar()

    /** Translates [text] encoded with this obfuscated font into standard characters using [reference]. */
    fun translate(text: String, reference: LegadoQueryTTF): String =
        decodeObfuscatedText(text, obfuscatedFont = this, referenceFont = reference)

    companion object {
        fun fromBytes(data: ByteArray): LegadoQueryTTF? {
            if (data.size < 12) return null
            val buf = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
            val sfntVersion = buf.int
            // Standard TrueType (0x00010000 or 'true')
            if (sfntVersion != 0x00010000 && sfntVersion != 0x74727565) return null
            val numTables = buf.short.toInt() and 0xFFFF
            if (numTables <= 0 || data.size < 12 + numTables * 16) return null

            val tables = mutableMapOf<String, Pair<Int, Int>>()
            for (i in 0 until numTables) {
                val base = 12 + i * 16
                val tag = String(data, base, 4, Charsets.US_ASCII)
                val offset = buf.getInt(base + 8)
                val length = buf.getInt(base + 12)
                if (offset >= 0 && length >= 0 && offset.toLong() + length.toLong() <= data.size.toLong()) {
                    tables[tag] = offset to length
                }
            }

            val head = tables["head"] ?: return null
            val maxp = tables["maxp"] ?: return null
            val cmap = tables["cmap"] ?: return null
            val loca = tables["loca"] ?: return null
            val glyf = tables["glyf"] ?: return null

            if (head.second < 54 || maxp.second < 6) return null
            val indexToLocFormat = buf.getShort(head.first + 50).toInt()
            val numGlyphs = buf.getShort(maxp.first + 4).toInt() and 0xFFFF
            if (numGlyphs <= 0) return null

            val glyphOffsets = parseLoca(buf, loca.first, loca.second, numGlyphs, indexToLocFormat) ?: return null
            val unicodeToGlyphId = parseCmap(buf, cmap.first, cmap.second)
            if (unicodeToGlyphId.isEmpty()) return null

            val glyphDigestCache = mutableMapOf<Int, String>()
            val u2g = LinkedHashMap<Int, String>(unicodeToGlyphId.size)
            val g2u = LinkedHashMap<String, Int>(unicodeToGlyphId.size)

            for ((codepoint, glyphId) in unicodeToGlyphId) {
                if (glyphId <= 0 || glyphId >= numGlyphs) continue
                if (codepoint in 0xD800..0xDFFF) continue
                val digest = glyphDigestCache[glyphId] ?: run {
                    val startOff = glyphOffsets[glyphId]
                    val endOff = glyphOffsets[glyphId + 1]
                    if (endOff <= startOff) return@run null
                    val absStart = glyf.first + startOff
                    val absEnd = glyf.first + endOff
                    if (absStart < glyf.first || absEnd > glyf.first + glyf.second) return@run null
                    val computed = sha256Prefix16Hex(data, absStart, absEnd - absStart)
                    glyphDigestCache[glyphId] = computed
                    computed
                } ?: continue
                u2g[codepoint] = digest
                g2u.putIfAbsent(digest, codepoint)
            }
            return LegadoQueryTTF(u2g, g2u)
        }

        fun fromBase64(base64: String): LegadoQueryTTF? {
            var cleaned = base64.trim()
            if (cleaned.startsWith("data:", ignoreCase = true)) {
                val comma = cleaned.indexOf(',')
                if (comma >= 0) cleaned = cleaned.substring(comma + 1)
            }
            val bytes = runCatching { Base64.getDecoder().decode(cleaned.replace(Regex("\\s+"), "")) }.getOrNull()
                ?: return null
            return fromBytes(bytes)
        }

        fun decodeObfuscatedText(
            text: String,
            obfuscatedFont: LegadoQueryTTF,
            referenceFont: LegadoQueryTTF
        ): String {
            if (text.isEmpty()) return text
            val out = StringBuilder(text.length)
            for (ch in text) {
                val digest = obfuscatedFont.getGlyf(ch)
                val mapped = digest?.let { referenceFont.getCharByGlyf(it) }
                out.append(mapped ?: ch)
            }
            return out.toString()
        }

        private fun parseLoca(
            buf: ByteBuffer,
            offset: Int,
            length: Int,
            numGlyphs: Int,
            indexToLocFormat: Int
        ): IntArray? {
            val count = numGlyphs + 1
            val result = IntArray(count)
            if (indexToLocFormat == 0) {
                if (length < count * 2) return null
                for (i in 0 until count) {
                    result[i] = (buf.getShort(offset + i * 2).toInt() and 0xFFFF) * 2
                }
            } else {
                if (length < count * 4) return null
                for (i in 0 until count) {
                    result[i] = buf.getInt(offset + i * 4)
                }
            }
            return result
        }

        private fun parseCmap(buf: ByteBuffer, offset: Int, length: Int): Map<Int, Int> {
            if (length < 4) return emptyMap()
            val numSubtables = buf.getShort(offset + 2).toInt() and 0xFFFF
            if (length < 4 + numSubtables * 8) return emptyMap()

            var format12Offset = -1
            var format4Offset = -1

            for (i in 0 until numSubtables) {
                val rec = offset + 4 + i * 8
                val platformId = buf.getShort(rec).toInt() and 0xFFFF
                val subOffset = offset + buf.getInt(rec + 4)
                if (subOffset < offset || subOffset + 2 > offset + length) continue
                val format = buf.getShort(subOffset).toInt() and 0xFFFF
                if (format == 12 && (platformId == 3 || platformId == 0)) {
                    format12Offset = subOffset
                } else if (format == 4 && (platformId == 3 || platformId == 0) && format4Offset < 0) {
                    format4Offset = subOffset
                }
            }

            if (format12Offset >= 0) {
                val mapped = parseCmapFormat12(buf, format12Offset, offset + length)
                if (mapped.isNotEmpty()) return mapped
            }
            if (format4Offset >= 0) {
                return parseCmapFormat4(buf, format4Offset, offset + length)
            }
            return emptyMap()
        }

        private fun parseCmapFormat4(buf: ByteBuffer, subOffset: Int, tableEnd: Int): Map<Int, Int> {
            if (subOffset + 14 > tableEnd) return emptyMap()
            val segCountX2 = buf.getShort(subOffset + 6).toInt() and 0xFFFF
            val segCount = segCountX2 / 2
            val endCodesBase = subOffset + 14
            val startCodesBase = endCodesBase + segCountX2 + 2
            val idDeltaBase = startCodesBase + segCountX2
            val idRangeOffsetBase = idDeltaBase + segCountX2
            if (idRangeOffsetBase + segCountX2 > tableEnd) return emptyMap()

            val map = LinkedHashMap<Int, Int>()
            for (seg in 0 until segCount) {
                val endCode = buf.getShort(endCodesBase + seg * 2).toInt() and 0xFFFF
                val startCode = buf.getShort(startCodesBase + seg * 2).toInt() and 0xFFFF
                val idDelta = buf.getShort(idDeltaBase + seg * 2).toInt()
                val idRangeOffset = buf.getShort(idRangeOffsetBase + seg * 2).toInt() and 0xFFFF
                if (startCode == 0xFFFF && endCode == 0xFFFF) break
                for (code in startCode..endCode) {
                    val glyphId = if (idRangeOffset == 0) {
                        (code + idDelta) and 0xFFFF
                    } else {
                        val addr = idRangeOffsetBase + seg * 2 + idRangeOffset + (code - startCode) * 2
                        if (addr + 2 > tableEnd) 0
                        else {
                            val raw = buf.getShort(addr).toInt() and 0xFFFF
                            if (raw == 0) 0 else (raw + idDelta) and 0xFFFF
                        }
                    }
                    if (glyphId != 0) map[code] = glyphId
                }
            }
            return map
        }

        private fun parseCmapFormat12(buf: ByteBuffer, subOffset: Int, tableEnd: Int): Map<Int, Int> {
            if (subOffset + 16 > tableEnd) return emptyMap()
            val numGroups = buf.getInt(subOffset + 12)
            val groupsBase = subOffset + 16
            if (numGroups <= 0 || groupsBase + numGroups.toLong() * 12L > tableEnd.toLong()) return emptyMap()
            val map = LinkedHashMap<Int, Int>()
            for (g in 0 until numGroups) {
                val rec = groupsBase + g * 12
                val startChar = buf.getInt(rec)
                val endChar = buf.getInt(rec + 4)
                val startGlyph = buf.getInt(rec + 8)
                val count = (endChar - startChar).coerceAtMost(65536)
                for (delta in 0..count) {
                    val glyphId = startGlyph + delta
                    if (glyphId != 0) map[startChar + delta] = glyphId
                }
            }
            return map
        }

        private fun sha256Prefix16Hex(data: ByteArray, offset: Int, length: Int): String {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(data, offset, length)
            val digest = md.digest()
            val sb = StringBuilder(32)
            for (i in 0 until 16) {
                val b = digest[i].toInt() and 0xFF
                sb.append(HEX_CHARS[b ushr 4])
                sb.append(HEX_CHARS[b and 0x0F])
            }
            return sb.toString()
        }

        private const val HEX_CHARS = "0123456789abcdef"
    }
}
