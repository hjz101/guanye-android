package com.novelreader.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.model.ChapterEntity
import com.novelreader.app.core.model.GuanyeDatabase
import com.novelreader.app.core.model.ReplaceRuleEntity
import com.novelreader.app.core.reader.EpubExportChapter
import com.novelreader.app.core.reader.LocalEpubParser
import com.novelreader.app.core.reader.TxtChapterScanner
import com.novelreader.app.core.reader.TxtEncodingSniffer
import com.novelreader.app.core.reader.TxtToEpubConverter
import com.novelreader.app.core.reader.media.LocalCbzParser
import com.novelreader.app.core.reader.media.LocalMobiParser
import com.novelreader.app.core.reader.media.LocalPdfEngine
import com.novelreader.app.core.theme.CustomFontRegistry
import com.novelreader.app.core.theme.ExternalThemeImportAdapter
import com.novelreader.app.core.theme.ImportedFont
import com.novelreader.app.core.theme.ThemeArchiveImportResult
import com.novelreader.app.core.theme.ThemeAssetStore
import com.novelreader.app.feature.reader.ReaderChapterItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID

/**
 * Coordinates local SAF / Intent / Wi-Fi Transfer imports for TXT/EPUB/CBZ/PDF/Audio books,
 * theme packages (`.qtheme`/`.red`/`.qitheme`/`.styles`), and custom `.ttf`/`.otf`/`.ttc` fonts,
 * persisting books/chapters into [GuanyeDatabase].
 */
class LocalBookImporter(
    private val database: GuanyeDatabase,
    private val booksRootDir: File,
    private val themeAssetStore: ThemeAssetStore,
    private val customFontRegistry: CustomFontRegistry
) {
    init {
        if (!booksRootDir.exists()) booksRootDir.mkdirs()
    }

    fun localTxtFile(book: BookEntity): File? {
        if (book.sourceType != BookSourceType.LOCAL_TXT) return null
        val file = File(File(booksRootDir, book.sourceIdentifier.ifBlank { book.id }), NORMALIZED_TXT_FILENAME)
        return file.takeIf { it.isFile }
    }

    fun localPdfFile(book: BookEntity): File? {
        if (book.sourceType != BookSourceType.LOCAL_PDF) return null
        val file = File(File(booksRootDir, book.sourceIdentifier.ifBlank { book.id }), LOCAL_PDF_FILENAME)
        return file.takeIf { it.isFile }
    }

    /**
     * Extracts resolved sandboxed image files referenced by an EPUB chapter XHTML (`<img>` / SVG `<image>`).
     */
    suspend fun loadEpubChapterIllustrations(book: BookEntity, chapterUrl: String): List<File> =
        withContext(Dispatchers.IO) {
            if (book.sourceType != BookSourceType.LOCAL_EPUB || chapterUrl.isBlank()) return@withContext emptyList()
            val epubDir = File(File(booksRootDir, book.sourceIdentifier.ifBlank { book.id }), "epub")
            if (!epubDir.isDirectory) return@withContext emptyList()
            val epubCanonical = epubDir.canonicalFile
            val parsedUrl = LocalEpubParser.parseChapterUrl(chapterUrl)
            val xhtmlFile = File(epubCanonical, parsedUrl.filePath).canonicalFile
            if (!xhtmlFile.path.startsWith(epubCanonical.path + File.separator) || !xhtmlFile.isFile) {
                return@withContext emptyList()
            }
            runCatching {
                val html = xhtmlFile.readText(StandardCharsets.UTF_8)
                val chapterParent = xhtmlFile.parentFile ?: epubCanonical
                val rawSrcs = EPUB_IMG_SRC_REGEX.findAll(html).map { m ->
                    m.groupValues[1].ifBlank { m.groupValues[2] }
                }.toList()
                rawSrcs.mapNotNull { raw ->
                    val cleaned = raw.substringBefore('#').substringBefore('?').trim()
                    if (cleaned.isEmpty() || cleaned.startsWith("http://") || cleaned.startsWith("https://")) {
                        return@mapNotNull null
                    }
                    val resolved = File(chapterParent, cleaned).canonicalFile
                    if (resolved.path.startsWith(epubCanonical.path + File.separator) && resolved.isFile) {
                        resolved
                    } else {
                        null
                    }
                }.distinctBy { it.path }
            }.getOrDefault(emptyList())
        }

    suspend fun loadMangaPageModels(book: BookEntity): List<Any> = withContext(Dispatchers.IO) {
        val chapters = database.chapterDao().getChaptersForBook(book.id)
        if (book.sourceType == BookSourceType.LOCAL_CBZ) {
            val cbzDir = File(File(booksRootDir, book.sourceIdentifier.ifBlank { book.id }), "cbz")
            if (!cbzDir.isDirectory) return@withContext emptyList()
            val joined = chapters.mapNotNull { it.url.takeIf(String::isNotBlank) }.joinToString("\n")
            return@withContext LocalCbzParser.resolvePageFiles(cbzDir, joined)
        }
        chapters.mapNotNull { it.url.takeIf(String::isNotBlank) }
    }

    suspend fun importBookFromUri(context: Context, uri: Uri): BookEntity = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(context, uri) ?: "未命名书籍.txt"
        val tempFile = copyUriToTempFile(context, uri, displayName)
        try {
            importBookFromFile(tempFile, displayName)
        } finally {
            tempFile.delete()
        }
    }

    suspend fun importBookFromFile(sourceFile: File, displayName: String): BookEntity =
        withContext(Dispatchers.IO) {
            val fileHash = computeFileSha256Hex(sourceFile)
            if (fileHash != null) {
                val existing = database.bookDao().findByContentFileHash(fileHash)
                if (existing != null && existing.isInBookshelf) {
                    return@withContext existing
                }
            }

            val lower = displayName.lowercase()
            val bookId = UUID.randomUUID().toString()
            val bookDir = File(booksRootDir, bookId).apply { mkdirs() }
            val fallbackTitle = displayName.substringBeforeLast('.').ifBlank { "未命名书籍" }

            when {
                lower.endsWith(".mobi") || lower.endsWith(".azw3") || lower.endsWith(".azw") || lower.endsWith(".prc") -> {
                    val parsed = LocalMobiParser.parseFile(sourceFile)
                    val coverRel = parsed.coverBytes?.takeIf { it.isNotEmpty() }?.let { bytes ->
                        val coverFile = File(bookDir, "cover.jpg")
                        coverFile.writeBytes(bytes)
                        coverFile.name
                    }
                    val book = BookEntity(
                        id = bookId,
                        title = parsed.title.ifBlank { fallbackTitle },
                        author = parsed.author.ifBlank { "未知作者" },
                        intro = parsed.intro,
                        sourceTypeRaw = BookSourceType.LOCAL_MOBI.rawValue,
                        sourceIdentifier = bookId,
                        bookURL = displayName,
                        coverLocalPath = coverRel,
                        totalChapters = parsed.chapters.size,
                        contentFileHash = parsed.sha256Hash.ifBlank { fileHash }
                    )
                    val chapters = parsed.chapters.map { ch ->
                        ChapterEntity(
                            bookId = bookId,
                            index = ch.index,
                            title = ch.title,
                            cachedContent = ch.content
                        )
                    }
                    database.bookDao().upsert(book)
                    database.chapterDao().upsertAll(chapters)
                    book
                }

                lower.endsWith(".cbz") || lower.endsWith(".zip") -> {
                    val cbzDir = File(bookDir, "cbz")
                    val parsed = LocalCbzParser.extractAndParse(
                        cbzZip = sourceFile,
                        destinationDir = cbzDir,
                        fallbackTitle = fallbackTitle
                    )
                    val book = BookEntity(
                        id = bookId,
                        title = parsed.title.ifBlank { fallbackTitle },
                        author = "本地漫画",
                        sourceTypeRaw = BookSourceType.LOCAL_CBZ.rawValue,
                        sourceIdentifier = bookId,
                        bookURL = displayName,
                        coverLocalPath = parsed.coverRelativePath?.let { "cbz/$it" },
                        totalChapters = parsed.chapters.size,
                        contentFileHash = fileHash
                    )
                    val chapters = parsed.chapters.map { meta ->
                        ChapterEntity(
                            bookId = bookId,
                            index = meta.index,
                            title = meta.title,
                            url = meta.url
                        )
                    }
                    database.bookDao().upsert(book)
                    database.chapterDao().upsertAll(chapters)
                    book
                }

                lower.endsWith(".pdf") -> {
                    val pdfTarget = File(bookDir, LOCAL_PDF_FILENAME)
                    sourceFile.copyTo(pdfTarget, overwrite = true)
                    val info = runCatching { LocalPdfEngine.readMetadata(pdfTarget) }.getOrNull()
                    val pageCount = (info?.pageCount ?: 1).coerceAtLeast(1)
                    val book = BookEntity(
                        id = bookId,
                        title = info?.title?.ifBlank { fallbackTitle } ?: fallbackTitle,
                        author = "本地 PDF",
                        sourceTypeRaw = BookSourceType.LOCAL_PDF.rawValue,
                        sourceIdentifier = bookId,
                        bookURL = displayName,
                        totalChapters = pageCount,
                        contentFileHash = fileHash
                    )
                    val chapters = (0 until pageCount).map { pageIdx ->
                        ChapterEntity(
                            bookId = bookId,
                            index = pageIdx,
                            title = "第 ${pageIdx + 1} 页",
                            url = LOCAL_PDF_FILENAME
                        )
                    }
                    database.bookDao().upsert(book)
                    database.chapterDao().upsertAll(chapters)
                    book
                }

                AUDIO_EXTENSIONS.any { lower.endsWith(".$it") } -> {
                    val ext = lower.substringAfterLast('.', "mp3")
                    val audioTarget = File(bookDir, "audio.$ext")
                    sourceFile.copyTo(audioTarget, overwrite = true)
                    val book = BookEntity(
                        id = bookId,
                        title = fallbackTitle,
                        author = "本地有声",
                        sourceTypeRaw = BookSourceType.LOCAL_AUDIO.rawValue,
                        sourceIdentifier = bookId,
                        bookURL = audioTarget.absolutePath,
                        totalChapters = 1,
                        contentFileHash = fileHash
                    )
                    val chapter = ChapterEntity(
                        bookId = bookId,
                        index = 0,
                        title = fallbackTitle,
                        url = audioTarget.absolutePath
                    )
                    database.bookDao().upsert(book)
                    database.chapterDao().upsert(chapter)
                    book
                }

                lower.endsWith(".epub") || isZipHeader(sourceFile) -> {
                    val epubDir = File(bookDir, "epub")
                    val parsed = LocalEpubParser.extractAndParse(
                        epubZip = sourceFile,
                        destinationDir = epubDir,
                        fallbackTitle = fallbackTitle
                    )
                    val book = BookEntity(
                        id = bookId,
                        title = parsed.title.ifBlank { fallbackTitle },
                        author = parsed.author.ifBlank { "未知作者" },
                        intro = parsed.intro,
                        sourceTypeRaw = BookSourceType.LOCAL_EPUB.rawValue,
                        sourceIdentifier = bookId,
                        bookURL = displayName,
                        coverLocalPath = parsed.coverRelativePath?.let { "epub/$it" },
                        totalChapters = parsed.chapters.size,
                        contentFileHash = fileHash
                    )
                    val chapters = parsed.chapters.map { meta ->
                        ChapterEntity(
                            bookId = bookId,
                            index = meta.index,
                            title = meta.title,
                            url = meta.url
                        )
                    }
                    database.bookDao().upsert(book)
                    database.chapterDao().upsertAll(chapters)
                    book
                }

                else -> {
                    val rawBytes = sourceFile.readBytes()
                    val decoded = TxtEncodingSniffer.decodeNormalized(rawBytes)
                    val normalizedFile = File(bookDir, NORMALIZED_TXT_FILENAME)
                    normalizedFile.writeText(decoded.text, StandardCharsets.UTF_8)
                    val scanned = TxtChapterScanner.scanAutomatic(decoded.text)
                    val book = BookEntity(
                        id = bookId,
                        title = fallbackTitle,
                        author = "本地文档",
                        sourceTypeRaw = BookSourceType.LOCAL_TXT.rawValue,
                        sourceIdentifier = bookId,
                        bookURL = displayName,
                        totalChapters = scanned.size,
                        contentFileHash = fileHash
                    )
                    val chapters = scanned.map { meta ->
                        ChapterEntity(
                            bookId = bookId,
                            index = meta.index,
                            title = meta.title,
                            byteOffset = meta.byteOffset,
                            byteLength = meta.byteLength
                        )
                    }
                    database.bookDao().upsert(book)
                    database.chapterDao().upsertAll(chapters)
                    book
                }
            }
        }

    suspend fun reparseTxtChapters(book: BookEntity): Int = withContext(Dispatchers.IO) {
        val txtFile = localTxtFile(book) ?: return@withContext book.totalChapters
        val rawBytes = txtFile.readBytes()
        val decoded = TxtEncodingSniffer.decodeNormalized(rawBytes)
        txtFile.writeText(decoded.text, StandardCharsets.UTF_8)
        val scanned = TxtChapterScanner.scanAutomatic(decoded.text)
        val chapters = scanned.map { meta ->
            ChapterEntity(
                bookId = book.id,
                index = meta.index,
                title = meta.title,
                byteOffset = meta.byteOffset,
                byteLength = meta.byteLength
            )
        }
        database.chapterDao().deleteForBook(book.id)
        database.chapterDao().upsertAll(chapters)
        database.bookDao().upsert(
            book.copy(
                totalChapters = chapters.size,
                currentChapterIndex = book.currentChapterIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
            )
        )
        chapters.size
    }

    suspend fun convertTxtBookToEpub(
        book: BookEntity,
        replaceRules: List<ReplaceRuleEntity> = emptyList()
    ): BookEntity = withContext(Dispatchers.IO) {
        val loadedChapters = loadReaderChapters(book)
        val exportChapters = loadedChapters.map { ch ->
            EpubExportChapter(index = ch.index, title = ch.title, content = ch.content)
        }
        val safeTitle = book.title.ifBlank { "未命名书籍" }
        val tempFile = File(booksRootDir, "tmp_convert_${UUID.randomUUID()}.epub")
        try {
            TxtToEpubConverter.convertToFile(
                outputFile = tempFile,
                title = "${safeTitle}（净化版）",
                author = book.author.ifBlank { "未知作者" },
                intro = book.intro,
                chapters = exportChapters,
                replaceRules = replaceRules.filter { it.isEnabled }.map { it.toSnapshot() }
            )
            importBookFromFile(tempFile, "${safeTitle}（净化版）.epub")
        } finally {
            tempFile.delete()
        }
    }

    suspend fun loadReaderChapters(book: BookEntity): List<ReaderChapterItem> = withContext(Dispatchers.IO) {
        val chapters = database.chapterDao().getChaptersForBook(book.id)
        val bookDir = File(booksRootDir, book.sourceIdentifier.ifBlank { book.id })
        val normalizedTxt = File(bookDir, NORMALIZED_TXT_FILENAME)
        val epubDir = File(bookDir, "epub")

        chapters.map { entity ->
            val content = when {
                !entity.cachedContent.isNullOrEmpty() -> entity.cachedContent!!
                book.sourceType == BookSourceType.LOCAL_TXT && normalizedTxt.isFile -> {
                    runCatching {
                        val raw = TxtChapterScanner.readChapterContent(normalizedTxt, entity.toMeta())
                        TxtChapterScanner.cleanChapterBody(raw, entity.title)
                    }.getOrDefault("")
                }
                book.sourceType == BookSourceType.LOCAL_EPUB && epubDir.isDirectory -> {
                    runCatching {
                        LocalEpubParser.readChapterPlainText(epubDir, entity.url)
                    }.getOrDefault("")
                }
                else -> ""
            }
            ReaderChapterItem(
                index = entity.index,
                title = entity.title,
                content = content,
                isCached = content.isNotEmpty() || entity.isCached(book.sourceType),
                url = entity.url,
                byteOffset = entity.byteOffset,
                byteLength = entity.byteLength
            )
        }
    }

    suspend fun importThemeFromUri(context: Context, uri: Uri): ThemeArchiveImportResult =
        withContext(Dispatchers.IO) {
            val displayName = resolveDisplayName(context, uri) ?: "theme.qtheme"
            val tempFile = copyUriToTempFile(context, uri, displayName)
            try {
                ExternalThemeImportAdapter.importAnySupportedFile(
                    file = tempFile,
                    assetStore = themeAssetStore,
                    fontRegistry = customFontRegistry
                )
            } finally {
                tempFile.delete()
            }
        }

    suspend fun importFontFromUri(context: Context, uri: Uri): ImportedFont =
        withContext(Dispatchers.IO) {
            val displayName = resolveDisplayName(context, uri) ?: "font.ttf"
            val tempFile = copyUriToTempFile(context, uri, displayName)
            try {
                customFontRegistry.importFont(
                    sourceFile = tempFile,
                    displayNameOverride = displayName.substringBeforeLast('.').ifBlank { null }
                )
            } finally {
                tempFile.delete()
            }
        }

    fun resolveDisplayName(context: Context, uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun copyUriToTempFile(context: Context, uri: Uri, displayName: String): File {
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._\\-\\u4E00-\\u9FFF]"), "_")
        val target = File(context.cacheDir, "import_${UUID.randomUUID()}_$safeName")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: throw IllegalArgumentException("无法读取所选文件：$displayName")
        return target
    }

    private fun computeFileSha256Hex(file: File): String? {
        if (!file.isFile) return null
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(16 * 1024)
            file.inputStream().use { input ->
                while (true) {
                    val n = input.read(buffer)
                    if (n <= 0) break
                    md.update(buffer, 0, n)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    private fun isZipHeader(file: File): Boolean {
        if (!file.isFile || file.length() < 4) return false
        val header = ByteArray(2)
        file.inputStream().use { it.read(header) }
        return header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
    }

    companion object {
        private const val NORMALIZED_TXT_FILENAME = "book.txt"
        private const val LOCAL_PDF_FILENAME = "book.pdf"
        private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "m4b", "aac", "ogg", "opus", "flac", "wav")
        private val EPUB_IMG_SRC_REGEX =
            Regex("""(?i)<(?:img|image)\b[^>]*(?:\bsrc|\bxlink:href|\bhref)\s*=\s*(?:"([^"]+)"|'([^']+)')""")
    }
}
