package com.novelreader.app.core.reader.media

import com.novelreader.app.core.model.ChapterMeta
import com.novelreader.app.core.reader.EpubParseException
import com.novelreader.app.core.reader.LocalEpubParser
import java.io.File
import java.util.zip.ZipFile

class CbzParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class ParsedCbzBook(
    val title: String,
    val pageRelativePaths: List<String>,
    val coverRelativePath: String?,
    val chapters: List<ChapterMeta>
)

/**
 * Local `.cbz` manga archive parser matching iOS `LocalCBZProvider.swift`:
 * - Natural numeric ordering (`page2.jpg` before `page10.jpg`)
 * - Reuses zip-slip, entry-count, per-file, total-size, and zip-bomb ratio guards
 * - Filters out `__MACOSX` and hidden dotfiles
 */
object LocalCbzParser {
    val SUPPORTED_EXTENSIONS: Set<String> = setOf("jpg", "jpeg", "png", "webp", "gif", "heic")

    fun naturalSortedImageEntries(names: List<String>): List<String> =
        names.sortedWith { lhs, rhs -> compareNatural(lhs, rhs) }

    private fun compareNatural(lhs: String, rhs: String): Int {
        val l = lhs.lowercase()
        val r = rhs.lowercase()
        var i = 0
        var j = 0
        while (i < l.length && j < r.length) {
            if (l[i].isDigit() && r[j].isDigit()) {
                var li = i
                var ri = j
                while (li < l.length && l[li].isDigit()) li++
                while (ri < r.length && r[ri].isDigit()) ri++
                val ln = l.substring(i, li).toBigIntegerOrNull()
                val rn = r.substring(j, ri).toBigIntegerOrNull()
                if (ln != null && rn != null) {
                    val cmp = ln.compareTo(rn)
                    if (cmp != 0) return cmp
                }
                i = li
                j = ri
            } else {
                if (l[i] != r[j]) return l[i].compareTo(r[j])
                i++
                j++
            }
        }
        val lRest = l.length - i
        val rRest = r.length - j
        if (lRest != rRest) return lRest.compareTo(rRest)
        return lhs.compareTo(rhs)
    }

    fun extractAndParse(
        cbzZip: File,
        destinationDir: File,
        fallbackTitle: String = cbzZip.nameWithoutExtension
    ): ParsedCbzBook {
        if (!cbzZip.isFile) throw CbzParseException("CBZ 文件不存在：${cbzZip.name}")
        if (destinationDir.exists()) {
            destinationDir.deleteRecursively()
        }
        destinationDir.mkdirs()

        try {
            LocalEpubParser.extractArchiveSafely(cbzZip, destinationDir)
            val imagePaths = ZipFile(cbzZip).use { zip ->
                zip.entries().toList().mapNotNull { entry ->
                    if (entry.isDirectory) return@mapNotNull null
                    val name = entry.name
                    val fileName = name.substringAfterLast('/')
                    val ext = fileName.substringAfterLast('.', "").lowercase()
                    if (ext !in SUPPORTED_EXTENSIONS || name.contains("__MACOSX") || fileName.startsWith(".")) {
                        return@mapNotNull null
                    }
                    name
                }
            }
            val ordered = naturalSortedImageEntries(imagePaths)
            if (ordered.isEmpty()) {
                throw CbzParseException("CBZ 中没有可用的图片页面")
            }
            return ParsedCbzBook(
                title = fallbackTitle.ifBlank { "未命名漫画" },
                pageRelativePaths = ordered,
                coverRelativePath = ordered.firstOrNull()?.let { "cbz/$it" },
                chapters = listOf(
                    ChapterMeta(
                        index = 0,
                        title = "全一话",
                        url = ordered.joinToString("\n")
                    )
                )
            )
        } catch (e: CbzParseException) {
            destinationDir.deleteRecursively()
            throw e
        } catch (e: EpubParseException) {
            destinationDir.deleteRecursively()
            throw CbzParseException(e.message ?: "CBZ 安全校验失败", e)
        } catch (t: Throwable) {
            destinationDir.deleteRecursively()
            throw CbzParseException("解析 CBZ 失败：${t.message}", t)
        }
    }

    fun resolvePageFiles(extractedRootDir: File, pageList: String): List<File> {
        val canonicalRoot = extractedRootDir.canonicalFile
        val prefix = canonicalRoot.path + File.separator
        return pageList.split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { rel ->
                val resolved = File(canonicalRoot, rel).canonicalFile
                if (resolved.path.startsWith(prefix) && resolved.isFile) resolved else null
            }
    }
}
