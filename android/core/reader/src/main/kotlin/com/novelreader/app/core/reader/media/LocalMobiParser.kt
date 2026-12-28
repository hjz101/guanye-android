package com.novelreader.app.core.reader.media

import com.novelreader.app.core.reader.TxtChapterScanner
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.security.MessageDigest

sealed class MobiParseException(message: String) : Exception(message) {
    class InvalidHeader(detail: String) : MobiParseException("无法解析 MOBI / AZW3 文件：$detail")
    class DrmProtected : MobiParseException("该 Kindle 电子书受 DRM 加密保护，请先解除 DRM 后再导入")
    class UnsupportedCompression(code: Int) :
        MobiParseException("该文件使用了暂不支持的压缩方式（$code，如 HuffCDIC），建议转为 EPUB 后导入")
    class EmptyContent : MobiParseException("未能从该 MOBI / AZW3 文件中提取到正文内容")
}

data class ParsedMobiChapter(
    val index: Int,
    val title: String,
    val content: String
)

data class ParsedMobiBook(
    val title: String,
    val author: String,
    val intro: String,
    val chapters: List<ParsedMobiChapter>,
    val coverBytes: ByteArray? = null,
    val sha256Hash: String = ""
)

/**
 * Pure-Kotlin native parser for DRM-free Kindle MOBI, AZW3 (KF8), AZW, and PRC ebooks,
 * mirroring iOS `LocalMOBIProvider.swift` (PalmDB container, PalmDOC LZ77 decompression,
 * combo BOUNDARY KF8 preference, EXTH metadata, cover extraction, and chapter splitting).
 */
object LocalMobiParser {

    private const val MAX_FILE_BYTES = 128 * 1024 * 1024
    private const val MAX_DECOMPRESSED_BYTES = 64 * 1024 * 1024
    private val BOUNDARY_MAGIC = "BOUNDARY".toByteArray(Charsets.US_ASCII)
    private val PAGE_BREAK_REGEX = Regex("""(?i)<mbp:pagebreak\b[^>]*/?>""")

    fun computeSha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    fun parseFile(file: File): ParsedMobiBook {
        if (!file.isFile) throw MobiParseException.InvalidHeader("文件不存在")
        if (file.length() > MAX_FILE_BYTES) {
            throw MobiParseException.InvalidHeader("MOBI/AZW3 文件超过 128 MB 安全导入上限")
        }
        val bytes = file.readBytes()
        return parse(bytes, fallbackTitle = file.nameWithoutExtension)
    }

    fun parse(data: ByteArray, fallbackTitle: String = "未命名电子书"): ParsedMobiBook {
        if (data.size < 86) {
            throw MobiParseException.InvalidHeader("文件过小或已损坏")
        }

        val fileHash = computeSha256Hex(data)

        // 1. PalmDB header
        val pdbNameEnd = (0 until 32).firstOrNull { data[it].toInt() == 0 } ?: 32
        val pdbName = String(data, 0, pdbNameEnd, Charsets.UTF_8).trim()
        val pdbType = String(data, 60, 4, Charsets.US_ASCII)
        val pdbCreator = String(data, 64, 4, Charsets.US_ASCII)
        val validContainer = (pdbType == "BOOK" && pdbCreator == "MOBI") ||
            (pdbType == "TEXt" && pdbCreator == "REAd")
        if (!validContainer) {
            throw MobiParseException.InvalidHeader("非标准 PalmDB MOBI/AZW3 头部（$pdbType/$pdbCreator）")
        }

        val recordCount = readUInt16BE(data, 76)
        if (recordCount < 2 || recordCount > 100_000) {
            throw MobiParseException.InvalidHeader("记录数量异常（$recordCount）")
        }
        val recordTableEnd = 78 + recordCount * 8
        if (recordTableEnd > data.size) {
            throw MobiParseException.InvalidHeader("记录索引表截断")
        }

        val offsets = IntArray(recordCount)
        for (i in 0 until recordCount) {
            val off = readUInt32BE(data, 78 + i * 8).toInt()
            if (off < 0 || off > data.size) {
                throw MobiParseException.InvalidHeader("记录偏移越界")
            }
            offsets[i] = off
        }

        fun recordSlice(index: Int): ByteArray? {
            if (index !in 0 until recordCount) return null
            val start = offsets[index]
            val end = if (index + 1 < recordCount) offsets[index + 1] else data.size
            if (start > end || end > data.size) return null
            return data.copyOfRange(start, end)
        }

        // Prefer KF8 section after BOUNDARY marker in combo MOBI+KF8 files when usable
        var headerRecordIndex = 0
        val boundarySearchLimit = minOf(recordCount - 1, 2048)
        for (idx in 1 until boundarySearchLimit) {
            val rec = recordSlice(idx)
            if (rec != null && rec.contentEquals(BOUNDARY_MAGIC)) {
                val kf8Header = recordSlice(idx + 1)
                if (kf8Header != null && kf8Header.size >= 132 &&
                    String(kf8Header, 16, 4, Charsets.US_ASCII) == "MOBI"
                ) {
                    val kf8Comp = readUInt16BE(kf8Header, 0)
                    val kf8Enc = readUInt16BE(kf8Header, 12)
                    if (kf8Enc == 0 && (kf8Comp == 1 || kf8Comp == 2)) {
                        headerRecordIndex = idx + 1
                    }
                }
                break
            }
        }

        val record0 = recordSlice(headerRecordIndex)
        if (record0 == null || record0.size < 16) {
            throw MobiParseException.InvalidHeader("缺少 Record 0 头信息")
        }

        // 2. PalmDOC header (bytes 0..<16)
        val compression = readUInt16BE(record0, 0)
        val textRecordCount = readUInt16BE(record0, 8)
        val encryptionType = readUInt16BE(record0, 12)

        if (encryptionType != 0) throw MobiParseException.DrmProtected()
        if (compression != 1 && compression != 2) {
            throw MobiParseException.UnsupportedCompression(compression)
        }
        if (textRecordCount < 1) throw MobiParseException.EmptyContent()

        // 3. MOBI + EXTH header
        var textEncodingCode = 65001L
        var fullName: String? = null
        var firstImageIndex: Int? = null
        var extraDataFlags = 0
        var exthTitle: String? = null
        var exthAuthor: String? = null
        var exthDescription: String? = null
        var coverOffset: Int? = null

        if (record0.size >= 132 && String(record0, 16, 4, Charsets.US_ASCII) == "MOBI") {
            val mobiHeaderLen = readUInt32BE(record0, 20).toInt()
            textEncodingCode = readUInt32BE(record0, 28)

            val fnOffset = readUInt32BE(record0, 84).toInt()
            val fnLen = readUInt32BE(record0, 88).toInt()
            if (fnLen > 0 && fnOffset >= 0 && fnOffset + fnLen <= record0.size) {
                fullName = decodeString(record0.copyOfRange(fnOffset, fnOffset + fnLen), textEncodingCode)
            }

            val imgIdx = readUInt32BE(record0, 108)
            if (imgIdx != 0xFFFFFFFFL) {
                firstImageIndex = imgIdx.toInt()
            }

            if (mobiHeaderLen >= 228 && record0.size >= 244) {
                extraDataFlags = readUInt16BE(record0, 242)
            }

            val exthFlags = readUInt32BE(record0, 128)
            val exthStart = 16 + mobiHeaderLen
            if ((exthFlags and 0x40L) != 0L &&
                exthStart + 12 <= record0.size &&
                String(record0, exthStart, 4, Charsets.US_ASCII) == "EXTH"
            ) {
                val exthCount = readUInt32BE(record0, exthStart + 8).toInt().coerceAtMost(256)
                var cursor = exthStart + 12
                for (i in 0 until exthCount) {
                    if (cursor + 8 > record0.size) break
                    val recType = readUInt32BE(record0, cursor).toInt()
                    val recLen = readUInt32BE(record0, cursor + 4).toInt()
                    if (recLen < 8 || cursor + recLen > record0.size) break
                    val payload = record0.copyOfRange(cursor + 8, cursor + recLen)
                    when (recType) {
                        100 -> {
                            val author = decodeString(payload, textEncodingCode).trim()
                            if (author.isNotEmpty()) {
                                exthAuthor = if (exthAuthor.isNullOrEmpty()) author else "$exthAuthor、$author"
                            }
                        }
                        103 -> {
                            val desc = decodeString(payload, textEncodingCode).trim()
                            if (desc.isNotEmpty()) {
                                exthDescription = stripHtmlToPlainText(desc)
                            }
                        }
                        503 -> {
                            val t = decodeString(payload, textEncodingCode).trim()
                            if (t.isNotEmpty()) exthTitle = t
                        }
                        201 -> {
                            if (payload.size >= 4) {
                                val off = readUInt32BE(payload, 0)
                                if (off != 0xFFFFFFFFL) coverOffset = off.toInt()
                            }
                        }
                        202 -> {
                            if (coverOffset == null && payload.size >= 4) {
                                val off = readUInt32BE(payload, 0)
                                if (off != 0xFFFFFFFFL) coverOffset = off.toInt()
                            }
                        }
                    }
                    cursor += recLen
                }
            }
        }

        // 4. Decompress text records
        val firstTextIdx = headerRecordIndex + 1
        val lastTextIdx = minOf(recordCount - 1, headerRecordIndex + textRecordCount)
        if (firstTextIdx > lastTextIdx) throw MobiParseException.EmptyContent()

        val rawOut = ByteArrayOutputStream()
        for (idx in firstTextIdx..lastTextIdx) {
            val budget = MAX_DECOMPRESSED_BYTES - rawOut.size()
            if (budget <= 0) break
            val rec = recordSlice(idx) ?: continue
            val trimmed = stripTrailingEntries(rec, extraDataFlags)
            val chunk = if (compression == 2) {
                decompressPalmDoc(trimmed, maxOutputBytes = budget)
            } else {
                if (trimmed.size > budget) trimmed.copyOf(budget) else trimmed
            }
            rawOut.write(chunk)
        }

        val decodedHtml = decodeString(rawOut.toByteArray(), textEncodingCode)
        if (decodedHtml.isBlank()) throw MobiParseException.EmptyContent()

        // 5. Extract embedded cover image bytes (if JPEG/PNG/GIF/WebP magic detected)
        var coverBytes: ByteArray? = null
        if (firstImageIndex != null) {
            val targetIdx = firstImageIndex + (coverOffset ?: 0)
            val candidate = recordSlice(targetIdx) ?: recordSlice(firstImageIndex)
            if (candidate != null && isImageRecord(candidate)) {
                coverBytes = candidate
            }
        }

        // 6. Split into chapters
        val resolvedTitle = listOfNotNull(exthTitle, fullName, pdbName, fallbackTitle)
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: "未命名电子书"
        val resolvedAuthor = exthAuthor?.trim()?.takeIf { it.isNotEmpty() } ?: "Kindle 导入"
        val resolvedIntro = exthDescription?.trim().orEmpty()
        val chapters = extractChapters(decodedHtml, resolvedTitle)
        if (chapters.isEmpty()) throw MobiParseException.EmptyContent()

        return ParsedMobiBook(
            title = resolvedTitle,
            author = resolvedAuthor,
            intro = resolvedIntro,
            chapters = chapters,
            coverBytes = coverBytes,
            sha256Hash = fileHash
        )
    }

    fun decompressPalmDoc(input: ByteArray, maxOutputBytes: Int = MAX_DECOMPRESSED_BYTES): ByteArray {
        if (input.isEmpty() || maxOutputBytes <= 0) return ByteArray(0)
        val out = ByteArrayOutputStream(minOf(input.size * 2, maxOutputBytes).coerceAtMost(65_536))
        var i = 0
        val n = input.size
        while (i < n && out.size() < maxOutputBytes) {
            val b = input[i].toInt() and 0xFF
            i++
            when {
                b == 0x00 || b in 0x09..0x7F -> {
                    out.write(b)
                }
                b in 0x01..0x08 -> {
                    val count = minOf(minOf(b, n - i), maxOutputBytes - out.size())
                    if (count > 0) {
                        out.write(input, i, count)
                        i += count
                    }
                }
                b in 0x80..0xBF -> {
                    if (i >= n) break
                    val next = input[i].toInt() and 0xFF
                    i++
                    val combined = (b shl 8) or next
                    val distance = (combined ushr 3) and 0x07FF
                    val length = minOf((combined and 0x07) + 3, maxOutputBytes - out.size())
                    if (distance <= 0 || length <= 0) continue
                    val snapshot = out.toByteArray()
                    if (distance > snapshot.size) continue
                    var cursorSize = snapshot.size
                    val tail = ByteArray(length)
                    for (k in 0 until length) {
                        val srcIdx = cursorSize - distance
                        val copied = if (srcIdx < snapshot.size) {
                            snapshot[srcIdx]
                        } else {
                            tail[srcIdx - snapshot.size]
                        }
                        tail[k] = copied
                        cursorSize++
                    }
                    out.write(tail)
                }
                else -> {
                    // 0xC0..0xFF: space + (byte ^ 0x80)
                    out.write(0x20)
                    if (out.size() < maxOutputBytes) {
                        out.write(b xor 0x80)
                    }
                }
            }
        }
        return out.toByteArray()
    }

    fun stripTrailingEntries(record: ByteArray, extraDataFlags: Int): ByteArray {
        if (extraDataFlags == 0 || record.isEmpty()) return record
        var end = record.size
        var flags = extraDataFlags ushr 1
        while (flags != 0 && end > 0) {
            if ((flags and 1) != 0) {
                var size = 0
                var shift = 0
                var pos = end - 1
                while (pos >= 0 && shift < 28) {
                    val byteVal = record[pos].toInt() and 0xFF
                    size = size or ((byteVal and 0x7F) shl shift)
                    shift += 7
                    pos--
                    if ((byteVal and 0x80) != 0) break
                }
                if (size in 1..end) {
                    end -= size
                } else {
                    break
                }
            }
            flags = flags ushr 1
        }
        if ((extraDataFlags and 1) != 0 && end > 0) {
            val overlap = ((record[end - 1].toInt() and 0x03) + 1)
            if (overlap <= end) {
                end -= overlap
            }
        }
        return if (end < record.size) record.copyOf(end.coerceAtLeast(0)) else record
    }

    internal fun extractChapters(html: String, fallbackBookTitle: String): List<ParsedMobiChapter> {
        val sections = PAGE_BREAK_REGEX.split(html).filter { it.isNotBlank() }
        if (sections.size >= 2) {
            val chapters = ArrayList<ParsedMobiChapter>(sections.size)
            for (rawSection in sections) {
                val plain = stripHtmlToPlainText(rawSection)
                val lines = plain.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .toList()
                if (lines.isEmpty()) continue
                val firstLine = lines.first()
                val title: String
                val body: String
                if (firstLine.length <= 42 && lines.size >= 2) {
                    title = firstLine
                    body = lines.drop(1).joinToString("\n")
                } else {
                    title = "第 ${chapters.size + 1} 章"
                    body = lines.joinToString("\n")
                }
                if (body.isBlank()) continue
                chapters.add(ParsedMobiChapter(index = chapters.size, title = title, content = body))
            }
            if (chapters.size >= 2) return chapters
        }

        val fullPlain = stripHtmlToPlainText(html)
        if (fullPlain.isBlank()) return emptyList()
        val utf8Bytes = fullPlain.toByteArray(Charsets.UTF_8)
        val metas = TxtChapterScanner.scan(fullPlain)
        if (metas.isEmpty()) {
            return listOf(ParsedMobiChapter(index = 0, title = fallbackBookTitle.ifBlank { "正文" }, content = fullPlain))
        }
        val chapters = ArrayList<ParsedMobiChapter>(metas.size)
        for (meta in metas) {
            val start = meta.byteOffset.toInt().coerceIn(0, utf8Bytes.size)
            val end = (start + meta.byteLength).coerceIn(start, utf8Bytes.size)
            val body = String(utf8Bytes, start, end - start, Charsets.UTF_8).trim()
            if (body.isNotEmpty()) {
                chapters.add(ParsedMobiChapter(index = chapters.size, title = meta.title, content = body))
            }
        }
        return if (chapters.isEmpty()) {
            listOf(ParsedMobiChapter(index = 0, title = fallbackBookTitle.ifBlank { "正文" }, content = fullPlain))
        } else {
            chapters
        }
    }

    private fun stripHtmlToPlainText(html: String): String {
        val doc = Jsoup.parse(html)
        doc.select("head, script, style").remove()
        doc.select("br").append("\\n")
        doc.select("p, div, h1, h2, h3, h4, h5, h6, li, tr").forEach { el ->
            el.append("\\n")
        }
        val text = doc.text().replace("\\n", "\n")
        return text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun decodeString(bytes: ByteArray, encodingCode: Long): String {
        val charset: Charset = when (encodingCode) {
            1252L -> runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)
            else -> Charsets.UTF_8
        }
        return String(bytes, charset)
    }

    private fun isImageRecord(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        val isJpeg = b0 == 0xFF && b1 == 0xD8
        val isPng = b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47
        val isGif = b0 == 0x47 && b1 == 0x49 && b2 == 0x46
        val isWebp = b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46
        return isJpeg || isPng || isGif || isWebp
    }

    private fun readUInt16BE(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun readUInt32BE(data: ByteArray, offset: Int): Long =
        ((data[offset].toLong() and 0xFFL) shl 24) or
            ((data[offset + 1].toLong() and 0xFFL) shl 16) or
            ((data[offset + 2].toLong() and 0xFFL) shl 8) or
            (data[offset + 3].toLong() and 0xFFL)

    private val HEX_CHARS = "0123456789abcdef".toCharArray()
}
