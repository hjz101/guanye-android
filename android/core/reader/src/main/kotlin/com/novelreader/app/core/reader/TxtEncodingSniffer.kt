package com.novelreader.app.core.reader

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

data class DecodedTxtResult(
    val text: String,
    val charsetName: String
)

/**
 * Deterministic TXT encoding detector supporting UTF-8 (with/without BOM), UTF-16LE/BE,
 * GB18030 (superset of GBK/GB2312), Big5, and ISO-8859-1 fallback.
 *
 * Matches iOS `LocalTXTProvider.decodeText(from:)` priority while disambiguating GB18030 vs Big5
 * via character-plausibility scoring on JVM/Android.
 */
object TxtEncodingSniffer {

    private val GB18030: Charset = runCatching { Charset.forName("GB18030") }
        .getOrElse { Charset.forName("GBK") }
    private val BIG5: Charset = runCatching { Charset.forName("Big5") }
        .getOrElse { Charset.forName("Big5-HKSCS") }

    // High-frequency Simplified Chinese characters & punctuation that distinguish GB18030 from Big5
    private val commonChineseChars: Set<Char> = setOf(
        '的', '一', '是', '在', '不', '了', '有', '和', '人', '这', '中', '大', '为', '上', '个', '国', '我', '以',
        '要', '他', '时', '来', '用', '们', '生', '到', '作', '地', '于', '出', '就', '分', '对', '成', '会', '可',
        '主', '发', '年', '动', '同', '工', '也', '能', '下', '过', '子', '说', '产', '种', '面', '而', '方', '后',
        '多', '定', '行', '学', '法', '所', '民', '得', '经', '十', '三', '之', '进', '着', '等', '部', '度', '家',
        '第', '章', '回', '节', '卷', '道', '看', '着', '你', '她', '没', '去', '又', '很', '把', '那', '么', '些',
        '這', '們', '說', '為', '時', '來', '國', '會', '發', '對', '學', '經', '進', '後', '還', '沒', '點', '樣',
        '。', '，', '！', '？', '：', '；', '“', '”', '「', '」', '《', '》', '、'
    )

    fun sniffAndDecode(bytes: ByteArray): DecodedTxtResult {
        if (bytes.isEmpty()) return DecodedTxtResult("", "UTF-8")

        // 1. BOM checks
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            decodeStrict(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)?.let {
                return DecodedTxtResult(it, "UTF-8")
            }
        }
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                decodeStrict(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)?.let {
                    return DecodedTxtResult(it, "UTF-16LE")
                }
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                decodeStrict(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)?.let {
                    return DecodedTxtResult(it, "UTF-16BE")
                }
            }
        }

        // 2. BOM-less UTF-16 heuristic (null bytes concentrated in even or odd positions)
        if (bytes.size >= 4 && bytes.size % 2 == 0) {
            val samplePairs = minOf(bytes.size / 2, 256)
            var evenNulls = 0
            var oddNulls = 0
            for (i in 0 until samplePairs) {
                if (bytes[i * 2] == 0.toByte()) evenNulls++
                if (bytes[i * 2 + 1] == 0.toByte()) oddNulls++
            }
            if (oddNulls > samplePairs * 0.35 && evenNulls < samplePairs * 0.05) {
                decodeStrict(bytes, 0, bytes.size, StandardCharsets.UTF_16LE)?.let {
                    return DecodedTxtResult(it, "UTF-16LE")
                }
            }
            if (evenNulls > samplePairs * 0.35 && oddNulls < samplePairs * 0.05) {
                decodeStrict(bytes, 0, bytes.size, StandardCharsets.UTF_16BE)?.let {
                    return DecodedTxtResult(it, "UTF-16BE")
                }
            }
        }

        // 3. Strict UTF-8
        decodeStrict(bytes, 0, bytes.size, StandardCharsets.UTF_8)?.let {
            return DecodedTxtResult(it, "UTF-8")
        }

        // 4. Disambiguate GB18030 vs Big5 using strict decoding + Chinese plausibility score
        val sampleLen = minOf(bytes.size, 32 * 1024)
        val gbStrict = decodeStrict(bytes, 0, bytes.size, GB18030)
        val big5Strict = decodeStrict(bytes, 0, bytes.size, BIG5)

        if (gbStrict != null && big5Strict != null) {
            val gbSample = gbStrict.take(sampleLen)
            val big5Sample = big5Strict.take(sampleLen)
            val gbScore = scoreChinesePlausibility(gbSample)
            val big5Score = scoreChinesePlausibility(big5Sample)
            return if (big5Score > gbScore * 1.15 && big5Score - gbScore >= 4) {
                DecodedTxtResult(big5Strict, "Big5")
            } else {
                DecodedTxtResult(gbStrict, "GB18030")
            }
        }
        if (gbStrict != null) return DecodedTxtResult(gbStrict, "GB18030")
        if (big5Strict != null) return DecodedTxtResult(big5Strict, "Big5")

        // 5. Permissive GB18030 vs Big5 fallback when a file has a few stray corrupt bytes
        val gbPermissive = String(bytes, GB18030)
        val big5Permissive = String(bytes, BIG5)
        val gbRepl = gbPermissive.count { it == '\uFFFD' }
        val big5Repl = big5Permissive.count { it == '\uFFFD' }
        if (gbRepl <= bytes.size / 50 || big5Repl <= bytes.size / 50) {
            val gbScore = scoreChinesePlausibility(gbPermissive.take(sampleLen)) - gbRepl * 5
            val big5Score = scoreChinesePlausibility(big5Permissive.take(sampleLen)) - big5Repl * 5
            return if (big5Score > gbScore) {
                DecodedTxtResult(big5Permissive, "Big5")
            } else {
                DecodedTxtResult(gbPermissive, "GB18030")
            }
        }

        // 6. ISO-8859-1 last-resort fallback
        return DecodedTxtResult(String(bytes, StandardCharsets.ISO_8859_1), "ISO-8859-1")
    }

    fun decodeNormalized(bytes: ByteArray): DecodedTxtResult {
        val decoded = sniffAndDecode(bytes)
        val text = if (decoded.text.indexOf('\r') >= 0) {
            decoded.text.replace("\r\n", "\n").replace('\r', '\n')
        } else {
            decoded.text
        }
        return decoded.copy(text = text)
    }

    private fun decodeStrict(bytes: ByteArray, offset: Int, length: Int, charset: Charset): String? {
        return runCatching {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes, offset, length)).toString()
        }.getOrNull()
    }

    private fun scoreChinesePlausibility(text: String): Int {
        var score = 0
        for (ch in text) {
            when {
                ch == '\uFFFD' -> score -= 10
                ch in commonChineseChars -> score += 6
                ch in '\u4E00'..'\u9FFF' -> score += 1
                ch in '\u3000'..'\u303F' || ch in '\uFF01'..'\uFF5E' -> score += 2
                ch.code < 0x20 && ch != '\n' && ch != '\r' && ch != '\t' -> score -= 4
                // Private Use Area / rare compatibility ideographs frequently appear in GBK<->Big5 mojibake
                ch in '\uE000'..'\uF8FF' || ch in '\uF900'..'\uFAFF' -> score -= 5
            }
        }
        return score
    }
}
